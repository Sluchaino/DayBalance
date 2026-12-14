package com.example.daybalance.domain.water

/**
 * Maximum volume of a single water entry. It matches the signed 32-bit range used by
 * SQLite integer columns and keeps every stored value safely displayable.
 */
const val MAX_WATER_ENTRY_ML: Long = 2_147_483_647L

enum class WaterInputError {
    EMPTY,
    NOT_A_NUMBER,
    NOT_INTEGER,
    NOT_POSITIVE,
    TOO_LARGE,
}

sealed interface WaterAmountValidation {
    data class Valid(val milliliters: Long) : WaterAmountValidation

    data class Invalid(val error: WaterInputError) : WaterAmountValidation
}

/**
 * Validates a user-entered amount of water in milliliters.
 *
 * Only a positive integer is accepted. Surrounding whitespace is ignored, while inner
 * whitespace, signs, decimal separators and other non-digit characters are rejected.
 */
fun validateWaterAmountMl(
    input: String,
    maxMl: Long = MAX_WATER_ENTRY_ML,
): WaterAmountValidation {
    val value = input.trim()
    if (value.isEmpty()) {
        return WaterAmountValidation.Invalid(WaterInputError.EMPTY)
    }
    if (value.startsWith('-')) {
        return WaterAmountValidation.Invalid(WaterInputError.NOT_POSITIVE)
    }
    if (value.any { it == '.' || it == ',' }) {
        return WaterAmountValidation.Invalid(WaterInputError.NOT_INTEGER)
    }
    if (!value.all { it in '0'..'9' }) {
        return WaterAmountValidation.Invalid(WaterInputError.NOT_A_NUMBER)
    }

    val milliliters = value.toLongOrNull()
        ?: return WaterAmountValidation.Invalid(WaterInputError.TOO_LARGE)
    if (milliliters <= 0) {
        return WaterAmountValidation.Invalid(WaterInputError.NOT_POSITIVE)
    }
    if (milliliters > maxMl) {
        return WaterAmountValidation.Invalid(WaterInputError.TOO_LARGE)
    }
    return WaterAmountValidation.Valid(milliliters)
}
