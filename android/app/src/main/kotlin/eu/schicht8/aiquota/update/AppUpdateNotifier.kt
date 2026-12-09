package eu.schicht8.aiquota.update

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import eu.schicht8.aiquota.MainActivity
import eu.schicht8.aiquota.R
import eu.schicht8.aiquota.core.AppVersion
import eu.schicht8.aiquota.core.Strings

/**
 * The update notifications (#24), in their own channel "App updates": a newer version found by
 * the daily check (tap: Settings at the update; swipe away: not notified again), and a download
 * that finished while the app was in the background (tap: the installer).
 */
class AppUpdateNotifier(private val context: Context, private val strings: () -> Strings, private val canNotify: () -> Boolean) {
    private val manager = NotificationManagerCompat.from(context)

    fun createChannel(strings: Strings) {
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(strings.updateChannelName)
                .build(),
        )
    }

    @SuppressLint("MissingPermission") // checked in canNotify()
    fun showAvailable(version: AppVersion) {
        if (!canNotify()) return
        val texts = strings()
        val open = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN_UPDATES, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val dismissed = Intent(context, AppUpdateReceiver::class.java)
            .setAction(AppUpdateReceiver.ACTION_DISMISSED)
            .putExtra(AppUpdateReceiver.EXTRA_VERSION, version.toString())
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(texts.updateNotificationTitle(version))
            .setContentText(texts.updateNotificationText)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setContentIntent(PendingIntent.getActivity(context, AVAILABLE_ID, open, FLAGS))
            .setDeleteIntent(PendingIntent.getBroadcast(context, AVAILABLE_ID, dismissed, FLAGS))
            .setAutoCancel(true)
            .build()
        manager.notify(AVAILABLE_ID, notification)
    }

    @SuppressLint("MissingPermission") // checked in canNotify()
    fun showReady(version: AppVersion) {
        if (!canNotify()) return
        val texts = strings()
        val install = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_INSTALL_UPDATE, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(texts.updateReadyTitle(version))
            .setContentText(texts.updateReadyText)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(PendingIntent.getActivity(context, READY_ID, install, FLAGS))
            .setAutoCancel(true)
            .build()
        manager.cancel(AVAILABLE_ID)
        manager.notify(READY_ID, notification)
    }

    fun cancelAvailable() = manager.cancel(AVAILABLE_ID)

    fun cancelReady() = manager.cancel(READY_ID)

    fun cancelAll() {
        cancelAvailable()
        cancelReady()
    }

    private companion object {
        const val CHANNEL_ID = "app-updates"
        // Usage notifications use ID 1 with a tag per account; these have no tag.
        const val AVAILABLE_ID = 1001
        const val READY_ID = 1002
        const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    }
}
