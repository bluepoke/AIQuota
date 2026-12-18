package eu.schicht8.aiquota.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.schicht8.aiquota.R
import eu.schicht8.aiquota.Screen
import eu.schicht8.aiquota.core.AccountState
import eu.schicht8.aiquota.core.DailyUsageRecord
import eu.schicht8.aiquota.core.ForecastKind
import eu.schicht8.aiquota.core.Heatmap
import eu.schicht8.aiquota.core.HeatmapModel
import eu.schicht8.aiquota.core.LimitResetOffer
import eu.schicht8.aiquota.core.Strings
import eu.schicht8.aiquota.core.UsageFetchStatus
import eu.schicht8.aiquota.core.UsageHistoryRecord
import eu.schicht8.aiquota.core.UsageSection
import eu.schicht8.aiquota.core.UsageSections
import eu.schicht8.aiquota.core.UsageSnapshot
import eu.schicht8.aiquota.core.asOf
import eu.schicht8.aiquota.render.UsageBarPainter
import java.time.Duration
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * One account in full (REDESIGN.md 3.2): session and week as rings with pace and forecast,
 * the further limits and credits, available limit resets, the last 7 days with the week's
 * forecast, and a preview of the yearly heatmap that opens it.
 */
@Composable
fun DetailsScreen(app: AppContext, accountKey: String) {
    val viewModel = app.viewModel
    val strings = app.strings
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val login by viewModel.login.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val state = accounts.firstOrNull { it.account.key == accountKey }
    if (state == null) {
        // Removed (or merged into another) meanwhile.
        LaunchedEffect(Unit) { viewModel.back() }
        return
    }
    val history by produceState(emptyList<UsageHistoryRecord>(), accountKey, state.snapshot?.fetchedAt) {
        value = viewModel.history(accountKey)
    }
    val days by produceState<List<DailyUsageRecord>?>(null, accountKey, state.snapshot?.fetchedAt) {
        value = viewModel.dailyUsage(accountKey)
    }
    val t = LocalAiQuotaColors.current.tokens

    Scaffold(
        containerColor = t.background,
        topBar = { DetailsTopBar(state, app, onBack = { viewModel.back() }, onRefresh = viewModel::refresh) },
    ) { padding ->
        val pullState = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = viewModel::refresh,
            modifier = Modifier.fillMaxSize().padding(padding),
            state = pullState,
            indicator = { RefreshIndicator(pullState, isRefreshing) },
        ) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(start = AiQuotaSpacing.screen, end = AiQuotaSpacing.screen, top = 8.dp, bottom = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AiQuotaSpacing.cardGap),
            ) {
                val width = Modifier.fillMaxWidth().widthIn(max = 640.dp)
                // A window that has reset since the last fetch shows as empty, as on the overview.
                val snapshot = state.snapshot?.asOf(app.now)
                if (!state.hasToken) {
                    LoginPrompt(state, app, loginEnabled = login == null, modifier = width)
                } else if (snapshot != null) {
                    val sections = UsageSections.build(snapshot, state.sessionForecast, state.weeklyForecast, settings.showPaceMarker, app.now, strings)
                    val session = sections.first { it.key == UsageSections.SESSION_KEY }
                    val week = sections.first { it.key == UsageSections.WEEK_KEY }
                    HeroCard(state, snapshot, session, week, app, width, collecting = !weekChartHasData(history, app.now))
                    val further = sections.filter { it.key != UsageSections.SESSION_KEY && it.key != UsageSections.WEEK_KEY }
                    if (further.isNotEmpty()) FurtherLimitsCard(further, strings, width)
                    snapshot.limitResets?.offers(app.now).orEmpty().forEach { LimitResetBanner(it, app, width) }
                    DetailsCard(width) {
                        WeekChart(history, snapshot, state.weeklyForecast.projectedPercent, app.now, strings)
                    }
                }
                HeatmapPreviewCard(days, app, width) { viewModel.open(Screen.Heatmap(accountKey)) }
            }
        }
    }
}

/** Back, the account's name with when it was fetched and when it's fetched next, refresh. */
@Composable
private fun DetailsTopBar(state: AccountState, app: AppContext, onBack: () -> Unit, onRefresh: () -> Unit) {
    val strings = app.strings
    val snapshot = state.snapshot
    val error = state.error
    val status = when {
        // The values are on the screen: the error itself, not the card's summary of them.
        state.status == UsageFetchStatus.NetworkError && error != null && !state.isFetching -> strings.fetchFailed(error)
        !state.hasToken || state.isFetching || snapshot == null -> statusText(state, strings)
        else -> strings.detailsStatus(snapshot.fetchedAt, state.nextFetchAt, app.now)
    }
    ScreenTopBar(strings.accountName(state.account), status, strings, onBack) {
        TonalIconButton(R.drawable.ic_refresh, strings.refresh, onRefresh)
    }
}

/** A card of the sub-screens: `surface`, 1dp border, 24dp, by default 18×16dp padding and
 * 12dp between its parts. */
@Composable
fun DetailsCard(
    modifier: Modifier = Modifier,
    shape: Shape = AiQuotaShapes.card,
    padding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    spacing: Dp = 12.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = LocalAiQuotaColors.current.tokens
    val border = BorderStroke(1.dp, t.surfaceBorder)
    val colors = CardDefaults.cardColors(containerColor = t.surface, contentColor = t.text)
    val inner: @Composable ColumnScope.() -> Unit = {
        Column(Modifier.padding(padding), verticalArrangement = Arrangement.spacedBy(spacing), content = content)
    }
    if (onClick != null) Card(onClick, modifier, shape = shape, colors = colors, border = border, content = inner)
    else Card(modifier, shape = shape, colors = colors, border = border, content = inner)
}

/** The two rings, the pace chips and the forecast (as a chip, or as a warning when it reaches a
 * limit before the reset). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroCard(
    state: AccountState,
    snapshot: UsageSnapshot,
    session: UsageSection,
    week: UsageSection,
    app: AppContext,
    modifier: Modifier,
    collecting: Boolean,
) {
    val strings = app.strings
    val colors = LocalAiQuotaColors.current
    val t = colors.tokens
    val now by rememberSecondTicker()
    DetailsCard(modifier, shape = AiQuotaShapes.hero) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RingColumn(
                session, strings.sessionName, strings.sessionTileLabel,
                countdown = snapshot.sessionResetsAt?.takeUnless { snapshot.sessionNotStarted }?.let { Duration.between(now, it) },
                resetLine = snapshot.sessionResetsAt?.takeUnless { snapshot.sessionNotStarted }?.let { strings.ringResetLine(it, app.now) }
                    ?: strings.notStartedShort,
                strings = strings,
                modifier = Modifier.weight(1f),
            )
            RingColumn(
                week, strings.weekTitle, strings.weekTitle,
                countdown = snapshot.weeklyResetsAt?.let { Duration.between(now, it) },
                resetLine = snapshot.weeklyResetsAt?.let { strings.ringResetLine(it, app.now) },
                strings = strings,
                modifier = Modifier.weight(1f),
            )
        }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            session.paceFraction?.let {
                InfoChip(strings.paceChip(session = true, pacePercent = (it * 100).roundToInt(), onTrack = null), t.surfaceTile, t.textTertiary)
            }
            week.paceFraction?.let {
                InfoChip(strings.paceChip(session = false, pacePercent = (it * 100).roundToInt(), onTrack = null), t.surfaceTile, t.textTertiary)
            }
            val reachesLimit = state.sessionForecast.kind == ForecastKind.Limit || state.weeklyForecast.kind == ForecastKind.Limit
            val sessionProjected = session.projectedPercent?.roundToInt()
            val weekProjected = week.projectedPercent?.roundToInt()
            if (!reachesLimit && (sessionProjected != null || weekProjected != null)) {
                InfoChip(
                    strings.forecastChip(sessionProjected, weekProjected),
                    t.positive.container, t.positive.content,
                    leading = { HatchSwatch(Color(colors.usage.low)) },
                )
            } else if (!reachesLimit && collecting) {
                // A new account: no forecast without history.
                InfoChip(strings.forecastPending, t.surfaceTile, t.textTertiary)
            }
        }
        ForecastWarning(UsageForecastAt(true, state.sessionForecast, snapshot), app)
        ForecastWarning(UsageForecastAt(false, state.weeklyForecast, snapshot), app)
    }
}

/** A ring with its countdown, and below it the window's name and reset time. */
@Composable
private fun RingColumn(
    section: UsageSection,
    name: String,
    label: String,
    countdown: Duration?,
    resetLine: String?,
    strings: Strings,
    modifier: Modifier = Modifier,
) {
    val t = LocalAiQuotaColors.current.tokens
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            UsageRing(
                section,
                description = strings.ringDescription(name, section.percent, section.projectedPercent, section.paceFraction),
                countdown = countdown?.let { if (it.isNegative || it.isZero) null else Strings.formatClock(it) },
                size = minOf(140.dp, maxWidth),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = t.text)
            resetLine?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = t.textSecondary) }
        }
    }
}

/** Additional limits and credits: label and percentage, a bar, one caption line. */
@Composable
private fun FurtherLimitsCard(sections: List<UsageSection>, strings: Strings, modifier: Modifier) {
    val t = LocalAiQuotaColors.current.tokens
    DetailsCard(modifier) {
        Text(strings.furtherLimitsTitle, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = t.text)
        sections.forEach { section ->
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(section.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = t.text)
                    Text(strings.percent(section.percent), style = AiQuotaText.number.copy(fontSize = 13.sp), color = t.text)
                }
                Spacer(Modifier.height(6.dp - UsageBarPainter.MARKER_MARGIN_DP.dp))
                UsageBar(section, barHeightDp = UsageBarPainter.COMPACT_BAR_HEIGHT_DP)
                section.details.firstOrNull()?.let { line ->
                    Text(line.text, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                }
            }
        }
    }
}

/** An available limit reset: icon, "1 full reset available", until when; opens the usage page. */
@Composable
private fun LimitResetBanner(offer: LimitResetOffer, app: AppContext, modifier: Modifier) {
    val t = LocalAiQuotaColors.current.tokens
    Row(
        modifier.clip(AiQuotaShapes.banner).background(t.info.container)
            .clickable(role = Role.Button, onClick = app::openUsagePage)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(painterResource(R.drawable.ic_limit_reset), contentDescription = null, tint = t.accent, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(app.strings.limitResetBannerTitle(offer), style = MaterialTheme.typography.titleSmall, color = t.info.content)
            app.strings.limitResetBannerDetail(offer, app.now)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = t.info.secondary)
            }
        }
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = t.info.content, modifier = Modifier.size(18.dp))
    }
}

/** "Yearly heatmap · Open ›", the last up to 26 weeks as a small grid, the level legend. */
@Composable
private fun HeatmapPreviewCard(days: List<DailyUsageRecord>?, app: AppContext, modifier: Modifier, onOpen: () -> Unit) {
    val strings = app.strings
    val colors = LocalAiQuotaColors.current
    val t = colors.tokens
    val today = app.now.atZone(ZoneId.systemDefault()).toLocalDate()
    val model = Heatmap.build(days.orEmpty(), today, strings)
    // Loaded, and nothing in it yet: outlines only, today marked, and that it fills from today.
    val empty = days != null && model.cells.none { (it.level ?: 0) > 0 }
    if (empty) {
        DetailsCard(modifier) {
            Text(strings.heatmapPreviewTitle, style = MaterialTheme.typography.titleSmall, color = t.text)
            BoxWithConstraints(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
                val weeks = previewWeeks(maxWidth)
                EmptyHeatmapGrid(model, Heatmap.WEEKS - weeks, weeks, PreviewCell, PreviewGap)
            }
            Text(strings.heatmapNoUsageYetText, style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp), color = t.textSecondary)
        }
        return
    }
    DetailsCard(modifier, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(strings.heatmapPreviewTitle, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = t.text)
            Text(strings.open, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = t.accent)
            Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = t.accent, modifier = Modifier.size(16.dp))
        }
        BoxWithConstraints(Modifier.fillMaxWidth().clearAndSetSemantics {}) {
            val cell = PreviewCell
            val gap = PreviewGap
            val weeks = previewWeeks(maxWidth)
            val firstColumn = Heatmap.WEEKS - weeks
            Canvas(Modifier.size((cell + gap) * weeks - gap, (cell + gap) * 7 - gap)) {
                val c = cell.toPx()
                val pitch = c + gap.toPx()
                val radius = CornerRadius(2.dp.toPx())
                for (square in model.cells) {
                    if (square.column < firstColumn) continue
                    val topLeft = Offset((square.column - firstColumn) * pitch, square.row * pitch)
                    val level = square.level
                    if (level != null) {
                        drawRoundRect(colors.heatmapLevel(level), topLeft, Size(c, c), radius)
                    } else {
                        val stroke = 1.dp.toPx()
                        drawRoundRect(
                            colors.heatmapNoData, topLeft + Offset(stroke / 2, stroke / 2), Size(c - stroke, c - stroke),
                            radius, style = Stroke(stroke),
                        )
                    }
                }
            }
        }
        Row(Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val small = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp)
            Text(strings.heatmapLess, Modifier.padding(end = 4.dp), style = small, color = t.textSecondary)
            for (level in 0..4) {
                Canvas(Modifier.size(9.dp)) { drawRoundRect(colors.heatmapLevel(level), cornerRadius = CornerRadius(2.dp.toPx())) }
            }
            Text(strings.heatmapMore, Modifier.padding(start = 4.dp), style = small, color = t.textSecondary)
        }
    }
}

private val PreviewCell = 9.dp
private val PreviewGap = 3.dp

/** The preview's weeks: up to 26 that fit in [width]. */
private fun previewWeeks(width: Dp) = minOf(26, ((width + PreviewGap) / (PreviewCell + PreviewGap)).toInt()).coerceAtLeast(1)

/**
 * The heatmap without any usage (REDESIGN.md 5): every day an outline in `skeleton`, today
 * filled with level 1 and outlined in the low colour - weeks [firstColumn] on, [weeks] of them.
 */
@Composable
fun EmptyHeatmapGrid(model: HeatmapModel, firstColumn: Int, weeks: Int, cell: Dp, gap: Dp) {
    val colors = LocalAiQuotaColors.current
    val t = colors.tokens
    Canvas(Modifier.size((cell + gap) * weeks - gap, (cell + gap) * 7 - gap)) {
        val c = cell.toPx()
        val pitch = c + gap.toPx()
        val radius = CornerRadius(2.dp.toPx())
        val stroke = 1.dp.toPx()
        for (square in model.cells) {
            if (square.column < firstColumn) continue
            val topLeft = Offset((square.column - firstColumn) * pitch, square.row * pitch)
            val isToday = square.date == model.today
            if (isToday) drawRoundRect(colors.heatmapLevel(1), topLeft, Size(c, c), radius)
            drawRoundRect(
                if (isToday) Color(colors.usage.low) else t.skeleton,
                topLeft + Offset(stroke / 2, stroke / 2), Size(c - stroke, c - stroke),
                radius, style = Stroke(stroke),
            )
        }
    }
}

/** Without a token: "login required" and the button to log in again. */
@Composable
private fun LoginPrompt(state: AccountState, app: AppContext, loginEnabled: Boolean, modifier: Modifier) {
    val t = LocalAiQuotaColors.current.tokens
    Row(
        modifier.clip(AiQuotaShapes.card).background(t.surface).dashedBorder(t.outline, radius = 24.dp)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(app.strings.loginRequired, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = t.text)
        Button(
            onClick = { app.startLogin(state) },
            enabled = loginEnabled,
            modifier = Modifier.height(40.dp),
            shape = AiQuotaShapes.pill,
            colors = ButtonDefaults.buttonColors(containerColor = t.accent, contentColor = t.onAccent),
        ) { Text(app.strings.logIn, style = MaterialTheme.typography.titleSmall) }
    }
}
