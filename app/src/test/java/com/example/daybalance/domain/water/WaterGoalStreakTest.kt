package com.example.daybalance.domain.water

import com.example.daybalance.domain.model.WaterEntry
import com.example.daybalance.domain.model.WaterInputType
import com.example.daybalance.domain.progression.ProgressionConfig
import com.example.daybalance.domain.time.dayRangeFor
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class WaterGoalStreakTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val today = LocalDate.of(2026, 1, 2)

    @Test
    fun exactAndAboveGoalCountAcrossMonthAndYear() {
        val entries = listOf(entry(-2, 400), entry(-2, 600), entry(-1, 1_001))

        assertEquals(WaterGoalStreak(3, 3), calculate(entries, todayTotalMl = 1_000))
    }

    @Test
    fun oneMilliliterShortTodayKeepsYesterdaysStreakUntilRollover() {
        val entries = listOf(entry(-2, 1_000), entry(-1, 1_000))

        assertEquals(WaterGoalStreak(2, 2), calculate(entries, todayTotalMl = 999))
        assertEquals(
            WaterGoalStreak(0, 2),
            calculate(entries + entry(0, 999), date = today.plusDays(1)),
        )
    }

    @Test
    fun missedDatesBreakTheCurrentStreakButKeepTheLongestOne() {
        val entries = listOf(entry(-6, 1_000), entry(-5, 1_000), entry(-4, 1_000), entry(-2, 1_000))

        assertEquals(WaterGoalStreak(0, 3), calculate(entries))
        assertEquals(WaterGoalStreak(1, 3), calculate(entries, todayTotalMl = 1_000))
    }

    @Test
    fun comparesEachDateWithItsSavedGoalAndIgnoresFutureChanges() {
        val entries = listOf(entry(-3, 800), entry(-2, 800), entry(-1, 1_000))
        val goals = listOf(goal(-3, 800), goal(-2, 800), goal(-1, 1_000), goal(0, 1_200), goal(1, 1_500))

        assertEquals(WaterGoalStreak(3, 3), calculate(entries, goals, 1_199))
        assertEquals(WaterGoalStreak(4, 4), calculate(entries, goals, 1_200))
    }

    @Test
    fun waterBeforeFirstGoalDoesNotCount() {
        val entries = listOf(entry(-2, 5_000), entry(-1, 5_000))

        assertEquals(WaterGoalStreak(), calculate(entries, emptyList(), 5_000))
        assertEquals(WaterGoalStreak(), calculate(entries, listOf(goal(1, 1_000)), 5_000))
        assertEquals(WaterGoalStreak(1, 1), calculate(entries, listOf(goal(0, 1_000)), 5_000))
    }

    @Test
    fun shortAndLongDstDaysCountOnceUsingLocalMidnightBoundaries() {
        val transitionDays = listOf(LocalDate.of(2026, 3, 29), LocalDate.of(2026, 10, 25))
        for (transitionDay in transitionDays) {
            val range = dayRangeFor(transitionDay, zone)
            val entries = listOf(
                entryAt(range.startMillis - 1, 1_000),
                entryAt(range.startMillis, 500),
                entryAt(range.endMillisExclusive - 1, 500),
            )
            assertEquals(
                WaterGoalStreak(3, 3),
                calculate(entries, todayTotalMl = 1_000, date = transitionDay.plusDays(1)),
            )
        }
    }

    @Test
    fun largeHistoricalTotalsDoNotOverflow() {
        val entries = listOf(entry(-1, Long.MAX_VALUE), entry(-1, 1))
        assertEquals(WaterGoalStreak(1, 1), calculate(entries, listOf(goal(-1, MAX_DAILY_WATER_GOAL_ML))))
    }

    @Test
    fun missingSnapshotUsesThe750MlStepForHistoricalAndCurrentDays() {
        val goals = listOf(goal(-2, 500))
        val configs = listOf(progression(-2, 500, 250))
        val amounts = listOf(600L to 1L, 749L to 1L, 750L to 2L, 900L to 2L)
        for ((amount, days) in amounts) {
            val firstEntry = entry(-2, 500)
            assertEquals("$amount мл в завершённый день", WaterGoalStreak(if (days == 1L) 0 else days, days), calculate(
                listOf(firstEntry, entry(-1, amount)), goals, configs = configs,
            ))
            assertEquals("$amount мл в текущий день", WaterGoalStreak(days, days), calculate(
                listOf(firstEntry), goals, amount, date = today.minusDays(1), configs = configs,
            ))
        }
    }

    @Test
    fun gapBetweenSnapshotsUsesItsOwnConfigurationAndExactSnapshotsTakePriority() {
        val goals = listOf(goal(-2, 600), goal(0, 400))
        val configs = listOf(progression(-2, 650, 100), progression(0, 1_200, 0))
        val entries = listOf(entry(-2, 600), entry(-1, 749))

        assertEquals(WaterGoalStreak(1, 1), calculate(entries, goals, 400, configs = configs))
        assertEquals(WaterGoalStreak(3, 3), calculate(entries + entry(-1, 1), goals, 400, configs = configs))
    }

    @Test
    fun missingSnapshotOnNewConfigurationsEffectiveDateUsesItsBaseGoal() {
        val goals = listOf(goal(-2, 500))
        val configs = listOf(progression(-2, 500, 100), progression(-1, 750, 0), progression(1, 400, 0))
        val firstEntry = entry(-2, 500)

        assertEquals(WaterGoalStreak(0, 1), calculate(listOf(firstEntry, entry(-1, 600)), goals, configs = configs))
        assertEquals(WaterGoalStreak(2, 2), calculate(listOf(firstEntry, entry(-1, 750)), goals, configs = configs))
    }

    @Test
    fun invalidHistoricalConfigurationLeavesDayUnresolvedAndBreaksTheSeries() {
        val goals = listOf(goal(-4, 500))
        val configs = listOf(progression(-4, 500, 0), progression(-1, 750, 0).copy(periodDays = 0))
        val entries = listOf(entry(-4, 500), entry(-3, 500), entry(-2, 500), entry(-1, 10_000))

        assertEquals(WaterGoalStreak(0, 3), calculate(entries, goals, 10_000, configs = configs))
    }

    @Test
    fun zeroSnapshotOrUnavailableGoalNeverCountsEvenWithRecordedWater() {
        val entries = listOf(entry(-1, 10_000))

        assertEquals(WaterGoalStreak(), calculate(entries, listOf(goal(-1, 0)), 10_000))
        assertEquals(WaterGoalStreak(), calculate(entries, emptyList(), 10_000))
    }

    @Test
    fun configurationAloneRecoversFirstGoalDayButExcludesObservationDays() {
        val configs = listOf(progression(-1, 750, 0))
        val entries = listOf(entry(-3, 1_000), entry(-2, 1_000), entry(-1, 750))

        assertEquals(WaterGoalStreak(2, 2), calculate(entries, emptyList(), 750, configs = configs))
    }

    @Test
    fun sparseLegacyGoalChangesRemainEffectiveUpToTheFirstConfiguration() {
        val goals = listOf(goal(-6, 500), goal(-3, 750))
        val configs = listOf(progression(-1, 900, 0))
        val entries = listOf(
            entry(-7, 1_000), entry(-6, 500), entry(-5, 500), entry(-4, 500),
            entry(-3, 750), entry(-2, 750), entry(-1, 750),
        )

        assertEquals(WaterGoalStreak(0, 5), calculate(entries, goals, 750, configs = configs))
        assertEquals(WaterGoalStreak(1, 5), calculate(entries, goals, 900, configs = configs))
    }

    private fun calculate(
        entries: List<WaterEntry>,
        goals: List<DailyWaterGoal> = listOf(goal(-10, 1_000)),
        todayTotalMl: Long = 0,
        date: LocalDate = today,
        configs: List<ProgressionConfig> = emptyList(),
    ): WaterGoalStreak =
        calculateWaterGoalStreak(entries, HistoricalWaterGoals(goals, configs), date.toEpochDay(), todayTotalMl)

    private fun goal(dayOffset: Long, ml: Long): DailyWaterGoal =
        DailyWaterGoal(today.plusDays(dayOffset).toEpochDay(), ml)

    private fun progression(dayOffset: Long, baseMl: Long, stepMl: Long): ProgressionConfig =
        ProgressionConfig(today.plusDays(dayOffset).toEpochDay(), baseMl, stepMl, 1, 2_000)

    private fun entry(dayOffset: Long, ml: Long): WaterEntry =
        entryAt(dayRangeFor(today.plusDays(dayOffset), zone).startMillis, ml)

    private fun entryAt(millis: Long, ml: Long): WaterEntry =
        WaterEntry(
            id = 0,
            inputType = WaterInputType.ML,
            quantity = ml,
            unitVolumeMl = 1,
            totalVolumeMl = ml,
            occurredAt = millis,
            createdAt = millis,
            zoneId = zone.id,
            accountingEpochDay = java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().toEpochDay(),
        )
}
