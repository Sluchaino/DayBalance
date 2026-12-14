package com.example.daybalance.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.local.AppDatabase
import com.example.daybalance.data.local.entity.WaterEntryEntity
import com.example.daybalance.domain.model.WaterInputType
import com.example.daybalance.domain.water.WaterSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WaterSettingsHistoryTest {
    private lateinit var database: AppDatabase
    private lateinit var store: AppSettingsStore

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        store = AppSettingsStore(database.dailyWaterGoalDao(), FakePreferencesDataStore())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun savingNewVolumesDoesNotChangeStoredWaterEntries() = runTest {
        val dao = database.waterEntryDao()
        dao.insert(
            WaterEntryEntity(
                inputType = WaterInputType.GLASS,
                quantity = 2,
                unitVolumeMl = 350,
                totalVolumeMl = 700,
                occurredAt = 1_000,
                createdAt = 1_000,
                zoneId = java.time.ZoneId.systemDefault().id,
                accountingEpochDay = java.time.Instant.ofEpochMilli(1_000).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay(),
            ),
        )
        dao.insert(
            WaterEntryEntity(
                inputType = WaterInputType.ML,
                quantity = 100,
                unitVolumeMl = 1,
                totalVolumeMl = 100,
                occurredAt = 2_000,
                createdAt = 2_000,
                zoneId = java.time.ZoneId.systemDefault().id,
                accountingEpochDay = java.time.Instant.ofEpochMilli(2_000).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay(),
            ),
        )
        val before = dao.getEntriesBetween(START, END)

        store.saveWaterSettings(WaterSettings(glassVolumeMl = 400, sipVolumeMl = 25))

        val after = dao.getEntriesBetween(START, END)
        assertEquals(before, after)
        assertEquals(700L, after[0].totalVolumeMl)
        assertEquals(350, after[0].unitVolumeMl)
        assertEquals(2L, after[0].quantity)
        assertEquals(100L, after[1].totalVolumeMl)
        assertEquals(800L, dao.getTotalVolumeMlBetween(START, END))
    }

    private class FakePreferencesDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())

        override val data: Flow<Preferences> = state

        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences,
        ): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }

    private companion object {
        const val START = 0L
        const val END = 10_000L
    }
}
