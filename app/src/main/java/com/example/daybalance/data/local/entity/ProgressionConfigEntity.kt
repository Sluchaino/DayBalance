package com.example.daybalance.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.daybalance.domain.progression.ProgressionConfig

/**
 * Immutable progression configuration history. Each row starts a new progression
 * period; completed configurations are kept for historical goals.
 */
@Entity(tableName = "progression_configs")
data class ProgressionConfigEntity(
    @PrimaryKey
    @ColumnInfo(name = "effective_from_epoch_day")
    val effectiveFromEpochDay: Long,
    @ColumnInfo(name = "base_goal_ml")
    val baseGoalMl: Long,
    @ColumnInfo(name = "step_ml")
    val stepMl: Long,
    @ColumnInfo(name = "period_days")
    val periodDays: Int,
    @ColumnInfo(name = "max_goal_ml")
    val maxGoalMl: Long,
)

internal fun ProgressionConfigEntity.toDomain(): ProgressionConfig =
    ProgressionConfig(
        effectiveFromEpochDay = effectiveFromEpochDay,
        baseGoalMl = baseGoalMl,
        stepMl = stepMl,
        periodDays = periodDays,
        maxGoalMl = maxGoalMl,
    )

fun ProgressionConfigEntity.toDomainOrNull(): ProgressionConfig? = toDomain().takeIf { it.isValid() }

fun ProgressionConfig.toEntity(): ProgressionConfigEntity =
    ProgressionConfigEntity(
        effectiveFromEpochDay = effectiveFromEpochDay,
        baseGoalMl = baseGoalMl,
        stepMl = stepMl,
        periodDays = periodDays,
        maxGoalMl = maxGoalMl,
    )
