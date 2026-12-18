package eu.schicht8.aiquota.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.schicht8.aiquota.R
import eu.schicht8.aiquota.core.AppSettings
import eu.schicht8.aiquota.core.LanguageSetting
import eu.schicht8.aiquota.core.ThemeSetting
import eu.schicht8.aiquota.update.UpdateActivity
import eu.schicht8.aiquota.update.UpdateNote
import java.time.Duration

/**
 * Language, theme, accessibility mode, pace markers, update intervals, notifications and app
 * updates (REDESIGN.md 3.4): groups with an uppercase label, each a card; the theme as a
 * segmented button, the intervals as pills that open their choices.
 */
@Composable
fun SettingsScreen(app: AppContext, canNotify: () -> Boolean, openNotificationSettings: () -> Unit, askNotificationPermission: () -> Unit) {
    val viewModel = app.viewModel
    val strings = app.strings
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val focusUpdates by viewModel.focusUpdates.collectAsStateWithLifecycle()
    val scroll = rememberScrollState()
    // Opened from an update notification: the update section is at the end.
    LaunchedEffect(focusUpdates, scroll.maxValue) {
        if (focusUpdates && scroll.maxValue > 0) {
            scroll.animateScrollTo(scroll.maxValue)
            viewModel.updatesFocused()
        }
    }
    // Re-checked on returning from the system settings.
    var notificationsAllowed by remember { mutableStateOf(canNotify()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { notificationsAllowed = canNotify() }
    var picker by rememberSaveable { mutableStateOf<Picker?>(null) }
    fun update(change: (AppSettings) -> AppSettings) = viewModel.updateSettings(change)
    val languages = listOf(LanguageSetting.System to strings.followSystem, LanguageSetting.German to strings.languageGerman, LanguageSetting.English to strings.languageEnglish)
    val themes = listOf(ThemeSetting.System to strings.followSystem, ThemeSetting.Light to strings.themeLight, ThemeSetting.Dark to strings.themeDark)
    val themeLabels = listOf(ThemeSetting.System to strings.themeSystem, ThemeSetting.Light to strings.themeLight, ThemeSetting.Dark to strings.themeDark)
    val polls = AppSettings.POLL_INTERVALS.map { it to strings.everyInterval(it) }
    val backgrounds = listOf<Pair<Duration?, String>>(null to strings.backgroundOff) + AppSettings.BACKGROUND_INTERVALS.map { it to strings.everyInterval(it) }
    val t = LocalAiQuotaColors.current.tokens

    Scaffold(
        containerColor = t.background,
        topBar = { ScreenTopBar(strings.settingsTitle, null, strings, { viewModel.back() }) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(scroll)
                .padding(start = AiQuotaSpacing.screen, end = AiQuotaSpacing.screen, top = 8.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Group(strings.settingsDisplay, roomy = true) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(strings.settingsTheme, style = rowTitle(), color = t.text)
                        SegmentedChoice(themeLabels, settings.theme, themes.first { it.first == settings.theme }.second) { choice ->
                            update { it.copy(theme = choice) }
                        }
                    }
                    ChevronRow(strings.settingsLanguage, languages.first { it.first == settings.language }.second) { picker = Picker.Language }
                    SwitchRow(strings.accessibilityModeTitle, strings.accessibilityModeHint, settings.accessibilityMode) { on ->
                        update { it.copy(accessibilityMode = on) }
                    }
                    SwitchRow(strings.showPaceMarkers, strings.paceMarkerHint, settings.showPaceMarker) { on -> update { it.copy(showPaceMarker = on) } }
                }

                Group(strings.settingsUsageUpdates, note = strings.backgroundNote(settings.backgroundInterval)) {
                    PillRow(strings.pollInterval, strings.everyInterval(settings.pollInterval)) { picker = Picker.Poll }
                    Divider()
                    PillRow(strings.backgroundUpdates, backgrounds.first { it.first == settings.backgroundInterval }.second) { picker = Picker.Background }
                }

                Group(strings.settingsNotifications) {
                    SwitchRow(strings.settingsNotifications, strings.notificationsEnabled, settings.notifications) { on ->
                        update { it.copy(notifications = on) }
                    }
                    if (settings.notifications && !notificationsAllowed) BlockedNote(strings.notificationsBlocked)
                    Divider()
                    IconRow(strings.notificationChannels, R.drawable.ic_open_external, onClick = openNotificationSettings)
                }

                if (viewModel.updatesOffered) {
                    Group(strings.appUpdates, bottomPadding = 16.dp) {
                        SwitchRow(strings.dailyUpdateCheck, strings.dailyUpdateCheckNote, settings.dailyUpdateCheck) { on ->
                            update { it.copy(dailyUpdateCheck = on) }
                            if (on) askNotificationPermission()
                        }
                        if (settings.dailyUpdateCheck && !notificationsAllowed) BlockedNote(strings.notificationsBlocked)
                        Divider()
                        AppUpdateSection(app)
                    }
                }
                Text(
                    strings.versionLabel(appVersion()),
                    Modifier.align(Alignment.CenterHorizontally),
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textMuted,
                )
            }
        }
    }

    val close = { picker = null }
    when (picker) {
        Picker.Language -> PickerDialog(strings.settingsLanguage, strings.dialogCancel, languages, settings.language, close) { choice ->
            update { it.copy(language = choice) }
        }
        Picker.Poll -> PickerDialog(strings.pollInterval, strings.dialogCancel, polls, settings.pollInterval, close) { choice ->
            update { it.copy(pollInterval = choice) }
        }
        Picker.Background -> PickerDialog(strings.backgroundUpdates, strings.dialogCancel, backgrounds, settings.backgroundInterval, close) { choice ->
            update { it.copy(backgroundInterval = choice) }
        }
        null -> Unit
    }
}

/**
 * The offered update and what's happening with it (#24, artboard `UpdateStates`): checking with
 * an indeterminate bar; the version found in a tile with its release page and buttons; the
 * download's progress in the same tile; ready to install. The last step's outcome below: "up to
 * date" with a check, failures in the warning container.
 */
@Composable
private fun AppUpdateSection(app: AppContext) {
    val viewModel = app.viewModel
    val strings = app.strings
    val t = LocalAiQuotaColors.current.tokens
    val updates by viewModel.updates.collectAsStateWithLifecycle()
    val activity = updates.activity
    val available = updates.saved.available
    val downloaded = updates.saved.downloaded?.takeIf { it.version == available?.version }
    val idle = activity == UpdateActivity.Idle

    IconRow(strings.checkForUpdates, R.drawable.ic_refresh, enabled = idle) { viewModel.checkForUpdates() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (activity == UpdateActivity.Checking) {
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(strings.checkingForUpdates, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = t.text)
                LinearProgressIndicator(
                    Modifier.fillMaxWidth().height(4.dp),
                    color = t.accent, trackColor = t.track, strokeCap = StrokeCap.Round, gapSize = 0.dp,
                )
            }
        }
        val release = available
        if (release != null && activity != UpdateActivity.Checking) {
            Column(
                Modifier.fillMaxWidth().clip(AiQuotaShapes.tile).background(t.surfaceTile).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.size(40.dp).clip(AiQuotaShapes.avatar).background(t.avatars.first().container),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(R.drawable.ic_download), contentDescription = null, tint = t.accent, modifier = Modifier.size(22.dp))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(strings.updateAvailable(release.version, release.apkSize), style = MaterialTheme.typography.titleSmall, color = t.text)
                        Text(
                            strings.viewRelease,
                            Modifier.clickable(role = Role.Button) { app.openUrl(release.releaseUrl) }.padding(vertical = 2.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = t.accent,
                        )
                    }
                }
                when (activity) {
                    is UpdateActivity.Downloading -> {
                        Text(strings.downloading(activity.done, activity.total), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = t.text)
                        LinearProgressIndicator(
                            progress = { if (activity.total > 0) activity.done.toFloat() / activity.total else 0f },
                            modifier = Modifier.fillMaxWidth().height(4.dp),
                            color = t.accent, trackColor = t.track, strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {},
                        )
                        OutlinedButton(
                            onClick = viewModel::cancelUpdateDownload,
                            modifier = Modifier.height(40.dp),
                            shape = AiQuotaShapes.pill,
                            border = BorderStroke(1.dp, t.outline),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = t.text),
                        ) { Text(strings.dialogCancel, style = MaterialTheme.typography.titleSmall) }
                    }
                    else -> {
                        downloaded?.let {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = Color(LocalAiQuotaColors.current.usage.low), modifier = Modifier.size(14.dp))
                                Text(strings.updateReady(it.version), style = MaterialTheme.typography.bodySmall, color = t.positive.content)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val primary = ButtonDefaults.buttonColors(containerColor = t.accent, contentColor = t.onAccent)
                            if (downloaded != null) {
                                Button(viewModel::installUpdate, Modifier.height(40.dp), shape = AiQuotaShapes.pill, colors = primary) {
                                    Text(strings.install, style = MaterialTheme.typography.titleSmall)
                                }
                            } else {
                                Button(viewModel::downloadUpdate, Modifier.height(40.dp), shape = AiQuotaShapes.pill, colors = primary) {
                                    Text(strings.update, style = MaterialTheme.typography.titleSmall)
                                }
                            }
                            if (updates.saved.dismissed?.let { it >= release.version } != true) {
                                TextButton(viewModel::dismissUpdate, Modifier.height(40.dp), shape = AiQuotaShapes.pill) {
                                    Text(strings.notNow, style = MaterialTheme.typography.titleSmall, color = t.accent)
                                }
                            }
                        }
                    }
                }
            }
        }
        updates.note?.let { note ->
            when (note) {
                UpdateNote.UpToDate -> Row(
                    Modifier.padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = t.textTertiary, modifier = Modifier.size(16.dp))
                    Text(strings.upToDate, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = t.textSecondary)
                }
                is UpdateNote.CheckFailed -> UpdateWarning(strings.updateCheckFailed(note.error))
                is UpdateNote.Failed -> UpdateWarning(strings.updateFailed(note.reason))
                UpdateNote.InstallerUnavailable -> UpdateWarning(strings.installerUnavailable)
                UpdateNote.DownloadGone -> UpdateWarning(strings.updateDownloadGone)
            }
        }
    }
}

/** A failure in the warning container, with the warning icon. */
@Composable
private fun UpdateWarning(text: String) {
    val warning = LocalAiQuotaColors.current.tokens.warning
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(warning.container).padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(painterResource(R.drawable.ic_warning), contentDescription = null, tint = warning.icon, modifier = Modifier.size(18.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = warning.content)
    }
}

/** Which setting's choices are open. */
private enum class Picker { Language, Poll, Background }

@Composable
private fun rowTitle() = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)

/**
 * A settings group: the uppercase accent label, a `surface` card, and an optional [note] below
 * it. [roomy]: the display group's spacing (14×16dp, 12dp between rows, no dividers); else
 * rows of at least 48dp with dividers in between.
 */
@Composable
private fun Group(
    label: String,
    note: String? = null,
    roomy: Boolean = false,
    bottomPadding: Dp = 6.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = LocalAiQuotaColors.current.tokens
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            label.uppercase(),
            Modifier.padding(start = 6.dp).semantics { heading() },
            style = AiQuotaText.groupLabel,
            color = t.accent,
        )
        Column(
            Modifier.fillMaxWidth().clip(AiQuotaShapes.settingsGroup).background(t.surface)
                .padding(start = 16.dp, end = 16.dp, top = if (roomy) 14.dp else 6.dp, bottom = if (roomy) 14.dp else bottomPadding),
            verticalArrangement = if (roomy) Arrangement.spacedBy(12.dp) else Arrangement.Top,
            content = content,
        )
        note?.let {
            Text(it, Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp), color = t.textSecondary)
        }
    }
}

@Composable
private fun Divider() {
    HorizontalDivider(thickness = 1.dp, color = LocalAiQuotaColors.current.tokens.surfaceBorder)
}

/** The theme as a 3-way segmented button: the chosen one filled in `accent`. [description] is
 * the current choice for TalkBack's group. */
@Composable
private fun <T> SegmentedChoice(options: List<Pair<T, String>>, current: T, description: String, onPick: (T) -> Unit) {
    val t = LocalAiQuotaColors.current.tokens
    Row(
        Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(14.dp)).background(t.surfaceTile).padding(2.dp).selectableGroup()
            .semantics { stateDescription = description },
    ) {
        options.forEach { (value, label) ->
            val selected = value == current
            Box(
                Modifier.weight(1f).fillMaxHeight().selectable(selected, role = Role.RadioButton) { onPick(value) }.padding(2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.fillMaxSize().clip(AiQuotaShapes.chip).background(if (selected) t.accent else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                        color = if (selected) t.onAccent else t.textTertiary,
                    )
                }
            }
        }
    }
}

/** A setting with its current value below and a chevron; a tap opens its choices. */
@Composable
private fun ChevronRow(title: String, value: String, onClick: () -> Unit) {
    val t = LocalAiQuotaColors.current.tokens
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = rowTitle(), color = t.text)
            Text(value, style = MaterialTheme.typography.bodySmall, color = t.textSecondary)
        }
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = t.textSecondary, modifier = Modifier.size(18.dp))
    }
}

/** A setting with its current value as a tonal pill; a tap opens its choices. */
@Composable
private fun PillRow(title: String, value: String, onClick: () -> Unit) {
    val t = LocalAiQuotaColors.current.tokens
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = rowTitle(), color = t.text)
        Text(
            value,
            Modifier.clip(AiQuotaShapes.chip).background(t.surfaceTile).padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
            color = t.textTertiary,
        )
    }
}

/** An action row with a trailing icon (external link, refresh); dimmed while disabled. */
@Composable
private fun IconRow(title: String, icon: Int, enabled: Boolean = true, onClick: () -> Unit) {
    val t = LocalAiQuotaColors.current.tokens
    val color = if (enabled) t.text else t.text.copy(alpha = 0.38f)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = rowTitle(), color = color)
        Icon(painterResource(icon), contentDescription = null, tint = if (enabled) t.textSecondary else color, modifier = Modifier.size(18.dp))
    }
}

/** A switch with its label and hint; the whole row toggles. */
@Composable
private fun SwitchRow(title: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val t = LocalAiQuotaColors.current.tokens
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (hint != null) 64.dp else 48.dp)
            .toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = rowTitle(), color = t.text)
            hint?.let { Text(it, style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp), color = t.textSecondary) }
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedTrackColor = t.accent, checkedThumbColor = t.onAccent, checkedBorderColor = t.accent,
                uncheckedTrackColor = t.outline, uncheckedThumbColor = t.textSecondary, uncheckedBorderColor = t.outline,
            ),
        )
    }
}

/** "Notifications are turned off in the system settings", in the error colour. */
@Composable
private fun BlockedNote(text: String) {
    Text(
        text,
        Modifier.padding(bottom = 8.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
}

@Composable
private fun <T> PickerDialog(title: String, cancel: String, options: List<Pair<T, String>>, current: T, onDismiss: () -> Unit, onPick: (T) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.selectableGroup()) {
                options.forEach { (value, label) ->
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(value == current, role = Role.RadioButton) {
                                onPick(value)
                                onDismiss()
                            }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = value == current, onClick = null)
                        Text(label, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(cancel) } },
    )
}

@Composable
private fun appVersion(): String {
    val context = LocalContext.current
    return remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?" }
}
