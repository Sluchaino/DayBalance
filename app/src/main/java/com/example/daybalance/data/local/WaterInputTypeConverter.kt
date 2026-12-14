package com.example.daybalance.data.local

import androidx.room.TypeConverter
import com.example.daybalance.domain.model.WaterInputType

class WaterInputTypeConverter {
    @TypeConverter
    fun fromWaterInputType(value: WaterInputType): String = value.name

    @TypeConverter
    fun toWaterInputType(value: String): WaterInputType = WaterInputType.valueOf(value)
}
