package eu.schicht8.aiquota.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import eu.schicht8.aiquota.AiQuotaApplication
import eu.schicht8.aiquota.MainActivity
import eu.schicht8.aiquota.core.AccountState
import eu.schicht8.aiquota.core.Strings
import eu.schicht8.aiquota.core.ThemeSetting
import eu.schicht8.aiquota.core.UsageSections
import eu.schicht8.aiquota.core.WidgetConfig
import eu.schicht8.aiquota.core.WidgetKind
import eu.schicht8.aiquota.ui.AiQuotaTheme
import eu.schicht8.aiquota.ui.LocalAiQuotaColors
import kotlinx.coroutines.launch

/**
 * A widget's setup (#20), when it's placed and on "reconfigure" (Android 12+), or a tap on a
 * widget whose account was removed: which account (not for All accounts) and which bars - the
 * mini dashboard's choices (#16). Leaving without "Done" doesn't place a new widget.
 */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        setResult(RESULT_CANCELED, result)
        val kind = Widgets.kindOf(this, widgetId)
        if (kind == null) {
            finish()
            return
        }
        enableEdgeToEdge()
        val graph = (application as AiQuotaApplication).graph
        val store = WidgetConfigStore(this)
        val existing = store.load(widgetId)

        setContent {
            val settings by graph.settings.collectAsStateWithLifecycle()
            val accounts by graph.monitor.states.collectAsStateWithLifecycle()
            val dark = when (settings.theme) {
                ThemeSetting.System -> isSystemInDarkTheme()
                ThemeSetting.Light -> false
                ThemeSetting.Dark -> true
            }
            AiQuotaTheme(dark, settings.accessibilityMode) {
                WidgetSetup(
                    kind, accounts, existing, graph.strings(),
                    onDone = { config ->
                        lifecycleScope.launch {
                            store.save(widgetId, config)
                            Widgets.update(this@WidgetConfigActivity, kind, intArrayOf(widgetId))
                            setResult(RESULT_OK, result)
                            finish()
                        }
                    },
                    openApp = {
                        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    },
                )
            }
        }
    }
}

@Composable
private fun WidgetSetup(
    kind: WidgetKind,
    accounts: List<AccountState>,
    existing: WidgetConfig?,
    strings: Strings,
    onDone: (WidgetConfig) -> Unit,
    openApp: () -> Unit,
) {
    var accountKey by rememberSaveable {
        mutableStateOf(existing?.accountKey?.takeIf { key -> accounts.any { it.account.key == key } } ?: accounts.firstOrNull()?.account?.key)
    }
    // null: every reported bar.
    var bars by remember { mutableStateOf(if (existing != null) existing.bars else kind.defaultBars) }
    val secondary = Color(LocalAiQuotaColors.current.card.secondary)

    // The text colour on the background: the screen has no Scaffold or Surface that would set it.
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(strings.widgetSetupTitle(kind), style = MaterialTheme.typography.titleLarge)
        if (kind.hasAccount && accounts.isEmpty()) {
            Text(strings.widgetNoAccounts, color = secondary)
            Button(onClick = openApp) { Text(strings.widgetOpenApp) }
            return@Column
        }

        if (kind.hasAccount) {
            Heading(strings.widgetSetupAccount)
            accounts.forEach { state ->
                Choice(strings.accountName(state.account), selected = state.account.key == accountKey, radio = true) {
                    accountKey = state.account.key
                }
            }
        }

        if (kind.hasBarChoice) {
            Heading(strings.widgetSetupBars)
            val options = barOptions(kind, accounts.firstOrNull { it.account.key == accountKey }, strings)
            if (kind.defaultBars == null) {
                Choice(strings.widgetSetupAllBars, selected = bars == null, radio = false) {
                    bars = if (bars == null) options.map { it.first }.toSet() else null
                }
            }
            options.forEach { (key, label) ->
                val chosen = bars?.contains(key) ?: true
                Choice(label, selected = chosen, radio = false, enabled = bars != null, indent = kind.defaultBars == null) {
                    val current = bars ?: return@Choice
                    bars = if (chosen) current - key else current + key
                }
            }
        } else {
            Text(strings.widgetSetupIconNote, color = secondary, style = MaterialTheme.typography.bodyMedium)
        }

        Spacer(Modifier.height(8.dp))
        val chosen = bars
        val complete = (!kind.hasAccount || accountKey != null) && (chosen == null || chosen.isNotEmpty())
        Button(onClick = { onDone(WidgetConfig(if (kind.hasAccount) accountKey else null, chosen)) }, enabled = complete) {
            Text(strings.widgetSetupDone)
        }
    }
    }
}

/** Session, week and credits, and the additional limits the account reports - not for All
 * accounts, whose accounts report different ones. Keys of bars not reported right now stay
 * chosen (see [WidgetConfig]). */
private fun barOptions(kind: WidgetKind, state: AccountState?, strings: Strings): List<Pair<String, String>> {
    val base = listOf(
        UsageSections.SESSION_KEY to strings.sessionTitle,
        UsageSections.WEEK_KEY to strings.weekTitle,
    )
    val limits = if (kind == WidgetKind.AllAccounts) emptyList()
    else state?.snapshot?.additionalLimits.orEmpty()
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { strings.limitLabel(it) })
        .map { UsageSections.limitKey(it) to strings.limitLabel(it) }
    return base + limits + (UsageSections.CREDITS_KEY to strings.creditsTitle)
}

@Composable
private fun Heading(text: String) {
    Text(text, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Choice(text: String, selected: Boolean, radio: Boolean, enabled: Boolean = true, indent: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(start = if (indent) 24.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (radio) RadioButton(selected = selected, onClick = null, enabled = enabled, modifier = Modifier.padding(12.dp))
        else Checkbox(checked = selected, onCheckedChange = null, enabled = enabled, modifier = Modifier.padding(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}
