package com.example.daybalance.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.local.entity.DailyWaterGoalEntity
import com.example.daybalance.data.repository.WaterGoalRepository
import com.example.daybalance.data.repository.WaterRepository
import com.example.daybalance.domain.water.WaterGoalStreak
import com.example.daybalance.domain.water.calculateWaterGoalStreak
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone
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
class DailyWaterGoalPersistenceTest {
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
    fun currentAndPendingGoalsSurviveDatabaseReopen() = runTest {
        val dao = database!!.dailyWaterGoalDao()
        dao.setGoal(TODAY, 1_000)
        dao.setGoal(TODAY, 1_200)

        reopenDatabase()

        val reopenedDao = database!!.dailyWaterGoalDao()
        assertEquals(1_000L, reopenedDao.getEffectiveGoal(TODAY)?.goalMl)
        assertEquals(1_200L, reopenedDao.getEffectiveGoal(TOMORROW)?.goalMl)
        assertEquals(1_200L, reopenedDao.getEffectiveGoal(TOMORROW + 1)?.goalMl)
    }

    @Test
    fun missingSnapshotAndStoredAccountingDatesRestoreStreakAfterReopenInAnotherZone() = runTest {
        val firstDay = TODAY - 2
        val missingDay = TODAY - 1
        val dao = checkNotNull(database).dailyWaterGoalDao()
        dao.setInitialGoalWithProgression(firstDay, 500, 250, 1, 2_000)
        dao.upsert(DailyWaterGoalEntity(TODAY, 1_000))
        val moscow = ZoneId.of("Europe/Moscow")
        val water = WaterRepository(checkNotNull(database).waterEntryDao())
        for ((day, ml) in listOf(firstDay to 500L, missingDay to 600L, TODAY to 1_000L)) {
            val time = LocalDate.ofEpochDay(day).atTime(0, 15).atZone(moscow).toInstant().toEpochMilli()
            water.addMilliliters(ml, time, time, moscow)
        }

        suspend fun readStreak(): WaterGoalStreak {
            val db = checkNotNull(database)
            val goals = WaterGoalRepository(db.dailyWaterGoalDao())
            val entries = WaterRepository(db.waterEntryDao())
            val history = goals.observeHistoricalGoals(firstDay..TODAY).first()
            assertEquals(750L, history.goalOn(missingDay))
            return calculateWaterGoalStreak(
                entries.observeEntries(firstDay, TODAY).first(), history, TODAY,
                entries.observeDailyTotalMl(TODAY).first(),
            )
        }

        val originalZone = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone(moscow.id))
            val before = readStreak()
            assertEquals(WaterGoalStreak(1, 1), before)
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            reopenDatabase()

            val reopened = checkNotNull(database)
            val stored = WaterRepository(reopened.waterEntryDao()).observeEntries(missingDay).first().single()
            val dateInNewZone = Instant.ofEpochMilli(stored.occurredAt).atZone(ZoneId.systemDefault()).toLocalDate()
            assertEquals(missingDay - 1, dateInNewZone.toEpochDay())
            assertEquals(missingDay, stored.accountingEpochDay)
            assertEquals(listOf(firstDay, TODAY), reopened.dailyWaterGoalDao().observeGoalHistoryThrough(TODAY)
                .first().map { it.effectiveDateEpochDay })
            assertEquals(before, readStreak())
        } finally {
            TimeZone.setDefault(originalZone)
        }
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
        const val DB_NAME = "daily_water_goal_persistence_test.db"
        val TODAY: Long = LocalDate.of(2026, 11, 17).toEpochDay()
        val TOMORROW: Long = TODAY + 1
    }
}
