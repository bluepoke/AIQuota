package eu.schicht8.aiquota.core

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals

class CurrentSettingsTest {
    /** Keeps what was saved last. [onSave] runs before it's stored, e.g. to make it slow. */
    private class Store(var onSave: (AppSettings) -> Unit = {}) : SettingsStore {
        @Volatile
        var saved = AppSettings()
        override fun load() = saved
        override fun save(settings: AppSettings) {
            onSave(settings)
            saved = settings
        }
    }

    @Test
    fun `two quick changes are both saved, also when saving the first takes longer`() {
        val firstIsSaving = CountDownLatch(1)
        val secondIsDone = CountDownLatch(1)
        val store = Store { settings ->
            if (!settings.accessibilityMode) {
                firstIsSaving.countDown()
                // Long enough for the second to overtake, if it can.
                secondIsDone.await(300, TimeUnit.MILLISECONDS)
            }
        }
        val settings = CurrentSettings(store)

        val first = thread { settings.update { it.copy(notifications = false) } }
        firstIsSaving.await()
        val second = thread {
            settings.update { it.copy(accessibilityMode = true) }
            secondIsDone.countDown()
        }
        first.join()
        second.join()

        val both = AppSettings(notifications = false, accessibilityMode = true)
        assertEquals(both, store.saved)
        assertEquals(both, settings.value.value)
    }

    @Test
    fun `a change is applied knowing the settings before and after it, in the order of the changes`() {
        val applied = mutableListOf<Pair<Boolean, Boolean>>()
        val settings = CurrentSettings(Store()) { before, after -> applied += before.showPaceMarker to after.showPaceMarker }

        settings.update { it.copy(showPaceMarker = false) }
        settings.update { it.copy(showPaceMarker = true) }

        assertEquals(listOf(true to false, false to true), applied)
    }
}
