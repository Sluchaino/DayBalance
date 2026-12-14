package com.example.daybalance.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "daily_water_goals")
data class DailyWaterGoalEntity(
    @PrimaryKey
    @ColumnInfo(name = "effective_date_epoch_day")
    val effectiveDateEpochDay: Long,
    @ColumnInfo(name = "goal_ml")
    val goalMl: Long,
)
