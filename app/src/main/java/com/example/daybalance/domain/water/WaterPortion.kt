package com.example.daybalance.domain.water

import com.example.daybalance.domain.model.WaterInputType

/**
 * A validated water amount ready to be stored. The unit volume is a snapshot of the
 * setting used when the entry is created; later setting changes must not affect it.
 */
data class WaterPortion(
    val inputType: WaterInputType,
    val quantity: Long,
    val unitVolumeMl: Int,
    val totalVolumeMl: Long,
)

sealed interface WaterPortionValidation {
    data class Valid(val portion: WaterPortion) : WaterPortionValidation

    data class Invalid(val error: WaterInputError) : WaterPortionValidation
}

/**
 * Converts a positive quantity of the selected input type into milliliters.
 *
 * Multiplication is guarded before it is performed, so very large user input is
 * rejected instead of overflowing [Long].
 */
fun calculateWaterPortion(
    quantity: Long,
    inputType: WaterInputType,
    settings: WaterSettings,
    maxTotalMl: Long = MAX_WATER_ENTRY_ML,
    savedUnitVolumeMl: Int? = null,
): WaterPortionValidation {
    if (quantity <= 0L) {
        return WaterPortionValidation.Invalid(WaterInputError.NOT_POSITIVE)
    }

    val unitVolumeMl = when (inputType) {
        WaterInputType.ML -> 1
        WaterInputType.GLASS -> savedUnitVolumeMl ?: settings.glassVolumeMl
        WaterInputType.SIP -> savedUnitVolumeMl ?: settings.sipVolumeMl
    }
    if (unitVolumeMl <= 0) {
        return WaterPortionValidation.Invalid(WaterInputError.NOT_POSITIVE)
    }

    if (inputType == WaterInputType.ML) {
        if (quantity > maxTotalMl) {
            return WaterPortionValidation.Invalid(WaterInputError.TOO_LARGE)
        }
        return WaterPortionValidation.Valid(
            WaterPortion(
                inputType = inputType,
                quantity = quantity,
                unitVolumeMl = 1,
                totalVolumeMl = quantity,
            ),
        )
    }

    if (quantity > maxTotalMl / unitVolumeMl) {
        return WaterPortionValidation.Invalid(WaterInputError.TOO_LARGE)
    }
    return WaterPortionValidation.Valid(
        WaterPortion(
            inputType = inputType,
            quantity = quantity,
            unitVolumeMl = unitVolumeMl,
            totalVolumeMl = quantity * unitVolumeMl,
        ),
    )
}

/**
 * Validates a user-entered quantity for the selected input type. Only a positive
 * integer is accepted; for glasses and sips the result still must fit the maximum
 * stored water volume.
 */
fun validateWaterPortionInput(
    input: String,
    inputType: WaterInputType,
    settings: WaterSettings,
    maxTotalMl: Long = MAX_WATER_ENTRY_ML,
    savedUnitVolumeMl: Int? = null,
): WaterPortionValidation {
    val quantity = when (val parsed = validateWaterAmountMl(input, Long.MAX_VALUE)) {
        is WaterAmountValidation.Invalid -> return WaterPortionValidation.Invalid(parsed.error)
        is WaterAmountValidation.Valid -> parsed.milliliters
    }
    return calculateWaterPortion(
        quantity = quantity,
        inputType = inputType,
        settings = settings,
        maxTotalMl = maxTotalMl,
        savedUnitVolumeMl = savedUnitVolumeMl,
    )
}
