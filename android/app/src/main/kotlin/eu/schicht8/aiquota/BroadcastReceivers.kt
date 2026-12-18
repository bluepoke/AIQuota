package eu.schicht8.aiquota

import android.content.BroadcastReceiver
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Runs [block] off the main thread, keeping the broadcast alive until it's done. A failure is
 * logged, under the receiver's name. */
internal fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    val tag = javaClass.simpleName
    CoroutineScope(Dispatchers.IO).launch {
        try {
            block()
        } catch (e: Exception) {
            Log.e(tag, "Handling the broadcast failed", e)
        } finally {
            pending.finish()
        }
    }
}
