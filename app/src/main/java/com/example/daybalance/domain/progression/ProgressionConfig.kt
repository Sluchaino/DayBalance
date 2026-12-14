package com.example.daybalance.domain.progression

import com.example.daybalance.domain.water.MAX_DAILY_WATER_GOAL_ML
import java.math.BigInteger

const val DEFAULT_PROGRESSION_STEP_ML: Long = 250L
const val DEFAULT_PROGRESSION_PERIOD_DAYS: Int = 7
const val DEFAULT_PROGRESSION_MAX_GOAL_ML: Long = 2_000L

/**
 * Fixed daily-goal progression settings that are effective from a concrete
 * accounting day. A new configuration starts a new progression period, so the
 * day index is always counted from [effectiveFromEpochDay].
 */
data class ProgressionConfig(
    val effectiveFromEpochDay: Long,
    val baseGoalMl: Long,
    val stepMl: Long,
    val periodDays: Int,
    val maxGoalMl: Long,
) {
    fun isValid(): Boolean =
        baseGoalMl in 1..MAX_DAILY_WATER_GOAL_ML &&
            stepMl in 0..MAX_DAILY_WATER_GOAL_ML &&
            periodDays > 0 &&
            maxGoalMl in baseGoalMl..MAX_DAILY_WATER_GOAL_ML
}

/**
 * The default maximum cannot be lower than the user's first goal. Otherwise a
 * valid initial goal above 2000 ml would create an invalid progression.
 */
fun defaultProgressionMaxGoalMl(baseGoalMl: Long): Long {
    require(baseGoalMl in 1..MAX_DAILY_WATER_GOAL_ML) {
        "Base daily goal must be between 1 and $MAX_DAILY_WATER_GOAL_ML ml"
    }
    return maxOf(DEFAULT_PROGRESSION_MAX_GOAL_ML, baseGoalMl)
}

fun defaultProgressionConfig(
    effectiveFromEpochDay: Long,
    baseGoalMl: Long,
): ProgressionConfig = ProgressionConfig(
    effectiveFromEpochDay = effectiveFromEpochDay,
    baseGoalMl = baseGoalMl,
    stepMl = DEFAULT_PROGRESSION_STEP_ML,
    periodDays = DEFAULT_PROGRESSION_PERIOD_DAYS,
    maxGoalMl = defaultProgressionMaxGoalMl(baseGoalMl),
)

/**
 * Goal = min(MaxGoal, BaseGoal + Step * floor(DayIndex / PeriodDays)).
 *
 * BigInteger prevents multiplication/addition overflow for pathological but
 * still valid stored values. The result is always capped by MaxGoal.
 */
fun calculateProgressionGoalMl(
    config: ProgressionConfig,
    dayIndex: Long,
): Long {
    require(config.isValid()) { "Invalid progression config" }
    require(dayIndex >= 0L) { "Day index must not be negative" }

    val completedPeriods = BigInteger.valueOf(dayIndex)
        .divide(BigInteger.valueOf(config.periodDays.toLong()))
    val increase = BigInteger.valueOf(config.stepMl).multiply(completedPeriods)
    return BigInteger.valueOf(config.baseGoalMl)
        .add(increase)
        .min(BigInteger.valueOf(config.maxGoalMl))
        .toLong()
}

fun calculateProgressionGoalForDate(
    config: ProgressionConfig,
    epochDay: Long,
): Long {
    val dayIndex = if (epochDay <= config.effectiveFromEpochDay) {
        0L
    } else {
        epochDay - config.effectiveFromEpochDay
    }
    return calculateProgressionGoalMl(config, dayIndex)
}

/**
 * Date when the next fixed progression step starts. It is absent when the step
 * is zero or the current goal has already reached the maximum.
 *
 * A pending configuration (effective in the future) is supported: its first
 * increase is calculated from its own effective date.
 */
fun nextProgressionIncreaseEpochDay(
    config: ProgressionConfig,
    todayEpochDay: Long,
): Long? {
    if (!config.isValid() || config.stepMl == 0L) {
        return null
    }
    val currentGoal = calculateProgressionGoalForDate(config, todayEpochDay)
    if (currentGoal >= config.maxGoalMl) {
        return null
    }

    val dayIndex = if (todayEpochDay <= config.effectiveFromEpochDay) {
        0L
    } else {
        todayEpochDay - config.effectiveFromEpochDay
    }
    val completedPeriods = dayIndex / config.periodDays.toLong()
    return try {
        val nextPeriod = Math.addExact(completedPeriods, 1L)
        val daysToAdd = Math.multiplyExact(nextPeriod, config.periodDays.toLong())
        Math.addExact(config.effectiveFromEpochDay, daysToAdd)
    } catch (_: ArithmeticException) {
        null
    }
}

enum class ProgressionInputError {
    EMPTY,
    NOT_A_NUMBER,
    NOT_INTEGER,
    NEGATIVE,
    NOT_POSITIVE,
    TOO_LARGE,
    MAX_LESS_THAN_BASE,
}

sealed interface ProgressionValueValidation {
    data class Valid(val value: Long) : ProgressionValueValidation

    data class Invalid(val error: ProgressionInputError) : ProgressionValueValidation
}

/** Step may be zero, but it must be a non-negative whole number. */
fun validateProgressionStepInput(input: String): ProgressionValueValidation =
    validateNonNegativeLong(input, maxValue = MAX_DAILY_WATER_GOAL_ML)

/** Period must be a positive whole number of days. */
fun validateProgressionPeriodInput(input: String): ProgressionValueValidation {
    val value = input.trim()
    if (value.isEmpty()) {
        return ProgressionValueValidation.Invalid(ProgressionInputError.EMPTY)
    }
    if (value.startsWith('-')) {
        return ProgressionValueValidation.Invalid(ProgressionInputError.NOT_POSITIVE)
    }
    if (value.any { it == '.' || it == ',' }) {
        return ProgressionValueValidation.Invalid(ProgressionInputError.NOT_INTEGER)
    }
    if (!value.all { it in '0'..'9' }) {
        return ProgressionValueValidation.Invalid(ProgressionInputError.NOT_A_NUMBER)
    }

    val days = value.toLongOrNull()
        ?: return ProgressionValueValidation.Invalid(ProgressionInputError.TOO_LARGE)
    if (days <= 0L) {
        return ProgressionValueValidation.Invalid(ProgressionInputError.NOT_POSITIVE)
    }
    if (days > Int.MAX_VALUE.toLong()) {
        return ProgressionValueValidation.Invalid(ProgressionInputError.TOO_LARGE)
    }
    return ProgressionValueValidation.Valid(days)
}

/** Maximum goal must be a positive amount and cannot be below the base goal. */
fun validateProgressionMaxGoalInput(
    input: String,
    baseGoalMl: Long,
): ProgressionValueValidation {
    val value = input.trim()
    if (value.isEmpty()) {
        return ProgressionValueValidation.Invalid(ProgressionInputError.EMPTY)
    }
    if (value.startsWith('-')) {
        return ProgressionValueValidation.Invalid(ProgressionInputError.NOT_POSITIVE)
    }
    if (value.any { it == '.' || it == ',' }) {
        return ProgressionValueValidation.Invalid(ProgressionInputError.NOT_INTEGER)
    }
    if (!value.all { it in '0'..'9' }) {
        return ProgressionValueValidation.Invalid(ProgressionInputError.NOT_A_NUMBER)
    }

    val milliliters = value.toLongOrNull()
        ?: return ProgressionValueValidation.Invalid(ProgressionInputError.TOO_LARGE)
    if (milliliters <= 0L) {
        return ProgressionValueValidation.Invalid(ProgressionInputError.NOT_POSITIVE)
    }
    if (milliliters > MAX_DAILY_WATER_GOAL_ML) {
        return ProgressionValueValidation.Invalid(ProgressionInputError.TOO_LARGE)
    }
    if (milliliters < baseGoalMl) {
        return ProgressionValueValidation.Invalid(ProgressionInputError.MAX_LESS_THAN_BASE)
    }
    return ProgressionValueValidation.Valid(milliliters)
}

private fun validateNonNegativeLong(
    input: String,
    maxValue: Long,
): ProgressionValueValidation {
    val value = input.trim()
    if (value.isEmpty()) {
        return ProgressionValueValidation.Invalid(ProgressionInputError.EMPTY)
    }
    if (value.startsWith('-')) {
        return ProgressionValueValidation.Invalid(ProgressionInputError.NEGATIVE)
    }
    if (value.any { it == '.' || it == ',' }) {
        return ProgressionValueValidation.Invalid(ProgressionInputError.NOT_INTEGER)
    }
    if (!value.all { it in '0'..'9' }) {
        return ProgressionValueValidation.Invalid(ProgressionInputError.NOT_A_NUMBER)
    }

    val number = value.toLongOrNull()
        ?: return ProgressionValueValidation.Invalid(ProgressionInputError.TOO_LARGE)
    if (number > maxValue) {
        return ProgressionValueValidation.Invalid(ProgressionInputError.TOO_LARGE)
    }
    return ProgressionValueValidation.Valid(number)
}
