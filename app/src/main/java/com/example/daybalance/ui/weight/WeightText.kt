package com.example.daybalance.ui.weight

import kotlin.math.abs

internal fun formatWeightKilograms(grams: Int): String =
    "${grams / 1000},${grams % 1000 / 100}"

internal fun formatWeightChange(grams: Int): String {
    val magnitude = formatWeightKilograms(abs(grams))
    return when {
        grams > 0 -> "+$magnitude"
        grams < 0 -> "−$magnitude"
        else -> magnitude
    }
}
