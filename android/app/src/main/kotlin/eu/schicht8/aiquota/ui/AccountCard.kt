package eu.schicht8.aiquota.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.schicht8.aiquota.R
import eu.schicht8.aiquota.core.AccountState
import eu.schicht8.aiquota.core.ForecastKind
import eu.schicht8.aiquota.core.Strings
import eu.schicht8.aiquota.core.UsageFetchStatus
import eu.schicht8.aiquota.core.UsageForecast
import eu.schicht8.aiquota.core.UsagePalette
import eu.schicht8.aiquota.core.UsageSection
import eu.schicht8.aiquota.core.UsageSections
import eu.schicht8.aiquota.core.UsageSnapshot
import eu.schicht8.aiquota.core.asOf
import eu.schicht8.aiquota.render.UsageBarPainter
import java.time.Instant
import kotlin.math.roundToInt

/** What a card's menu can do; a null move isn't possible (first or last in the list). */
class AccountCardActions(
    val open: () -> Unit,
    val rename: () -> Unit,
    val moveUp: (() -> Unit)?,
    val moveDown: (() -> Unit)?,
    val remove: () -> Unit,
)

/**
 * One account on the overview (REDESIGN.md 3.1): avatar, name and status, then two tiles -
 * session and week - with the big percentage, the segmented bar and the countdown; chips for
 * the week's pace and available limit resets; a warning when the forecast reaches a limit
 * before the reset. Additional limits and credits are in the details only. Without a token
 * it's the compact "login required" card. A tap opens the account's details; [index] picks
 * the avatar's tint.
 */
@Composable
fun AccountCard(
    state: AccountState,
    index: Int,
    app: AppContext,
    showPaceMarker: Boolean,
    loginEnabled: Boolean,
    actions: AccountCardActions,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAiQuotaColors.current
    val t = colors.tokens
    if (!state.hasToken) {
        LoginRequiredCard(state, index, app, loginEnabled, actions, modifier)
        return
    }
    Card(
        onClick = actions.open,
        modifier = modifier.fillMaxWidth(),
        shape = AiQuotaShapes.card,
        border = BorderStroke(1.dp, t.surfaceBorder),
        colors = CardDefaults.cardColors(containerColor = t.surface, contentColor = t.text),
    ) {
        Column(
            Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val error = state.error
            val failed = state.status == UsageFetchStatus.NetworkError && error != null && !state.isFetching
            // A window that has reset since the last fetch shows as empty, as on the widgets.
            val snapshot = state.snapshot?.asOf(app.now)
            Header(state, index, app, greyAvatar = failed) {
                // While values are refreshed, a spinner stands in for the menu (REDESIGN.md 5).
                if (state.isFetching && snapshot != null) {
                    Box(Modifier.size(AiQuotaSpacing.touchTarget), contentAlignment = Alignment.Center) {
                        Spinner(t.textSecondary)
                    }
                } else {
                    AccountMenu(state, app, loginEnabled, actions)
                }
            }
            when {
                failed -> FetchFailedRow(app.strings.fetchFailed(error), app.strings, app.viewModel::refresh)
                snapshot == null -> SkeletonTiles()
                else -> {
                    val sections = UsageSections.build(snapshot, state.sessionForecast, state.weeklyForecast, showPaceMarker, app.now, app.strings)
                    val session = sections.first { it.key == UsageSections.SESSION_KEY }
                    val week = sections.first { it.key == UsageSections.WEEK_KEY }
                    // The old values stay while new ones are fetched, faded.
                    Box(Modifier.graphicsLayer { alpha = if (state.isFetching) 0.6f else 1f }) {
                        Tiles(snapshot, session, week, app.strings)
                    }
                    Chips(snapshot, week, app)
                    ForecastWarning(UsageForecastAt(true, state.sessionForecast, snapshot), app)
                    ForecastWarning(UsageForecastAt(false, state.weeklyForecast, snapshot), app)
                }
            }
        }
    }
}

/** Avatar, name, status line and - at the end - [trailing] (the menu, a button). A
 * [greyAvatar] marks an account whose values couldn't be fetched. */
@Composable
private fun Header(state: AccountState, index: Int, app: AppContext, greyAvatar: Boolean = false, trailing: @Composable () -> Unit) {
    val colors = LocalAiQuotaColors.current
    val t = colors.tokens
    val name = app.strings.accountName(state.account)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Avatar(state.account.displayName ?: "?", if (greyAvatar) Tint(t.surfaceTile, t.textSecondary) else colors.avatar(index))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium, color = t.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(statusText(state, app.strings), style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
        }
        trailing()
    }
}

/** The overflow menu - unchanged actions. */
@Composable
private fun AccountMenu(state: AccountState, app: AppContext, loginEnabled: Boolean, actions: AccountCardActions) {
    val strings = app.strings
    val t = LocalAiQuotaColors.current.tokens
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menuOpen = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = strings.moreOptions, tint = t.textSecondary)
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            MenuItem(strings.logInAgain, enabled = loginEnabled) {
                menuOpen = false
                app.startLogin(state)
            }
            MenuItem(strings.rename) {
                menuOpen = false
                actions.rename()
            }
            actions.moveUp?.let { moveUp ->
                MenuItem(strings.moveUp) {
                    menuOpen = false
                    moveUp()
                }
            }
            actions.moveDown?.let { moveDown ->
                MenuItem(strings.moveDown) {
                    menuOpen = false
                    moveDown()
                }
            }
            MenuItem(strings.remove) {
                menuOpen = false
                actions.remove()
            }
        }
    }
}

@Composable
private fun MenuItem(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(text) }, enabled = enabled, onClick = onClick)
}

/** Session and week side by side, equally high. */
@Composable
private fun Tiles(snapshot: UsageSnapshot, session: UsageSection, week: UsageSection, strings: Strings) {
    // Ticks every second, for the session countdown's seconds.
    val now by rememberSecondTicker()
    val sessionCaption = snapshot.sessionResetsAt
        ?.takeUnless { snapshot.sessionNotStarted }
        ?.let { strings.tileCaption(it, now) }
        ?: strings.notStartedShort
    val weekCaption = snapshot.weeklyResetsAt?.let { strings.tileCaption(it, now) }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        MetricTile(strings.sessionTileLabel, session, sessionCaption, Modifier.weight(1f).fillMaxHeight())
        MetricTile(strings.weekTitle, week, weekCaption, Modifier.weight(1f).fillMaxHeight())
    }
}

/** A metric tile (REDESIGN.md 4.4): label, big percentage, bar, caption. */
@Composable
fun MetricTile(label: String, section: UsageSection, caption: String?, modifier: Modifier = Modifier) {
    val colors = LocalAiQuotaColors.current
    val t = colors.tokens
    val value = valueColor(section.percent, colors)
    Column(
        modifier.clip(AiQuotaShapes.tile).background(t.surfaceTile)
            .padding(horizontal = AiQuotaSpacing.tileHorizontal, vertical = AiQuotaSpacing.tileVertical)
            .semantics(mergeDescendants = true) {},
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = t.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(8.dp))
        PercentText(section.percent, value ?: t.text, percentColor = value ?: t.textSecondary)
        // 8dp to the bar itself: its canvas has room for the pace marker above and below.
        val marker = UsageBarPainter.MARKER_MARGIN_DP.dp
        Spacer(Modifier.height(8.dp - marker))
        UsageBar(section, barHeightDp = UsageBarPainter.COMPACT_BAR_HEIGHT_DP, background = t.surfaceTile)
        caption?.let {
            Spacer(Modifier.height(8.dp - marker))
            Text(it, style = MaterialTheme.typography.bodySmall, color = t.textTertiary)
        }
    }
}

/** The big percentage with its small `%`. */
@Composable
private fun PercentText(percent: Int, color: Color, percentColor: Color) {
    Text(
        buildAnnotatedString {
            append(percent.toString())
            withStyle(SpanStyle(fontSize = AiQuotaText.percentSign.fontSize, color = percentColor)) { append("%") }
        },
        style = AiQuotaText.tileValue,
        color = color,
    )
}

/** Placeholder tiles for an account's first fetch, pulsing. */
@Composable
private fun SkeletonTiles() {
    val pulse = rememberPulse()
    Row(
        Modifier.fillMaxWidth().pulsing(pulse).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SkeletonTile(labelWidth = 70.dp, captionWidth = 96.dp, modifier = Modifier.weight(1f))
        SkeletonTile(labelWidth = 50.dp, captionWidth = 84.dp, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun SkeletonTile(labelWidth: Dp, captionWidth: Dp, modifier: Modifier) {
    val t = LocalAiQuotaColors.current.tokens
    Column(
        modifier.clip(AiQuotaShapes.tile).background(t.surfaceTile)
            .padding(horizontal = AiQuotaSpacing.tileHorizontal, vertical = AiQuotaSpacing.tileVertical),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SkeletonBlock(10.dp, 5.dp, labelWidth)
        SkeletonBlock(28.dp, 8.dp, 56.dp)
        SkeletonBlock(6.dp, 3.dp)
        SkeletonBlock(10.dp, 5.dp, captionWidth)
    }
}

/** The fetch failed: why, in the warning container, with "Retry" (fetches all accounts, as
 * pulling does). */
@Composable
private fun FetchFailedRow(text: String, strings: Strings, onRetry: () -> Unit) {
    val warning = LocalAiQuotaColors.current.tokens.warning
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(warning.container)
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(painterResource(R.drawable.ic_warning), contentDescription = null, tint = warning.icon, modifier = Modifier.size(18.dp))
        Text(
            text, Modifier.weight(1f).padding(vertical = 6.dp),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = warning.content,
        )
        TextButton(onClick = onRetry, colors = ButtonDefaults.textButtonColors(contentColor = warning.action)) {
            Text(strings.retry, style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp))
        }
    }
}

/** The level's colour for medium and high values; null (the text colour) for low ones. */
fun valueColor(percent: Int, colors: AiQuotaColors): Color? =
    if (percent > UsagePalette.MEDIUM_THRESHOLD) Color(colors.usage.forPercent(percent)) else null

/** The week's pace and the available limit resets (each opens the usage page). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(snapshot: UsageSnapshot, week: UsageSection, app: AppContext) {
    val t = LocalAiQuotaColors.current.tokens
    val offers = snapshot.limitResets?.offers(app.now).orEmpty()
    val pace = week.paceFraction
    if (pace == null && offers.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        pace?.let {
            val pacePercent = (it * 100).roundToInt()
            InfoChip(
                app.strings.paceChip(session = false, pacePercent = pacePercent, onTrack = week.percent <= pacePercent),
                container = t.surfaceTile, content = t.textTertiary,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
        }
        offers.forEach { offer ->
            InfoChip(
                app.strings.limitResetChip(offer, app.now),
                container = t.resetChip.container, content = t.resetChip.content,
                icon = R.drawable.ic_limit_reset,
                onClick = app::openUsagePage,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
        }
    }
}

/** A forecast with the window it's for ([session] or week) and the snapshot it was made from. */
class UsageForecastAt(val session: Boolean, val forecast: UsageForecast, val snapshot: UsageSnapshot) {
    /** When the limit is reached - the forecast's time to the limit counts from the fetch. */
    val limitAt: Instant? get() = forecast.limitIn?.let { snapshot.fetchedAt.plus(it) }
}

/** "Forecast: session limit reached at 10:58" in the warning container, when it comes to that. */
@Composable
fun ForecastWarning(forecast: UsageForecastAt, app: AppContext) {
    if (forecast.forecast.kind != ForecastKind.Limit) return
    val at = forecast.limitAt ?: return
    WarningRow(app.strings.forecastHitsLimit(forecast.session, at, app.now))
}

/** A row in the warning container with the trend-up icon - a forecast that reaches a limit. */
@Composable
fun WarningRow(text: String, modifier: Modifier = Modifier) {
    val warning = LocalAiQuotaColors.current.tokens.warning
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(warning.container)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(painterResource(R.drawable.ic_trend_up), contentDescription = null, tint = warning.icon, modifier = Modifier.size(18.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = warning.content)
    }
}

/** Without a token: avatar, name, "login required" and a button to log in, in a dashed frame. */
@Composable
private fun LoginRequiredCard(
    state: AccountState,
    index: Int,
    app: AppContext,
    loginEnabled: Boolean,
    actions: AccountCardActions,
    modifier: Modifier,
) {
    val t = LocalAiQuotaColors.current.tokens
    Card(
        onClick = actions.open,
        modifier = modifier.fillMaxWidth().dashedBorder(t.outline, radius = 24.dp),
        shape = AiQuotaShapes.card,
        colors = CardDefaults.cardColors(containerColor = t.surface, contentColor = t.text),
    ) {
        Box(Modifier.padding(start = 14.dp, top = 14.dp, bottom = 14.dp, end = 2.dp)) {
            Header(state, index, app) {
                Button(
                    onClick = { app.startLogin(state) },
                    enabled = loginEnabled,
                    modifier = Modifier.height(40.dp),
                    shape = AiQuotaShapes.pill,
                    colors = ButtonDefaults.buttonColors(containerColor = t.accent, contentColor = t.onAccent),
                ) { Text(app.strings.logIn, style = MaterialTheme.typography.titleSmall) }
                AccountMenu(state, app, loginEnabled, actions)
            }
        }
    }
}

/** The card's status line (REDESIGN.md 5): "Login required", "Refreshing… · last 09:26",
 * "First fetch…", the last values after a failed fetch, or when the values are from. */
fun statusText(state: AccountState, strings: Strings): String {
    val snapshot = state.snapshot
    val error = state.error
    return when {
        !state.hasToken -> strings.loginRequired
        state.isFetching -> snapshot?.let { strings.refreshingSince(it.fetchedAt) } ?: strings.firstFetch
        state.status == UsageFetchStatus.NetworkError && error != null ->
            snapshot?.let { strings.staleValues(it.fetchedAt, it.sessionPercent, it.weeklyPercent) } ?: strings.fetchFailed(error)
        snapshot != null -> strings.statusUpdated(snapshot.fetchedAt)
        else -> strings.firstFetch
    }
}
