package com.example.daybalance.domain.weight

import com.example.daybalance.domain.model.WeightEntry
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class WeightAnalyticsTest {
    @Test
    fun completeWeekIncludesMondayAndSunday() {
        val monday = LocalDate.of(2024, 2, 26)
        val entries = (0L..6).map { offset -> entry(monday.plusDays(offset), 78_000 + 100 * offset.toInt()) }
        val result = WeightAnalytics(entries, monday.plusDays(6)).statistics
        assertEquals(WeeklyWeightStatistics(7, 0, 78_300, null, null), result)
    }

    @Test
    fun partialLeapWeekUsesOnlyActualMeasurementsThroughToday() {
        val monday = LocalDate.of(2024, 2, 26)
        val entries = listOf(
            entry(monday, 78_000),
            entry(monday.plusDays(2), 78_500),
            entry(monday.plusDays(3), 78_200),
            entry(monday.plusDays(5), 79_900),
        )
        assertEquals(
            WeeklyWeightStatistics(3, 0, 78_200, null, null),
            WeightAnalytics(entries, monday.plusDays(3)).statistics,
        )
    }

    @Test
    fun noMeasurementsAndOnlyPreviousWeek() {
        val monday = LocalDate.of(2025, 1, 6)
        assertEquals(WeeklyWeightStatistics(0, 0, null, null, null), WeightAnalytics(emptyList(), monday).statistics)
        assertEquals(
            WeeklyWeightStatistics(0, 1, null, 78_100, null),
            WeightAnalytics(listOf(entry(monday.minusDays(1), 78_100)), monday).statistics,
        )
    }

    @Test
    fun oneMeasurementWithoutPreviousWeek() {
        val today = LocalDate.of(2025, 1, 6)
        assertEquals(
            WeeklyWeightStatistics(1, 0, 78_100, null, null),
            WeightAnalytics(listOf(entry(today, 78_100)), today).statistics,
        )
    }

    @Test
    fun weeksCrossYearAndComparisonCanIncreaseDecreaseOrStayEqual() {
        val monday = LocalDate.of(2024, 12, 30)
        for (difference in listOf(-300, 0, 300)) {
            val entries = listOf(
                entry(monday.minusDays(8), 77_000),
                entry(monday.minusWeeks(1), 78_000),
                entry(monday.minusDays(1), 78_200),
                entry(monday.plusDays(2), 78_100 + difference),
            )
            assertEquals(
                WeeklyWeightStatistics(1, 2, 78_100 + difference, 78_100, difference),
                WeightAnalytics(entries, monday.plusDays(3)).statistics,
            )
        }
    }

    @Test
    fun roundsExactMeansAndExactDifferenceIncludingNegativeHalf() {
        val monday = LocalDate.of(2025, 1, 6)
        val entries = listOf(entry(monday.minusDays(1), 78_100), entry(monday, 78_000), entry(monday.plusDays(1), 78_100))
        assertEquals(
            WeeklyWeightStatistics(2, 1, 78_100, 78_100, -100),
            WeightAnalytics(entries, monday.plusDays(3)).statistics,
        )
    }

    @Test fun sevenDaysIncludesBothBounds() = checkPeriod(WeightPeriod.WEEK, 7)
    @Test fun thirtyDaysIncludesBothBounds() = checkPeriod(WeightPeriod.MONTH, 30)
    @Test fun ninetyDaysIncludesBothBounds() = checkPeriod(WeightPeriod.QUARTER, 90)

    @Test
    fun allTimeReturnsMultipleYearsOfMeasurementsInOrderWithoutCopying() {
        val today = LocalDate.of(2024, 3, 1)
        val entries = (2_100L downTo 0L step 3L).map { entry(today.minusDays(it), 78_100) }
        assertSame(entries, measurementsForPeriod(entries, today, WeightPeriod.ALL))
        assertEquals(30, measurementsForPeriod(entries, today, WeightPeriod.QUARTER).size)
        assertEquals(3, measurementsForPeriod(entries, today, WeightPeriod.WEEK).size)
        assertSame(entries, measurementsForPeriod(entries, today, WeightPeriod.ALL))
    }

    @Test
    fun emptyAndSingleMeasurementStayEmptyOrSingle() {
        val today = LocalDate.of(2024, 3, 1)
        val one = entry(today.minusDays(1), 78_000)
        for (period in WeightPeriod.entries) {
            assertEquals(emptyList<WeightEntry>(), measurementsForPeriod(emptyList(), today, period))
            assertEquals(listOf(one), measurementsForPeriod(listOf(one), today, period))
        }
        assertNull(WeightAnalytics(emptyList(), today).statistics.differenceGrams)
        val empty = WeightAnalytics(emptyList(), today)
        assertNull(empty.initialGrams)
        assertNull(empty.latestGrams)
        assertNull(empty.changeGrams)
        assertEquals(emptyList<WeightWeek>(), empty.weeks(WeightPeriod.ALL))
        assertEquals(listOf(null, null), empty.weeks(WeightPeriod.WEEK).map { it.averageGrams })
        val single = WeightAnalytics(listOf(one), today)
        assertEquals(0, single.changeGrams)
        assertEquals(78_000.0, single.weeks(WeightPeriod.ALL).single().averageGrams)
    }

    @Test
    fun boundaryWeeksUseAllMeasurementsAcrossYearsAndKeepEmptyWeeks() {
        val today = LocalDate.of(2025, 1, 10)
        val monday = today.minusDays(4)
        val entries = listOf(
            entry(monday.minusWeeks(3), 80_500),
            entry(monday.minusWeeks(1), 78_500),
            entry(monday.minusDays(5), 78_200),
            entry(monday.minusDays(1), 78_400),
            entry(today, 78_200),
            entry(today.plusDays(2), 90_000),
        )
        val analytics = WeightAnalytics(entries, today)
        assertEquals(listOf(78_400, 78_200), analytics.measurements(WeightPeriod.WEEK).map { it.weightGrams })
        val weeks = analytics.weeks(WeightPeriod.WEEK)
        assertEquals(listOf(monday, LocalDate.of(2024, 12, 30)), weeks.map { it.monday })
        assertEquals(LocalDate.of(2025, 1, 5), weeks.last().sunday)
        assertEquals(listOf(1, 3), weeks.map { it.count })
        assertEquals(listOf(78_200, 78_400), weeks.map { it.displayAverageGrams })
        assertEquals(listOf(1, 3, 0, 1), analytics.weeks(WeightPeriod.ALL).map { it.count })
        assertNull(analytics.weeks(WeightPeriod.ALL)[2].averageGrams)
    }

    @Test
    fun fullHistorySummaryUsesCalendarOrderAndKeepsTheSign() {
        val today = LocalDate.of(2025, 1, 10)
        for (change in listOf(-2_300, 0, 2_300)) {
            val oldest = entry(today.minusYears(12), 80_500).copy(occurredAt = Instant.ofEpochSecond(100))
            val latest = entry(today, 80_500 + change)
            val analytics = WeightAnalytics(listOf(oldest, latest), today)
            assertEquals(80_500, analytics.initialGrams)
            assertEquals(80_500 + change, analytics.latestGrams)
            assertEquals(change, analytics.changeGrams)
            assertEquals(listOf(latest), analytics.measurements(WeightPeriod.WEEK))
        }
    }

    @Test
    fun decadesOfDailyMeasurementsProduceOnePointPerWeek() {
        val today = LocalDate.of(2025, 1, 5)
        val entries = (13_999L downTo 0L).map { entry(today.minusDays(it), 85_400) }
        val weeks = WeightAnalytics(entries, today).weeks(WeightPeriod.ALL)
        assertEquals(2_000, weeks.size)
        assertEquals(entries.size, weeks.sumOf { it.count })
        assertEquals(entries.first().measurementDate, weeks.last().monday)
        assertEquals(setOf(85_400), weeks.map { it.displayAverageGrams }.toSet())
    }

    private fun checkPeriod(period: WeightPeriod, days: Long) {
        val today = LocalDate.of(2024, 3, 1)
        val first = entry(today.minusDays(days - 1), 78_000)
        val last = entry(today, 78_800)
        val ordered = listOf(entry(first.measurementDate.minusDays(1), 78_400), first, last, entry(today.plusDays(1), 79_000))
        assertEquals(listOf(first, last), measurementsForPeriod(ordered, today, period))
    }

    private fun entry(date: LocalDate, grams: Int) =
        WeightEntry(date.toEpochDay(), grams, date, Instant.EPOCH)
}
