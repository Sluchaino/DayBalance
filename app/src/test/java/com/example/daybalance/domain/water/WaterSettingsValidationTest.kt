package com.example.daybalance.domain.water

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterSettingsValidationTest {
    @Test
    fun defaultVolumesAreValid() {
        val validation = validateWaterSettingsInput(
            glassInput = DEFAULT_GLASS_VOLUME_ML.toString(),
            sipInput = DEFAULT_SIP_VOLUME_ML.toString(),
        )

        assertTrue(validation.isValid)
        assertEquals(DEFAULT_GLASS_VOLUME_ML, validation.glassVolumeMl)
        assertEquals(DEFAULT_SIP_VOLUME_ML, validation.sipVolumeMl)
    }

    @Test
    fun minimumVolumesAreAccepted() {
        val validation = validateWaterSettingsInput(
            glassInput = MIN_GLASS_VOLUME_ML.toString(),
            sipInput = MIN_SIP_VOLUME_ML.toString(),
        )

        assertTrue(validation.isValid)
        assertEquals(MIN_GLASS_VOLUME_ML, validation.glassVolumeMl)
        assertEquals(MIN_SIP_VOLUME_ML, validation.sipVolumeMl)
    }

    @Test
    fun maximumVolumesAreAccepted() {
        val validation = validateWaterSettingsInput(
            glassInput = MAX_GLASS_VOLUME_ML.toString(),
            sipInput = MAX_SIP_VOLUME_ML.toString(),
        )

        assertTrue(validation.isValid)
        assertEquals(MAX_GLASS_VOLUME_ML, validation.glassVolumeMl)
        assertEquals(MAX_SIP_VOLUME_ML, validation.sipVolumeMl)
    }

    @Test
    fun surroundingWhitespaceIsAccepted() {
        val validation = validateWaterSettingsInput(
            glassInput = " 400 ",
            sipInput = "\t25\n",
        )

        assertTrue(validation.isValid)
        assertEquals(400, validation.glassVolumeMl)
        assertEquals(25, validation.sipVolumeMl)
    }

    @Test
    fun emptyFieldsAreRejected() {
        val validation = validateWaterSettingsInput(glassInput = "", sipInput = "   ")

        assertFalse(validation.isValid)
        assertEquals(WaterAmountValidation.Invalid(WaterInputError.EMPTY), validation.glass)
        assertEquals(WaterAmountValidation.Invalid(WaterInputError.EMPTY), validation.sip)
        assertNull(validation.glassVolumeMl)
        assertNull(validation.sipVolumeMl)
    }

    @Test
    fun zeroAndNegativeGlassVolumeAreRejected() {
        assertGlassInvalid("0", WaterInputError.NOT_POSITIVE)
        assertGlassInvalid("-1", WaterInputError.NOT_POSITIVE)
    }

    @Test
    fun glassVolumeAboveMaximumIsRejected() {
        assertGlassInvalid((MAX_GLASS_VOLUME_ML + 1).toString(), WaterInputError.TOO_LARGE)
        assertGlassInvalid("999999999999999999999", WaterInputError.TOO_LARGE)
    }

    @Test
    fun zeroAndNegativeSipVolumeAreRejected() {
        assertSipInvalid("0", WaterInputError.NOT_POSITIVE)
        assertSipInvalid("-20", WaterInputError.NOT_POSITIVE)
    }

    @Test
    fun sipVolumeAboveMaximumIsRejected() {
        assertSipInvalid((MAX_SIP_VOLUME_ML + 1).toString(), WaterInputError.TOO_LARGE)
        assertSipInvalid("999999999999999999999", WaterInputError.TOO_LARGE)
    }

    @Test
    fun fractionalVolumesAreRejectedForBothFields() {
        assertGlassInvalid("350.5", WaterInputError.NOT_INTEGER)
        assertGlassInvalid("350,5", WaterInputError.NOT_INTEGER)
        assertSipInvalid("20.5", WaterInputError.NOT_INTEGER)
        assertSipInvalid("20,5", WaterInputError.NOT_INTEGER)
    }

    @Test
    fun lettersAndInnerSpacesAreRejectedForBothFields() {
        assertGlassInvalid("350 мл", WaterInputError.NOT_A_NUMBER)
        assertGlassInvalid("1 000", WaterInputError.NOT_A_NUMBER)
        assertSipInvalid("+20", WaterInputError.NOT_A_NUMBER)
    }

    @Test
    fun oneInvalidFieldMakesWholeInputInvalid() {
        val validation = validateWaterSettingsInput(glassInput = "400", sipInput = "0")

        assertFalse(validation.isValid)
        assertEquals(400, validation.glassVolumeMl)
        assertNull(validation.sipVolumeMl)
        assertEquals(WaterAmountValidation.Invalid(WaterInputError.NOT_POSITIVE), validation.sip)
    }

    private fun assertGlassInvalid(input: String, error: WaterInputError) {
        val validation = validateWaterSettingsInput(glassInput = input, sipInput = "20")

        assertFalse(validation.isValid)
        assertEquals(WaterAmountValidation.Invalid(error), validation.glass)
    }

    private fun assertSipInvalid(input: String, error: WaterInputError) {
        val validation = validateWaterSettingsInput(glassInput = "350", sipInput = input)

        assertFalse(validation.isValid)
        assertEquals(WaterAmountValidation.Invalid(error), validation.sip)
    }
}
