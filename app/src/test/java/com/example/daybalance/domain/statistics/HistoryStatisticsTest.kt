package com.example.daybalance.domain.statistics

import com.example.daybalance.domain.progression.ProgressionConfig
import com.example.daybalance.domain.water.DailyWaterGoal
import com.example.daybalance.domain.water.HistoricalWaterGoals
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class HistoryStatisticsTest {
    private val today = LocalDate.of(2024, 3, 1)
    private val end = today.toEpochDay()
    private val week = HistoryPeriod.WEEK.datesThrough(today)
    private val noGoals = HistoricalWaterGoals(emptyList(), emptyList())

    @Test
    fun waterCountsOnlyRecordedDaysForAverageAndOnlyCompletedGoalDaysForRate() {
        val goals = HistoricalWaterGoals(listOf(DailyWaterGoal(end - 4, 1_000), DailyWaterGoal(end - 1, 1_500)), emptyList())
        val result = waterStatistics(
            listOf(
                DailyWaterTotal(end - 7, 8_000), DailyWaterTotal(end - 6, 100),
                DailyWaterTotal(end - 4, 1_100), DailyWaterTotal(end - 1, 1_000),
                DailyWaterTotal(end, 1_700), DailyWaterTotal(end + 1, 9_000),
            ), goals, week, HistoryPeriod.WEEK,
        )
        assertEquals(3_900L, result.totalMl)
        assertEquals(975.0, result.averageMl!!, 0.001)
        assertEquals(4, result.totals.size)
        assertFalse(result.totals.containsKey(end - 3))
        assertEquals(1, result.achievedDays)
        assertEquals(4, result.completedGoalDays)
        assertEquals(25, result.achievementPercent)
        assertEquals(1_500L, result.goals.goalOn(end))
        assertNull(result.goals.goalOn(end - 6))
    }

    @Test
    fun waterWithoutGoalsIncludesObservationVolumesButHasNoRate() {
        val result = waterStatistics(listOf(DailyWaterTotal(end, 230)), noGoals, week, HistoryPeriod.WEEK)
        assertEquals(230L, result.totalMl)
        assertEquals(230.0, result.averageMl!!, 0.001)
        assertEquals(0, result.completedGoalDays)
        assertNull(result.achievementPercent)
    }

    @Test
    fun waterWithNoRecordsKeepsGoalFailuresWithoutInventingVolumes() {
        val goals = HistoricalWaterGoals(listOf(DailyWaterGoal(end - 3, 600)), emptyList())
        val result = waterStatistics(emptyList(), goals, week, HistoryPeriod.WEEK)
        assertEquals(0L, result.totalMl)
        assertNull(result.averageMl)
        assertEquals(emptyMap<Long, Long>(), result.totals)
        assertEquals(3, result.completedGoalDays)
        assertEquals(0, result.achievementPercent)
        assertEquals(600L, result.chartMaximum)
    }

    @Test
    fun goalFirstSetTodayDoesNotEnterCompletedStatistics() {
        val goals = HistoricalWaterGoals(listOf(DailyWaterGoal(end, 600)), emptyList())
        val result = waterStatistics(listOf(DailyWaterTotal(end, 700)), goals, week, HistoryPeriod.WEEK)
        assertEquals(0, result.achievedDays)
        assertEquals(0, result.completedGoalDays)
        assertNull(result.achievementPercent)
        assertEquals(600L, result.goals.goalOn(end))
    }

    @Test
    fun historicalSnapshotsWinAndMissingDatesUseTheirOwnProgression() {
        val goals = HistoricalWaterGoals(
            listOf(DailyWaterGoal(end - 8, 300), DailyWaterGoal(end - 2, 275), DailyWaterGoal(end, 100)),
            listOf(ProgressionConfig(end - 8, 300, 100, 1, 1_500), ProgressionConfig(end, 100, 0, 1, 100)),
        )
        val result = waterStatistics(listOf(DailyWaterTotal(end - 2, 280)), goals, week, HistoryPeriod.WEEK)
        assertEquals(1, result.achievedDays)
        assertEquals(6, result.completedGoalDays)
        assertEquals(17, result.achievementPercent)
        assertEquals(275L, result.goals.goalOn(end - 2))
        assertEquals(1_000L, result.goals.goalOn(end - 1))
        assertEquals(1_000L, result.chartMaximum)
        assertEquals(100L, result.goals.goalOn(end))
    }

    @Test
    fun foodKeepsSeparateSeriesAndAveragesOnlyDatesWithEvents() {
        val result = foodStatistics(
            listOf(DailyFoodCount(end - 6, 3, 2), DailyFoodCount(end, 0, 2), DailyFoodCount(end + 1, 8, 2)),
            week, HistoryPeriod.WEEK,
        )
        assertEquals(3L, result.main)
        assertEquals(4L, result.snack)
        assertEquals(7L, result.total)
        assertEquals(3.5, result.average!!, 0.001)
        assertEquals(3L, result.chartMaximum)
        assertEquals(2, result.counts.size)
        assertNull(result.counts[end - 1])
        assertEquals(week, result.dates)
    }

    @Test
    fun emptyPeriodsHaveNoAverageAndAllTimeStartsAtFirstAvailableDate() {
        val all = HistoryPeriod.ALL.datesThrough(today)
        val first = today.minusYears(70).toEpochDay()
        val result = foodStatistics(listOf(DailyFoodCount(first, 1, 0)), all, HistoryPeriod.ALL)
        assertEquals(first..end, result.dates)
        assertEquals(1, result.counts.size)
        val emptyFood = foodStatistics(emptyList(), all, HistoryPeriod.ALL)
        val emptyWater = waterStatistics(emptyList(), noGoals, all, HistoryPeriod.ALL)
        assertNull(emptyFood.average)
        assertNull(emptyWater.averageMl)
        assertNull(emptyWater.achievementPercent)
        assertEquals(end..end, emptyFood.dates)
    }

    @Test
    fun periodsAreInclusiveAcrossLeapDayMonthAndYear() {
        assertEquals(LocalDate.of(2024, 2, 24).toEpochDay()..end, week)
        assertEquals(LocalDate.of(2024, 2, 1).toEpochDay()..end, HistoryPeriod.MONTH.datesThrough(today))
        assertEquals(LocalDate.of(2023, 12, 3).toEpochDay()..end, HistoryPeriod.QUARTER.datesThrough(today))
        assertEquals(LocalDate.of(2024, 2, 25).toEpochDay()..end + 1, HistoryPeriod.WEEK.datesThrough(today.plusDays(1)))
    }

    @Test
    fun waterAllTimeIncludesOldGoalDaysAndCountsTodayAfterMidnight() {
        val first = today.minusYears(70).toEpochDay()
        val goals = HistoricalWaterGoals(listOf(DailyWaterGoal(first, 600)), emptyList())
        val totals = listOf(DailyWaterTotal(end, 700))
        val period = HistoryPeriod.ALL
        val before = waterStatistics(totals, goals, period.datesThrough(today), period)
        val after = waterStatistics(totals, goals, period.datesThrough(today.plusDays(1)), period)

        assertEquals(first..end, before.dates)
        assertEquals(0, before.achievedDays)
        assertEquals(1, after.achievedDays)
        assertEquals(before.completedGoalDays + 1, after.completedGoalDays)
        assertEquals(1, after.totals.size)
    }
}
