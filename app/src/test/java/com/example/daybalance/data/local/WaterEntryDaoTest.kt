package com.example.daybalance.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.local.dao.WaterEntryDao
import com.example.daybalance.data.local.entity.WaterEntryEntity
import com.example.daybalance.domain.model.WaterInputType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WaterEntryDaoTest {
    private lateinit var database: AppDatabase
    private lateinit var dao: WaterEntryDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.waterEntryDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun oneHundredMillilitersIsStoredWithMlSnapshot() = runTest {
        val id = dao.insert(entry(milliliters = 100, occurredAt = DAY_START + 9 * HOUR))

        val stored = dao.getEntriesBetween(DAY_START, DAY_END).single()

        assertTrue(id > 0)
        assertEquals(WaterInputType.ML, stored.inputType)
        assertEquals(100L, stored.quantity)
        assertEquals(1, stored.unitVolumeMl)
        assertEquals(100L, stored.totalVolumeMl)
        assertEquals(DAY_START + 9 * HOUR, stored.occurredAt)
        assertEquals(DAY_START + 9 * HOUR, stored.createdAt)
    }

    @Test
    fun severalEntriesAreStoredAndSummed() = runTest {
        dao.insert(entry(100, DAY_START + 8 * HOUR))
        dao.insert(entry(250, DAY_START + 12 * HOUR))
        dao.insert(entry(50, DAY_START + 18 * HOUR))

        val entries = dao.getEntriesBetween(DAY_START, DAY_END)
        val total = dao.getTotalVolumeMlBetween(DAY_START, DAY_END)

        assertEquals(3, entries.size)
        assertEquals(400L, total)
    }

    @Test
    fun emptyDayHasZeroTotal() = runTest {
        assertTrue(dao.getEntriesBetween(DAY_START, DAY_END).isEmpty())
        assertEquals(0L, dao.getTotalVolumeMlBetween(DAY_START, DAY_END))
    }

    @Test
    fun entriesFromPreviousDayAreExcludedFromTodayTotal() = runTest {
        dao.insert(entry(100, DAY_START - 1))
        dao.insert(entry(250, DAY_START + HOUR))

        val today = dao.getEntriesBetween(DAY_START, DAY_END)
        val previousDay = dao.getEntriesBetween(DAY_START - DAY_LENGTH, DAY_START)

        assertEquals(250L, dao.getTotalVolumeMlBetween(DAY_START, DAY_END))
        assertEquals(1, today.size)
        assertEquals(1, previousDay.size)
        assertEquals(100L, previousDay.single().totalVolumeMl)
    }

    @Test
    fun entryExactlyAtMidnightBelongsToNewDay() = runTest {
        dao.insert(entry(100, DAY_START - 1))
        dao.insert(entry(200, DAY_START))
        dao.insert(entry(300, DAY_END))

        val today = dao.getEntriesBetween(DAY_START, DAY_END)

        assertEquals(1, today.size)
        assertEquals(DAY_START, today.single().occurredAt)
        assertEquals(200L, dao.getTotalVolumeMlBetween(DAY_START, DAY_END))
    }

    @Test
    fun observeTotalEmitsAfterInsert() = runTest {
        val totalFlow = dao.observeTotalVolumeMlBetween(DAY_START, DAY_END)
        assertEquals(0L, totalFlow.first())

        dao.insert(entry(100, DAY_START + 10 * HOUR))
        assertEquals(100L, totalFlow.first { it == 100L })

        dao.insert(entry(50, DAY_START + 11 * HOUR))
        assertEquals(150L, totalFlow.first { it == 150L })
    }

    private fun entry(milliliters: Long, occurredAt: Long): WaterEntryEntity =
        WaterEntryEntity(
            inputType = WaterInputType.ML,
            quantity = milliliters,
            unitVolumeMl = 1,
            totalVolumeMl = milliliters,
            occurredAt = occurredAt,
            createdAt = occurredAt,
            zoneId = java.time.ZoneId.systemDefault().id,
            accountingEpochDay = java.time.Instant.ofEpochMilli(occurredAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay(),
        )

    private companion object {
        const val HOUR = 3_600_000L
        const val DAY_LENGTH = 24 * HOUR
        const val DAY_START = 1_000_000L
        const val DAY_END = DAY_START + DAY_LENGTH
    }
}
