package com.example.daybalance.domain.water

import com.example.daybalance.domain.model.WaterInputType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterPortionTest {
    @Test
    fun oneGlassUsesTheConfiguredGlassVolume() {
        val portion = valid(calculateWaterPortion(1, WaterInputType.GLASS, WaterSettings()))

        assertEquals(WaterInputType.GLASS, portion.inputType)
        assertEquals(1L, portion.quantity)
        assertEquals(350, portion.unitVolumeMl)
        assertEquals(350L, portion.totalVolumeMl)
    }

    @Test
    fun twoGlassesProduceSevenHundredMilliliters() {
        val portion = valid(calculateWaterPortion(2, WaterInputType.GLASS, WaterSettings()))

        assertEquals(2L, portion.quantity)
        assertEquals(350, portion.unitVolumeMl)
        assertEquals(700L, portion.totalVolumeMl)
    }

    @Test
    fun threeSipsProduceSixtyMilliliters() {
        val portion = valid(calculateWaterPortion(3, WaterInputType.SIP, WaterSettings()))

        assertEquals(3L, portion.quantity)
        assertEquals(20, portion.unitVolumeMl)
        assertEquals(60L, portion.totalVolumeMl)
    }

    @Test
    fun mixedPortionsAreSummedAsSevenHundredSixtyMilliliters() {
        val twoGlasses = valid(
            calculateWaterPortion(2, WaterInputType.GLASS, WaterSettings()),
        )
        val threeSips = valid(
            calculateWaterPortion(3, WaterInputType.SIP, WaterSettings()),
        )

        assertEquals(760L, twoGlasses.totalVolumeMl + threeSips.totalVolumeMl)
    }

    @Test
    fun customSettingsAreUsedForNewCalculations() {
        val settings = WaterSettings(glassVolumeMl = 400, sipVolumeMl = 25)

        val glass = valid(calculateWaterPortion(2, WaterInputType.GLASS, settings))
        val sip = valid(calculateWaterPortion(4, WaterInputType.SIP, settings))

        assertEquals(400, glass.unitVolumeMl)
        assertEquals(800L, glass.totalVolumeMl)
        assertEquals(25, sip.unitVolumeMl)
        assertEquals(100L, sip.totalVolumeMl)
    }

    @Test
    fun zeroAndNegativeQuantitiesAreRejected() {
        val settings = WaterSettings()

        WaterInputType.entries.forEach { inputType ->
            assertEquals(
                WaterInputError.NOT_POSITIVE,
                invalid(calculateWaterPortion(0, inputType, settings)),
            )
            assertEquals(
                WaterInputError.NOT_POSITIVE,
                invalid(calculateWaterPortion(-1, inputType, settings)),
            )
            assertEquals(
                WaterInputError.NOT_POSITIVE,
                invalid(validateWaterPortionInput("0", inputType, settings)),
            )
            assertEquals(
                WaterInputError.NOT_POSITIVE,
                invalid(validateWaterPortionInput("-7", inputType, settings)),
            )
        }
    }

    @Test
    fun onlyPositiveIntegersAreAcceptedForGlassesAndSips() {
        val settings = WaterSettings()

        listOf(WaterInputType.GLASS, WaterInputType.SIP).forEach { inputType ->
            assertEquals(
                WaterInputError.NOT_INTEGER,
                invalid(validateWaterPortionInput("1.5", inputType, settings)),
            )
            assertEquals(
                WaterInputError.NOT_INTEGER,
                invalid(validateWaterPortionInput("1,5", inputType, settings)),
            )
            assertEquals(
                WaterInputError.NOT_A_NUMBER,
                invalid(validateWaterPortionInput("2 стакана", inputType, settings)),
            )
            assertEquals(
                WaterInputError.NOT_A_NUMBER,
                invalid(validateWaterPortionInput("+2", inputType, settings)),
            )
            assertEquals(
                WaterInputError.EMPTY,
                invalid(validateWaterPortionInput("  ", inputType, settings)),
            )
        }
    }

    @Test
    fun millimeterInputIsStoredWithUnitVolumeOne() {
        val portion = valid(validateWaterPortionInput("100", WaterInputType.ML, WaterSettings()))

        assertEquals(WaterInputType.ML, portion.inputType)
        assertEquals(100L, portion.quantity)
        assertEquals(1, portion.unitVolumeMl)
        assertEquals(100L, portion.totalVolumeMl)
    }

    @Test
    fun maximumMillilitersAreAcceptedAndExcessIsRejected() {
        val maximum = valid(
            validateWaterPortionInput(
                MAX_WATER_ENTRY_ML.toString(),
                WaterInputType.ML,
                WaterSettings(),
            ),
        )
        assertEquals(MAX_WATER_ENTRY_ML, maximum.totalVolumeMl)
        assertEquals(
            WaterInputError.TOO_LARGE,
            invalid(
                validateWaterPortionInput(
                    (MAX_WATER_ENTRY_ML + 1).toString(),
                    WaterInputType.ML,
                    WaterSettings(),
                ),
            ),
        )
    }

    @Test
    fun hugeQuantitiesAreRejectedWithoutOverflow() {
        val settings = WaterSettings()

        listOf(
            Long.MAX_VALUE,
            MAX_WATER_ENTRY_ML.toLong(),
            999_999_999L,
        ).forEach { quantity ->
            assertEquals(
                WaterInputError.TOO_LARGE,
                invalid(calculateWaterPortion(quantity, WaterInputType.GLASS, settings)),
            )
            assertEquals(
                WaterInputError.TOO_LARGE,
                invalid(calculateWaterPortion(quantity, WaterInputType.SIP, settings)),
            )
        }

        assertEquals(
            WaterInputError.TOO_LARGE,
            invalid(
                validateWaterPortionInput(
                    "999999999999999999999999",
                    WaterInputType.GLASS,
                    settings,
                ),
            ),
        )
    }

    @Test
    fun multiplicationResultStillWithinTheStoredRangeIsAccepted() {
        val largestWholeNumberOfGlasses = valid(
            calculateWaterPortion(
                quantity = MAX_WATER_ENTRY_ML / DEFAULT_GLASS_VOLUME_ML,
                inputType = WaterInputType.GLASS,
                settings = WaterSettings(),
            ),
        )
        assertTrue(largestWholeNumberOfGlasses.totalVolumeMl <= MAX_WATER_ENTRY_ML)

        assertEquals(
            WaterInputError.TOO_LARGE,
            invalid(
                calculateWaterPortion(
                    quantity = MAX_WATER_ENTRY_ML / DEFAULT_GLASS_VOLUME_ML + 1,
                    inputType = WaterInputType.GLASS,
                    settings = WaterSettings(),
                ),
            ),
        )
    }

    private fun valid(validation: WaterPortionValidation): WaterPortion =
        (validation as WaterPortionValidation.Valid).portion

    private fun invalid(validation: WaterPortionValidation): WaterInputError =
        (validation as WaterPortionValidation.Invalid).error
}
