package eu.schicht8.aiquota.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HeatmapYearTest {
    /** Wednesday. */
    private val today = LocalDate.of(2026, 12, 9)

    private fun day(date: String, points: Double) = DailyUsageRecord(LocalDate.parse(date), points, 40.0, 0b11, null)

    @Test
    fun `twelve months up to the current one, weeks starting on Monday`() {
        val year = HeatmapYear.build(emptyList(), today)
        assertEquals(12, year.months.size)
        assertEquals(LocalDate.of(2026, 1, 1), year.first)
        // 1 Jan 2026 is a Thursday: three blanks (Mon-Wed).
        assertEquals(3, year.months.first().leadingBlanks)
        assertEquals(31, year.months.first().days.size)
        val december = year.months.last()
        assertEquals(12, december.month)
        assertTrue(december.days.first { it.date == LocalDate.of(2026, 12, 10) }.future)
        assertEquals(false, december.days.first { it.date == today }.future)
        assertEquals(343, year.totalDays)
    }

    @Test
    fun `figures count active days, the busiest week and the average active day`() {
        val year = HeatmapYear.build(
            listOf(
                day("2026-11-30", 10.0), // Mon
                day("2026-12-01", 20.0), // Tue - same week: 30
                day("2026-12-07", 0.2), // inactive (level 0)
                day("2026-12-08", 25.0), // the current week: 25.2
                day("2025-12-31", 99.0), // before the range
            ),
            today,
        )
        assertEquals(3, year.activeDays)
        assertEquals(30.0, year.busiestWeekPoints)
        assertEquals(LocalDate.of(2026, 11, 30), year.busiestWeekStart)
        assertEquals(55.0 / 3, year.averageActiveDay!!, 1e-9)
    }

    @Test
    fun `no active day, no figures`() {
        val year = HeatmapYear.build(listOf(day("2026-12-08", 0.1)), today)
        assertEquals(0, year.activeDays)
        assertNull(year.busiestWeekPoints)
        assertNull(year.averageActiveDay)
    }
}
