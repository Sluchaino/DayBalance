package com.example.daybalance.data.local

import androidx.room.TypeConverter
import com.example.daybalance.domain.model.FoodEventType

class FoodEventTypeConverter {
    @TypeConverter
    fun fromFoodEventType(value: FoodEventType): String = value.name

    @TypeConverter
    fun toFoodEventType(value: String): FoodEventType = FoodEventType.valueOf(value)
}
