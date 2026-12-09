package eu.schicht8.aiquota.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.drawable.Icon
import android.os.Build
import android.os.SystemClock
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import eu.schicht8.aiquota.R
import eu.schicht8.aiquota.core.AccountState
import eu.schicht8.aiquota.core.AppSettings
import eu.schicht8.aiquota.core.CardPalette
import eu.schicht8.aiquota.core.Strings
import eu.schicht8.aiquota.core.TrayPalette
import eu.schicht8.aiquota.core.UsagePalette
import eu.schicht8.aiquota.core.WidgetAccount
import eu.schicht8.aiquota.core.WidgetConfig
import eu.schicht8.aiquota.core.WidgetContent
import eu.schicht8.aiquota.core.WidgetKind
import eu.schicht8.aiquota.core.WidgetLine
import eu.schicht8.aiquota.core.WidgetProblem
import eu.schicht8.aiquota.core.WidgetSection
import eu.schicht8.aiquota.render.IconContent
import eu.schicht8.aiquota.render.UsageBarPainter
import eu.schicht8.aiquota.render.UsageIconPainter
import java.time.Duration
import java.time.Instant
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Builds the widgets' views (#20) for one moment: the content comes from [WidgetContent] (the
 * same values as the app), laid out for the widget's actual size. Bars and icon are bitmaps
 * drawn for that size and the screen density; all text is real text, so it follows the system
 * font size. [dayNight] (Android 12+): every bitmap in a light and a dark version, which the
 * launcher picks by the system theme - otherwise only for the theme at the moment.
 */
internal class WidgetRenderer(
    private val context: Context,
    private val settings: AppSettings,
    private val strings: Strings,
    private val states: List<AccountState>,
    private val now: Instant,
    private val dayNight: Boolean,
) {
    private val metrics = context.resources.displayMetrics
    private val density = metrics.density
    private val currentLight =
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES
    private val themeContexts = mutableMapOf<Boolean, Context>()

    fun render(kind: WidgetKind, widgetId: Int, config: WidgetConfig?, size: SizeF): RemoteViews = when (kind) {
        WidgetKind.Icon -> icon(widgetId, config, size)
        WidgetKind.Bars -> bars(widgetId, config, size)
        WidgetKind.Details -> details(widgetId, config, size)
        WidgetKind.AllAccounts -> allAccounts(config ?: WidgetConfig(null, kind.defaultBars), size)
    }

    /** What the widget shows of its account; null before it was set up. */
    private fun account(config: WidgetConfig?): WidgetAccount? {
        val key = config?.accountKey ?: return null
        return WidgetContent.account(key, states.firstOrNull { it.account.key == key }, config, settings, now, strings)
    }

    // ---------------------------------------------------------------------------- Icon

    private fun icon(widgetId: Int, config: WidgetConfig?, size: SizeF): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_icon)
        val account = account(config)
        val padding = dp(4f) * 2
        val nameHeight = lineHeight(11f)
        val width = dp(size.width) - padding
        var height = dp(size.height) - padding
        val showName = height - nameHeight >= dp(24f)
        if (showName) height -= nameHeight
        val side = max(1, min(width, height).toInt())

        val content = when {
            account == null -> IconContent.Unavailable
            account.problem == WidgetProblem.Offline -> IconContent.Warning
            account.problem != null -> IconContent.Unavailable
            else -> {
                val snapshot = account.snapshot!!
                IconContent.Usage(
                    snapshot.sessionPercent, snapshot.weeklyPercent, snapshot.creditPercent,
                    sessionRemaining = account.sessionRemaining ?: 1.0,
                    sessionNotStarted = snapshot.sessionNotStarted,
                    weeklyPace = account.weeklyPace,
                )
            }
        }
        val stale = account?.stale == true
        setBitmap(views, R.id.icon) { light -> UsageIconPainter.bitmap(side, content, TrayPalette.of(settings.accessibilityMode, light), stale) }
        views.setContentDescription(R.id.icon, account?.let(::describe) ?: strings.widgetChooseAccount)

        views.show(R.id.name, showName)
        views.setTextViewText(R.id.name, account?.name ?: strings.widgetChooseAccount)
        setTextColor(views, R.id.name, if (stale) R.color.widget_secondary else R.color.widget_text)
        views.setOnClickPendingIntent(android.R.id.background, tapIntent(widgetId, account))
        return views
    }

    private fun describe(account: WidgetAccount): String =
        listOf(account.name, problemText(account) ?: account.sections.take(3).joinToString(", ") { it.description })
            .joinToString(": ")

    // ---------------------------------------------------------------------------- Bars

    private fun bars(widgetId: Int, config: WidgetConfig?, size: SizeF): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_bars)
        val account = account(config)
        views.setOnClickPendingIntent(android.R.id.background, tapIntent(widgetId, account))
        views.removeAllViews(R.id.rows)
        views.show(R.id.updated, false)
        if (account == null || account.problem != null) {
            showMessage(views, account, R.id.rows)
            views.show(R.id.name, account != null && account.problem != WidgetProblem.AccountRemoved)
            views.setTextViewText(R.id.name, account?.name.orEmpty())
            return views
        }
        views.show(R.id.message, false)
        views.show(R.id.rows, true)

        val contentWidth = dp(size.width) - dp(10f) * 2
        var remaining = dp(size.height) - dp(8f) * 2
        val narrow = size.width - 20 < NARROW_BARS_DP
        val rowHeight = max(dp(UsageBarPainter.HEIGHT_DP), lineHeight(12f))
        val shown = account.sections.take(max(1, floor(remaining / rowHeight).toInt()))
        remaining -= shown.size * rowHeight
        val smallLine = lineHeight(11f)
        val showUpdated = account.stale && remaining >= smallLine
        if (showUpdated) remaining -= smallLine
        val showName = remaining >= smallLine

        val texts = shown.map { section ->
            when {
                narrow -> section.percentText
                section.shortCountdown != null -> countdownSample(section.shortCountdown!!)
                else -> section.shortText
            }
        }
        val valueWidth = if (measuresText) texts.maxOf { textWidth(it, 12f) } + dp(2f)
        else context.resources.getDimension(if (narrow) R.dimen.widget_value_width_narrow else R.dimen.widget_value_width)
        val barWidth = (contentWidth - valueWidth - dp(6f)).toInt()

        for (section in shown) {
            val row = RemoteViews(context.packageName, if (narrow) R.layout.widget_bar_row_narrow else R.layout.widget_bar_row)
            setBar(row, R.id.bar, section, barWidth, account.stale)
            val countdown = section.shortCountdown
            val valueId = if (!narrow && countdown != null) R.id.countdown else R.id.value
            if (valueId == R.id.countdown) {
                row.setViewVisibility(R.id.value, View.GONE)
                row.setViewVisibility(R.id.countdown, View.VISIBLE)
                setCountdown(row, R.id.countdown, countdown!!)
            } else {
                row.setTextViewText(R.id.value, if (narrow) section.percentText else section.shortText)
            }
            if (measuresText) {
                row.setViewLayoutWidth(valueId, valueWidth, TypedValue.COMPLEX_UNIT_PX)
            }
            if (account.stale) setTextColor(row, valueId, R.color.widget_secondary)
            views.addView(R.id.rows, row)
        }

        views.show(R.id.name, showName)
        views.setTextViewText(R.id.name, account.name)
        if (showUpdated) {
            views.show(R.id.updated, true)
            views.setTextViewText(R.id.updated, account.updatedText)
            account.key?.let { views.setOnClickPendingIntent(R.id.updated, WidgetIntents.refresh(context, it)) }
        }
        return views
    }

    // ---------------------------------------------------------------------------- Details

    private fun details(widgetId: Int, config: WidgetConfig?, size: SizeF): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_details)
        val account = account(config)
        views.setOnClickPendingIntent(android.R.id.background, tapIntent(widgetId, account))
        views.setTextViewText(R.id.name, account?.name ?: strings.appTitle)
        views.setTextViewText(R.id.updated, account?.updatedText.orEmpty())
        views.setContentDescription(R.id.refresh, strings.refresh)
        val key = account?.key
        val canRefresh = key != null && account.problem != WidgetProblem.AccountRemoved && account.problem != WidgetProblem.LoginRequired
        views.show(R.id.refresh, canRefresh)
        if (canRefresh) {
            val refresh = WidgetIntents.refresh(context, key!!)
            views.setOnClickPendingIntent(R.id.refresh, refresh)
            views.setOnClickPendingIntent(R.id.updated, refresh)
        }
        views.removeAllViews(R.id.sections)
        if (account == null || account.problem != null) {
            showMessage(views, account, R.id.sections)
            return views
        }
        views.show(R.id.message, false)
        views.show(R.id.sections, true)

        val contentWidth = (dp(size.width) - dp(12f) * 2).toInt()
        val header = max(dp(28f), lineHeight(14f))
        var remaining = dp(size.height) - dp(8f) * 2 - header
        val sectionHeight = dp(4f) + lineHeight(13f) + dp(UsageBarPainter.HEIGHT_DP)
        val lineHeight = lineHeight(11f)
        // Bars first: as many as fit; the room left goes to their lines, top down.
        val shown = account.sections.take(max(0, floor(remaining / sectionHeight).toInt()))
        remaining -= shown.size * sectionHeight
        val stale = account.stale

        for (section in shown) {
            val view = RemoteViews(context.packageName, R.layout.widget_section)
            view.setTextViewText(R.id.label, section.section.label)
            view.setTextViewText(R.id.percent, section.percentText)
            if (stale) {
                // A fresh view (the container was emptied): the normal colours are the layout's.
                setTextColor(view, R.id.label, R.color.widget_secondary)
                setTextColor(view, R.id.percent, R.color.widget_secondary)
            }
            setBar(view, R.id.bar, section, contentWidth, stale)
            val lines = section.lines.take(max(0, floor(remaining / lineHeight).toInt()))
            remaining -= lines.size * lineHeight
            for (line in lines) {
                val lineView = RemoteViews(
                    context.packageName,
                    if (line.countdownTo != null) R.layout.widget_line_countdown else R.layout.widget_line,
                )
                if (line.countdownTo != null) setCountdown(lineView, R.id.line, line) else lineView.setTextViewText(R.id.line, line.text)
                if (line.emphasized && !stale) setTextColor(lineView, R.id.line, R.color.widget_text)
                view.addView(R.id.lines, lineView)
            }
            views.addView(R.id.sections, view)
        }
        return views
    }

    // ---------------------------------------------------------------------------- All accounts

    private fun allAccounts(config: WidgetConfig, size: SizeF): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_all)
        views.setOnClickPendingIntent(android.R.id.background, WidgetIntents.openApp(context, null))
        views.removeAllViews(R.id.rows)
        views.show(R.id.message, states.isEmpty())
        views.show(R.id.rows, states.isNotEmpty())
        if (states.isEmpty()) {
            views.setTextViewText(R.id.message, strings.widgetNoAccounts)
            return views
        }

        val contentWidth = dp(size.width) - dp(10f) * 2
        val rowHeight = max(dp(UsageBarPainter.HEIGHT_DP), lineHeight(12f)) + dp(6f)
        val rows = states.take(max(1, floor((dp(size.height) - dp(8f) * 2) / rowHeight).toInt()))
            .map { WidgetContent.account(it.account.key, it, config.copy(accountKey = it.account.key), settings, now, strings) }
        val valueWidth = if (measuresText) {
            rows.flatMap { it.sections }.maxOfOrNull { textWidth(it.percentText, 12f) }?.plus(dp(2f)) ?: 0f
        } else {
            context.resources.getDimension(R.dimen.widget_value_width_narrow)
        }
        val barsWidth = contentWidth * 5 / 7

        for (account in rows) {
            val row = RemoteViews(context.packageName, R.layout.widget_account_row)
            row.setTextViewText(R.id.name, account.name)
            account.key?.let { row.setOnClickPendingIntent(R.id.row, WidgetIntents.openApp(context, it)) }
            val problem = problemText(account)
            if (problem != null) {
                row.setViewVisibility(R.id.bars, View.GONE)
                row.setViewVisibility(R.id.message, View.VISIBLE)
                row.setTextViewText(R.id.message, problem)
            } else {
                val count = max(1, account.sections.size)
                val barWidth = (barsWidth / count - dp(6f) - valueWidth).toInt()
                for (section in account.sections) {
                    val block = RemoteViews(context.packageName, R.layout.widget_account_bar)
                    setBar(block, R.id.bar, section, barWidth, account.stale)
                    block.setTextViewText(R.id.value, section.percentText)
                    if (measuresText) {
                        block.setViewLayoutWidth(R.id.value, valueWidth, TypedValue.COMPLEX_UNIT_PX)
                    }
                    if (account.stale) setTextColor(block, R.id.value, R.color.widget_secondary)
                    row.addView(R.id.bars, block)
                }
            }
            if (account.stale) setTextColor(row, R.id.name, R.color.widget_secondary)
            views.addView(R.id.rows, row)
        }
        return views
    }

    // ---------------------------------------------------------------------------- shared

    /** A message in place of the bars (hidden: [contentId]) - "Login required", "Offline"… */
    private fun showMessage(views: RemoteViews, account: WidgetAccount?, contentId: Int) {
        views.show(contentId, false)
        views.show(R.id.message, true)
        views.setTextViewText(R.id.message, account?.let(::problemText) ?: strings.widgetChooseAccount)
    }

    private fun problemText(account: WidgetAccount): String? = when (account.problem) {
        WidgetProblem.AccountRemoved -> "${strings.widgetAccountRemoved} – ${strings.widgetChooseAccount}"
        WidgetProblem.LoginRequired -> strings.loginRequired
        WidgetProblem.Offline -> strings.widgetOffline
        WidgetProblem.NoData -> strings.widgetNoData
        null -> null
    }

    /** A tap opens the app at the account - or, without one, lets the user pick another. */
    private fun tapIntent(widgetId: Int, account: WidgetAccount?) =
        if (account == null || account.problem == WidgetProblem.AccountRemoved) WidgetIntents.configure(context, widgetId)
        else WidgetIntents.openApp(context, account.key)

    private fun setBar(views: RemoteViews, id: Int, section: WidgetSection, widthPx: Int, stale: Boolean) {
        setBitmap(views, id) { light ->
            UsageBarPainter.bitmap(section.section, widthPx, density, cardPalette(light), UsagePalette.of(settings.accessibilityMode, light), stale)
        }
        views.setContentDescription(id, section.description)
    }

    /**
     * Sets a view's visibility either way. The launcher applies new views of the same layout
     * onto the ones it shows, so whatever a widget may change is set on every update -
     * visibility, text colour - and containers are emptied before their rows are added.
     */
    private fun RemoteViews.show(id: Int, visible: Boolean) = setViewVisibility(id, if (visible) View.VISIBLE else View.GONE)

    /** A countdown Android keeps ticking between updates. */
    private fun setCountdown(views: RemoteViews, id: Int, line: WidgetLine) {
        val left = Duration.between(now, line.countdownTo).toMillis().coerceAtLeast(0)
        views.setChronometer(id, SystemClock.elapsedRealtime() + left, line.text, true)
        views.setChronometerCountDown(id, true)
    }

    /** The widest a countdown gets: "37% · 0:00:00" (tabular digits). */
    private fun countdownSample(line: WidgetLine): String {
        val left = Duration.between(now, line.countdownTo)
        return line.text.replace("%s", if (left.toHours() >= 1) "0:00:00" else "00:00").replace("%%", "%")
    }

    private fun setBitmap(views: RemoteViews, id: Int, draw: (light: Boolean) -> Bitmap) {
        if (dayNight && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            views.setIcon(id, "setImageIcon", Icon.createWithBitmap(draw(true)), Icon.createWithBitmap(draw(false)))
        } else {
            views.setImageViewBitmap(id, draw(currentLight))
        }
    }

    /** A text colour resolved by the launcher, so it follows the system theme (Android 12+). */
    private fun setTextColor(views: RemoteViews, id: Int, colorRes: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) views.setColor(id, "setTextColor", colorRes)
        else views.setTextColor(id, context.getColor(colorRes))
    }

    /** The flyout's card palette, with the widget's own text colour for the pace marker. */
    private fun cardPalette(light: Boolean): CardPalette =
        CardPalette.of(light).copy(text = themeContext(light).getColor(R.color.widget_text).toLong() and 0xFFFFFFFFL)

    private fun themeContext(light: Boolean): Context {
        if (!dayNight) return context
        return themeContexts.getOrPut(light) {
            val configuration = Configuration(context.resources.configuration)
            configuration.uiMode = (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                (if (light) Configuration.UI_MODE_NIGHT_NO else Configuration.UI_MODE_NIGHT_YES)
            context.createConfigurationContext(configuration)
        }
    }

    /** From Android 12 the value column gets the measured width of its text; before, the
     * layout's fixed one. */
    private val measuresText get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    private fun dp(value: Float) = value * density

    private fun textPaint(sp: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics)
        fontFeatureSettings = "tnum"
    }

    private fun textWidth(text: String, sp: Float) = ceil(textPaint(sp).measureText(text))

    /** The height of a line of text at [sp], with the system's font size. */
    private fun lineHeight(sp: Float) = textPaint(sp).fontSpacing

    private companion object {
        /** Narrower than this, the Bars widget leaves out the reset times. */
        const val NARROW_BARS_DP = 150f
    }
}
