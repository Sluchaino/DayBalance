package com.example.daybalance

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.example.daybalance.data.local.AppDatabase
import com.example.daybalance.data.local.entity.WaterSettingsEntity
import com.example.daybalance.data.preferences.appSettingsDataStore
import com.example.daybalance.domain.water.WaterTrackingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/** Gives each Robolectric UI test an empty database and the default water settings. */
fun resetAppData(context: Context, completeOnboarding: Boolean = true) {
    runBlocking {
        withContext(Dispatchers.IO) {
            context.applicationContext.appSettingsDataStore.edit { it.clear() }
            val database = AppDatabase.getInstance(context.applicationContext)
            database.clearAllTables()
            if (completeOnboarding) {
                database.dailyWaterGoalDao().upsertSettings(WaterSettingsEntity(mode = WaterTrackingMode.GOAL.name))
            }
        }
    }
}
