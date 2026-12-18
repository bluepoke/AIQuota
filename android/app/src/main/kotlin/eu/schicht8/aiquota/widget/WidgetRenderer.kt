package eu.schicht8.aiquota.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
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
import eu.schicht8.aiquota.core.UsageSections
import eu.schicht8.aiquota.core.WidgetAccount
import eu.schicht8.aiquota.core.WidgetConfig
import eu.schicht8.aiquota.core.WidgetContent
import eu.schicht8.aiquota.core.WidgetKind
import eu.schicht8.aiquota.core.WidgetLine
import eu.schicht8.aiquota.core.WidgetProblem
import eu.schicht8.aiquota.core.WidgetSection
import eu.schicht8.aiquota.render.UsageBarPainter
import eu.schicht8.aiquota.render.UsageRingPainter
import eu.schicht8.aiquota.ui.usagePalette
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

        // Without values (none yet, removed, login…): empty segmented rings with a "?".
        val values = account?.takeIf { it.problem == null && it.snapshot != null }
        val session = values?.sections?.firstOrNull { it.key == UsageSections.SESSION_KEY }?.section
        val week = values?.sections?.firstOrNull { it.key == UsageSections.WEEK_KEY }?.section
        val stale = values?.stale == true
        setBitmap(views, R.id.icon) { light ->
            UsageRingPainter.doubleRingBitmap(
                side, session, week, usagePalette(settings.accessibilityMode, light), track(light), cardPalette(light).text.toInt(), stale,
            )
        }
        views.setContentDescription(R.id.icon, account?.let(::describe) ?: strings.widgetChooseAccount)
        iconCenter(views, values, side)

        views.show(R.id.name, showName)
        views.setTextViewText(R.id.name, account?.let { if (it.problem != null) problemText(it) else it.name } ?: strings.widgetChooseAccount)
        views.setOnClickPendingIntent(android.R.id.background, tapIntent(widgetId, account))
        return views
    }

    /**
     * The ring's centre: the session's time left - "4h" while more than an hour is left (redrawn
     * on the hour, see [WidgetContent]), then a countdown Android ticks ("18:05") - or "?"
     * without values. Sized with the ring ([side] pixels for 64 units).
     */
    private fun iconCenter(views: RemoteViews, values: WidgetAccount?, side: Int) {
        val unit = side / 64f
        val snapshot = values?.snapshot
        val reset = snapshot?.sessionResetsAt?.takeUnless { snapshot.sessionNotStarted }
        val left = reset?.let { Duration.between(now, it) }
        val ticking = left != null && left.toHours() < 1
        views.show(R.id.center, !ticking)
        views.show(R.id.center_countdown, ticking)
        when {
            values == null -> {
                views.setTextViewText(R.id.center, "?")
                views.setTextViewTextSize(R.id.center, TypedValue.COMPLEX_UNIT_PX, 16 * unit)
                setTextColor(views, R.id.center, R.color.widget_secondary)
            }
            ticking -> {
                setCountdown(views, R.id.center_countdown, WidgetLine("%s", countdownTo = reset))
                views.setTextViewTextSize(R.id.center_countdown, TypedValue.COMPLEX_UNIT_PX, 10 * unit)
                setTextColor(views, R.id.center_countdown, if (values.stale) R.color.widget_secondary else R.color.widget_text)
            }
            else -> {
                // Not started: nothing counts down yet.
                views.setTextViewText(R.id.center, left?.let { strings.widgetHoursLeft(it.toHours()) }.orEmpty())
                views.setTextViewTextSize(R.id.center, TypedValue.COMPLEX_UNIT_PX, 11 * unit)
                setTextColor(views, R.id.center, if (values.stale) R.color.widget_secondary else R.color.widget_text)
            }
        }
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
            showNotice(views, account, R.id.rows)
            views.show(R.id.name, account != null && account.problem != WidgetProblem.AccountRemoved)
            views.setTextViewText(R.id.name, account?.name.orEmpty())
            return views
        }
        views.show(R.id.notice, false)
        views.show(R.id.rows, true)

        val contentWidth = dp(size.width) - padding * 2
        var remaining = dp(size.height) - dp(10f) * 2
        val narrow = size.width - 2 * padding / density < NARROW_BARS_DP
        val valueSp = if (narrow) 12f else 13f
        val rowHeight = max(dp(UsageBarPainter.heightDp(UsageBarPainter.COMPACT_BAR_HEIGHT_DP)), lineHeight(valueSp))
        val shown = account.sections.take(max(1, floor(remaining / rowHeight).toInt()))
        remaining -= shown.size * rowHeight
        val smallLine = lineHeight(11f)
        val showUpdated = account.stale && remaining >= smallLine
        if (showUpdated) remaining -= smallLine
        val showName = remaining >= lineHeight(12f) + dp(2f)

        val texts = shown.map { section ->
            when {
                narrow -> section.percentText
                section.shortCountdown != null -> countdownSample(section.shortCountdown!!)
                else -> section.shortText
            }
        }
        val valueWidth = if (measuresText) texts.maxOf { textWidth(it, valueSp, medium = !narrow) } + dp(2f)
        else context.resources.getDimension(if (narrow) R.dimen.widget_value_width_narrow else R.dimen.widget_value_width)
        val barWidth = (contentWidth - valueWidth - dp(if (narrow) 6f else 10f)).toInt()

        for (section in shown) {
            val row = RemoteViews(context.packageName, if (narrow) R.layout.widget_bar_row_narrow else R.layout.widget_bar_row)
            setBar(row, R.id.bar, section, barWidth, account.stale, UsageBarPainter.COMPACT_BAR_HEIGHT_DP)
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
        views.show(R.id.offer, false)
        if (account == null || account.problem != null) {
            showNotice(views, account, R.id.sections, box = R.id.notice_box)
            return views
        }
        views.show(R.id.notice_box, false)
        views.show(R.id.sections, true)

        val contentWidth = (dp(size.width) - dp(18f) - dp(14f)).toInt()
        val header = max(dp(36f), lineHeight(15f))
        var remaining = dp(size.height) - dp(12f) - dp(14f) - header
        val sectionHeight = dp(6f) + lineHeight(13f) + dp(UsageBarPainter.HEIGHT_DP)
        val lineHeight = lineHeight(11f)
        // Bars first: as many as fit; the room left goes to their captions, top down, then to an
        // available limit reset as a chip.
        val shown = account.sections.take(max(0, floor(remaining / sectionHeight).toInt()))
        remaining -= shown.size * sectionHeight
        val stale = account.stale
        val offer = account.snapshot?.limitResets?.offers(now)?.firstOrNull()
        val chipHeight = dp(6f) + lineHeight + dp(8f)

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
        if (offer != null && shown.isNotEmpty() && remaining >= chipHeight) {
            views.show(R.id.offer, true)
            views.setTextViewText(R.id.offer, "↺ " + strings.limitResetChip(offer, now))
            // Both ways: the launcher may keep the view, and with it the last colour.
            setTextColor(views, R.id.offer, accentColor)
        }
        return views
    }

    // ---------------------------------------------------------------------------- All accounts

    private fun allAccounts(config: WidgetConfig, size: SizeF): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_all)
        views.setOnClickPendingIntent(android.R.id.background, WidgetIntents.openApp(context, null))
        views.removeAllViews(R.id.rows)
        views.show(R.id.empty, states.isEmpty())
        views.show(R.id.rows, states.isNotEmpty())
        views.show(R.id.footnote, false)
        if (states.isEmpty()) {
            // Ghost rows, what's missing and a button to the app (REDESIGN.md 6).
            views.setTextViewText(R.id.message, strings.widgetNoAccounts)
            views.setTextViewText(R.id.open_app, strings.widgetOpenApp)
            views.setOnClickPendingIntent(R.id.open_app, WidgetIntents.openApp(context, null))
            val neutral = settings.accessibilityMode
            views.setInt(R.id.open_app, "setBackgroundResource", if (neutral) R.drawable.widget_pill_neutral else R.drawable.widget_pill)
            setTextColor(views, R.id.open_app, if (neutral) R.color.widget_background else R.color.widget_on_accent)
            return views
        }

        val contentWidth = dp(size.width) - padding * 2
        var remaining = dp(size.height) - dp(10f) * 2
        val rowHeight = max(dp(28f), max(lineHeight(13f), dp(UsageBarPainter.heightDp(UsageBarPainter.COMPACT_BAR_HEIGHT_DP)))) + dp(4f)
        val accounts = states.map { state ->
            state to WidgetContent.account(state.account.key, state, config.copy(accountKey = state.account.key), settings, now, strings)
        }
        // Old values (stale, or a login that's needed) are shown faded, with a footnote.
        fun faded(account: WidgetAccount) = account.snapshot != null && account.sections.isNotEmpty() &&
            (account.stale || account.problem != null)
        val notes = accounts.mapNotNull { (_, account) ->
            if (!faded(account)) null
            else strings.widgetStaleNote(account.name, account.snapshot!!.fetchedAt, now, account.problem == WidgetProblem.LoginRequired)
        }
        val rowCount = max(1, floor(remaining / rowHeight).toInt()).coerceAtMost(accounts.size)
        remaining -= rowCount * rowHeight
        val noteLine = lineHeight(11f)
        val noteLines = min(min(notes.size, 2), floor((remaining - dp(4f)) / noteLine).toInt().coerceAtLeast(0))
        if (noteLines > 0) {
            views.show(R.id.footnote, true)
            views.setTextViewText(R.id.footnote, notes.joinToString("\n"))
            views.setInt(R.id.footnote, "setMaxLines", noteLines)
        }

        val valueWidth = if (measuresText) {
            accounts.flatMap { it.second.sections }.maxOfOrNull { textWidth(it.percentText, 12f) }?.plus(dp(2f)) ?: 0f
        } else {
            context.resources.getDimension(R.dimen.widget_value_width_narrow)
        }
        // Avatar and gap, then name : bars = 2 : 5.
        val barsWidth = (contentWidth - dp(28f) - dp(10f)) * 5 / 7

        for ((state, account) in accounts.take(rowCount)) {
            val row = RemoteViews(context.packageName, R.layout.widget_account_row)
            row.setTextViewText(R.id.avatar, (state.account.displayName?.firstOrNull() ?: '?').uppercase())
            row.setTextViewText(R.id.name, account.name)
            account.key?.let { row.setOnClickPendingIntent(R.id.row, WidgetIntents.openApp(context, it)) }
            val fade = faded(account)
            // Android 12+ fades the whole row; before, its bars are dimmed and its text grey.
            val fadeRow = measuresText
            if (fadeRow) row.setFloat(R.id.row, "setAlpha", if (fade) FADED_ROW_ALPHA else 1f)
            if (fade && !fadeRow) {
                setTextColor(row, R.id.name, R.color.widget_secondary)
                setTextColor(row, R.id.avatar, R.color.widget_secondary)
            }
            val problem = problemText(account)
            if (problem != null && !fade) {
                row.setViewVisibility(R.id.bars, View.GONE)
                row.setViewVisibility(R.id.message, View.VISIBLE)
                row.setTextViewText(R.id.message, problem)
            } else {
                val count = max(1, account.sections.size)
                val barWidth = (barsWidth / count - dp(10f) - dp(6f) - valueWidth).toInt()
                for (section in account.sections) {
                    val block = RemoteViews(context.packageName, R.layout.widget_account_bar)
                    // Where the row is faded as a whole, the bar isn't dimmed on top of that.
                    setBar(block, R.id.bar, section, barWidth, stale = fade && !fadeRow, UsageBarPainter.COMPACT_BAR_HEIGHT_DP)
                    block.setTextViewText(R.id.value, section.percentText)
                    if (fade && !fadeRow) setTextColor(block, R.id.value, R.color.widget_secondary)
                    if (measuresText) {
                        block.setViewLayoutWidth(R.id.value, valueWidth, TypedValue.COMPLEX_UNIT_PX)
                    }
                    row.addView(R.id.bars, block)
                }
            }
            views.addView(R.id.rows, row)
        }
        return views
    }

    // ---------------------------------------------------------------------------- shared

    /** A message in place of the bars (hidden: [contentId]) - "Login required", "Offline"…;
     * for a removed account with a tonal icon and "Tap to choose an account" (REDESIGN.md 6).
     * [box]: the notice's container, where it has one. */
    private fun showNotice(views: RemoteViews, account: WidgetAccount?, contentId: Int, box: Int? = null) {
        views.show(contentId, false)
        box?.let { views.show(it, true) }
        views.show(R.id.notice, true)
        val removed = account?.problem == WidgetProblem.AccountRemoved
        views.show(R.id.notice_icon, removed)
        setColor(views, R.id.notice_icon, "setColorFilter", accentColor)
        views.setTextViewText(
            R.id.message,
            when {
                account == null -> strings.widgetChooseAccount
                removed -> strings.widgetAccountRemoved
                else -> problemText(account).orEmpty()
            },
        )
        views.show(R.id.message_hint, removed)
        views.setTextViewText(R.id.message_hint, if (removed) strings.widgetChooseAccount else "")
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

    private fun setBar(
        views: RemoteViews,
        id: Int,
        section: WidgetSection,
        widthPx: Int,
        stale: Boolean,
        barHeightDp: Float = UsageBarPainter.BAR_HEIGHT_DP,
    ) {
        setBitmap(views, id) { light ->
            UsageBarPainter.bitmap(
                section.section, widthPx, density, cardPalette(light), usagePalette(settings.accessibilityMode, light), stale, barHeightDp,
            )
        }
        views.setContentDescription(id, section.description)
    }

    /** The empty part of bars and rings (the widgets' own track, not the app's). */
    private fun track(light: Boolean): Int = CardPalette.of(light).track.toInt()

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
    private fun setTextColor(views: RemoteViews, id: Int, colorRes: Int) = setColor(views, id, "setTextColor", colorRes)

    private fun setColor(views: RemoteViews, id: Int, method: String, colorRes: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) views.setColor(id, method, colorRes)
        else views.setInt(id, method, context.getColor(colorRes))
    }

    /** The accent on chips and icons, in accessibility mode the text colour. */
    private val accentColor: Int get() = if (settings.accessibilityMode) R.color.widget_text else R.color.widget_accent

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

    private fun textPaint(sp: Float, medium: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics)
        fontFeatureSettings = "tnum"
        if (medium) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun textWidth(text: String, sp: Float, medium: Boolean = false) = ceil(textPaint(sp, medium).measureText(text))

    /** The Bars and All accounts widgets' side padding. */
    private val padding get() = context.resources.getDimension(R.dimen.widget_padding)

    /** The height of a line of text at [sp], with the system's font size - as a TextView
     * measures it, with its font padding (taller than the font's line spacing). */
    private fun lineHeight(sp: Float) = textPaint(sp).fontMetrics.let { it.bottom - it.top }

    private companion object {
        /** Narrower than this, the Bars widget leaves out the reset times. */
        const val NARROW_BARS_DP = 150f

        /** An All accounts row with old values (REDESIGN.md 6). */
        const val FADED_ROW_ALPHA = 0.5f
    }
}
