package com.example.daybalance.domain.water

import com.example.daybalance.domain.progression.ProgressionConfig
import com.example.daybalance.domain.progression.calculateProgressionGoalForDate

internal class HistoricalWaterGoals(
    goals: List<DailyWaterGoal>,
    configs: List<ProgressionConfig>,
) {
    private val goals = goals.sortedBy(DailyWaterGoal::effectiveDateEpochDay)
    private val configs = configs.sortedBy(ProgressionConfig::effectiveFromEpochDay)

    val firstGoalDay: Long? = listOfNotNull(
        this.goals.firstOrNull()?.effectiveDateEpochDay,
        this.configs.firstOrNull()?.effectiveFromEpochDay,
    ).minOrNull()

    fun goalOn(day: Long): Long? {
        val goal = goals.effectiveOn(day, DailyWaterGoal::effectiveDateEpochDay)
        return historicalWaterGoalMl(day, goal) {
            configs.effectiveOn(day, ProgressionConfig::effectiveFromEpochDay)
        }
    }
}

internal inline fun historicalWaterGoalMl(
    day: Long,
    goal: DailyWaterGoal?,
    configOnDay: () -> ProgressionConfig?,
): Long? {
    val savedMl = goal?.goalMl?.takeIf { it in MIN_DAILY_WATER_GOAL_ML..MAX_DAILY_WATER_GOAL_ML }
    if (goal?.effectiveDateEpochDay == day) return savedMl

    val config = configOnDay()
    if (config != null) {
        return config.takeIf(ProgressionConfig::isValid)?.let { calculateProgressionGoalForDate(it, day) }
    }

    // Before progression was introduced, only goal changes were stored.
    return savedMl
}

private fun <T> List<T>.effectiveOn(day: Long, date: (T) -> Long): T? {
    val index = binarySearch { date(it).compareTo(day) }
    return getOrNull(if (index >= 0) index else -index - 2)
}
