package eu.schicht8.aiquota.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import android.util.Log
import eu.schicht8.aiquota.core.WidgetKind
import eu.schicht8.aiquota.widget.Widgets.provider
import kotlinx.coroutines.runBlocking

/**
 * Debug builds only, for testing the widgets (#20) and taking screenshots from adb:
 * - `-e pin <kind>` asks the launcher to pin a widget (Icon, Bars, Details, AllAccounts)
 *   without dragging it from the picker. Pinned widgets aren't set up: a tap opens the setup.
 * - `-e redraw true` redraws all widgets now, without a fetch.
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
