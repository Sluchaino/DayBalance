package com.example.daybalance.domain.model

import java.time.Instant
import java.time.LocalDate

internal data class WeightEntry(
    val id: Long,
    val weightGrams: Int,
    val measurementDate: LocalDate,
    val occurredAt: Instant,
)

internal data class WeightSummary(
    val today: LocalDate,
    val latest: WeightEntry?,
    val previous: WeightEntry?,
    val todayEntry: WeightEntry?,
) {
    val changeGrams: Int?
        get() = if (latest != null && previous != null) latest.weightGrams - previous.weightGrams else null
}

private val weightInputFormat = Regex("[0-9]+(?:[.,][0-9])?")

internal fun parseWeightGrams(input: String): Int? {
    val value = input.trim()
    if (!weightInputFormat.matches(value)) return null
    val separator = value.indexOfAny(charArrayOf('.', ','))
    val whole = value.substring(0, if (separator == -1) value.length else separator).toIntOrNull() ?: return null
    if (whole > 1000) return null
    val fraction = if (separator == -1) 0 else value.last().digitToInt()
    return (whole * 1000 + fraction * 100).takeIf { it in 100..1_000_000 }
}
