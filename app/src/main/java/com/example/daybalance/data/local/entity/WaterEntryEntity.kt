package com.example.daybalance.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.daybalance.domain.model.WaterInputType

@Entity(
    tableName = "water_entries",
    indices = [Index(value = ["occurred_at"]), Index(value = ["accounting_epoch_day"])],
)
data class WaterEntryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "input_type")
    val inputType: WaterInputType,
    @ColumnInfo(name = "quantity")
    val quantity: Long,
    @ColumnInfo(name = "unit_volume_ml")
    val unitVolumeMl: Int,
    @ColumnInfo(name = "total_volume_ml")
    val totalVolumeMl: Long,
    @ColumnInfo(name = "occurred_at")
    val occurredAt: Long,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "zone_id", defaultValue = "'UTC'")
    val zoneId: String,
    @ColumnInfo(name = "accounting_epoch_day", defaultValue = "0")
    val accountingEpochDay: Long,
)
