package eu.schicht8.aiquota.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.widget.RemoteViews
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.core.os.BundleCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import eu.schicht8.aiquota.AiQuotaApplication
import eu.schicht8.aiquota.AppGraph
import eu.schicht8.aiquota.MainActivity
import eu.schicht8.aiquota.core.WidgetConfig
import eu.schicht8.aiquota.core.WidgetContent
import eu.schicht8.aiquota.core.WidgetKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant

/**
 * The home screen widgets (#20). They never fetch on their own: they're redrawn from the
 * monitor's states whenever those change - after every fetch, in the foreground and from the
 * background job - and when their content changes without a fetch (a reset, values turning
 * stale), for which an alarm is set. All widgets show the same values as the app.
 */
object Widgets {
    private const val TAG = "Widgets"
    private val lock = Mutex()

    /** Redraws the widgets on every change of the accounts' states or the settings. */
    @OptIn(FlowPreview::class)
    fun observe(context: Context, graph: AppGraph, scope: CoroutineScope) {
        scope.launch {
            combine(graph.monitor.states, graph.settings) { states, settings -> states to settings }
                .drop(1) // what the widgets already show
                .debounce(500)
                .collect { update(context) }
        }
    }

    /** Redraws all widgets of [kind] (null: of every kind), or only [ids]. */
    suspend fun update(context: Context, kind: WidgetKind? = null, ids: IntArray? = null): Unit = withContext(Dispatchers.Default) {
        val app = context.applicationContext
        val manager = AppWidgetManager.getInstance(app) ?: return@withContext
        lock.withLock {
            val graph = (app as AiQuotaApplication).graph
            val configs = WidgetConfigStore(app)
            val settings = graph.settings.value
            val strings = graph.strings()
            val states = graph.monitor.states.value
            val now = Instant.now()
            val all = WidgetKind.entries.associateWith { manager.getAppWidgetIds(ComponentName(app, it.provider)) }

            fun renderer(dayNight: Boolean) = WidgetRenderer(app, settings, strings, states, now, dayNight)
            val full = renderer(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            for ((widgetKind, widgetIds) in all) {
                if (kind != null && widgetKind != kind) continue
                for (id in ids ?: widgetIds) {
                    val config = configs.load(id)
                    val sizes = sizes(app, manager.getAppWidgetOptions(id), widgetKind)
                    try {
                        manager.updateAppWidget(id, views(full, widgetKind, id, config, sizes))
                    } catch (e: IllegalArgumentException) {
                        // Too much bitmap memory for the launcher: one size, one theme.
                        Log.w(TAG, "Widget $id too large, drawing it once", e)
                        manager.updateAppWidget(id, renderer(false).render(widgetKind, id, config, sizes.first()))
                    }
                }
            }
            scheduleRedraw(app, all, configs, graph, now)
        }
    }

    /** One layout per size the launcher may show (Android 12+), else for the current one. */
    private fun views(renderer: WidgetRenderer, kind: WidgetKind, id: Int, config: WidgetConfig?, sizes: List<SizeF>): RemoteViews =
        if (sizes.size > 1 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RemoteViews(sizes.take(MAX_SIZES).associateWith { renderer.render(kind, id, config, it) })
        } else {
            renderer.render(kind, id, config, sizes.first())
        }

    /** The sizes the widget is shown at, in dp: on Android 12+ as the launcher reports them;
     * before, the portrait or landscape size by the screen's orientation. */
    private fun sizes(context: Context, options: Bundle, kind: WidgetKind): List<SizeF> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            BundleCompat.getParcelableArrayList(options, AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
                ?.filter { it.width > 0 && it.height > 0 }
                ?.takeIf { it.isNotEmpty() }
                ?.let { return it }
        }
        val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
        val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        if (minWidth <= 0 || minHeight <= 0) return listOf(kind.defaultSize)
        val portrait = context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        return listOf(if (portrait) SizeF(minWidth.toFloat(), maxHeight.toFloat()) else SizeF(maxWidth.toFloat(), minHeight.toFloat()))
    }

    /** Sets the alarm for the next moment a widget's content changes without a fetch. A
     * non-waking alarm: if the screen is off then, the widgets are redrawn when it comes on. */
    private fun scheduleRedraw(context: Context, all: Map<WidgetKind, IntArray>, configs: WidgetConfigStore, graph: AppGraph, now: Instant) {
        val states = graph.monitor.states.value
        val keys = all.flatMap { (kind, ids) ->
            if (kind == WidgetKind.AllAccounts) {
                if (ids.isEmpty()) emptyList() else states.map { it.account.key }
            } else {
                ids.toList().mapNotNull { configs.load(it)?.accountKey }
            }
        }.toSet()
        val settings = graph.settings.value
        val strings = graph.strings()
        val next = WidgetContent.nextChange(
            keys.map { key -> WidgetContent.account(key, states.firstOrNull { it.account.key == key }, WidgetConfig(key, null), settings, now, strings) },
        )
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = WidgetIntents.redraw(context)
        if (next == null) alarms.cancel(intent)
        else alarms.setWindow(AlarmManager.RTC, next.toEpochMilli() + 1_000, REDRAW_WINDOW_MILLIS, intent)
    }

    /** The widget kind of a placed widget. */
    fun kindOf(context: Context, widgetId: Int): WidgetKind? {
        val provider = AppWidgetManager.getInstance(context)?.getAppWidgetInfo(widgetId)?.provider ?: return null
        return WidgetKind.entries.firstOrNull { it.provider.name == provider.className }
    }

    val WidgetKind.provider: Class<out UsageWidgetProvider>
        get() = when (this) {
            WidgetKind.Icon -> IconWidgetProvider::class.java
            WidgetKind.Bars -> BarsWidgetProvider::class.java
            WidgetKind.Details -> DetailsWidgetProvider::class.java
            WidgetKind.AllAccounts -> AllAccountsWidgetProvider::class.java
        }

    /** The size when the launcher doesn't say (dp, as placed by default). */
    private val WidgetKind.defaultSize: SizeF
        get() = when (this) {
            WidgetKind.Icon -> SizeF(60f, 60f)
            WidgetKind.Bars -> SizeF(130f, 60f)
            WidgetKind.Details, WidgetKind.AllAccounts -> SizeF(270f, 130f)
        }

    /** Android draws at most this many sizes of one widget. */
    private const val MAX_SIZES = 16
    private const val REDRAW_WINDOW_MILLIS = 60_000L
}

/** Base of the four widgets' providers: everything is drawn by [Widgets]. */
abstract class UsageWidgetProvider(private val kind: WidgetKind) : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        runAsync { Widgets.update(context, kind, appWidgetIds) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        runAsync { Widgets.update(context, kind, intArrayOf(appWidgetId)) }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        WidgetConfigStore(context).remove(appWidgetIds)
    }
}

class IconWidgetProvider : UsageWidgetProvider(WidgetKind.Icon)
class BarsWidgetProvider : UsageWidgetProvider(WidgetKind.Bars)
class DetailsWidgetProvider : UsageWidgetProvider(WidgetKind.Details)
class AllAccountsWidgetProvider : UsageWidgetProvider(WidgetKind.AllAccounts)

/** The widgets' own actions: a redraw when their content changes without a fetch, and the
 * refresh button. */
class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_REDRAW -> runAsync { Widgets.update(context) }
            ACTION_REFRESH -> intent.getStringExtra(EXTRA_ACCOUNT_KEY)?.let { WidgetRefreshWorker.enqueue(context, it) }
        }
    }

    companion object {
        const val ACTION_REDRAW = "eu.schicht8.aiquota.widget.REDRAW"
        const val ACTION_REFRESH = "eu.schicht8.aiquota.widget.REFRESH"
        const val EXTRA_ACCOUNT_KEY = "eu.schicht8.aiquota.ACCOUNT_KEY"
    }
}

/** A widget's refresh: fetches that one account now, as WorkManager job, so it completes even
 * when it takes longer than a broadcast may. */
class WidgetRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val key = inputData.getString(KEY) ?: return Result.success()
        (applicationContext as AiQuotaApplication).graph.monitor.refresh(key)
        Widgets.update(applicationContext)
        return Result.success()
    }

    companion object {
        private const val KEY = "accountKey"

        fun enqueue(context: Context, accountKey: String) {
            val request = OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
                .setInputData(workDataOf(KEY to accountKey))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("widget-refresh-$accountKey", ExistingWorkPolicy.KEEP, request)
        }
    }
}

/** What each widget was set up to show, by widget ID. */
class WidgetConfigStore(context: Context) {
    private val prefs = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun load(widgetId: Int): WidgetConfig? = prefs.getString(widgetId.toString(), null)?.let(WidgetConfig::fromJson)

    fun save(widgetId: Int, config: WidgetConfig) = prefs.edit(commit = true) { putString(widgetId.toString(), config.toJson()) }

    fun remove(widgetIds: IntArray) = prefs.edit { widgetIds.forEach { remove(it.toString()) } }
}

/** Where a tap on a widget leads. */
internal object WidgetIntents {
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    /** The app, at the account's details - or the overview. */
    fun openApp(context: Context, accountKey: String?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setData("aiquota://widget/${accountKey.orEmpty()}".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        accountKey?.let { intent.putExtra(MainActivity.EXTRA_ACCOUNT_KEY, it) }
        return PendingIntent.getActivity(context, 0, intent, FLAGS)
    }

    /** The widget's setup, to pick another account. */
    fun configure(context: Context, widgetId: Int): PendingIntent {
        val intent = Intent(context, WidgetConfigActivity::class.java)
            .setData("aiquota://widget-setup/$widgetId".toUri())
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(context, widgetId, intent, FLAGS)
    }

    fun refresh(context: Context, accountKey: String): PendingIntent {
        val intent = Intent(context, WidgetActionReceiver::class.java)
            .setAction(WidgetActionReceiver.ACTION_REFRESH)
            .setData("aiquota://widget-refresh/$accountKey".toUri())
            .putExtra(WidgetActionReceiver.EXTRA_ACCOUNT_KEY, accountKey)
        return PendingIntent.getBroadcast(context, 0, intent, FLAGS)
    }

    fun redraw(context: Context): PendingIntent {
        val intent = Intent(context, WidgetActionReceiver::class.java).setAction(WidgetActionReceiver.ACTION_REDRAW)
        return PendingIntent.getBroadcast(context, 0, intent, FLAGS)
    }
}

/** Runs [block] off the main thread, keeping the broadcast alive until it's done. */
private fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(Dispatchers.Default).launch {
        try {
            block()
        } catch (e: Exception) {
            Log.e("Widgets", "Widget update failed", e)
        } finally {
            pending.finish()
        }
    }
}
