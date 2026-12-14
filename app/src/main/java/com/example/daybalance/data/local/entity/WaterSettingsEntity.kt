package com.example.daybalance.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.daybalance.domain.water.DEFAULT_GLASS_VOLUME_ML
import com.example.daybalance.domain.water.DEFAULT_SIP_VOLUME_ML

@Entity(tableName = "water_settings")
data class WaterSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val glassVolumeMl: Int = DEFAULT_GLASS_VOLUME_ML,
    val sipVolumeMl: Int = DEFAULT_SIP_VOLUME_ML,
    val mode: String? = null,
    val observationFirstDay: Long? = null,
    val reconciledThroughDay: Long? = null,
)
