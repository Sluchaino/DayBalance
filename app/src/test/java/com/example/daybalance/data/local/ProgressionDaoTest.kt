package com.example.daybalance.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.local.dao.DailyWaterGoalDao
import com.example.daybalance.data.local.entity.DailyWaterGoalEntity
import com.example.daybalance.data.local.entity.ProgressionConfigEntity
import com.example.daybalance.data.local.entity.WaterEntryEntity
import com.example.daybalance.domain.model.WaterInputType
import com.example.daybalance.domain.progression.ProgressionConfig
import com.example.daybalance.domain.water.MAX_DAILY_WATER_GOAL_ML
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
class ProgressionDaoTest {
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
    fun existingGoalStartsProgressionTodayWithoutRewritingHistory() = runTest {
        dao.upsert(goal(TODAY - 3, 1_000))

        dao.ensureProgression(TODAY)

        val config = dao.getEffectiveConfig(TODAY)
        assertNotNull(config)
        assertEquals(TODAY, config!!.effectiveFromEpochDay)
        assertEquals(1_000L, config.baseGoalMl)
        assertEquals(250L, config.stepMl)
        assertEquals(7, config.periodDays)
        assertEquals(2_000L, config.maxGoalMl)
        assertEquals(1_000L, dao.getEffectiveGoal(TODAY)?.goalMl)
        assertEquals(1_000L, dao.getEffectiveGoal(TODAY - 1)?.goalMl)
        assertEquals(1_000L, dao.getEffectiveGoal(TODAY - 3)?.goalMl)
    }

    @Test
    fun tenMissedDaysAreMaterializedAndRepeatedRunsAreIdempotent() = runTest {
        val firstDay = TODAY - 10
        insertConfig(firstDay, baseGoalMl = 500)
        dao.upsert(goal(firstDay, 500))

        dao.ensureProgression(TODAY)
        dao.ensureProgression(TODAY)
        dao.ensureProgression(TODAY)

        (0L..6L).forEach { index ->
            assertEquals(500L, dao.getEffectiveGoal(firstDay + index)?.goalMl)
        }
        (7L..10L).forEach { index ->
            assertEquals(750L, dao.getEffectiveGoal(firstDay + index)?.goalMl)
        }
        assertNull(dao.getNextGoalAfter(TODAY))
    }

    @Test
    fun noGoalMeansNoProgressionConfiguration() = runTest {
        dao.ensureProgression(TODAY)

        assertNull(dao.getEffectiveGoal(TODAY))
        assertNull(dao.getEffectiveConfig(TODAY))
        assertNull(dao.getNextGoalAfter(TODAY))
    }

    @Test
    fun legacyPendingGoalIsPreservedAsTheFirstPendingConfiguration() = runTest {
        dao.upsert(goal(TODAY, 1_000))
        dao.upsert(goal(TODAY + 1, 1_200))

        dao.ensureProgression(TODAY)

        assertEquals(1_000L, dao.getEffectiveGoal(TODAY)?.goalMl)
        assertEquals(1_200L, dao.getEffectiveGoal(TODAY + 1)?.goalMl)
        assertEquals(1_000L, dao.getEffectiveConfig(TODAY)?.baseGoalMl)
        assertEquals(1_200L, dao.getEffectiveConfig(TODAY + 1)?.baseGoalMl)

        dao.ensureProgression(TODAY + 8)

        assertEquals(1_000L, dao.getEffectiveGoal(TODAY)?.goalMl)
        assertEquals(1_200L, dao.getEffectiveGoal(TODAY + 7)?.goalMl)
        assertEquals(1_450L, dao.getEffectiveGoal(TODAY + 8)?.goalMl)
    }

    @Test
    fun scheduledChangeStartsANewPeriodTomorrowAndKeepsHistory() = runTest {
        val start = TODAY - 7
        dao.setInitialGoalWithProgression(
            todayEpochDay = start,
            goalMl = 1_000,
            stepMl = 250,
            periodDays = 7,
            maxGoalMl = 2_000,
        )
        dao.ensureProgression(TODAY)
        assertEquals(1_250L, dao.getEffectiveGoal(TODAY)?.goalMl)

        val change = dao.scheduleProgressionChange(
            todayEpochDay = TODAY,
            goalMl = 800,
            stepMl = 100,
            periodDays = 3,
            maxGoalMl = 1_000,
        )

        assertEquals(TODAY + 1, change.effectiveDateEpochDay)
        assertTrue(!change.appliedImmediately)
        assertEquals(1_250L, dao.getEffectiveGoal(TODAY)?.goalMl)
        assertEquals(800L, dao.getEffectiveGoal(TODAY + 1)?.goalMl)
        assertEquals(800L, dao.getEffectiveConfig(TODAY + 1)?.baseGoalMl)
        assertEquals(100L, dao.getEffectiveConfig(TODAY + 1)?.stepMl)
        assertEquals(3, dao.getEffectiveConfig(TODAY + 1)?.periodDays)
        assertEquals(1_000L, dao.getEffectiveConfig(TODAY + 1)?.maxGoalMl)

        dao.ensureProgression(TODAY + 4)

        assertEquals(800L, dao.getEffectiveGoal(TODAY + 3)?.goalMl)
        assertEquals(900L, dao.getEffectiveGoal(TODAY + 4)?.goalMl)
        (0L..6L).forEach { index ->
            assertEquals(1_000L, dao.getEffectiveGoal(start + index)?.goalMl)
        }
        assertEquals(1_250L, dao.getEffectiveGoal(TODAY)?.goalMl)
    }

    @Test
    fun zeroStepStopsTheProgression() = runTest {
        val start = TODAY - 20
        insertConfig(start, baseGoalMl = 500, stepMl = 0)
        dao.upsert(goal(start, 500))

        dao.ensureProgression(TODAY)

        (0L..20L).forEach { index ->
            assertEquals(500L, dao.getEffectiveGoal(start + index)?.goalMl)
        }
    }

    @Test
    fun goalStopsAtTheMaximum() = runTest {
        val start = TODAY - 20
        insertConfig(
            start,
            baseGoalMl = 1_900,
            stepMl = 250,
            periodDays = 7,
            maxGoalMl = 2_000,
        )
        dao.upsert(goal(start, 1_900))

        dao.ensureProgression(TODAY)

        assertEquals(1_900L, dao.getEffectiveGoal(start + 6)?.goalMl)
        assertEquals(2_000L, dao.getEffectiveGoal(start + 7)?.goalMl)
        assertEquals(2_000L, dao.getEffectiveGoal(start + 20)?.goalMl)
    }

    @Test
    fun periodOfOneDayIncreasesEveryDay() = runTest {
        val start = TODAY - 5
        insertConfig(start, baseGoalMl = 500, periodDays = 1)
        dao.upsert(goal(start, 500))

        dao.ensureProgression(TODAY)

        assertEquals(500L, dao.getEffectiveGoal(start)?.goalMl)
        assertEquals(750L, dao.getEffectiveGoal(start + 1)?.goalMl)
        assertEquals(1_000L, dao.getEffectiveGoal(start + 2)?.goalMl)
        assertEquals(1_250L, dao.getEffectiveGoal(start + 3)?.goalMl)
        assertEquals(1_500L, dao.getEffectiveGoal(start + 4)?.goalMl)
        assertEquals(1_750L, dao.getEffectiveGoal(start + 5)?.goalMl)
    }

    @Test
    fun restartAtThePeriodBoundaryDoesNotIncreaseTwice() = runTest {
        val start = TODAY - 7
        insertConfig(start, baseGoalMl = 500)
        dao.upsert(goal(start, 500))

        dao.ensureProgression(start + 6)
        assertEquals(500L, dao.getEffectiveGoal(start + 6)?.goalMl)

        dao.ensureProgression(TODAY)
        assertEquals(750L, dao.getEffectiveGoal(TODAY)?.goalMl)

        dao.ensureProgression(TODAY)
        assertEquals(750L, dao.getEffectiveGoal(TODAY)?.goalMl)
        assertNull(dao.getNextGoalAfter(TODAY))
    }

    @Test
    fun monthAndYearBoundaryIsHandledByEpochDays() = runTest {
        val start = LocalDate.of(2026, 12, 28).toEpochDay()
        val nextIncrease = LocalDate.of(2027, 1, 4).toEpochDay()
        insertConfig(start, baseGoalMl = 500)
        dao.upsert(goal(start, 500))

        dao.ensureProgression(nextIncrease)

        assertEquals(500L, dao.getEffectiveGoal(nextIncrease - 1)?.goalMl)
        assertEquals(750L, dao.getEffectiveGoal(nextIncrease)?.goalMl)
    }

    @Test
    fun dstBoundaryIsHandledByCalendarDays() = runTest {
        val start = LocalDate.of(2026, 3, 28).toEpochDay()
        val nextIncrease = LocalDate.of(2026, 4, 4).toEpochDay()
        insertConfig(start, baseGoalMl = 500)
        dao.upsert(goal(start, 500))

        dao.ensureProgression(nextIncrease)

        assertEquals(500L, dao.getEffectiveGoal(nextIncrease - 1)?.goalMl)
        assertEquals(750L, dao.getEffectiveGoal(nextIncrease)?.goalMl)
    }

    @Test
    fun hugeGoalsAreCappedWithoutOverflow() = runTest {
        val start = TODAY - 3
        val base = MAX_DAILY_WATER_GOAL_ML - 10
        insertConfig(
            start,
            baseGoalMl = base,
            stepMl = MAX_DAILY_WATER_GOAL_ML,
            periodDays = 1,
            maxGoalMl = MAX_DAILY_WATER_GOAL_ML,
        )
        dao.upsert(goal(start, base))

        dao.ensureProgression(TODAY)

        assertEquals(base, dao.getEffectiveGoal(start)?.goalMl)
        assertEquals(MAX_DAILY_WATER_GOAL_ML, dao.getEffectiveGoal(start + 1)?.goalMl)
        assertEquals(MAX_DAILY_WATER_GOAL_ML, dao.getEffectiveGoal(TODAY)?.goalMl)
    }

    @Test
    fun progressionDoesNotTouchWaterHistory() = runTest {
        val waterId = database.waterEntryDao().insert(
            WaterEntryEntity(
                inputType = WaterInputType.ML,
                quantity = 250,
                unitVolumeMl = 1,
                totalVolumeMl = 250,
                occurredAt = 1_000_000,
                createdAt = 1_000_000,
                zoneId = java.time.ZoneId.systemDefault().id,
                accountingEpochDay = java.time.Instant.ofEpochMilli(1_000_000).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay(),
            ),
        )
        assertTrue(waterId > 0)
        insertConfig(TODAY - 7, baseGoalMl = 500)
        dao.upsert(goal(TODAY - 7, 500))

        dao.ensureProgression(TODAY)

        assertEquals(
            250L,
            database.waterEntryDao().getTotalVolumeMlBetween(999_999, 1_000_001),
        )
    }

    @Test
    fun invalidInitialProgressionIsRejectedWithoutWriting() = runTest {
        try {
            dao.setInitialGoalWithProgression(
                todayEpochDay = TODAY,
                goalMl = 1_000,
                stepMl = 250,
                periodDays = 0,
                maxGoalMl = 2_000,
            )
            fail("Expected invalid progression to be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }

        assertNull(dao.getEffectiveGoal(TODAY))
        assertNull(dao.getEffectiveConfig(TODAY))
    }

    private suspend fun insertConfig(
        effectiveFromEpochDay: Long,
        baseGoalMl: Long,
        stepMl: Long = 250,
        periodDays: Int = 7,
        maxGoalMl: Long = 2_000,
    ) {
        val config = ProgressionConfig(
            effectiveFromEpochDay = effectiveFromEpochDay,
            baseGoalMl = baseGoalMl,
            stepMl = stepMl,
            periodDays = periodDays,
            maxGoalMl = maxGoalMl,
        )
        dao.upsertConfig(
            ProgressionConfigEntity(
                effectiveFromEpochDay = config.effectiveFromEpochDay,
                baseGoalMl = config.baseGoalMl,
                stepMl = config.stepMl,
                periodDays = config.periodDays,
                maxGoalMl = config.maxGoalMl,
            ),
        )
    }

    private fun goal(epochDay: Long, goalMl: Long) =
        DailyWaterGoalEntity(effectiveDateEpochDay = epochDay, goalMl = goalMl)

    private companion object {
        val TODAY: Long = LocalDate.of(2026, 11, 17).toEpochDay()
    }
}
