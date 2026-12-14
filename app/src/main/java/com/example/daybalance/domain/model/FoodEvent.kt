package com.example.daybalance.domain.model

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

enum class FoodEventType {
    MAIN,
    SNACK,
}

data class FoodEvent(
    val id: Long,
    val eventType: FoodEventType,
    val occurredAt: Long,
    val createdAt: Long,
    val accountingEpochDay: Long,
    val zoneId: String,
) {
    val localTime: LocalTime
        get() = Instant.ofEpochMilli(occurredAt).atZone(ZoneId.of(zoneId)).toLocalTime()
}
