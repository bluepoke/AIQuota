package eu.schicht8.aiquota.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import eu.schicht8.aiquota.LoginInProgress
import eu.schicht8.aiquota.render.UsageRingPainter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.schicht8.aiquota.R
import eu.schicht8.aiquota.Screen
import eu.schicht8.aiquota.UsageNotifier
import eu.schicht8.aiquota.core.AccountState
import eu.schicht8.aiquota.core.Strings

/** What a dialog on the overview is about. */
private sealed interface OverviewDialog {
    data class Rename(val account: AccountState) : OverviewDialog
    data class Remove(val account: AccountState) : OverviewDialog
}

/**
 * The start screen (#19): one card per saved account, in the account list's order, each with
 * its own values, errors and "login required" state. Pull to refresh fetches all of them; a
 * tap on a card opens the account's details.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverviewScreen(app: AppContext) {
    val viewModel = app.viewModel
    val strings = app.strings
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val login by viewModel.login.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) { viewModel.messages.collect { snackbar.showSnackbar(it) } }
    // Each copy of the login link: a snackbar with a check (CopiedVisuals).
    val copies = login?.copies ?: 0
    LaunchedEffect(copies) {
        if (copies > 0) snackbar.showSnackbar(CopiedVisuals(strings.loginLinkCopied))
    }

    var dialog by remember { mutableStateOf<OverviewDialog?>(null) }

    Scaffold(
        containerColor = LocalAiQuotaColors.current.tokens.background,
        snackbarHost = { SnackbarHost(snackbar) { OverviewSnackbar(it) } },
    ) { padding ->
        if (accounts.isEmpty() && login == null) {
            EmptyOverview(strings, Modifier.padding(padding), onLogin = { app.startLogin(null) }, onSettings = { viewModel.open(Screen.Settings) })
            return@Scaffold
        }
        val pullState = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = viewModel::refresh,
            modifier = Modifier.fillMaxSize().padding(padding),
            state = pullState,
            indicator = { RefreshIndicator(pullState, isRefreshing) },
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = AiQuotaSpacing.screen, end = AiQuotaSpacing.screen, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(AiQuotaSpacing.cardGap),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item(key = "header") {
                    OverviewHeader(
                        accounts, strings,
                        adding = login?.targetKey == null && login != null,
                        addEnabled = login == null,
                        onAdd = { app.startLogin(null) },
                        onSettings = { viewModel.open(Screen.Settings) },
                    )
                }
                login?.let { inProgress ->
                    item(key = "login") {
                        LoginBanner(inProgress, strings, onCancel = viewModel::cancelLogin, onCopyLink = viewModel::copyLoginLink)
                    }
                    // A new account: its card-to-be, until the login is through.
                    if (inProgress.targetKey == null) {
                        item(key = "login-skeleton") { SkeletonCard() }
                    }
                }
                itemsIndexed(accounts, key = { _, state -> state.account.key }) { index, state ->
                    AccountCard(
                        state = state,
                        index = index,
                        app = app,
                        showPaceMarker = settings.showPaceMarker,
                        loginEnabled = login == null,
                        actions = AccountCardActions(
                            open = { viewModel.open(Screen.Details(state.account.key)) },
                            rename = { dialog = OverviewDialog.Rename(state) },
                            moveUp = if (index > 0) ({ viewModel.move(state.account.key, -1) }) else null,
                            moveDown = if (index < accounts.lastIndex) ({ viewModel.move(state.account.key, 1) }) else null,
                            remove = { dialog = OverviewDialog.Remove(state) },
                        ),
                        modifier = Modifier.widthIn(max = 640.dp).animateItem(),
                    )
                }
                if (accounts.isNotEmpty()) {
                    item(key = "pull") { PullHint(strings) }
                }
            }
        }
    }

    when (val current = dialog) {
        is OverviewDialog.Rename -> RenameDialog(
            current.account, strings,
            onConfirm = {
                dialog = null
                viewModel.rename(current.account.account.key, it)
            },
            onDismiss = { dialog = null },
        )
        is OverviewDialog.Remove -> AlertDialog(
            onDismissRequest = { dialog = null },
            text = { Text(strings.confirmRemoveAccount(strings.accountName(current.account.account))) },
            confirmButton = {
                TextButton(onClick = {
                    dialog = null
                    viewModel.remove(current.account.account.key)
                }) { Text(strings.remove) }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text(strings.dialogCancel) } },
        )
        null -> Unit
    }
}

/** "AIQuota", how many accounts and when they were fetched, the hatching's legend; add and
 * settings on the right. Not a top app bar - it scrolls with the cards. */
@Composable
private fun OverviewHeader(
    accounts: List<AccountState>,
    strings: Strings,
    adding: Boolean,
    addEnabled: Boolean,
    onAdd: () -> Unit,
    onSettings: () -> Unit,
) {
    val t = LocalAiQuotaColors.current.tokens
    Row(
        Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 28.dp, bottom = 2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(strings.appTitle, style = AiQuotaText.appTitle, color = t.text, modifier = Modifier.semantics { heading() })
            if (accounts.isEmpty() && adding) {
                Text(strings.addingAccount, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = t.textSecondary)
            }
            if (accounts.isNotEmpty()) {
                val updated = accounts.mapNotNull { it.snapshot?.fetchedAt }.maxOrNull()
                val fetching = accounts.any { it.isFetching }
                Text(strings.overviewSubtitle(accounts.size, updated, fetching), style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = t.textSecondary)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HatchSwatch(t.textSecondary)
                    Text(strings.forecastLegend, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TonalIconButton(R.drawable.ic_add, strings.addAccount, onAdd, enabled = addEnabled)
            TonalIconButton(R.drawable.ic_settings, strings.settingsTitle, onSettings)
        }
    }
}

/** "↓ Pull to refresh" below the cards. */
@Composable
private fun PullHint(strings: Strings) {
    val t = LocalAiQuotaColors.current.tokens
    Row(
        Modifier.padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(painterResource(R.drawable.ic_arrow_down), contentDescription = null, tint = t.textMuted, modifier = Modifier.size(14.dp))
        Text(strings.pullToRefresh, style = MaterialTheme.typography.bodySmall, color = t.textMuted)
    }
}

/**
 * A login waiting for the browser (REDESIGN.md 5): spinner, what's happening, and - in case
 * no browser opened - "Copy link" to open the consent page by hand.
 */
@Composable
private fun LoginBanner(login: LoginInProgress, strings: Strings, onCancel: () -> Unit, onCopyLink: () -> Unit) {
    val t = LocalAiQuotaColors.current.tokens
    Column(
        Modifier.fillMaxWidth().widthIn(max = 640.dp).clip(AiQuotaShapes.card).background(t.info.container)
            .padding(16.dp).semantics(mergeDescendants = false) { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Spinner(t.accent, size = 28.dp, stroke = 4.dp, track = t.track)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(strings.loginInProgress, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp), color = t.info.content)
                Text(strings.loginNoBrowserHint, style = MaterialTheme.typography.bodySmall, color = t.info.secondary)
            }
        }
        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.height(40.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = t.info.content),
            ) { Text(strings.dialogCancel, style = MaterialTheme.typography.titleSmall) }
            Button(
                onClick = onCopyLink,
                enabled = login.linkReady,
                modifier = Modifier.height(40.dp),
                shape = AiQuotaShapes.pill,
                colors = ButtonDefaults.buttonColors(containerColor = t.accent, contentColor = t.onAccent),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                Icon(painterResource(R.drawable.ic_copy), contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(strings.addAccountCopyLink, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

/** The new account's card while its login runs - pulsing placeholders. */
@Composable
private fun SkeletonCard() {
    val t = LocalAiQuotaColors.current.tokens
    val pulse = rememberPulse()
    Column(
        Modifier.fillMaxWidth().widthIn(max = 640.dp).clip(AiQuotaShapes.card).background(t.surface)
            .border(1.dp, t.surfaceBorder, AiQuotaShapes.card)
            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 16.dp)
            .clearAndSetSemantics {},
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.pulsing(pulse), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(38.dp).clip(AiQuotaShapes.avatar).background(t.skeleton))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(120.dp, 14.dp).clip(AiQuotaShapes.pill).background(t.skeleton))
                Box(Modifier.size(84.dp, 10.dp).clip(AiQuotaShapes.pill).background(t.skeleton))
            }
        }
        Row(Modifier.pulsing(pulse), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(2) { Box(Modifier.weight(1f).height(112.dp).clip(AiQuotaShapes.tile).background(t.surfaceTile)) }
        }
    }
}

/** A snackbar that shows a check before its text - the login link was copied. */
private class CopiedVisuals(override val message: String) : SnackbarVisuals {
    override val actionLabel: String? get() = null
    override val withDismissAction: Boolean get() = false
    override val duration: SnackbarDuration get() = SnackbarDuration.Short
}

/** The overview's snackbars in inverse colours, rounder than Material's. */
@Composable
private fun OverviewSnackbar(data: SnackbarData) {
    val colors = LocalAiQuotaColors.current
    val scheme = MaterialTheme.colorScheme
    Snackbar(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        shape = AiQuotaShapes.tile,
        containerColor = scheme.inverseSurface,
        contentColor = scheme.inverseOnSurface,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (data.visuals is CopiedVisuals) {
                // The low level's colour as it is on the inverse (other theme's) background.
                val check = when {
                    colors.usage.isGreyscale -> scheme.inverseOnSurface
                    colors.isLight -> Color(ColorTokens.Dark.low)
                    else -> Color(ColorTokens.Light.low)
                }
                Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = check, modifier = Modifier.size(20.dp))
            }
            Text(data.visuals.message, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp))
        }
    }
}

/** Pull to refresh: a round `surfaceTile` disc with the spinner in `accent`. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoxScope.RefreshIndicator(state: PullToRefreshState, isRefreshing: Boolean) {
    val t = LocalAiQuotaColors.current.tokens
    PullToRefreshDefaults.Indicator(
        state = state,
        isRefreshing = isRefreshing,
        modifier = Modifier.align(Alignment.TopCenter),
        containerColor = t.surfaceTile,
        color = t.accent,
    )
}

/**
 * No account yet (REDESIGN.md 5): an empty double ring with a "?", what the app does, and a
 * full-width button to log in at the bottom.
 */
@Composable
private fun EmptyOverview(strings: Strings, modifier: Modifier, onLogin: () -> Unit, onSettings: () -> Unit) {
    val t = LocalAiQuotaColors.current.tokens
    BoxWithConstraints(modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(strings.appTitle, style = AiQuotaText.appTitle, color = t.text, modifier = Modifier.weight(1f).semantics { heading() })
                TonalIconButton(R.drawable.ic_settings, strings.settingsTitle, onSettings)
            }
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxWidth().weight(1f).padding(start = 28.dp, end = 28.dp, top = 28.dp, bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                EmptyRing()
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        strings.noAccountsTitle, style = MaterialTheme.typography.titleLarge.copy(fontSize = 24.sp),
                        color = t.text, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() },
                    )
                    Text(strings.noAccounts, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 22.sp), color = t.textSecondary, textAlign = TextAlign.Center)
                }
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FeatureRow(R.drawable.ic_clock, strings.featureCountdown)
                    FeatureRow(R.drawable.ic_bell, strings.featureNotify)
                    FeatureRow(R.drawable.ic_widgets, strings.featureWidgets)
                }
                Spacer(Modifier.weight(1f))
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = onLogin,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = AiQuotaShapes.pill,
                        colors = ButtonDefaults.buttonColors(containerColor = t.accent, contentColor = t.onAccent),
                    ) { Text(strings.logInWithClaude, style = MaterialTheme.typography.titleMedium) }
                    Text(strings.loginOpensBrowser, style = MaterialTheme.typography.bodySmall, color = t.textSecondary, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** The empty session and week rings (5 / 7 segments) with a grey "?" - no values. */
@Composable
private fun EmptyRing() {
    val colors = LocalAiQuotaColors.current
    val t = colors.tokens
    Box(Modifier.size(168.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = size.width / 2
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                val unit = size.width / 168f
                UsageRingPainter.draw(
                    native, null, c, c, 72 * unit, 14 * unit, density, colors.usage,
                    UsageRingPainter.Colors(track = t.ringTrack.toArgb(), pace = t.textMuted.toArgb(), background = t.background.toArgb()),
                    emptySections = UsageRingPainter.SESSION_SECTIONS,
                )
                UsageRingPainter.draw(
                    native, null, c, c, 48 * unit, 12 * unit, density, colors.usage,
                    UsageRingPainter.Colors(track = t.surfaceTile.toArgb(), pace = t.textMuted.toArgb(), background = t.background.toArgb()),
                    emptySections = UsageRingPainter.WEEK_SECTIONS,
                )
            }
        }
        Text("?", style = AiQuotaText.number.copy(fontSize = 40.sp, fontWeight = FontWeight.SemiBold), color = t.textMuted)
    }
}

/** One thing the app does - icon in `accent` and a line of text on `surface`. */
@Composable
private fun FeatureRow(@DrawableRes icon: Int, text: String) {
    val t = LocalAiQuotaColors.current.tokens
    Row(
        Modifier.fillMaxWidth().clip(AiQuotaShapes.tile).background(t.surface).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = t.accent, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = t.text)
    }
}

@Composable
private fun RenameDialog(state: AccountState, strings: Strings, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(state.account.shortName ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.renameAccountTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(strings.renameAccountPrompt(state.account.label ?: strings.accountUnnamed))
                Box { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(name) }) { Text(strings.dialogOk) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.dialogCancel) } },
    )
}

/** Opens the usage page - from an available limit reset. */
fun AppContext.openUsagePage() = openUrl(UsageNotifier.USAGE_PAGE_URL)
