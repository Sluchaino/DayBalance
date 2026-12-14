package com.example.daybalance.domain.progression

import com.example.daybalance.domain.water.MAX_DAILY_WATER_GOAL_ML
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressionConfigTest {
    private val baseConfig = ProgressionConfig(
        effectiveFromEpochDay = 0,
        baseGoalMl = 500,
        stepMl = 250,
        periodDays = 7,
        maxGoalMl = 2_000,
    )

    @Test
    fun firstSevenDaysKeepTheBaseGoal() {
        (0L..6L).forEach { dayIndex ->
            assertEquals(500L, calculateProgressionGoalMl(baseConfig, dayIndex))
        }
    }

    @Test
    fun eighthDayStartsTheSecondPeriod() {
        assertEquals(750L, calculateProgressionGoalMl(baseConfig, 7))
        assertEquals(750L, calculateProgressionGoalMl(baseConfig, 13))
    }

    @Test
    fun fifteenthDayStartsTheThirdPeriod() {
        assertEquals(1_000L, calculateProgressionGoalMl(baseConfig, 14))
        assertEquals(1_000L, calculateProgressionGoalMl(baseConfig, 20))
    }

    @Test
    fun goalStopsAtTheMaximum() {
        assertEquals(2_000L, calculateProgressionGoalMl(baseConfig, 42))
        assertEquals(2_000L, calculateProgressionGoalMl(baseConfig, 10_000))
    }

    @Test
    fun zeroStepNeverIncreasesTheGoal() {
        val config = baseConfig.copy(stepMl = 0)

        (0L..100L).forEach { dayIndex ->
            assertEquals(500L, calculateProgressionGoalMl(config, dayIndex))
        }
        assertNull(nextProgressionIncreaseEpochDay(config, todayEpochDay = 50))
    }

    @Test
    fun oneDayPeriodIncreasesEveryDay() {
        val config = baseConfig.copy(periodDays = 1)

        assertEquals(500L, calculateProgressionGoalMl(config, 0))
        assertEquals(750L, calculateProgressionGoalMl(config, 1))
        assertEquals(1_000L, calculateProgressionGoalMl(config, 2))
        assertEquals(1_250L, calculateProgressionGoalMl(config, 3))
    }

    @Test
    fun completionDoesNotAffectTheFormula() {
        // The function has no consumed/completed input at all: the same day index
        // always produces the same goal.
        assertEquals(750L, calculateProgressionGoalMl(baseConfig, 7))
        assertEquals(750L, calculateProgressionGoalMl(baseConfig, 7))
    }

    @Test
    fun goalForDateCountsFromTheConfigurationStart() {
        val effectiveDay = LocalDate.of(2026, 11, 17).toEpochDay()
        val config = baseConfig.copy(effectiveFromEpochDay = effectiveDay)

        assertEquals(500L, calculateProgressionGoalForDate(config, effectiveDay))
        assertEquals(500L, calculateProgressionGoalForDate(config, effectiveDay + 6))
        assertEquals(750L, calculateProgressionGoalForDate(config, effectiveDay + 7))
        assertEquals(1_000L, calculateProgressionGoalForDate(config, effectiveDay + 14))
    }

    @Test
    fun nextIncreaseIsTheFirstDayOfTheNextPeriod() {
        val effectiveDay = LocalDate.of(2026, 11, 17).toEpochDay()
        val config = baseConfig.copy(effectiveFromEpochDay = effectiveDay)

        assertEquals(effectiveDay + 7, nextProgressionIncreaseEpochDay(config, effectiveDay))
        assertEquals(
            effectiveDay + 7,
            nextProgressionIncreaseEpochDay(config, effectiveDay + 6),
        )
        assertEquals(
            effectiveDay + 14,
            nextProgressionIncreaseEpochDay(config, effectiveDay + 7),
        )
    }

    @Test
    fun nextIncreaseIsAbsentAtTheMaximum() {
        val effectiveDay = LocalDate.of(2026, 11, 17).toEpochDay()
        val config = baseConfig.copy(effectiveFromEpochDay = effectiveDay)

        assertNull(nextProgressionIncreaseEpochDay(config, effectiveDay + 42))
        assertNull(nextProgressionIncreaseEpochDay(config, effectiveDay + 500))
    }

    @Test
    fun pendingConfigurationCountsItsPeriodFromItsOwnStart() {
        val today = LocalDate.of(2026, 11, 17).toEpochDay()
        val pending = baseConfig.copy(effectiveFromEpochDay = today + 1)

        assertEquals(
            today + 8,
            nextProgressionIncreaseEpochDay(pending, today),
        )
        assertEquals(
            today + 8,
            nextProgressionIncreaseEpochDay(pending, today + 1),
        )
    }

    @Test
    fun monthAndYearBoundariesUseCalendarDays() {
        val decemberStart = LocalDate.of(2026, 12, 28).toEpochDay()
        val config = baseConfig.copy(effectiveFromEpochDay = decemberStart)

        assertEquals(500L, calculateProgressionGoalForDate(config, decemberStart + 6))
        assertEquals(750L, calculateProgressionGoalForDate(config, decemberStart + 7))
        assertEquals(
            LocalDate.of(2027, 1, 4).toEpochDay(),
            nextProgressionIncreaseEpochDay(config, decemberStart),
        )
    }

    @Test
    fun dstTransitionDoesNotChangeTheDayIndex() {
        // Europe/Berlin switches to summer time on 2026-03-29. Accounting days are
        // calendar dates, so the seventh day is still 2026-04-04.
        val beforeDst = LocalDate.of(2026, 3, 28).toEpochDay()
        val config = baseConfig.copy(effectiveFromEpochDay = beforeDst)

        assertEquals(500L, calculateProgressionGoalForDate(config, beforeDst + 6))
        assertEquals(750L, calculateProgressionGoalForDate(config, beforeDst + 7))
        assertEquals(
            LocalDate.of(2026, 4, 4).toEpochDay(),
            nextProgressionIncreaseEpochDay(config, beforeDst),
        )
    }

    @Test
    fun hugeValuesAreCappedInsteadOfOverflowing() {
        val config = ProgressionConfig(
            effectiveFromEpochDay = 0,
            baseGoalMl = MAX_DAILY_WATER_GOAL_ML - 10,
            stepMl = MAX_DAILY_WATER_GOAL_ML,
            periodDays = 1,
            maxGoalMl = MAX_DAILY_WATER_GOAL_ML,
        )

        assertEquals(
            MAX_DAILY_WATER_GOAL_ML,
            calculateProgressionGoalMl(config, Long.MAX_VALUE),
        )
    }

    @Test
    fun nextIncreaseReturnsNullInsteadOfOverflowingTheDate() {
        val config = baseConfig.copy(
            effectiveFromEpochDay = Long.MAX_VALUE,
            stepMl = 1,
            periodDays = 1,
        )

        assertNull(
            nextProgressionIncreaseEpochDay(config, todayEpochDay = Long.MAX_VALUE),
        )
    }

    @Test
    fun invalidConfigurationIsRejected() {
        assertFalse(baseConfig.copy(baseGoalMl = 0).isValid())
        assertFalse(baseConfig.copy(baseGoalMl = -1).isValid())
        assertFalse(baseConfig.copy(stepMl = -1).isValid())
        assertFalse(baseConfig.copy(periodDays = 0).isValid())
        assertFalse(baseConfig.copy(maxGoalMl = 499).isValid())
        assertFalse(baseConfig.copy(maxGoalMl = MAX_DAILY_WATER_GOAL_ML + 1).isValid())
        assertTrue(baseConfig.copy(stepMl = 0).isValid())
        assertTrue(baseConfig.copy(periodDays = 1).isValid())
        assertTrue(baseConfig.copy(maxGoalMl = 500).isValid())
    }

    @Test
    fun defaultConfigurationUsesDocumentedValues() {
        val config = defaultProgressionConfig(
            effectiveFromEpochDay = 123,
            baseGoalMl = 500,
        )

        assertEquals(123, config.effectiveFromEpochDay)
        assertEquals(500, config.baseGoalMl)
        assertEquals(250, config.stepMl)
        assertEquals(7, config.periodDays)
        assertEquals(2_000, config.maxGoalMl)
    }

    @Test
    fun defaultMaximumNeverDropsBelowTheFirstGoal() {
        assertEquals(2_000L, defaultProgressionMaxGoalMl(500))
        assertEquals(2_000L, defaultProgressionMaxGoalMl(2_000))
        assertEquals(2_500L, defaultProgressionMaxGoalMl(2_500))
    }

    @Test
    fun stepValidationAcceptsZeroAndRejectsInvalidInput() {
        assertEquals(
            ProgressionValueValidation.Valid(0),
            validateProgressionStepInput("0"),
        )
        assertEquals(
            ProgressionValueValidation.Valid(250),
            validateProgressionStepInput(" 250 "),
        )
        assertEquals(
            ProgressionValueValidation.Invalid(ProgressionInputError.EMPTY),
            validateProgressionStepInput(""),
        )
        assertEquals(
            ProgressionValueValidation.Invalid(ProgressionInputError.NEGATIVE),
            validateProgressionStepInput("-1"),
        )
        assertEquals(
            ProgressionValueValidation.Invalid(ProgressionInputError.NOT_INTEGER),
            validateProgressionStepInput("1.5"),
        )
        assertEquals(
            ProgressionValueValidation.Invalid(ProgressionInputError.NOT_A_NUMBER),
            validateProgressionStepInput("шаг"),
        )
        assertEquals(
            ProgressionValueValidation.Invalid(ProgressionInputError.TOO_LARGE),
            validateProgressionStepInput((MAX_DAILY_WATER_GOAL_ML + 1).toString()),
        )
    }

    @Test
    fun periodValidationRequiresAPositiveWholeNumber() {
        assertEquals(
            ProgressionValueValidation.Valid(1),
            validateProgressionPeriodInput("1"),
        )
        assertEquals(
            ProgressionValueValidation.Invalid(ProgressionInputError.EMPTY),
            validateProgressionPeriodInput(""),
        )
        assertEquals(
            ProgressionValueValidation.Invalid(ProgressionInputError.NOT_POSITIVE),
            validateProgressionPeriodInput("0"),
        )
        assertEquals(
            ProgressionValueValidation.Invalid(ProgressionInputError.NOT_POSITIVE),
            validateProgressionPeriodInput("-7"),
        )
        assertEquals(
            ProgressionValueValidation.Invalid(ProgressionInputError.NOT_INTEGER),
            validateProgressionPeriodInput("7.5"),
        )
        assertEquals(
            ProgressionValueValidation.Invalid(ProgressionInputError.NOT_A_NUMBER),
            validateProgressionPeriodInput("неделя"),
        )
        assertEquals(
            ProgressionValueValidation.Invalid(ProgressionInputError.TOO_LARGE),
            validateProgressionPeriodInput("2147483648"),
        )
    }

    @Test
    fun maximumGoalValidationRejectsValuesBelowTheBaseGoal() {
        assertEquals(
            ProgressionValueValidation.Valid(2_000),
            validateProgressionMaxGoalInput("2000", baseGoalMl = 1_000),
        )
        assertEquals(
            ProgressionValueValidation.Valid(1_000),
            validateProgressionMaxGoalInput("1000", baseGoalMl = 1_000),
        )
        assertEquals(
            ProgressionValueValidation.Invalid(ProgressionInputError.MAX_LESS_THAN_BASE),
            validateProgressionMaxGoalInput("999", baseGoalMl = 1_000),
        )
        assertEquals(
            ProgressionValueValidation.Invalid(ProgressionInputError.NOT_POSITIVE),
            validateProgressionMaxGoalInput("0", baseGoalMl = 1),
        )
        assertEquals(
            ProgressionValueValidation.Invalid(ProgressionInputError.TOO_LARGE),
            validateProgressionMaxGoalInput(
                (MAX_DAILY_WATER_GOAL_ML + 1).toString(),
                baseGoalMl = 1,
            ),
        )
    }
}
