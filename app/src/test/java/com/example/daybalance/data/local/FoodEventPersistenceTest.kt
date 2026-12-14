package com.example.daybalance.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.local.entity.FoodEventEntity
import com.example.daybalance.domain.model.FoodEventType
import kotlinx.coroutines.flow.first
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
class FoodEventPersistenceTest {
    private lateinit var context: Context
    private var database: AppDatabase? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB_NAME)
        database = openDatabase()
    }

    @After
    fun tearDown() {
        database?.close()
        database = null
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun bothEventTypesSurviveDatabaseReopen() = runTest {
        val dao = database!!.foodEventDao()
        dao.insert(
            FoodEventEntity(
                eventType = FoodEventType.MAIN,
                occurredAt = TODAY_START + 9 * HOUR + 15 * MINUTE,
                createdAt = TODAY_START + 9 * HOUR + 15 * MINUTE,
                accountingEpochDay = Math.floorDiv(TODAY_START + 9 * HOUR + 15 * MINUTE, 24 * HOUR),
                zoneId = "UTC",
            ),
        )
        dao.insert(
            FoodEventEntity(
                eventType = FoodEventType.SNACK,
                occurredAt = TODAY_START + 11 * HOUR + 30 * MINUTE,
                createdAt = TODAY_START + 11 * HOUR + 31 * MINUTE,
                accountingEpochDay = Math.floorDiv(TODAY_START + 11 * HOUR + 30 * MINUTE, 24 * HOUR),
                zoneId = "UTC",
            ),
        )

        reopenDatabase()

        val events = database!!.foodEventDao()
            .observeEventsForDay(TODAY_START / (24 * HOUR)).first()

        assertEquals(2, events.size)
        assertEquals(
            listOf(FoodEventType.MAIN, FoodEventType.SNACK),
            events.map { it.eventType },
        )
        assertEquals(
            listOf(
                TODAY_START + 9 * HOUR + 15 * MINUTE,
                TODAY_START + 11 * HOUR + 30 * MINUTE,
            ),
            events.map { it.occurredAt },
        )
        assertEquals(
            listOf(
                TODAY_START + 9 * HOUR + 15 * MINUTE,
                TODAY_START + 11 * HOUR + 31 * MINUTE,
            ),
            events.map { it.createdAt },
        )
    }

    @Test
    fun previousDayEventsAreKeptAndOnlyCurrentDayIsQueried() = runTest {
        val dao = database!!.foodEventDao()
        dao.insert(
            FoodEventEntity(
                eventType = FoodEventType.MAIN,
                occurredAt = TODAY_START - 1,
                createdAt = TODAY_START - 1,
                accountingEpochDay = Math.floorDiv(TODAY_START - 1, 24 * HOUR),
                zoneId = "UTC",
            ),
        )
        dao.insert(
            FoodEventEntity(
                eventType = FoodEventType.SNACK,
                occurredAt = TODAY_START,
                createdAt = TODAY_START,
                accountingEpochDay = Math.floorDiv(TODAY_START, 24 * HOUR),
                zoneId = "UTC",
            ),
        )

        reopenDatabase()

        val reopenedDao = database!!.foodEventDao()
        val today = reopenedDao.observeEventsForDay(TODAY_START / (24 * HOUR)).first()
        val yesterday = reopenedDao.observeEventsForDay(TODAY_START / (24 * HOUR) - 1).first()

        assertEquals(1, today.size)
        assertEquals(TODAY_START, today.single().occurredAt)
        assertEquals(1, yesterday.size)
        assertEquals(TODAY_START - 1, yesterday.single().occurredAt)
    }

    private fun openDatabase(): AppDatabase = Room.databaseBuilder(
        context.applicationContext,
        AppDatabase::class.java,
        DB_NAME,
    ).build()

    private fun reopenDatabase() {
        database?.close()
        database = openDatabase()
    }

    private companion object {
        const val DB_NAME = "food_event_persistence_test.db"
        const val HOUR = 3_600_000L
        const val MINUTE = 60_000L
        const val TODAY_START = 12 * 24 * HOUR
    }
}
