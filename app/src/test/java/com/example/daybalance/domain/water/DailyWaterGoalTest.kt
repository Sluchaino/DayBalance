package com.example.daybalance.domain.water

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyWaterGoalTest {
    @Test
    fun fiveHundredOfOneThousandIsFiftyPercent() {
        val progress = calculateWaterGoalProgress(consumedMl = 500, goalMl = 1_000)!!

        assertEquals(50L, progress.percentage)
        assertEquals(500L, progress.remainingMl)
        assertEquals(0.5f, progress.indicatorProgress, 0.0001f)
        assertFalse(progress.isGoalReached)
    }

    @Test
    fun exactlyReachedGoalIsOneHundredPercent() {
        val progress = calculateWaterGoalProgress(consumedMl = 1_000, goalMl = 1_000)!!

        assertEquals(100L, progress.percentage)
        assertEquals(0L, progress.remainingMl)
        assertEquals(1f, progress.indicatorProgress, 0.0001f)
        assertTrue(progress.isGoalReached)
    }

    @Test
    fun exceedingGoalKeepsActualPercentageButCapsTheIndicator() {
        val progress = calculateWaterGoalProgress(consumedMl = 1_200, goalMl = 1_000)!!

        assertEquals(120L, progress.percentage)
        assertEquals(1_200L, progress.consumedMl)
        assertEquals(0L, progress.remainingMl)
        assertEquals(1f, progress.indicatorProgress, 0.0001f)
        assertTrue(progress.isGoalReached)
    }

    @Test
    fun zeroConsumedIsZeroPercent() {
        val progress = calculateWaterGoalProgress(consumedMl = 0, goalMl = 1_000)!!

        assertEquals(0L, progress.percentage)
        assertEquals(1_000L, progress.remainingMl)
        assertEquals(0f, progress.indicatorProgress, 0.0001f)
        assertFalse(progress.isGoalReached)
    }

    @Test
    fun noGoalProducesNoProgress() {
        assertNull(calculateWaterGoalProgress(consumedMl = 500, goalMl = null))
    }

    @Test
    fun nonPositiveGoalProducesNoProgressInsteadOfDivisionByZero() {
        assertNull(calculateWaterGoalProgress(consumedMl = 500, goalMl = 0))
        assertNull(calculateWaterGoalProgress(consumedMl = 500, goalMl = -1_000))
    }

    @Test
    fun hugeConsumedValueDoesNotOverflowPercentage() {
        val progress = calculateWaterGoalProgress(consumedMl = Long.MAX_VALUE, goalMl = 1)!!

        assertEquals(Long.MAX_VALUE, progress.percentage)
        assertEquals(1f, progress.indicatorProgress, 0.0001f)
        assertTrue(progress.isGoalReached)
    }

    @Test
    fun blankGoalIsAllowedOnlyBeforeAGoalExists() {
        assertEquals(
            DailyWaterGoalValidation.Unset,
            validateDailyWaterGoalInput(input = "", hasExistingGoal = false),
        )
        assertEquals(
            DailyWaterGoalValidation.Invalid(WaterInputError.EMPTY),
            validateDailyWaterGoalInput(input = "   ", hasExistingGoal = true),
        )
    }

    @Test
    fun validGoalIsParsedWithoutChangingItsValue() {
        assertEquals(
            DailyWaterGoalValidation.Valid(1_000),
            validateDailyWaterGoalInput(input = " 1000 ", hasExistingGoal = false),
        )
        assertEquals(
            DailyWaterGoalValidation.Valid(MAX_DAILY_WATER_GOAL_ML),
            validateDailyWaterGoalInput(
                input = MAX_DAILY_WATER_GOAL_ML.toString(),
                hasExistingGoal = true,
            ),
        )
    }

    @Test
    fun invalidGoalValuesAreRejected() {
        val cases = listOf(
            "0" to WaterInputError.NOT_POSITIVE,
            "-500" to WaterInputError.NOT_POSITIVE,
            "1.5" to WaterInputError.NOT_INTEGER,
            "1,5" to WaterInputError.NOT_INTEGER,
            "1000 мл" to WaterInputError.NOT_A_NUMBER,
            "+500" to WaterInputError.NOT_A_NUMBER,
            (MAX_DAILY_WATER_GOAL_ML + 1).toString() to WaterInputError.TOO_LARGE,
        )

        cases.forEach { (input, expectedError) ->
            assertEquals(
                DailyWaterGoalValidation.Invalid(expectedError),
                validateDailyWaterGoalInput(input = input, hasExistingGoal = true),
            )
        }
    }
}
