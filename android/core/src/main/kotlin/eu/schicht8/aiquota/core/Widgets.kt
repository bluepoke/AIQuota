package eu.schicht8.aiquota.core

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.time.Duration
import java.time.Instant

/** The home screen widgets (#20). [Icon]: session and week as two concentric rings, with the
 * session's countdown in the middle. [Bars]: session and week with percentages and reset times.
 * [Details]: like the flyout. [AllAccounts]: one row per account. */
enum class WidgetKind {
    Icon, Bars, Details, AllAccounts;

    /** Whether it shows one chosen account (all but [AllAccounts]). */
    val hasAccount: Boolean get() = this != AllAccounts

    /** Whether its bars can be chosen ([Icon] always draws session and week). */
    val hasBarChoice: Boolean get() = this != Icon

    /** The bars it shows until others are chosen; null: every reported bar. */
    val defaultBars: Set<String>?
        get() = when (this) {
            Icon, Details -> null
            Bars -> setOf(UsageSections.SESSION_KEY, UsageSections.WEEK_KEY, UsageSections.CREDITS_KEY)
            AllAccounts -> setOf(UsageSections.SESSION_KEY, UsageSections.WEEK_KEY)
        }
}

/** What one placed widget was set up to show. [accountKey]: null for [WidgetKind.AllAccounts].
 * [bars]: keys of the bars to show (see [UsageSection.key]); null for every reported bar. Keys
 * of bars that aren't reported right now stay chosen, so the bar comes back with them - as in
 * the mini dashboard (#16). */
data class WidgetConfig(val accountKey: String?, val bars: Set<String>?) {
    fun shows(section: UsageSection): Boolean = bars == null || section.key in bars

    fun toJson(): String = buildJsonObject {
        accountKey?.let { put("account", it) }
        bars?.let { keys -> putJsonArray("bars") { keys.sorted().forEach { add(JsonPrimitive(it)) } } }
    }.toString()

    companion object {
        /** Null when unreadable - the widget then asks to be set up again. */
        fun fromJson(text: String): WidgetConfig? {
            val json = try {
                Json.parseToJsonElement(text) as? JsonObject
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            } ?: return null
            return WidgetConfig(json.string("account"), json.array("bars")?.mapNotNull { it.stringValue() }?.toSet())
        }
    }
}

/** Why a widget shows a message instead of bars. */
enum class WidgetProblem {
    /** The chosen account was removed from the app: pick another. */
    AccountRemoved,
    LoginRequired,

    /** The last fetch found no network, and the values are stale (or there are none). */
    Offline,

    /** Not fetched yet. */
    NoData,
}

/** A line of text under a bar. [countdownTo]: [text] is a format for a ticking countdown to
 * then (Android's Chronometer): `%s` is the time left, a literal percent sign is `%%`. */
data class WidgetLine(val text: String, val emphasized: Boolean = false, val countdownTo: Instant? = null)

/** One bar of a widget. [percentText]: "37%". [shortText]: "37% · 1.5h" with the time to its
 * reset, as far as it has one. [shortCountdown]: the same as a countdown format (the session,
 * see [WidgetLine.countdownTo]). [lines]: the details widget's lines under the bar. */
data class WidgetSection(
    val section: UsageSection,
    val percentText: String,
    val shortText: String,
    val shortCountdown: WidgetLine?,
    val lines: List<WidgetLine>,
) {
    val key: String get() = section.key

    /** "Session (5h): 37%", for screen readers. */
    val description: String get() = "${section.label}: ${section.percent}%"
}

/**
 * What a widget shows of one account, at one moment: built from the same [AccountState] and
 * [UsageSections] as the app's cards, so it shows the same values. [problem]: a message
 * instead of [sections]. [stale]: the values are older than two update intervals - greyed out,
 * with [updatedText] saying when they're from. [nextChange]: when the content changes without
 * a fetch (a reset, the values turning stale, an hour of the session passing) - the widget is
 * redrawn then.
 */
data class WidgetAccount(
    val key: String?,
    val name: String,
    val problem: WidgetProblem?,
    val snapshot: UsageSnapshot?,
    val sections: List<WidgetSection>,
    val stale: Boolean,
    val updatedText: String?,
    val isFetching: Boolean,
    /** Session time left as a fraction of 5 hours - the icon's countdown ring; null before a
     * session starts. */
    val sessionRemaining: Double?,
    /** Where the week bar's pace marker goes; null when pace markers are off. */
    val weeklyPace: Double?,
    val nextChange: Instant?,
)

object WidgetContent {
    /** Values older than this are greyed out: two update intervals - the background job's when
     * it runs, as the widgets are seen mostly while the app is closed. */
    fun staleAfter(settings: AppSettings): Duration =
        maxOf(settings.pollInterval, settings.backgroundInterval ?: settings.pollInterval).multipliedBy(2)

    /** The account [accountKey] as a widget with [config] shows it; [state] is null when it was
     * removed. */
    fun account(
        accountKey: String?,
        state: AccountState?,
        config: WidgetConfig,
        settings: AppSettings,
        now: Instant,
        strings: Strings,
    ): WidgetAccount {
        if (state == null) {
            return WidgetAccount(
                accountKey, strings.widgetAccountRemoved, WidgetProblem.AccountRemoved, null, emptyList(),
                stale = false, updatedText = null, isFetching = false, sessionRemaining = null, weeklyPace = null, nextChange = null,
            )
        }
        val name = strings.accountName(state.account)
        val snapshot = state.snapshot?.asOf(now)
        val staleAt = snapshot?.fetchedAt?.plus(staleAfter(settings))
        val stale = staleAt != null && now >= staleAt
        val offline = state.status == UsageFetchStatus.NetworkError && (state.error == FetchError.NoInternet || state.error == FetchError.Timeout)
        val problem = when {
            !state.hasToken -> WidgetProblem.LoginRequired
            snapshot == null -> if (offline) WidgetProblem.Offline else WidgetProblem.NoData
            stale && offline -> WidgetProblem.Offline
            else -> null
        }
        val updatedText = when {
            state.isFetching -> strings.refreshing
            snapshot != null -> strings.widgetUpdated(snapshot.fetchedAt, now)
            else -> null
        }
        if (snapshot == null) {
            return WidgetAccount(
                state.account.key, name, problem, null, emptyList(), stale = false, updatedText = updatedText,
                isFetching = state.isFetching, sessionRemaining = null, weeklyPace = null, nextChange = null,
            )
        }

        val sections = UsageSections.build(snapshot, state.sessionForecast, state.weeklyForecast, settings.showPaceMarker, now, strings)
            .filter(config::shows)
            .map { widgetSection(it, snapshot, now, strings) }
        val sessionReset = snapshot.sessionResetsAt
        val sessionRemaining = sessionReset?.let { 1.0 - UsageWindows.paceFraction(it, now, UsageWindows.SESSION) }
        val weeklyPace = if (settings.showPaceMarker) snapshot.weeklyResetsAt?.let { UsageWindows.paceFraction(it, now, UsageWindows.WEEK) } else null
        return WidgetAccount(
            state.account.key, name, problem, snapshot, sections, stale, updatedText, state.isFetching,
            sessionRemaining, weeklyPace, nextChange(snapshot, staleAt.takeIf { !stale }, now),
        )
    }

    private fun widgetSection(section: UsageSection, snapshot: UsageSnapshot, now: Instant, strings: Strings): WidgetSection {
        val percent = "${section.percent}%"
        val resetsAt = when (section.key) {
            UsageSections.SESSION_KEY -> snapshot.sessionResetsAt
            UsageSections.WEEK_KEY -> snapshot.weeklyResetsAt
            UsageSections.CREDITS_KEY -> null
            else -> snapshot.additionalLimits.firstOrNull { UsageSections.limitKey(it) == section.key }?.resetsAt
        }
        val short = resetsAt?.let { "$percent · ${Strings.formatDuration(Duration.between(now, it))}" } ?: percent
        var lines = section.details.map { WidgetLine(it.text, it.emphasized) }
        var shortCountdown: WidgetLine? = null
        if (section.key == UsageSections.SESSION_KEY || section.key == UsageSections.WEEK_KEY) {
            // One caption (REDESIGN.md 6): reset, pace and forecast - "Reset 13:50 · in 4:18:29 ·
            // Pace 14% · Forecast 52%". Below it only a forecast that reaches the limit; limit
            // resets are the widget's chip.
            val forecast = section.projectedPercent?.let { strings.forecastSuffix(it.coerceIn(0.0, 100.0).roundHalfEven()) }.orEmpty()
            val hasResetLine = section.key == UsageSections.SESSION_KEY || resetsAt != null
            val caption = if (section.key == UsageSections.SESSION_KEY && resetsAt != null) {
                // The session's time left ticks on, between fetches: Android counts it down.
                shortCountdown = WidgetLine("${escape(percent)} · %s", countdownTo = resetsAt)
                val pace = section.paceFraction?.let { strings.paceSuffix((it * 100).roundHalfEven()) }.orEmpty()
                WidgetLine(strings.resetLineCountdown(resetsAt, now) + escape(pace + forecast), countdownTo = resetsAt)
            } else if (hasResetLine) {
                WidgetLine(section.details.first().text + forecast)
            } else {
                forecast.removePrefix(" · ").takeIf { it.isNotEmpty() }?.let { WidgetLine(it) }
            }
            val rest = section.details.drop(if (hasResetLine) 1 else 0)
                .filter { it.emphasized && !it.opensUsagePage }
                .map { WidgetLine(it.text, emphasized = true) }
            lines = listOfNotNull(caption) + rest
        }
        return WidgetSection(section, percent, short, shortCountdown, lines)
    }

    /** The next moment the widget looks different without a new fetch. */
    private fun nextChange(snapshot: UsageSnapshot, staleAt: Instant?, now: Instant): Instant? {
        val candidates = buildList {
            staleAt?.let(::add)
            snapshot.sessionResetsAt?.let { reset ->
                add(reset)
                // The icon's countdown ring loses a segment every hour.
                val hoursLeft = Duration.between(now, reset).toHours()
                if (hoursLeft > 0) add(reset.minus(Duration.ofHours(hoursLeft)))
            }
            snapshot.weeklyResetsAt?.let(::add)
            snapshot.additionalLimits.mapNotNull { it.resetsAt }.forEach(::add)
            snapshot.limitResets?.grants?.forEach { grant -> listOfNotNull(grant.startsAt, grant.endsAt).forEach(::add) }
        }
        return candidates.filter { it > now }.minOrNull()
    }

    /** The earliest [WidgetAccount.nextChange] of several widgets' accounts. */
    fun nextChange(accounts: Iterable<WidgetAccount>): Instant? = accounts.mapNotNull { it.nextChange }.minOrNull()

    /** A literal text inside a Chronometer format. */
    private fun escape(text: String) = text.replace("%", "%%")
}
