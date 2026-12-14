package com.example.daybalance.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.local.entity.WaterEntryEntity
import com.example.daybalance.data.local.entity.WaterSettingsEntity
import com.example.daybalance.data.repository.WaterRepository
import com.example.daybalance.domain.model.WaterInputType
import com.example.daybalance.domain.time.AccountingDays
import com.example.daybalance.domain.water.ObservationAverage
import com.example.daybalance.domain.water.WaterPortion
import com.example.daybalance.domain.water.WaterTrackingMode
import com.example.daybalance.domain.water.calculateObservationAverage
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WaterEntryPersistenceTest {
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
    fun waterEntriesSurviveDatabaseReopen() = runTest {
        val dao = database!!.waterEntryDao()
        dao.insert(entry(100, TODAY_START + 9 * HOUR))
        dao.insert(entry(250, TODAY_START + 13 * HOUR))

        reopenDatabase()

        val reopenedDao = database!!.waterEntryDao()
        val entries = reopenedDao.getEntriesBetween(TODAY_START, TOMORROW_START)

        assertEquals(2, entries.size)
        assertEquals(350L, reopenedDao.getTotalVolumeMlBetween(TODAY_START, TOMORROW_START))
        assertEquals(
            listOf(100L, 250L),
            entries.map { it.totalVolumeMl },
        )
        assertEquals(
            listOf(1, 1),
            entries.map { it.unitVolumeMl },
        )
        assertEquals(
            listOf(WaterInputType.ML, WaterInputType.ML),
            entries.map { it.inputType },
        )
    }

    @Test
    fun glassAndSipEntriesSurviveReopenWithTheirSnapshots() = runTest {
        val dao = database!!.waterEntryDao()
        dao.insert(
            WaterEntryEntity(
                inputType = WaterInputType.GLASS,
                quantity = 2,
                unitVolumeMl = 350,
                totalVolumeMl = 700,
                occurredAt = TODAY_START + 8 * HOUR,
                createdAt = TODAY_START + 8 * HOUR,
                zoneId = java.time.ZoneId.systemDefault().id,
                accountingEpochDay = java.time.Instant.ofEpochMilli(TODAY_START + 8 * HOUR).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay(),
            ),
        )
        dao.insert(
            WaterEntryEntity(
                inputType = WaterInputType.SIP,
                quantity = 3,
                unitVolumeMl = 20,
                totalVolumeMl = 60,
                occurredAt = TODAY_START + 9 * HOUR,
                createdAt = TODAY_START + 9 * HOUR,
                zoneId = java.time.ZoneId.systemDefault().id,
                accountingEpochDay = java.time.Instant.ofEpochMilli(TODAY_START + 9 * HOUR).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay(),
            ),
        )

        reopenDatabase()

        val reopenedDao = database!!.waterEntryDao()
        val entries = reopenedDao.getEntriesBetween(TODAY_START, TOMORROW_START)

        assertEquals(2, entries.size)
        assertEquals(760L, reopenedDao.getTotalVolumeMlBetween(TODAY_START, TOMORROW_START))
        assertEquals(
            listOf(WaterInputType.GLASS, WaterInputType.SIP),
            entries.map { it.inputType },
        )
        assertEquals(listOf(2L, 3L), entries.map { it.quantity })
        assertEquals(listOf(350, 20), entries.map { it.unitVolumeMl })
        assertEquals(listOf(700L, 60L), entries.map { it.totalVolumeMl })
    }

    @Test
    fun previousDayWaterIsKeptButExcludedFromToday() = runTest {
        val dao = database!!.waterEntryDao()
        dao.insert(entry(100, TODAY_START - 1))
        dao.insert(entry(250, TODAY_START))

        reopenDatabase()

        val reopenedDao = database!!.waterEntryDao()
        assertEquals(250L, reopenedDao.getTotalVolumeMlBetween(TODAY_START, TOMORROW_START))
        assertEquals(
            100L,
            reopenedDao.getTotalVolumeMlBetween(TODAY_START - DAY_LENGTH, TODAY_START),
        )
    }

    @Test
    fun observationSurvivesDatabaseReopenWithChangedDayStartAndZone() = runTest {
        val moscow = ZoneId.of("Europe/Moscow")
        val newYork = ZoneId.of("America/New_York")
        fun time(day: Int, hour: Int): Instant =
            LocalDate.of(2026, 11, day).atTime(hour, 0).atZone(moscow).toInstant()

        val startedAt = time(13, 12)
        val original = AccountingDays().reconcile(startedAt, moscow)
        val firstDay = original.dayAt(startedAt, moscow).range.date.plusDays(1).toEpochDay()
        val goals = database!!.dailyWaterGoalDao()
        goals.insertSettingsIfAbsent(WaterSettingsEntity())
        goals.startObservation(firstDay)

        val schedule = original.changeTime(time(14, 12), LocalTime.of(4, 0), moscow)
        val water = WaterRepository(database!!.waterEntryDao())
        for ((instant, ml) in listOf(
            startedAt to 1_000L, time(15, 2) to 500L, time(16, 8) to 700L, time(17, 8) to 600L,
        )) {
            val day = schedule.dayAt(instant, moscow)
            val millis = instant.toEpochMilli()
            water.addWaterPortion(
                WaterPortion(WaterInputType.ML, ml, 1, ml), millis, millis, day.zone, day.range.date,
            )
        }

        val zoneChangedAt = time(17, 9)
        val changed = schedule.reconcile(zoneChangedAt, moscow).reconcile(zoneChangedAt, newYork)
        assertEquals(LocalDate.of(2026, 11, 17), changed.dayAt(zoneChangedAt, newYork).range.date)
        val nextBoundary = checkNotNull(changed.pending).start
        val reopenedSchedule = changed.reconcile(nextBoundary, newYork)
        val today = reopenedSchedule.dayAt(nextBoundary, newYork).range.date.toEpochDay()
        assertEquals(LocalDate.of(2026, 11, 18).toEpochDay(), today)

        reopenDatabase()
        val reopened = checkNotNull(database)
        val settings = checkNotNull(reopened.dailyWaterGoalDao().getSettings())
        val storedFirstDay = checkNotNull(settings.observationFirstDay)
        assertEquals(WaterTrackingMode.OBSERVATION.name, settings.mode)
        assertEquals(firstDay, storedFirstDay)
        val entries = WaterRepository(reopened.waterEntryDao()).observeEntries(storedFirstDay, today).first()
        assertEquals(listOf(firstDay, firstDay + 2, firstDay + 3), entries.map { it.accountingEpochDay })
        assertEquals(time(15, 2).toEpochMilli(), entries.first().occurredAt)
        assertEquals(ObservationAverage(2, 1_200), calculateObservationAverage(entries, storedFirstDay, today - 1))
        assertEquals(ObservationAverage(3, 1_800, 600), calculateObservationAverage(entries, storedFirstDay, today))
        assertNull(reopened.dailyWaterGoalDao().getEffectiveGoal(today))
        assertNull(reopened.dailyWaterGoalDao().getEffectiveConfig(today))
    }

    @Test
    fun changedEntriesAndDeletionSurviveReopenWithoutAffectingOtherDays() = runTest {
        val oldTime = TODAY_START - HOUR
        val original = entry(100, oldTime)
        val accountingDay = original.accountingEpochDay
        val repository = WaterRepository(database!!.waterEntryDao())
        val editedId = database!!.waterEntryDao().insert(original)
        val deletedId = database!!.waterEntryDao().insert(original)
        val otherDay = original.copy(
            accountingEpochDay = accountingDay + 1,
            occurredAt = oldTime + DAY_LENGTH,
        )
        val otherId = database!!.waterEntryDao().insert(otherDay)
        val earlier = oldTime - 60_000
        assertTrue(repository.updateWaterPortion(editedId, WaterPortion(WaterInputType.SIP, 4, 25, 100), earlier))
        assertTrue(repository.deleteWaterEntry(deletedId))
        assertFalse(repository.deleteWaterEntry(deletedId))

        reopenDatabase()

        val dao = database!!.waterEntryDao()
        assertEquals(
            original.copy(id = editedId, inputType = WaterInputType.SIP, quantity = 4, unitVolumeMl = 25, occurredAt = earlier),
            dao.observeEntriesByDay(accountingDay, accountingDay + 1).first().single(),
        )
        assertEquals(otherDay.copy(id = otherId), dao.observeEntriesByDay(accountingDay + 1, accountingDay + 2).first().single())
    }

    @Test
    fun failedRoomUpdateAndDeleteLeaveOriginalRowIntactAndCanBeRetried() = runTest {
        val dao = database!!.waterEntryDao()
        val repository = WaterRepository(dao)
        val original = entry(100, TODAY_START)
        val id = dao.insert(original)
        val day = original.accountingEpochDay
        val updated = WaterPortion(WaterInputType.ML, 200, 1, 200)
        withContext(Dispatchers.IO) {
            val sql = database!!.openHelper.writableDatabase
            sql.execSQL("CREATE TRIGGER fail_water_update BEFORE UPDATE ON water_entries BEGIN SELECT RAISE(ABORT, 'test'); END")
            sql.execSQL("CREATE TRIGGER fail_water_delete BEFORE DELETE ON water_entries BEGIN SELECT RAISE(ABORT, 'test'); END")
        }

        assertTrue(runCatching { repository.updateWaterPortion(id, updated, TODAY_START) }.isFailure)
        assertTrue(runCatching { repository.deleteWaterEntry(id) }.isFailure)
        assertEquals(original.copy(id = id), dao.observeEntriesByDay(day, day + 1).first().single())

        withContext(Dispatchers.IO) {
            val sql = database!!.openHelper.writableDatabase
            sql.execSQL("DROP TRIGGER fail_water_update")
            sql.execSQL("DROP TRIGGER fail_water_delete")
        }
        assertTrue(repository.updateWaterPortion(id, updated, TODAY_START))
        assertEquals(200L, dao.observeTotalForDay(day).first())
        assertTrue(repository.deleteWaterEntry(id))
        assertEquals(0L, dao.observeTotalForDay(day).first())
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
        const val DB_NAME = "water_entry_persistence_test.db"
        const val HOUR = 3_600_000L
        const val DAY_LENGTH = 24 * HOUR
        const val TODAY_START = 1_000_000_000L
        const val TOMORROW_START = TODAY_START + DAY_LENGTH
    }
}
