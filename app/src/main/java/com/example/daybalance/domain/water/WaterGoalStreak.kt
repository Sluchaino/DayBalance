package com.example.daybalance.domain.water

import com.example.daybalance.domain.model.WaterEntry

data class WaterGoalStreak(
    val currentDays: Long = 0,
    val bestDays: Long = 0,
)

internal fun calculateWaterGoalStreak(
    previousEntries: List<WaterEntry>,
    goals: HistoricalWaterGoals,
    todayEpochDay: Long,
    todayTotalMl: Long,
): WaterGoalStreak {
    val firstGoalDay = goals.firstGoalDay ?: return WaterGoalStreak()
    val totalsByDay = sortedMapOf(todayEpochDay to todayTotalMl)
    for (entry in previousEntries) {
        val day = entry.accountingEpochDay
        if (day >= firstGoalDay && day < todayEpochDay && entry.totalVolumeMl > 0) {
            val total = totalsByDay[day] ?: 0L
            // Once the maximum possible goal is reached, additional water cannot change the result.
            totalsByDay[day] = total + entry.totalVolumeMl.coerceAtMost(MAX_DAILY_WATER_GOAL_ML - total)
        }
    }

    var lastCompletedDay: Long? = null
    var streak = 0L
    var best = 0L
    for ((day, total) in totalsByDay) {
        if (day < firstGoalDay) continue
        val goalMl = goals.goalOn(day) ?: continue
        if (isWaterGoalReached(total, goalMl)) {
            streak = if (lastCompletedDay == day - 1) streak + 1 else 1
            best = maxOf(best, streak)
            lastCompletedDay = day
        }
    }

    val current = if (lastCompletedDay == todayEpochDay || lastCompletedDay == todayEpochDay - 1) {
        streak
    } else {
        0L
    }
    return WaterGoalStreak(currentDays = current, bestDays = best)
}
