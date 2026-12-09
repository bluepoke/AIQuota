package eu.schicht8.aiquota.core

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * One bar of the details' 7-day chart: the cumulative weekly usage at the end of a day.
 * [percent]: null when there's no sample that day. [time]: the sample the value comes from
 * (now for today, the reset for the forecast). [pacePercent]: where even usage would be at
 * [time]. [projectedPercent]: the forecast bar's projected value, which it hatches above
 * [percent].
 */
data class WeekBar(
    val date: LocalDate,
    val percent: Double?,
    val time: Instant?,
    val pacePercent: Double?,
    val isToday: Boolean = false,
    val projectedPercent: Double? = null,
) {
    val isForecast: Boolean get() = projectedPercent != null
}

/**
 * The bars of the details' 7-day chart (android/design/REDESIGN.md 3.2): the last 7 days, each
 * with the weekly usage at its end (today: the current value), and - when the week's forecast
 * rises above today's value - one more bar at the weekly reset with the projected value.
 */
object WeekBars {
    const val DAYS = 7

    fun build(
        history: List<UsageHistoryRecord>,
        snapshot: UsageSnapshot,
        projectedPercent: Double?,
        now: Instant,
        zone: ZoneId,
    ): List<WeekBar> {
        val today = now.atZone(zone).toLocalDate()
        val reset = snapshot.weeklyResetsAt
        val bars = (DAYS - 1 downTo 0).map { back ->
            val date = today.minusDays(back.toLong())
            if (back == 0) {
                WeekBar(date, current(snapshot), now, reset?.let { pace(it, now) }, isToday = true)
            } else {
                val start = date.atStartOfDay(zone).toInstant()
                val end = date.plusDays(1).atStartOfDay(zone).toInstant()
                val last = history.lastOrNull { it.time >= start && it.time < end && it.time <= now }
                WeekBar(date, last?.week, last?.time, reset?.let { pace(it, end) })
            }
        }
        val current = current(snapshot)
        if (reset == null || projectedPercent == null || projectedPercent <= current) return bars
        val forecast = WeekBar(reset.atZone(zone).toLocalDate(), current, reset, 100.0, projectedPercent = projectedPercent.coerceAtMost(100.0))
        return bars + forecast
    }

    private fun current(snapshot: UsageSnapshot) = snapshot.weeklyUtilization ?: snapshot.weeklyPercent.toDouble()

    /** Even pace at [time], in % of its weekly window - windows repeat every week from [reset]. */
    fun pace(reset: Instant, time: Instant): Double {
        val week = UsageWindows.WEEK.toMillis()
        val offset = Duration.between(reset, time).toMillis()
        // The window holding `time` ends at the first reset at or after it.
        val weeks = Math.floorDiv(offset + week - 1, week)
        val windowReset = reset.plusMillis(weeks * week)
        return UsageWindows.paceFraction(windowReset, time, UsageWindows.WEEK) * 100
    }
}
