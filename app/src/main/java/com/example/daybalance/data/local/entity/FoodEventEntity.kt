package com.example.daybalance.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.daybalance.domain.model.FoodEventType

@Entity(
    tableName = "food_events",
    indices = [
        Index(value = ["occurred_at"]),
        Index(value = ["accounting_epoch_day", "occurred_at"]),
    ],
)
data class FoodEventEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "event_type")
    val eventType: FoodEventType,
    @ColumnInfo(name = "occurred_at")
    val occurredAt: Long,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "accounting_epoch_day", defaultValue = "0")
    val accountingEpochDay: Long,
    @ColumnInfo(name = "zone_id", defaultValue = "'UTC'")
    val zoneId: String,
)
