package eu.schicht8.aiquota.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WeekBarsTest {
    private val zone = ZoneId.of("Europe/Berlin")

    /** Tuesday, 24 Nov 2026, 09:31 in Berlin. */
    private val now = Instant.parse("2026-11-24T08:31:00Z")

    /** The week resets on Friday 27 Nov, 09:00 in Berlin. */
    private val reset = Instant.parse("2026-11-27T08:00:00Z")

    private fun snapshot(week: Int) = UsageSnapshot(
        sessionPercent = 10, sessionResetsAt = null, weeklyPercent = week, weeklyResetsAt = reset,
        fetchedAt = now,
    )

    private fun record(time: String, week: Double) =
        UsageHistoryRecord(Instant.parse(time), session = 0.0, sessionResetsAt = null, week = week, weekResetsAt = reset)

    @Test
    fun `seven days, each with the last value of that day, today with the current one`() {
        val history = listOf(
            record("2026-11-20T10:00:00Z", 5.0),
            record("2026-11-20T20:00:00Z", 6.0),
            record("2026-11-23T12:00:00Z", 28.0),
        )
        val bars = WeekBars.build(history, snapshot(31), projectedPercent = null, now = now, zone = zone)
        assertEquals(7, bars.size)
        assertEquals(LocalDate.of(2026, 11, 18), bars.first().date)
        assertEquals(listOf(null, null, 6.0, null, null, 28.0, 31.0), bars.map { it.percent })
        assertTrue(bars.last().isToday)
        assertEquals(now, bars.last().time)
    }

    @Test
    fun `a forecast above today's value adds a bar at the reset`() {
        val bars = WeekBars.build(emptyList(), snapshot(31), projectedPercent = 64.0, now = now, zone = zone)
        assertEquals(8, bars.size)
        val forecast = bars.last()
        assertTrue(forecast.isForecast)
        assertEquals(LocalDate.of(2026, 11, 27), forecast.date)
        assertEquals(31.0, forecast.percent)
        assertEquals(64.0, forecast.projectedPercent)
        assertEquals(100.0, forecast.pacePercent)
    }

    @Test
    fun `no forecast bar when the forecast isn't above today's value`() {
        assertEquals(7, WeekBars.build(emptyList(), snapshot(31), projectedPercent = 31.0, now = now, zone = zone).size)
    }

    @Test
    fun `even pace runs through the weekly windows`() {
        // Half a week before the reset: 50%; a reset ends its window (100%), a minute later the
        // next one has just begun.
        assertEquals(50.0, WeekBars.pace(reset, reset.minus(UsageWindows.WEEK.dividedBy(2))), 1e-9)
        assertEquals(100.0, WeekBars.pace(reset, reset.minus(UsageWindows.WEEK)), 1e-9)
        assertEquals(100.0 / (7 * 24 * 60), WeekBars.pace(reset, reset.minus(UsageWindows.WEEK).plusSeconds(60)), 1e-9)
        assertEquals(100.0, WeekBars.pace(reset, reset), 1e-9)
        // A day after the reset: the next window, 1/7 in.
        assertEquals(100.0 / 7, WeekBars.pace(reset, reset.plus(java.time.Duration.ofDays(1))), 1e-9)
        assertNull(WeekBars.build(emptyList(), snapshot(31).copy(weeklyResetsAt = null), null, now, zone).last().pacePercent)
    }
}
