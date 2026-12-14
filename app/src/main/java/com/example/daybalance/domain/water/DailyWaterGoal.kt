package com.example.daybalance.domain.water

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Maximum daily water goal. It matches the maximum stored water amount so that a
 * goal can always be displayed and compared with totals without overflowing.
 */
const val MIN_DAILY_WATER_GOAL_ML: Long = 1L
const val MAX_DAILY_WATER_GOAL_ML: Long = MAX_WATER_ENTRY_ML

/**
 * A confirmed daily goal that is effective from [effectiveDateEpochDay].
 *
 * Only changes are stored. The goal for a date is the latest row whose effective
 * date is not later than that date, so earlier goals stay untouched.
 */
data class DailyWaterGoal(
    val effectiveDateEpochDay: Long,
    val goalMl: Long,
)

/**
 * Result of setting a daily goal. [appliedImmediately] is true only when the user
 * had no goal yet, otherwise the change starts on the following calendar day.
 */
data class DailyGoalChange(
    val effectiveDateEpochDay: Long,
    val goalMl: Long,
    val appliedImmediately: Boolean,
)

sealed interface DailyWaterGoalValidation {
    /** The field is empty and no goal has been set yet. */
    data object Unset : DailyWaterGoalValidation

    data class Valid(val goalMl: Long) : DailyWaterGoalValidation

    data class Invalid(val error: WaterInputError) : DailyWaterGoalValidation
}

/**
 * Validates the daily goal field. An empty field is allowed only while no goal
 * exists; an existing goal cannot be cleared by accident.
 */
fun validateDailyWaterGoalInput(
    input: String,
    hasExistingGoal: Boolean,
    maxMl: Long = MAX_DAILY_WATER_GOAL_ML,
): DailyWaterGoalValidation {
    if (input.isBlank()) {
        return if (hasExistingGoal) {
            DailyWaterGoalValidation.Invalid(WaterInputError.EMPTY)
        } else {
            DailyWaterGoalValidation.Unset
        }
    }

    return when (val validation = validateWaterAmountMl(input, maxMl)) {
        is WaterAmountValidation.Invalid ->
            DailyWaterGoalValidation.Invalid(validation.error)

        is WaterAmountValidation.Valid ->
            DailyWaterGoalValidation.Valid(validation.milliliters)
    }
}

/**
 * Calculated representation of today's water progress. It is absent while no
 * positive goal exists, so the UI never shows a fake percentage or divides by zero.
 */
data class WaterGoalProgress(
    val consumedMl: Long,
    val goalMl: Long,
    /** Actual, uncapped percentage. It may be greater than 100. */
    val percentage: Long,
    val remainingMl: Long,
    /** Value for a progress bar, always in 0..1. */
    val indicatorProgress: Float,
    val isGoalReached: Boolean,
)

internal fun isWaterGoalReached(consumedMl: Long, goalMl: Long): Boolean = consumedMl >= goalMl

fun calculateWaterGoalProgress(
    consumedMl: Long,
    goalMl: Long?,
): WaterGoalProgress? {
    if (goalMl == null || goalMl <= 0L) {
        return null
    }

    val consumed = consumedMl.coerceAtLeast(0L)
    val percentage = BigDecimal.valueOf(consumed)
        .multiply(BigDecimal.valueOf(100))
        .divide(BigDecimal.valueOf(goalMl), 0, RoundingMode.DOWN)
        .coerceAtMost(BigDecimal.valueOf(Long.MAX_VALUE))
        .toLong()
    val ratio = (consumed.toDouble() / goalMl.toDouble()).coerceIn(0.0, 1.0)
    val goalReached = isWaterGoalReached(consumed, goalMl)

    return WaterGoalProgress(
        consumedMl = consumed,
        goalMl = goalMl,
        percentage = percentage,
        remainingMl = if (goalReached) 0L else goalMl - consumed,
        indicatorProgress = ratio.toFloat(),
        isGoalReached = goalReached,
    )
}
