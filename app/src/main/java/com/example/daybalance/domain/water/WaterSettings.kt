package com.example.daybalance.domain.water

const val DEFAULT_GLASS_VOLUME_ML = 350
const val DEFAULT_SIP_VOLUME_ML = 20

const val MIN_GLASS_VOLUME_ML = 1
const val MAX_GLASS_VOLUME_ML = 2_000
const val MIN_SIP_VOLUME_ML = 1
const val MAX_SIP_VOLUME_ML = 200

data class WaterSettings(
    val glassVolumeMl: Int = DEFAULT_GLASS_VOLUME_ML,
    val sipVolumeMl: Int = DEFAULT_SIP_VOLUME_ML,
)

data class WaterSettingsValidation(
    val glass: WaterAmountValidation,
    val sip: WaterAmountValidation,
) {
    val isValid: Boolean
        get() = glass is WaterAmountValidation.Valid &&
            sip is WaterAmountValidation.Valid

    val glassVolumeMl: Int?
        get() = (glass as? WaterAmountValidation.Valid)?.milliliters?.toInt()

    val sipVolumeMl: Int?
        get() = (sip as? WaterAmountValidation.Valid)?.milliliters?.toInt()
}

/**
 * Validates both water unit volumes at once so that a single invalid field prevents
 * saving either value.
 */
fun validateWaterSettingsInput(
    glassInput: String,
    sipInput: String,
): WaterSettingsValidation = WaterSettingsValidation(
    glass = validateWaterAmountMl(
        input = glassInput,
        maxMl = MAX_GLASS_VOLUME_ML.toLong(),
    ),
    sip = validateWaterAmountMl(
        input = sipInput,
        maxMl = MAX_SIP_VOLUME_ML.toLong(),
    ),
)
