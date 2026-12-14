package com.example.daybalance.domain.water

import org.junit.Assert.assertEquals
import org.junit.Test

class WaterAmountValidationTest {
    @Test
    fun positiveWholeNumberIsAccepted() {
        assertEquals(
            WaterAmountValidation.Valid(100),
            validateWaterAmountMl("100"),
        )
    }

    @Test
    fun surroundingWhitespaceIsIgnored() {
        assertEquals(
            WaterAmountValidation.Valid(250),
            validateWaterAmountMl("  250  "),
        )
    }

    @Test
    fun leadingZeroesAreAccepted() {
        assertEquals(
            WaterAmountValidation.Valid(7),
            validateWaterAmountMl("0007"),
        )
    }

    @Test
    fun maximumStoredValueIsAccepted() {
        assertEquals(
            WaterAmountValidation.Valid(MAX_WATER_ENTRY_ML),
            validateWaterAmountMl(MAX_WATER_ENTRY_ML.toString()),
        )
    }

    @Test
    fun emptyAndBlankInputIsRejected() {
        assertInvalid(WaterInputError.EMPTY, "")
        assertInvalid(WaterInputError.EMPTY, "   \t")
    }

    @Test
    fun zeroIsRejected() {
        assertInvalid(WaterInputError.NOT_POSITIVE, "0")
    }

    @Test
    fun negativeNumberIsRejected() {
        assertInvalid(WaterInputError.NOT_POSITIVE, "-100")
    }

    @Test
    fun fractionalValuesWithDotOrCommaAreRejected() {
        assertInvalid(WaterInputError.NOT_INTEGER, "2.5")
        assertInvalid(WaterInputError.NOT_INTEGER, "2,5")
    }

    @Test
    fun lettersAndInnerSpacesAreRejected() {
        assertInvalid(WaterInputError.NOT_A_NUMBER, "100ml")
        assertInvalid(WaterInputError.NOT_A_NUMBER, "1 000")
        assertInvalid(WaterInputError.NOT_A_NUMBER, "+100")
    }

    @Test
    fun valueAboveStorageRangeIsRejected() {
        assertInvalid(WaterInputError.TOO_LARGE, (MAX_WATER_ENTRY_ML + 1).toString())
        assertInvalid(WaterInputError.TOO_LARGE, "9223372036854775808")
        assertInvalid(WaterInputError.TOO_LARGE, "999999999999999999999999999999")
    }

    private fun assertInvalid(expected: WaterInputError, input: String) {
        assertEquals(
            WaterAmountValidation.Invalid(expected),
            validateWaterAmountMl(input),
        )
    }
}
