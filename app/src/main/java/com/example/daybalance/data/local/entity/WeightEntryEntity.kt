package com.example.daybalance.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "weight_entries", indices = [Index(value = ["measurementDate"], unique = true)])
data class WeightEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val weightGrams: Int,
    val measurementDate: Long,
    val occurredAt: Long,
)
