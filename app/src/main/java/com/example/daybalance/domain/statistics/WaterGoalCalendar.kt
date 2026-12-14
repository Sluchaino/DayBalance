package com.example.daybalance.domain.statistics

import com.example.daybalance.domain.water.HistoricalWaterGoals
import com.example.daybalance.domain.water.isWaterGoalReached
import java.time.LocalDate
import java.time.YearMonth

internal enum class WaterGoalDayStatus { ACHIEVED, MISSED, TODAY, NO_GOAL }

internal data class WaterGoalCalendarDay(
    val date: LocalDate,
    val status: WaterGoalDayStatus?,
) {
    val canOpen: Boolean get() = status != null
}

internal data class WaterGoalCalendar(
    val month: YearMonth,
    val today: LocalDate,
    val weeks: List<List<WaterGoalCalendarDay?>>,
) {
    val previousMonth: YearMonth? get() = month.takeIf { it > firstCalendarMonth }?.minusMonths(1)
    val nextMonth: YearMonth? get() = month.takeIf { it < YearMonth.from(today) }?.plusMonths(1)
}

internal val firstCalendarMonth: YearMonth = YearMonth.of(1, 1)

internal fun waterGoalCalendar(
    month: YearMonth,
    today: LocalDate,
    totals: List<DailyWaterTotal>,
    goals: HistoricalWaterGoals,
): WaterGoalCalendar {
    val volumes = totals.associate { it.epochDay to it.totalMl }
    val offset = month.atDay(1).dayOfWeek.value - 1
    val days = month.lengthOfMonth()
    val weeks = List((offset + days + 6) / 7) { week ->
        List(7) dayCell@{ weekday ->
            val number = week * 7 + weekday - offset + 1
            if (number !in 1..days) return@dayCell null
            val date = month.atDay(number)
            WaterGoalCalendarDay(date, waterGoalDayStatus(date, today, volumes, goals))
        }
    }
    return WaterGoalCalendar(month, today, weeks)
}

private fun waterGoalDayStatus(
    date: LocalDate,
    today: LocalDate,
    volumes: Map<Long, Long>,
    goals: HistoricalWaterGoals,
): WaterGoalDayStatus? {
    if (date > today) return null
    val day = date.toEpochDay()
    val goal = goals.goalOn(day) ?: return WaterGoalDayStatus.NO_GOAL
    return when {
        isWaterGoalReached(volumes[day] ?: 0L, goal) -> WaterGoalDayStatus.ACHIEVED
        date == today -> WaterGoalDayStatus.TODAY
        else -> WaterGoalDayStatus.MISSED
    }
}
