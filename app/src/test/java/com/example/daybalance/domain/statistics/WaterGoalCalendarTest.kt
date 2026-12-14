package com.example.daybalance.domain.statistics

import com.example.daybalance.domain.progression.ProgressionConfig
import com.example.daybalance.domain.water.DailyWaterGoal
import com.example.daybalance.domain.water.HistoricalWaterGoals
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class WaterGoalCalendarTest {
    private val month = YearMonth.of(2026, 11)
    private val today = month.atDay(15)
    private val past = today.minusDays(1)
    private val currentGoal = DailyWaterGoal(today.toEpochDay(), 1_000)
    private val pastGoal = DailyWaterGoal(past.toEpochDay(), 500)

    @Test fun exactGoalIsAchieved() =
        assertEquals(WaterGoalDayStatus.ACHIEVED, status(past, 500))

    @Test fun exceedingGoalIsAchieved() =
        assertEquals(WaterGoalDayStatus.ACHIEVED, status(past, 700))

    @Test fun oneMilliliterShortIsMissed() =
        assertEquals(WaterGoalDayStatus.MISSED, status(past, 499))

    @Test fun completedDayWithoutEntriesIsMissed() =
        assertEquals(WaterGoalDayStatus.MISSED, status(past))

    @Test fun openDayBelowGoalIsToday() =
        assertEquals(WaterGoalDayStatus.TODAY, status(today, 999))

    @Test fun openDayAtItsGoalIsAchieved() =
        assertEquals(WaterGoalDayStatus.ACHIEVED, status(today, 1_000))

    @Test fun noGoalIsNotMissedEvenToday() =
        assertEquals(WaterGoalDayStatus.NO_GOAL, status(today, goals = emptyList()))

    @Test fun entriesBeforeFirstGoalRemainObservationDays() {
        for (day in listOf(past.minusDays(2), past.minusDays(1), past)) {
            assertEquals(WaterGoalDayStatus.NO_GOAL, status(day, 1_200, listOf(currentGoal)))
        }
    }

    @Test fun historicalSnapshotWinsOverLaterGoalAndEffectiveProgression() {
        val config = ProgressionConfig(past.toEpochDay(), 900, 0, 1, 900)
        assertEquals(WaterGoalDayStatus.ACHIEVED, status(past, 500, configs = listOf(config)))
    }

    @Test fun changedProgressionTakesEffectOnItsOwnDay() {
        val old = ProgressionConfig(past.minusDays(2).toEpochDay(), 500, 100, 1, 1_500)
        val replacement = ProgressionConfig(today.toEpochDay(), 1_200, 0, 1, 1_200)
        val configs = listOf(old, replacement)
        assertEquals(WaterGoalDayStatus.ACHIEVED, status(past, 700, emptyList(), configs))
        assertEquals(WaterGoalDayStatus.TODAY, status(today, 700, emptyList(), configs))
    }

    @Test fun missingSnapshotUsesProgressionOrLegacyEffectiveGoal() {
        val first = DailyWaterGoal(past.minusDays(1).toEpochDay(), 500)
        val config = ProgressionConfig(first.effectiveDateEpochDay, 500, 250, 1, 1_500)
        assertEquals(WaterGoalDayStatus.MISSED, status(past, 500, listOf(first), listOf(config)))
        assertEquals(WaterGoalDayStatus.ACHIEVED, status(past, 750, listOf(first), listOf(config)))
        assertEquals(WaterGoalDayStatus.ACHIEVED, status(past, 500, listOf(first)))
    }

    @Test fun invalidHistoricalConfigCannotFallBackToAnUnrelatedGoal() {
        val legacy = DailyWaterGoal(past.minusDays(2).toEpochDay(), 500)
        val invalid = ProgressionConfig(past.minusDays(1).toEpochDay(), 700, 100, 0, 1_500)
        assertEquals(WaterGoalDayStatus.NO_GOAL, status(past, 1_000, listOf(legacy), listOf(invalid)))
        assertEquals(WaterGoalDayStatus.NO_GOAL, status(past, 1_000, listOf(pastGoal.copy(goalMl = 0))))
    }

    @Test fun weekdaysOccupyMondayToSundayColumns() {
        for (week in calendar(month).weeks) {
            assertEquals(7, week.size)
            week.forEachIndexed { index, day ->
                day?.let { assertEquals(DayOfWeek.of(index + 1), it.date.dayOfWeek) }
            }
        }
    }

    @Test fun mondayStartHasNoLeadingBlank() =
        assertEquals(1, calendar(YearMonth.of(2026, 6)).weeks.first().first()?.date?.dayOfMonth)

    @Test fun sundayStartHasSixLeadingBlanksAndSixWeeks() {
        val weeks = calendar(month).weeks
        assertEquals(List(6) { null }, weeks.first().take(6))
        assertEquals(1, weeks.first().last()?.date?.dayOfMonth)
        assertEquals(6, weeks.size)
        assertEquals(30, weeks.last().first()?.date?.dayOfMonth)
    }

    @Test fun ordinaryFebruaryHas28SelectableDatesBeforeToday() =
        assertEquals(28, calendar(YearMonth.of(2025, 2)).weeks.flatten().filterNotNull().count { it.canOpen })

    @Test fun leapFebruaryHas29Dates() =
        assertEquals(29, calendar(YearMonth.of(2024, 2)).weeks.flatten().filterNotNull().size)

    @Test fun navigationCrossesYearBoundaryBothWays() {
        val january = YearMonth.of(2026, 1)
        val december = YearMonth.of(2025, 12)
        assertEquals(december, calendar(january).previousMonth)
        assertEquals(january, calendar(december).nextMonth)
    }

    @Test fun nextMonthCanReachCurrentMonth() =
        assertEquals(month, calendar(month.minusMonths(1)).nextMonth)

    @Test fun futureDatesCannotBeOpenedEvenWithGoalAndEntries() {
        val tomorrow = today.plusDays(1)
        val data = waterGoalCalendar(
            month, today, listOf(DailyWaterTotal(tomorrow.toEpochDay(), 2_000)),
            HistoricalWaterGoals(listOf(currentGoal), emptyList()),
        )
        assertFalse(data.day(tomorrow).canOpen)
        assertNull(data.day(tomorrow).status)
    }

    @Test fun previousMonthIsAvailableAndOldMonthsShowNoAchievements() {
        assertEquals(month.minusMonths(1), calendar(month).previousMonth)
        val old = YearMonth.of(2020, 1)
        val empty = waterGoalCalendar(old, today, emptyList(), HistoricalWaterGoals(listOf(currentGoal), emptyList()))
        assertEquals(setOf(WaterGoalDayStatus.NO_GOAL), empty.weeks.flatten().filterNotNull().map { it.status }.toSet())
    }

    @Test fun currentMonthHasNoNextMonth() {
        assertNull(calendar(month).nextMonth)
        assertNull(calendar(firstCalendarMonth).previousMonth)
    }

    private fun status(
        day: LocalDate,
        volume: Long? = null,
        goals: List<DailyWaterGoal> = listOf(pastGoal, currentGoal),
        configs: List<ProgressionConfig> = emptyList(),
    ) = waterGoalCalendar(
        month, today, listOfNotNull(volume?.let { DailyWaterTotal(day.toEpochDay(), it) }),
        HistoricalWaterGoals(goals, configs),
    ).day(day).status

    private fun calendar(month: YearMonth) =
        waterGoalCalendar(month, today, emptyList(), HistoricalWaterGoals(emptyList(), emptyList()))

    private fun WaterGoalCalendar.day(date: LocalDate) = weeks.flatten().filterNotNull().single { it.date == date }
}
