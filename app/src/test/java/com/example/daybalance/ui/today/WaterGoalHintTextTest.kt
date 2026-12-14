package com.example.daybalance.ui.today

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.domain.water.WaterGoalHint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WaterGoalHintTextTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources

    @Test
    fun combinedHintUsesCorrectFormsForBothParts() {
        assertEquals(
            "≈ 2 стакана и 15 глотков",
            formatWaterGoalHint(resources, WaterGoalHint(glasses = 2, sips = 15)),
        )
        assertEquals(
            "≈ 1 стакан и 1 глоток",
            formatWaterGoalHint(resources, WaterGoalHint(glasses = 1, sips = 1)),
        )
    }

    @Test
    fun glassesUseRussianFormsForRequiredNumbers() {
        assertEquals("≈ 1 стакан", glasses(1))
        assertEquals("≈ 2 стакана", glasses(2))
        assertEquals("≈ 5 стаканов", glasses(5))
        assertEquals("≈ 11 стаканов", glasses(11))
        assertEquals("≈ 21 стакан", glasses(21))
        assertEquals("≈ 22 стакана", glasses(22))
    }

    @Test
    fun russianPluralFormFollowsRussianRulesWithoutDependingOnLocale() {
        assertEquals(RussianPluralForm.ONE, russianPluralForm(1))
        assertEquals(RussianPluralForm.FEW, russianPluralForm(2))
        assertEquals(RussianPluralForm.MANY, russianPluralForm(5))
        assertEquals(RussianPluralForm.MANY, russianPluralForm(11))
        assertEquals(RussianPluralForm.ONE, russianPluralForm(21))
        assertEquals(RussianPluralForm.FEW, russianPluralForm(22))
        assertEquals(RussianPluralForm.MANY, russianPluralForm(0))
        assertEquals(RussianPluralForm.MANY, russianPluralForm(111))
        assertEquals(RussianPluralForm.FEW, russianPluralForm(122))
        assertEquals(RussianPluralForm.MANY, russianPluralForm(114))
    }

    @Test
    fun streakUsesRussianDayFormsIncludingZeroAndTeens() {
        assertEquals("0 дней", formatWaterStreakDays(resources, 0))
        assertEquals("1 день", formatWaterStreakDays(resources, 1))
        assertEquals("2 дня", formatWaterStreakDays(resources, 2))
        assertEquals("5 дней", formatWaterStreakDays(resources, 5))
        assertEquals("11 дней", formatWaterStreakDays(resources, 11))
        assertEquals("21 день", formatWaterStreakDays(resources, 21))
    }

    @Test
    fun sipsUseRussianFormsForRequiredNumbers() {
        assertEquals("≈ 1 глоток", sips(1))
        assertEquals("≈ 2 глотка", sips(2))
        assertEquals("≈ 5 глотков", sips(5))
        assertEquals("≈ 11 глотков", sips(11))
        assertEquals("≈ 21 глоток", sips(21))
        assertEquals("≈ 22 глотка", sips(22))
    }

    @Test
    fun zeroPartsAreOmittedCompletely() {
        assertEquals("≈ 2 стакана", glasses(2))
        assertEquals("≈ 3 глотка", sips(3))
        assertNull(formatWaterGoalHint(resources, WaterGoalHint(glasses = 0, sips = 0)))
    }

    private fun glasses(count: Long): String? =
        formatWaterGoalHint(resources, WaterGoalHint(glasses = count, sips = 0))

    private fun sips(count: Long): String? =
        formatWaterGoalHint(resources, WaterGoalHint(glasses = 0, sips = count))
}
