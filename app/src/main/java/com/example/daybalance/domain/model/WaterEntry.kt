package com.example.daybalance.domain.model

enum class WaterInputType {
    ML,
    GLASS,
    SIP,
}

data class WaterEntry(
    val id: Long,
    val inputType: WaterInputType,
    val quantity: Long,
    val unitVolumeMl: Int,
    val totalVolumeMl: Long,
    val occurredAt: Long,
    val createdAt: Long,
    val zoneId: String,
    val accountingEpochDay: Long,
)
