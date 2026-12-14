package com.example.daybalance.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.local.dao.DailyWaterGoalDao
import com.example.daybalance.data.local.entity.DailyWaterGoalEntity
import com.example.daybalance.domain.water.MAX_DAILY_WATER_GOAL_ML
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DailyWaterGoalDaoTest {
    private lateinit var database: AppDatabase
    private lateinit var dao: DailyWaterGoalDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        dao = database.dailyWaterGoalDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun firstGoalAppliesImmediatelyAndHasNoHistory() = runTest {
        val change = dao.setGoal(TODAY, 1_000)

        assertEquals(TODAY, change?.effectiveDateEpochDay)
        assertTrue(change!!.appliedImmediately)
        assertEquals(1_000L, dao.getEffectiveGoal(TODAY)?.goalMl)
        assertEquals(1_000L, dao.getEffectiveGoal(TOMORROW)?.goalMl)
        assertNull(dao.getEffectiveGoal(YESTERDAY))
    }

    @Test
    fun laterChangeAppliesFromTheNextCalendarDay() = runTest {
        dao.setGoal(TODAY, 1_000)

        val change = dao.setGoal(TODAY, 1_200)

        assertEquals(TOMORROW, change?.effectiveDateEpochDay)
        assertFalse(change!!.appliedImmediately)
        assertEquals(1_000L, dao.getEffectiveGoal(TODAY)?.goalMl)
        assertEquals(1_200L, dao.getEffectiveGoal(TOMORROW)?.goalMl)
        assertEquals(1_200L, dao.getEffectiveGoal(TOMORROW + 1)?.goalMl)
    }

    @Test
    fun historicalGoalsAreNotRewritten() = runTest {
        dao.setGoal(TODAY, 1_000)
        dao.setGoal(TODAY, 1_200)

        dao.setGoal(TOMORROW, 1_500)

        assertEquals(1_000L, dao.getEffectiveGoal(TODAY)?.goalMl)
        assertEquals(1_200L, dao.getEffectiveGoal(TOMORROW)?.goalMl)
        assertEquals(1_500L, dao.getEffectiveGoal(TOMORROW + 1)?.goalMl)
    }

    @Test
    fun goalHistoryReturnsStoredGoalsInDateOrderAndExcludesPendingGoal() = runTest {
        val yesterday = DailyWaterGoalEntity(YESTERDAY, 700)
        val today = DailyWaterGoalEntity(TODAY, 800)
        dao.upsert(today)
        dao.upsert(yesterday)
        dao.upsert(DailyWaterGoalEntity(TOMORROW, 900))

        assertEquals(listOf(yesterday, today), dao.observeGoalHistoryThrough(TODAY).first())
        assertEquals(emptyList<DailyWaterGoalEntity>(), dao.observeGoalHistoryThrough(YESTERDAY - 1).first())
    }

    @Test
    fun repeatedChangesOnTheSameDayReplaceTheNextPendingGoal() = runTest {
        dao.setGoal(TODAY, 1_000)
        dao.setGoal(TODAY, 1_200)

        val change = dao.setGoal(TODAY, 1_500)

        assertEquals(TOMORROW, change?.effectiveDateEpochDay)
        assertEquals(1_000L, dao.getEffectiveGoal(TODAY)?.goalMl)
        assertEquals(1_500L, dao.getEffectiveGoal(TOMORROW)?.goalMl)
        assertEquals(1_500L, dao.getEffectiveGoal(TOMORROW + 1)?.goalMl)
    }

    @Test
    fun savingTheCurrentGoalDoesNotOverwriteAPendingChange() = runTest {
        dao.setGoal(TODAY, 1_000)
        dao.setGoal(TODAY, 1_200)

        val change = dao.setGoal(TODAY, 1_000)

        assertNull(change)
        assertEquals(1_000L, dao.getEffectiveGoal(TODAY)?.goalMl)
        assertEquals(1_200L, dao.getEffectiveGoal(TOMORROW)?.goalMl)
    }

    @Test
    fun initialObservationGoalAppliesTodayAndKeepsHistory() = runTest {
        dao.upsert(DailyWaterGoalEntity(YESTERDAY, 700))

        val change = dao.setInitialGoal(TODAY, 900)

        assertEquals(TODAY, change.effectiveDateEpochDay)
        assertTrue(change.appliedImmediately)
        assertEquals(700L, dao.getEffectiveGoal(YESTERDAY)?.goalMl)
        assertEquals(900L, dao.getEffectiveGoal(TODAY)?.goalMl)
        assertEquals(900L, dao.getEffectiveGoal(TOMORROW)?.goalMl)
    }

    @Test
    fun initialObservationGoalReplacesTodaysAndPendingGoals() = runTest {
        dao.setGoal(TODAY, 1_000)
        dao.setGoal(TODAY, 1_200)

        dao.setInitialGoal(TODAY, 900)

        assertEquals(900L, dao.getEffectiveGoal(TODAY)?.goalMl)
        assertEquals(900L, dao.getEffectiveGoal(TOMORROW)?.goalMl)
        assertEquals(900L, dao.getEffectiveGoal(TOMORROW + 1)?.goalMl)
    }

    @Test
    fun invalidInitialGoalValuesAreRejectedWithoutWriting() = runTest {
        listOf(0L, -1L, MAX_DAILY_WATER_GOAL_ML + 1).forEach { invalid ->
            try {
                dao.setInitialGoal(TODAY, invalid)
                fail("Expected invalid initial goal $invalid to be rejected")
            } catch (_: IllegalArgumentException) {
                // Expected.
            }
        }

        assertNull(dao.getEffectiveGoal(TODAY))
    }

    @Test
    fun invalidGoalValuesAreRejectedWithoutWriting() = runTest {
        listOf(0L, -1L, MAX_DAILY_WATER_GOAL_ML + 1).forEach { invalid ->
            try {
                dao.setGoal(TODAY, invalid)
                fail("Expected invalid goal $invalid to be rejected")
            } catch (_: IllegalArgumentException) {
                // Expected.
            }
        }

        assertNull(dao.getEffectiveGoal(TODAY))
    }

    private companion object {
        val TODAY: Long = LocalDate.of(2026, 11, 17).toEpochDay()
        val TOMORROW: Long = TODAY + 1
        val YESTERDAY: Long = TODAY - 1
    }
}
