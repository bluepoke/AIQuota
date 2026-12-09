package eu.schicht8.aiquota.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import android.util.Log
import androidx.core.content.edit
import eu.schicht8.aiquota.core.WidgetKind
import eu.schicht8.aiquota.update.DebugUpdateOverride
import eu.schicht8.aiquota.widget.Widgets.provider
import kotlinx.coroutines.runBlocking

/**
 * Debug builds only, for testing the widgets (#20) and taking screenshots from adb:
 * - `-e pin <kind>` asks the launcher to pin a widget (Icon, Bars, Details, AllAccounts)
 *   without dragging it from the picker. Pinned widgets aren't set up: a tap opens the setup.
 * - `-e redraw true` redraws all widgets now, without a fetch.
 * - `-e update-pretend 0.9.0` makes the app updates (#24) treat this debug build as release
 *   version 0.9.0 signed with the release certificate, to test the flow against the real
 *   releases (the installer itself then refuses the other signature); `-e update-pretend ""`
 *   ends it. Takes effect after the process restarts (`adb shell am force-stop`).
 */
class WidgetDebugActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.getStringExtra("pin")?.let { name ->
            val kind = WidgetKind.entries.firstOrNull { it.name == name } ?: WidgetKind.Bars
            val manager = getSystemService(AppWidgetManager::class.java)
            val pinned = manager.isRequestPinAppWidgetSupported &&
                manager.requestPinAppWidget(ComponentName(this, kind.provider), null, null)
            Log.i(TAG, "Pin $kind requested: $pinned")
        }
        intent.getStringExtra("update-pretend")?.let { version ->
            getSharedPreferences(DebugUpdateOverride.PREFS, MODE_PRIVATE).edit {
                if (version.isEmpty()) remove(DebugUpdateOverride.PRETEND_VERSION) else putString(DebugUpdateOverride.PRETEND_VERSION, version)
            }
            Log.i(TAG, "Update pretend version: ${version.ifEmpty { "off" }}")
        }
        if (intent.getStringExtra("redraw") == "true") {
            runBlocking { Widgets.update(this@WidgetDebugActivity) }
            Log.i(TAG, "Widgets redrawn")
        }
        finish()
    }

    private companion object {
        const val TAG = "WidgetDebug"
    }
}
