package com.example.daybalance.domain.statistics

import com.example.daybalance.domain.water.HistoricalWaterGoals
import com.example.daybalance.domain.water.isWaterGoalReached
import java.time.LocalDate
import kotlin.math.roundToInt

internal enum class HistoryPeriod(val days: Long?) {
    WEEK(7), MONTH(30), QUARTER(90), ALL(null);

    fun datesThrough(today: LocalDate): LongRange {
        val end = today.toEpochDay()
        val earliest = LocalDate.of(1, 1, 1).toEpochDay()
        return (days?.let { (end - it + 1).coerceAtLeast(earliest) } ?: earliest)..end
    }
}

data class DailyWaterTotal(val epochDay: Long, val totalMl: Long)

data class DailyFoodCount(val epochDay: Long, val main: Long, val snack: Long)

internal class WaterGoalSeries(
    private val startDay: Long,
    private val volumes: LongArray,
) {
    val maximum: Long = volumes.maxOrNull() ?: 0L
    val completedDays: Int = (0 until volumes.lastIndex).count { volumes[it] > 0L }

    fun goalOn(day: Long): Long? {
        val index = day - startDay
        return if (index in 0L until volumes.size.toLong()) volumes[index.toInt()].takeIf { it > 0 } else null
    }
}

internal data class WaterStatistics(
    val dates: LongRange,
    val totals: Map<Long, Long>,
    val goals: WaterGoalSeries,
    val totalMl: Long,
    val averageMl: Double?,
    val achievedDays: Int,
    val completedGoalDays: Int,
    val achievementPercent: Int?,
    val chartMaximum: Long,
)

internal fun waterStatistics(
    totals: List<DailyWaterTotal>,
    goals: HistoricalWaterGoals,
    range: LongRange,
    period: HistoryPeriod,
): WaterStatistics {
    val days = totals.filter { it.epochDay in range }.associate { it.epochDay to it.totalMl }
    val totalMl = days.values.fold(0L, Math::addExact)
    val dates = chartDates(range, period, days.keys.minOrNull(), goals.firstGoalDay)
    val firstGoal = maxOf(dates.first, goals.firstGoalDay ?: dates.last + 1)
    val series = WaterGoalSeries(
        firstGoal,
        LongArray((dates.last - firstGoal + 1).coerceAtLeast(0).toInt()) { index ->
            goals.goalOn(firstGoal + index) ?: 0L
        },
    )
    val achieved = days.count { (day, volume) ->
        day < range.last && series.goalOn(day)?.let { isWaterGoalReached(volume, it) } == true
    }
    val completed = series.completedDays
    val maximum = maxOf(days.values.maxOrNull() ?: 0L, series.maximum, 1L)
    return WaterStatistics(
        dates, days, series, totalMl,
        if (days.isEmpty()) null else totalMl.toDouble() / days.size,
        achieved, completed,
        if (completed > 0) (100.0 * achieved / completed).roundToInt() else null,
        maximum,
    )
}

internal data class FoodStatistics(
    val dates: LongRange,
    val counts: Map<Long, DailyFoodCount>,
    val main: Long,
    val snack: Long,
    val total: Long,
    val average: Double?,
    val chartMaximum: Long,
)

internal fun foodStatistics(
    counts: List<DailyFoodCount>,
    range: LongRange,
    period: HistoryPeriod,
): FoodStatistics {
    val days = counts.filter { it.epochDay in range }.associateBy(DailyFoodCount::epochDay)
    val main = days.values.sumOf(DailyFoodCount::main)
    val snack = days.values.sumOf(DailyFoodCount::snack)
    val total = main + snack
    return FoodStatistics(
        chartDates(range, period, days.keys.minOrNull()), days, main, snack, total,
        if (days.isEmpty()) null else total.toDouble() / days.size,
        days.values.maxOfOrNull { maxOf(it.main, it.snack) } ?: 1L,
    )
}

private fun chartDates(range: LongRange, period: HistoryPeriod, vararg firstDays: Long?): LongRange =
    if (period == HistoryPeriod.ALL) {
        (firstDays.filterNotNull().minOrNull()?.coerceIn(range) ?: range.last)..range.last
    } else {
        range
    }
