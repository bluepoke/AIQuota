package eu.schicht8.aiquota.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.core.content.FileProvider
import eu.schicht8.aiquota.core.AndroidRelease
import eu.schicht8.aiquota.core.AndroidReleases
import eu.schicht8.aiquota.core.ApkInfo
import eu.schicht8.aiquota.core.AppUpdateState
import eu.schicht8.aiquota.core.AppVersion
import eu.schicht8.aiquota.core.DownloadResult
import eu.schicht8.aiquota.core.FetchError
import eu.schicht8.aiquota.core.HttpTransport
import eu.schicht8.aiquota.core.JsonFileAppUpdateStateStore
import eu.schicht8.aiquota.core.UpdateCheckResult
import eu.schicht8.aiquota.core.UpdateChecker
import eu.schicht8.aiquota.core.UpdateDownloader
import eu.schicht8.aiquota.core.UpdateFailure
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/** What the updater is doing right now. */
sealed interface UpdateActivity {
    data object Idle : UpdateActivity
    data object Checking : UpdateActivity
    data class Downloading(val done: Long, val total: Long) : UpdateActivity
}

/** The outcome of the last step the user started, shown in Settings until the next one. */
sealed interface UpdateNote {
    data object UpToDate : UpdateNote
    data class CheckFailed(val error: FetchError) : UpdateNote
    data class Failed(val reason: UpdateFailure) : UpdateNote
    data object InstallerUnavailable : UpdateNote
    data object DownloadGone : UpdateNote
}

/** What Settings shows: the saved state (offered release, dismissed version, downloaded APK),
 * what is running, and the last outcome. */
data class UpdateUi(
    val saved: AppUpdateState,
    val activity: UpdateActivity = UpdateActivity.Idle,
    val note: UpdateNote? = null,
)

/**
 * The app's own updates from GitHub Releases (#24): checks for a newer Android release, downloads
 * and verifies its APK once the user confirms, and hands it to Android's package installer.
 *
 * Only offered ([isOffered]) when this installation is signed with the release certificate and
 * wasn't installed by a store - not in a debug build. One operation at a time: a check doesn't
 * start while another check or a download runs, and a download waits for a running check. The
 * download folder in the cache holds only the current download.
 */
class AppUpdater(
    private val context: Context,
    private val transport: HttpTransport,
    val notifier: AppUpdateNotifier,
) {
    private val store = JsonFileAppUpdateStateStore(File(context.filesDir, "updates.json"))
    private val directory = File(context.cacheDir, "updates")
    private val operation = Mutex()

    private val debugOverride: DebugUpdateOverride? by lazy { DebugUpdateOverride.read(context) }

    /** The installed app as the checks see it. */
    private val installed: ApkInfo by lazy { debugOverride?.installed(context.packageName) ?: ApkReader.installed(context) }

    val installedVersion: AppVersion? by lazy {
        debugOverride?.version ?: AppVersion.parse(context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "")
    }

    /** Whether this installation offers updates at all; otherwise Settings shows no section. */
    val isOffered: Boolean by lazy {
        installedVersion != null && (
            debugOverride != null ||
                AndroidReleases.RELEASE_CERTIFICATE_SHA256 in installed.signers && ApkReader.installer(context) !in STORES
            )
    }

    private val _state = MutableStateFlow(UpdateUi(store.load()))
    val state: StateFlow<UpdateUi> = _state.asStateFlow()

    /** Set while the app's activity is started: only then may the installer be opened. */
    @Volatile
    var inForeground = false

    private val _installRequests = Channel<Intent>(Channel.CONFLATED)
    /** The package installer's intent, for the activity to start. */
    val installRequests: Flow<Intent> = _installRequests.receiveAsFlow()

    /** On every start, and after the app was updated: forgets an installed release and
     * deletes everything in the download folder but a verified APK of a newer, still offered
     * version. Waits for a running download. */
    suspend fun cleanUp() = operation.withLock {
        val version = installedVersion ?: return@withLock
        change { it.cleanUp(directory, version) }
    }

    /** Asks GitHub for a newer release. Null if another operation is running or a download is
     * waiting to start. A check the user started shows its outcome; the daily one stays
     * silent. */
    suspend fun check(userStarted: Boolean): UpdateCheckResult? {
        val version = installedVersion ?: return null
        if (_state.value.activity != UpdateActivity.Idle || !operation.tryLock()) return null
        try {
            _state.update { it.copy(activity = UpdateActivity.Checking, note = if (userStarted) null else it.note) }
            val result = UpdateChecker(transport, version).check()
            when (result) {
                is UpdateCheckResult.Available -> change { it.copy(available = result.release).cleanUp(directory, version) }
                UpdateCheckResult.UpToDate -> change { it.copy(available = null).cleanUp(directory, version) }
                is UpdateCheckResult.Failed -> Unit
            }
            if (userStarted) {
                _state.update {
                    it.copy(
                        note = when (result) {
                            is UpdateCheckResult.Available -> null
                            UpdateCheckResult.UpToDate -> UpdateNote.UpToDate
                            is UpdateCheckResult.Failed -> UpdateNote.CheckFailed(result.error)
                        },
                    )
                }
            }
            return result
        } finally {
            _state.update { if (it.activity == UpdateActivity.Checking) it.copy(activity = UpdateActivity.Idle) else it }
            operation.unlock()
        }
    }

    /** "Update": downloads the offered release as a WorkManager job, so it goes on when the
     * user leaves the app. */
    fun download() {
        val release = _state.value.saved.available ?: return
        if (_state.value.activity != UpdateActivity.Idle) return
        _state.update { it.copy(activity = UpdateActivity.Downloading(0, release.apkSize), note = null) }
        AppUpdateJobs.download(context)
    }

    fun cancelDownload() {
        AppUpdateJobs.cancelDownload(context)
        _state.update { if (it.activity is UpdateActivity.Downloading) it.copy(activity = UpdateActivity.Idle) else it }
    }

    /** The download job's work: downloads and verifies the APK, then opens the installer - or,
     * with the app in the background, where Android doesn't allow that, notifies. */
    suspend fun runDownload() = operation.withLock {
        try {
            val release = _state.value.saved.available ?: return@withLock
            var shownPercent = -1L
            val downloader = UpdateDownloader(installed, inspect = { ApkReader.archive(context, it) })
            val result = downloader.download(release, directory) { done, total ->
                val percent = if (total > 0) done * 100 / total else 0
                if (percent != shownPercent) {
                    shownPercent = percent
                    _state.update { it.copy(activity = UpdateActivity.Downloading(done, total)) }
                }
            }
            when (result) {
                is DownloadResult.Ok -> {
                    change { it.copy(downloaded = result.apk) }
                    if (inForeground) installIntent()?.let(_installRequests::trySend) else notifier.showReady(release.version)
                }
                is DownloadResult.Failed -> _state.update { it.copy(note = UpdateNote.Failed(result.reason)) }
            }
        } finally {
            _state.update { it.copy(activity = UpdateActivity.Idle) }
        }
    }

    /** "Install": opens the installer again for the downloaded APK - after the user cancelled
     * it, also after a restart - without another download. */
    suspend fun install() = operation.withLock {
        notifier.cancelReady()
        installIntent()?.let(_installRequests::trySend)
    }

    /** The installer's intent for the verified APK; null (and a note) if it's gone or changed. */
    private fun installIntent(): Intent? {
        val version = installedVersion ?: return null
        val before = _state.value.saved.downloaded
        val apk = change { it.cleanUp(directory, version) }.downloaded
        if (apk == null) {
            // Gone (e.g. the system cleared the cache) - "Update" downloads it again - or changed.
            val gone = before == null || !File(directory, before.fileName).exists()
            _state.update { it.copy(note = if (gone) UpdateNote.DownloadGone else UpdateNote.Failed(UpdateFailure.ChecksumMismatch)) }
            return null
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", File(directory, apk.fileName))
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** The activity couldn't start the installer. */
    fun installerUnavailable(error: ActivityNotFoundException) {
        _state.update { it.copy(note = UpdateNote.InstallerUnavailable) }
        android.util.Log.w(TAG, "No package installer", error)
    }

    /** "Not now", or the notification swiped away: that version isn't notified again. */
    fun dismiss(version: AppVersion? = _state.value.saved.available?.version) {
        version ?: return
        change { it.copy(dismissed = maxOf(version, it.dismissed ?: version)) }
        notifier.cancelAvailable()
    }

    /** The daily check's notification, unless the version was dismissed. */
    fun notifyIfDue(release: AndroidRelease) {
        if (_state.value.saved.shouldNotify(release.version)) notifier.showAvailable(release.version)
    }

    /** After the app's own update: its leftover notifications and APK go. */
    suspend fun packageReplaced() {
        notifier.cancelAll()
        cleanUp()
    }

    /** Changes the saved state and writes it - one change at a time, so a "Not now" never
     * overwrites a download's result or the other way round. Returns the new state. */
    private fun change(transform: (AppUpdateState) -> AppUpdateState): AppUpdateState = synchronized(store) {
        val saved = transform(_state.value.saved)
        _state.update { it.copy(saved = saved) }
        store.save(saved)
        saved
    }

    private companion object {
        const val TAG = "AppUpdater"

        /** Installers that are stores: they update the app themselves. */
        val STORES = setOf(
            "com.android.vending",
            "org.fdroid.fdroid",
            "org.fdroid.basic",
            "com.aurora.store",
            "com.sec.android.app.samsungapps",
            "com.amazon.venezia",
            "com.huawei.appmarket",
            "com.xiaomi.market",
            "com.looker.droidify",
            "com.machiav3lli.fdroid",
            "com.heytap.market",
            "com.oppo.market",
            "com.bbk.appstore",
        )
    }
}

/**
 * Debug builds only, for testing the update flow (#24) against the real releases: pretends the
 * installed app is [version] (with its versionCode) signed with the release certificate. Set
 * from adb via the debug activity; ignored in a release build.
 */
class DebugUpdateOverride(val version: AppVersion) {
    /** As the release app: the debug build's own ID has a ".debug" suffix. */
    fun installed(packageName: String) = ApkInfo(
        packageName.removeSuffix(".debug"),
        versionCode = version.versionCode,
        signers = setOf(AndroidReleases.RELEASE_CERTIFICATE_SHA256),
    )

    companion object {
        const val PREFS = "debug-updates"
        const val PRETEND_VERSION = "pretendVersion"

        fun read(context: Context): DebugUpdateOverride? {
            if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return null
            return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PRETEND_VERSION, null)
                ?.let(AppVersion::parse)?.let(::DebugUpdateOverride)
        }
    }
}
