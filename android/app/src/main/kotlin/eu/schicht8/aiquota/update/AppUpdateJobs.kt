package eu.schicht8.aiquota.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import eu.schicht8.aiquota.AiQuotaApplication
import eu.schicht8.aiquota.core.AppVersion
import eu.schicht8.aiquota.core.UpdateCheckResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/** The update jobs (#24): the daily check, and the download the user started. */
object AppUpdateJobs {
    private const val CHECK_WORK = "app-update-check"
    private const val DOWNLOAD_WORK = "app-update-download"
    private val NETWORK = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Runs the daily check, or stops it. Keeps the schedule when it's already running, so
     * this can be called on every start. */
    fun scheduleDailyCheck(context: Context, enabled: Boolean) {
        val work = WorkManager.getInstance(context)
        if (!enabled) {
            work.cancelUniqueWork(CHECK_WORK)
            return
        }
        val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(1, TimeUnit.DAYS).setConstraints(NETWORK).build()
        work.enqueueUniquePeriodicWork(CHECK_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    internal fun download(context: Context) {
        val request = OneTimeWorkRequestBuilder<UpdateDownloadWorker>().setConstraints(NETWORK).build()
        WorkManager.getInstance(context).enqueueUniqueWork(DOWNLOAD_WORK, ExistingWorkPolicy.KEEP, request)
    }

    internal fun cancelDownload(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(DOWNLOAD_WORK)
    }
}

/** The daily check: notifies a newer version unless it was dismissed. A failed check stays
 * silent until the next day. */
class UpdateCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val updater = (applicationContext as AiQuotaApplication).graph.updater
        if (!updater.isOffered) return Result.success()
        val result = updater.check(userStarted = false)
        if (result is UpdateCheckResult.Available) updater.notifyIfDue(result.release)
        return Result.success()
    }
}

/** The download the user started with "Update". Cancelled by "Cancel", which deletes what was
 * downloaded. */
class UpdateDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        (applicationContext as AiQuotaApplication).graph.updater.runDownload()
        return Result.success()
    }
}

/** A swiped-away update notification, and the app's own update (MY_PACKAGE_REPLACED): then the
 * leftover APK and notifications go. The background jobs keep running - WorkManager keeps
 * them across updates, and the app reschedules them on start. */
class AppUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updater = (context.applicationContext as AiQuotaApplication).graph.updater
        when (intent.action) {
            ACTION_DISMISSED -> intent.getStringExtra(EXTRA_VERSION)?.let(AppVersion::parse)?.let { version ->
                runAsync { updater.dismiss(version) }
            }
            Intent.ACTION_MY_PACKAGE_REPLACED -> runAsync { updater.packageReplaced() }
        }
    }

    private fun runAsync(block: suspend () -> Unit) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                block()
            } catch (e: Exception) {
                Log.e("AppUpdateReceiver", "Update cleanup failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_DISMISSED = "eu.schicht8.aiquota.update.DISMISSED"
        const val EXTRA_VERSION = "eu.schicht8.aiquota.update.VERSION"
    }
}
