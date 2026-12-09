package eu.schicht8.aiquota.core

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppUpdateStateTest {
    private val v100 = AppVersion(1, 0, 0)
    private val v110 = AppVersion(1, 1, 0)

    @Test
    fun `notifies a version until the user dismisses it`() {
        assertTrue(AppUpdateState().shouldNotify(v110))
        assertFalse(AppUpdateState(dismissed = v110).shouldNotify(v110))
    }

    @Test
    fun `notifies a version newer than the dismissed one`() {
        assertTrue(AppUpdateState(dismissed = v100).shouldNotify(v110))
        assertFalse(AppUpdateState(dismissed = v110).shouldNotify(v100))
    }

    private val v120 = AppVersion(1, 2, 0)
    private val directory: File = Files.createTempDirectory("updates").toFile()

    @AfterTest
    fun deleteDirectory() {
        directory.deleteRecursively()
    }

    private fun release(version: AppVersion) = AndroidRelease(
        version, "https://github.com/bluepoke/AIQuota/releases/tag/android-v$version",
        "https://github.com/bluepoke/AIQuota/releases/download/android-v$version/AIQuota-Android-$version.apk", 9_000_000,
        "https://github.com/bluepoke/AIQuota/releases/download/android-v$version/AIQuota-Android-$version.apk.sha256",
    )

    /** Writes an APK for [version] and returns it as a verified download. */
    private fun downloaded(version: AppVersion, content: String = "apk $version"): DownloadedApk {
        val file = File(directory, "AIQuota-Android-$version.apk").apply { writeText(content) }
        val sha256 = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
        return DownloadedApk(version, file.name, sha256)
    }

    private fun files() = directory.list()!!.sorted()

    @Test
    fun `keeps the verified APK of the offered version, and nothing else`() {
        val state = AppUpdateState(available = release(v110), downloaded = downloaded(v110))
        File(directory, "AIQuota-Android-1.1.0.apk.part").writeText("partial")
        File(directory, "AIQuota-Android-1.0.5.apk").writeText("older")

        assertEquals(state, state.cleanUp(directory, installed = v100))
        assertEquals(listOf("AIQuota-Android-1.1.0.apk"), files())
    }

    @Test
    fun `forgets the update once it's installed`() {
        val state = AppUpdateState(available = release(v110), dismissed = v110, downloaded = downloaded(v110))

        assertEquals(AppUpdateState(dismissed = v110), state.cleanUp(directory, installed = v110))
        assertEquals(emptyList(), files())
    }

    @Test
    fun `deletes an APK that changed since it was verified`() {
        val apk = downloaded(v110)
        File(directory, apk.fileName).writeText("something else")
        val state = AppUpdateState(available = release(v110), downloaded = apk)

        assertEquals(AppUpdateState(available = release(v110)), state.cleanUp(directory, installed = v100))
        assertEquals(emptyList(), files())
    }

    @Test
    fun `deletes an APK of a version no longer offered`() {
        val state = AppUpdateState(available = release(v120), downloaded = downloaded(v110))

        assertEquals(AppUpdateState(available = release(v120)), state.cleanUp(directory, installed = v100))
        assertEquals(emptyList(), files())
    }

    @Test
    fun `is saved and loaded again, and starts empty`() {
        val store = JsonFileAppUpdateStateStore(File(directory, "updates.json"))
        assertEquals(AppUpdateState(), store.load())

        val state = AppUpdateState(available = release(v110), dismissed = v100, downloaded = DownloadedApk(v110, "AIQuota-Android-1.1.0.apk", "ab".repeat(32)))
        store.save(state)

        assertEquals(state, store.load())
    }
}
