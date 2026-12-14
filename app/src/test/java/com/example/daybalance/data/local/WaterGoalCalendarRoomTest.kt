package com.example.daybalance.data.local

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.preferences.AppSettingsStore
import com.example.daybalance.data.repository.WaterGoalRepository
import com.example.daybalance.data.repository.WaterRepository
import com.example.daybalance.domain.model.WaterInputType
import com.example.daybalance.domain.statistics.WaterGoalCalendar
import com.example.daybalance.domain.statistics.WaterGoalDayStatus
import com.example.daybalance.domain.statistics.WaterGoalDayStatus.ACHIEVED
import com.example.daybalance.domain.statistics.WaterGoalDayStatus.MISSED
import com.example.daybalance.domain.statistics.WaterGoalDayStatus.NO_GOAL
import com.example.daybalance.domain.statistics.WaterGoalDayStatus.TODAY
import com.example.daybalance.domain.water.WaterPortion
import com.example.daybalance.ui.history.HistoryViewModel
import com.example.daybalance.ui.history.WaterGoalCalendarLoad
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WaterGoalCalendarRoomTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val store = ViewModelStore()
    private val preferencesScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val preferenceFile = File(context.filesDir, "water-calendar-test.preferences_pb")
    private val preferences = PreferenceDataStoreFactory.create(scope = preferencesScope) { preferenceFile }
    private lateinit var database: AppDatabase
    private val water get() = WaterRepository(database.waterEntryDao())
    private val goals get() = WaterGoalRepository(database.dailyWaterGoalDao())
    private val settings get() = AppSettingsStore(database.dailyWaterGoalDao(), preferences)
    private val clock = CalendarTestClock()
    private val timeChanges = MutableStateFlow(0)

    @Before fun setup() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        context.deleteDatabase(DB_NAME)
        preferenceFile.delete()
        database = openDatabase()
    }

    @After fun cleanup() {
        store.clear()
        database.close()
        preferencesScope.cancel()
        context.deleteDatabase(DB_NAME)
        preferenceFile.delete()
        Dispatchers.resetMain()
    }

    @Test fun addingWaterUpdatesOpenCalendar(): Unit = scenario {
        setInitialGoal()
        await(dayBefore, MISSED)
        add(dayBefore, 500)
        await(dayBefore, ACHIEVED)
    }

    @Test fun editingVolumeUpdatesOpenCalendar(): Unit = scenario {
        setInitialGoal()
        val id = add(dayBefore, 500)
        await(dayBefore, ACHIEVED)
        assertTrue(water.updateWaterPortion(id, portion(499), time(dayBefore)))
        await(dayBefore, MISSED)
    }

    @Test fun deletingWaterUpdatesOpenCalendar(): Unit = scenario {
        setInitialGoal()
        val id = add(dayBefore, 500)
        await(dayBefore, ACHIEVED)
        assertTrue(water.deleteWaterEntry(id))
        await(dayBefore, MISSED)
    }

    @Test fun movingWaterUpdatesBothDatesInOneMonth(): Unit = scenario {
        setInitialGoal()
        val id = add(dayBefore, 500)
        await(dayBefore, ACHIEVED)
        await(today, TODAY)
        assertTrue(water.updateWaterPortion(id, portion(500), time(today), today, ZoneOffset.UTC))
        awaitCalendar { it.status(dayBefore) == MISSED && it.status(today) == ACHIEVED }
    }

    @Test fun reachingGoalUpdatesTodayWithoutWaitingForDayEnd(): Unit = scenario {
        setInitialGoal()
        add(today, 499)
        await(today, TODAY)
        add(today, 1)
        await(today, ACHIEVED)
    }

    @Test fun openingDatabaseAgainRestoresSnapshotsAndCalculatedGoals() {
        val before = scenario {
            goals.setInitialGoal(dayBefore.minusDays(1).toEpochDay(), 500, 250, 1, 2_000)
            add(dayBefore, 700)
            add(today, 1_000)
            await(today, ACHIEVED).also { assertEquals(MISSED, it.status(dayBefore)) }
        }
        database.close()
        database = openDatabase()
        scenario {
            assertEquals(before, await(today, ACHIEVED))
            assertEquals(listOf(dayBefore.minusDays(1).toEpochDay()),
                goals.observeGoalHistoryThrough(today.toEpochDay()).first().map { it.effectiveDateEpochDay })
        }
    }

    @Test fun firstGoalImmediatelyChangesCurrentDayWithoutRewritingObservation(): Unit = scenario {
        add(dayBefore, 800)
        await(today, NO_GOAL)
        goals.setInitialGoal(today.toEpochDay(), 500)
        assertEquals(NO_GOAL, await(today, TODAY).status(dayBefore))
    }

    @Test fun nextProgressionAppliesAtAccountingBoundaryAndPreservesOldGoals(): Unit = scenario {
        goals.setInitialGoal(dayBefore.toEpochDay(), 500, 250, 1, 2_000)
        add(dayBefore, 500)
        add(today, 750)
        await(today, ACHIEVED)
        goals.scheduleProgressionChange(today.toEpochDay(), 1_200, 0, 1, 1_200)
        add(today.plusDays(1), 1_100)
        moveClock(today.plusDays(1), 12)
        await(today.plusDays(1), TODAY)
        goalCalendar.selectMonth(YearMonth.from(today))
        val calendar = await(today, ACHIEVED)
        assertEquals(ACHIEVED, calendar.status(dayBefore))
        assertEquals(ACHIEVED, calendar.status(today))
    }

    @Test fun changedDayStartRollsOverAtFourAndOpensNewMonth(): Unit = scenario {
        setInitialGoal()
        await(today, TODAY)
        settings.saveDayStartTime(LocalTime.of(4, 0), clock)
        val next = today.plusDays(1)
        moveClock(next, 2)
        assertEquals(today, settings.currentAccountingDay(clock).range.date)
        assertEquals(YearMonth.from(today), await(today, TODAY).month)
        moveClock(next, 4)
        assertEquals(YearMonth.from(next), await(next, TODAY).month)
        goalCalendar.selectMonth(YearMonth.from(today))
        await(today, MISSED)
    }

    @Test fun zoneChangeKeepsSavedEntryDayAndLetsAccountingRulesAdvanceDate(): Unit = scenario {
        setInitialGoal()
        add(today, 500)
        await(today, ACHIEVED)
        clock.deviceZone = ZoneId.of("Pacific/Kiritimati")
        timeChanges.value++
        val next = today.plusDays(1)
        assertEquals(next, clock.instant().atZone(clock.zone).toLocalDate())
        val state = settings.currentAccountingDay(clock)
        assertEquals(today, state.range.date)
        assertEquals(ACHIEVED, await(today, ACHIEVED).status(today))
        clock.now = Instant.ofEpochMilli(state.range.endMillisExclusive)
        timeChanges.value++
        await(next, TODAY)
        goalCalendar.selectMonth(YearMonth.from(today))
        await(today, ACHIEVED)
    }

    private fun <T> scenario(block: suspend HistoryViewModel.() -> T): T = runBlocking {
        val settings = settings
        val model = HistoryViewModel(
            water, goals, settings.waterSettings, clock,
            timeChanges = timeChanges.map { Unit }, settingsStore = settings, observeWeightEntries = { flowOf(emptyList()) },
        ).also { store.put("history", it) }
        val observer = launch(start = CoroutineStart.UNDISPATCHED) { model.goalCalendar.load.collect {} }
        try {
            model.block()
        } finally {
            observer.cancel()
            store.clear()
        }
    }

    private suspend fun HistoryViewModel.await(date: LocalDate, status: WaterGoalDayStatus) =
        awaitCalendar { it.status(date) == status }

    private suspend fun HistoryViewModel.awaitCalendar(predicate: (WaterGoalCalendar) -> Boolean) =
        withTimeout(8_000) {
            goalCalendar.load.filterIsInstance<WaterGoalCalendarLoad.Ready>().first { predicate(it.calendar) }.calendar
        }

    private fun WaterGoalCalendar.status(date: LocalDate) =
        weeks.asSequence().flatten().filterNotNull().firstOrNull { it.date == date }?.status

    private fun moveClock(date: LocalDate, hour: Int) {
        clock.now = date.atTime(hour, 0).toInstant(ZoneOffset.UTC)
        timeChanges.value++
    }

    private suspend fun setInitialGoal() {
        goals.setInitialGoal(dayBefore.toEpochDay(), 500, 0, 1, 500)
    }

    private suspend fun add(date: LocalDate, ml: Long) =
        water.addWaterPortion(portion(ml), time(date), time(date), ZoneOffset.UTC, date)

    private fun time(date: LocalDate) = date.atTime(11, 45).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun portion(ml: Long) = WaterPortion(WaterInputType.ML, ml, 1, ml)
    private fun openDatabase() = Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME).build()

    private class CalendarTestClock : Clock() {
        @Volatile var deviceZone: ZoneId = ZoneOffset.UTC
        @Volatile var now: Instant = Instant.parse("2026-11-30T12:00:00Z")
        override fun getZone(): ZoneId = deviceZone
        override fun instant(): Instant = now
        override fun withZone(zone: ZoneId): Clock = fixed(now, zone)
    }

    private companion object {
        const val DB_NAME = "water-goal-calendar.db"
        val today: LocalDate = LocalDate.of(2026, 11, 30)
        val dayBefore: LocalDate = today.minusDays(1)
    }
}
