package com.example.daybalance.data.preferences

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.local.AppDatabase
import com.example.daybalance.domain.progression.defaultProgressionConfig
import com.example.daybalance.data.repository.FoodRepository
import com.example.daybalance.data.repository.WaterGoalRepository
import com.example.daybalance.data.repository.WaterRepository
import com.example.daybalance.data.repository.WeightRepository
import com.example.daybalance.domain.model.FoodEventType
import com.example.daybalance.domain.model.WaterInputType
import com.example.daybalance.domain.water.calculateWaterGoalStreak
import com.example.daybalance.domain.time.currentDayRange
import com.example.daybalance.domain.time.EntryPlacement
import com.example.daybalance.domain.time.EntryTime
import com.example.daybalance.domain.time.resolveHistoryTime
import com.example.daybalance.domain.weight.WeightReminderSettings
import com.example.daybalance.domain.weight.nextOccurrence
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.io.IOException
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertTrue
import com.example.daybalance.domain.water.DEFAULT_GLASS_VOLUME_ML
import com.example.daybalance.domain.water.DEFAULT_SIP_VOLUME_ML
import com.example.daybalance.domain.water.MAX_GLASS_VOLUME_ML
import com.example.daybalance.domain.water.MAX_SIP_VOLUME_ML
import com.example.daybalance.domain.water.MIN_GLASS_VOLUME_ML
import com.example.daybalance.domain.water.MIN_SIP_VOLUME_ML
import com.example.daybalance.domain.water.WaterSettings
import com.example.daybalance.domain.water.WaterPortion
import com.example.daybalance.domain.water.WaterTrackingMode
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppSettingsStoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var settingsFile: File
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val databaseName = "water_settings_test.db"
    private lateinit var database: AppDatabase
    private val scopes = mutableListOf<CoroutineScope>()

    @Before
    fun setUp() {
        settingsFile = File(temporaryFolder.newFolder(), "app_settings.preferences_pb")
        database = openDatabase()
    }

    @After
    fun tearDown() {
        scopes.toList().forEach { closeScope(it) }
        database.close()
        context.deleteDatabase(databaseName)
    }

    @Test
    fun firstReadReturnsDefaultVolumes() = runTest {
        val store = newStore()

        assertEquals(
            WaterSettings(
                glassVolumeMl = DEFAULT_GLASS_VOLUME_ML,
                sipVolumeMl = DEFAULT_SIP_VOLUME_ML,
            ),
            store.waterSettings.first(),
        )
    }

    @Test
    fun savedVolumesAreReadBack() = runTest {
        val store = newStore()

        store.saveWaterSettings(WaterSettings(glassVolumeMl = 400, sipVolumeMl = 25))

        assertEquals(WaterSettings(400, 25), store.waterSettings.first())
    }

    @Test
    fun minimumAndMaximumVolumesAreStoredExactly() = runTest {
        val store = newStore()

        store.saveWaterSettings(
            WaterSettings(
                glassVolumeMl = MIN_GLASS_VOLUME_ML,
                sipVolumeMl = MIN_SIP_VOLUME_ML,
            ),
        )
        assertEquals(WaterSettings(1, 1), store.waterSettings.first())

        store.saveWaterSettings(
            WaterSettings(
                glassVolumeMl = MAX_GLASS_VOLUME_ML,
                sipVolumeMl = MAX_SIP_VOLUME_ML,
            ),
        )
        assertEquals(WaterSettings(2_000, 200), store.waterSettings.first())
    }

    @Test
    fun savedVolumesSurviveRoomReopen() = runBlocking {
        val firstScope = newScope()
        val firstStore = createStore(firstScope)
        firstStore.saveWaterSettings(WaterSettings(glassVolumeMl = 400, sipVolumeMl = 25))
        closeScope(firstScope)
        reopenDatabase()

        val reopenedStore = newStore()

        assertEquals(WaterSettings(400, 25), reopenedStore.waterSettings.first())
    }

    @Test
    fun trackingModeIsAbsentUntilTheInitialSetupIsCompleted() = runTest {
        val store = newStore()

        assertNull(store.waterTrackingMode.first())
    }

    @Test
    fun savedTrackingModesAreReadBack() = runTest {
        val store = newStore()

        store.startObservation(20_000L)
        assertEquals(WaterTrackingMode.OBSERVATION, store.waterTrackingMode.first())

        store.saveWaterSettings(progression = defaultProgressionConfig(20_001L, 750), initialGoal = true)
        assertEquals(WaterTrackingMode.GOAL, store.waterTrackingMode.first())

    }

    @Test
    fun trackingModeSurvivesRoomReopen() = runBlocking {
        val firstScope = newScope()
        val firstStore = createStore(firstScope)
        firstStore.startObservation(20_000L)
        closeScope(firstScope)
        reopenDatabase()

        val reopenedStore = newStore()

        assertEquals(WaterTrackingMode.OBSERVATION, reopenedStore.waterTrackingMode.first())
    }

    @Test
    fun observationStartIsStoredWithTheMode() = runTest {
        val store = newStore()

        store.startObservation(firstDayEpochDay = 20_000L)

        assertEquals(WaterTrackingMode.OBSERVATION, store.waterTrackingMode.first())
        assertEquals(20_000L, store.observationFirstDayEpochDay.first())
    }

    @Test
    fun choosingAGoalClearsTheObservationStart() = runTest {
        val store = newStore()
        store.startObservation(firstDayEpochDay = 20_000L)

        store.saveWaterSettings(progression = defaultProgressionConfig(20_001L, 750), initialGoal = true)

        assertEquals(WaterTrackingMode.GOAL, store.waterTrackingMode.first())
        assertNull(store.observationFirstDayEpochDay.first())
    }

    @Test
    fun repeatedStartDoesNotResetObservationDate() = runTest {
        val store = newStore()
        store.startObservation(firstDayEpochDay = 20_000L)

        store.startObservation(firstDayEpochDay = 20_004L)

        assertEquals(WaterTrackingMode.OBSERVATION, store.waterTrackingMode.first())
        assertEquals(20_000L, store.observationFirstDayEpochDay.first())
    }

    @Test
    fun observationStartSurvivesRoomReopen() = runBlocking {
        val firstScope = newScope()
        val firstStore = createStore(firstScope)
        firstStore.startObservation(firstDayEpochDay = 20_000L)
        closeScope(firstScope)
        reopenDatabase()

        val reopenedStore = newStore()

        assertEquals(WaterTrackingMode.OBSERVATION, reopenedStore.waterTrackingMode.first())
        assertEquals(20_000L, reopenedStore.observationFirstDayEpochDay.first())
    }

    @Test
    fun invalidVolumesAreRejectedWithoutChangingStoredValues() = runTest {
        val store = newStore()
        store.saveWaterSettings(WaterSettings(400, 25))

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                store.saveWaterSettings(WaterSettings(glassVolumeMl = 0, sipVolumeMl = 25))
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                store.saveWaterSettings(WaterSettings(glassVolumeMl = 400, sipVolumeMl = 201))
            }
        }

        assertEquals(WaterSettings(400, 25), store.waterSettings.first())
    }

    @Test
    fun importsLegacyPreferencesOnceAndKeepsRoomValuesOnReopen() = runBlocking {
        val scope = newScope()
        val legacy = PreferenceDataStoreFactory.create(scope = scope, produceFile = { settingsFile })
        legacy.edit {
            it[intPreferencesKey("glass_volume_ml")] = 400
            it[intPreferencesKey("sip_volume_ml")] = 27
            it[stringPreferencesKey("water_tracking_mode")] = "OBSERVATION"
            it[longPreferencesKey("observation_first_day_epoch_day")] = 20_000L
        }
        val store = AppSettingsStore(database.dailyWaterGoalDao(), legacy)
        assertEquals(WaterSettings(400, 27), store.waterSettings.first())
        assertEquals(WaterTrackingMode.OBSERVATION, store.waterTrackingMode.first())
        assertEquals(20_000L, store.observationFirstDayEpochDay.first())
        store.saveWaterSettings(WaterSettings(450, 28))

        reopenDatabase()
        val reopened = AppSettingsStore(database.dailyWaterGoalDao(), legacy)
        assertEquals(WaterSettings(450, 28), reopened.waterSettings.first())
        assertEquals(20_000L, reopened.observationFirstDayEpochDay.first())
        assertEquals(400, legacy.data.first()[intPreferencesKey("glass_volume_ml")])
    }

    @Test
    fun failedLegacyReadLeavesImportRetryableAndWaterSavesNeverWriteDataStore() = runBlocking {
        var failRead = true
        var writeAttempts = 0
        val glassKey = intPreferencesKey("glass_volume_ml")
        val legacy = object : DataStore<Preferences> {
            override val data = flow {
                if (failRead) throw IOException("Legacy read unavailable")
                emit(androidx.datastore.preferences.core.preferencesOf(glassKey to 410))
            }
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                writeAttempts++
                throw IOException("Legacy writes unavailable")
            }
        }
        val store = AppSettingsStore(database.dailyWaterGoalDao(), legacy)
        assertTrue(runCatching { store.waterSettings.first() }.exceptionOrNull() is IOException)
        assertNull(database.dailyWaterGoalDao().getSettings())

        reopenDatabase()
        failRead = false
        val reopened = AppSettingsStore(database.dailyWaterGoalDao(), legacy)
        assertEquals(WaterSettings(410, DEFAULT_SIP_VOLUME_ML), reopened.waterSettings.first())
        failRead = true
        reopened.saveWaterSettings(
            volumes = WaterSettings(450, 25),
            progression = defaultProgressionConfig(20_000L, 750),
            initialGoal = true,
        )
        assertEquals(WaterTrackingMode.GOAL, reopened.waterTrackingMode.first())
        assertEquals(0, writeAttempts)
    }

    @Test
    fun roomFailureRollsBackVolumesGoalProgressionAndModeThenRetryCommitsOnce() = runBlocking {
        val scope = newScope()
        var store = createStore(scope)
        store.startObservation(20_000L)
        val day = 20_004L
        val progression = defaultProgressionConfig(day, 750)
        val volumes = WaterSettings(425, 25)
        database.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_goal_mode BEFORE INSERT ON water_settings " +
                "WHEN NEW.mode = 'GOAL' BEGIN SELECT RAISE(ABORT, 'simulated failure'); END",
        )
        assertTrue(
            runCatching { store.saveWaterSettings(volumes, progression, initialGoal = true) }
                .exceptionOrNull() is SQLiteException,
        )
        assertNull(database.dailyWaterGoalDao().getEarliestGoal())
        assertNull(database.dailyWaterGoalDao().getEffectiveConfig(day))
        assertEquals(WaterSettings(), store.waterSettings.first())
        assertEquals(WaterTrackingMode.OBSERVATION, store.waterTrackingMode.first())
        assertEquals(20_000L, store.observationFirstDayEpochDay.first())
        closeScope(scope)

        reopenDatabase()
        database.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_goal_mode")
        store = newStore()
        assertEquals(WaterTrackingMode.OBSERVATION, store.waterTrackingMode.first())
        store.saveWaterSettings(volumes, progression, initialGoal = true)
        store.saveWaterSettings(volumes, progression.copy(effectiveFromEpochDay = day + 1), initialGoal = true)
        assertEquals(WaterTrackingMode.GOAL, store.waterTrackingMode.first())
        assertEquals(volumes, store.waterSettings.first())
        assertNull(store.observationFirstDayEpochDay.first())
        assertEquals(750L, database.dailyWaterGoalDao().getEffectiveGoal(day)?.goalMl)
        assertNull(database.dailyWaterGoalDao().getNextGoalAfter(day))
        assertNull(database.dailyWaterGoalDao().getNextConfigAfter(day))
    }

    @Test
    fun schedulingAfterClockRollbackKeepsPreviouslyReconciledGoals() = runBlocking {
        val store = newStore()
        val dao = database.dailyWaterGoalDao()
        val firstDay = 20_000L
        val initial = defaultProgressionConfig(firstDay, 750)
        store.saveWaterSettings(progression = initial, initialGoal = true)
        dao.ensureProgression(firstDay + 2)
        val change = store.saveWaterSettings(
            progression = initial.copy(effectiveFromEpochDay = firstDay + 1, baseGoalMl = 1_200),
        )

        assertEquals(firstDay + 3, change?.effectiveDateEpochDay)
        assertEquals(750L, dao.getEffectiveGoal(firstDay + 2)?.goalMl)
        assertEquals(1_200L, dao.getEffectiveGoal(firstDay + 3)?.goalMl)
    }

    @Test
    fun firstSaveAfterClockRollbackKeepsLegacyGoalsThatAreAheadOfTheDeviceDate() = runBlocking {
        val dao = database.dailyWaterGoalDao()
        val legacyDay = 20_002L
        dao.setInitialGoal(legacyDay, 750)
        dao.ensureProgression(legacyDay + 1)
        val store = newStore()
        val change = store.saveWaterSettings(
            progression = defaultProgressionConfig(legacyDay - 1, 1_200),
        )

        assertEquals(legacyDay + 2, change?.effectiveDateEpochDay)
        assertEquals(750L, dao.getEffectiveGoal(legacyDay)?.goalMl)
        assertEquals(750L, dao.getEffectiveGoal(legacyDay + 1)?.goalMl)
        assertEquals(1_200L, dao.getEffectiveGoal(legacyDay + 2)?.goalMl)
    }

    @Test
    fun accountingDayScheduleSurvivesRestartBeforeAndAfterTheReplacementBoundary() = runBlocking {
        val zone = ZoneOffset.UTC
        val now = Instant.parse("2026-12-10T18:00:00Z")
        val transition = Instant.parse("2026-12-11T04:00:00Z")
        val scope = newScope()
        val store = createStore(scope)
        assertEquals(LocalTime.MIDNIGHT, store.accountingDays(now, zone).dayStartTime)
        store.saveDayStartTime(LocalTime.NOON, Clock.fixed(now, zone))
        store.saveDayStartTime(LocalTime.of(4, 0), Clock.fixed(now, zone))
        closeScope(scope)

        val restoredScope = newScope()
        val restored = createStore(restoredScope)
        val before = restored.accountingDays(transition.minusMillis(1), zone)
        assertEquals(transition, before.pending?.start)
        assertEquals(LocalDate.of(2026, 12, 10), before.dayAt(now, zone).range.date)
        val after = restored.accountingDays(transition, zone)
        assertNull(after.pending)
        closeScope(restoredScope)
        val final = newStore().accountingDays(transition, zone)
        assertEquals(after, final)
        assertEquals(LocalDate.of(2026, 12, 11), final.dayAt(transition, zone).range.date)
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun accountingFlowRollsOverWhileOpenAndKeepsProgressionAndWeightAlignedIndependently() = runTest {
        val zone = ZoneOffset.UTC
        val store = newStore()
        val goals = WaterGoalRepository(database.dailyWaterGoalDao())
        val weight = WeightRepository(database.weightEntryDao())
        val start = Instant.parse("2026-12-11T03:59:59Z")
        val date = LocalDate.of(2026, 12, 10)
        val day = date.toEpochDay()
        val clock = object : Clock() {
            override fun getZone(): ZoneId = zone
            override fun withZone(zone: ZoneId): Clock = Clock.fixed(instant(), zone)
            override fun instant(): Instant = start.plusMillis(testScheduler.currentTime)
        }
        goals.setInitialGoal(day - 1, 500, 100, 2, 2_000)
        val fridayTime = LocalTime.of(4, 0)
        val reminder = WeightReminderSettings(enabled = true, day = DayOfWeek.FRIDAY, time = fridayTime)
        val reminderAt = reminder.nextOccurrence(start.atZone(zone), handledDate = null)
        store.saveWeightReminder(WeightReminderState(reminder, reminderAt, null))
        store.saveDayStartTime(LocalTime.of(4, 0), Clock.fixed(start.minusSeconds(12 * 3600), zone))
        weight.save(date.plusDays(1), 72_000, start)
        assertEquals(date.plusDays(1), currentDayRange(clock).date)

        val dates = store.observeAccountingDay(clock).map { it.range.date }.distinctUntilChanged().take(2).toList()
        val results = dates.map { accountingDate ->
            val epochDay = accountingDate.toEpochDay()
            goals.ensureProgression(epochDay)
            accountingDate to goals.getGoalForDate(epochDay)?.goalMl
        }
        assertEquals(listOf(date to 500L, date.plusDays(1) to 600L), results)
        assertEquals(72_000, weight.observeEntry(date.plusDays(1)).first()?.weightGrams)
        assertEquals(2, goals.getEffectiveProgression(day + 1)?.periodDays)
        assertEquals(date.plusDays(1).atTime(fridayTime).atZone(zone), reminderAt)
        assertEquals(WeightReminderState(reminder, reminderAt, null), store.readWeightReminder())
    }

    @Test
    fun dateAndZoneSignalsKeepStoredDatesAndFillMissedGoalsWithoutOverwritingThem() = runBlocking {
        val zone = ZoneOffset.UTC
        val date = LocalDate.of(2026, 12, 10)
        val start = Instant.parse("2026-12-10T18:00:00Z")
        val store = newStore()
        val water = WaterRepository(database.waterEntryDao())
        val food = FoodRepository(database.foodEventDao())
        val goals = WaterGoalRepository(database.dailyWaterGoalDao())
        val day = date.toEpochDay()
        goals.setInitialGoal(day, 500, 100, 2, 2_000)
        water.addMilliliters(500, start.toEpochMilli(), start.toEpochMilli(), zone)
        food.addEvent(FoodEventType.MAIN, start.toEpochMilli(), start.toEpochMilli(), zone)
        val waterBefore = water.observeEntries(day).first()
        val foodBefore = food.observeEvents(date).first()
        store.saveDayStartTime(LocalTime.of(4, 0), Clock.fixed(start, zone))

        val later = Instant.parse("2026-12-14T06:00:00Z")
        val newZone = ZoneId.of("Europe/Moscow")
        val changes = MutableStateFlow(Unit)
        val after = store.observeAccountingDay(Clock.fixed(later, newZone), changes).first()
        val afterDay = after.range.date.toEpochDay()
        assertEquals(day + 4, afterDay)
        goals.ensureProgression(afterDay)
        assertEquals(500L, goals.getGoalForDate(day)?.goalMl)
        assertEquals(600L, goals.getGoalForDate(day + 2)?.goalMl)
        assertEquals(700L, goals.getGoalForDate(afterDay)?.goalMl)
        assertEquals(waterBefore, water.observeEntries(day).first())
        assertEquals(foodBefore, food.observeEvents(date).first())
        assertEquals(500L, water.observeDailyTotals(day..afterDay).first().single().totalMl)
        val history = goals.observeGoalHistoryThrough(afterDay).first()
        val historicalGoals = goals.observeHistoricalGoals(day..afterDay).first()
        val streak = calculateWaterGoalStreak(waterBefore, historicalGoals, afterDay, 0)
        assertEquals(0L, streak.currentDays)
        assertEquals(1L, streak.bestDays)

        val rolledBack = store.accountingDays(start, zone)
        assertEquals(date, rolledBack.dayAt(start, zone).range.date)
        goals.ensureProgression(day)
        assertEquals(history, goals.observeGoalHistoryThrough(afterDay).first())
    }

    @Test
    fun defaultScheduleAndLegacyRowsSurviveZoneChangesAndReopen() = runBlocking {
        val tokyo = ZoneId.of("Asia/Tokyo")
        val losAngeles = ZoneId.of("America/Los_Angeles")
        val now = Instant.parse("2026-12-10T00:00:00Z")
        val legacyDate = LocalDate.of(2026, 12, 9)
        val originalScope = newScope()
        val store = createStore(originalScope)
        val water = WaterRepository(database.waterEntryDao())
        val food = FoodRepository(database.foodEventDao())
        val oldMillis = now.toEpochMilli()
        val oldWaterId = water.addMilliliters(150, oldMillis, oldMillis, losAngeles)
        val oldFoodId = food.addEvent(FoodEventType.MAIN, oldMillis, oldMillis, losAngeles)
        val current = store.currentAccountingDay(Clock.fixed(now, tokyo)).period
        val pending = store.accountingDays(now, losAngeles).pending!!
        closeScope(originalScope)
        reopenDatabase()

        val reopened = newStore()
        val before = reopened.accountingDays(pending.start.minusMillis(1), losAngeles)
        assertEquals(tokyo, before.dayAt(pending.start.minusMillis(1), losAngeles).zone)
        val after = reopened.accountingDays(pending.start, losAngeles)
        assertEquals(losAngeles, after.dayAt(pending.start, losAngeles).zone)
        val returned = reopened.accountingDays(pending.start.plusSeconds(3600), tokyo)
        assertEquals(after.dayFor(current.range.date, losAngeles), returned.dayFor(current.range.date, tokyo))
        assertEquals(
            EntryTime.Valid(EntryPlacement(oldMillis, current.range.date, tokyo)),
            returned.resolveHistoryTime(current.range.date, "09:00", pending.start, tokyo),
        )
        val oldWater = WaterRepository(database.waterEntryDao()).observeEntries(legacyDate.toEpochDay()).first().single()
        val oldFood = FoodRepository(database.foodEventDao()).observeEvents(legacyDate).first().single()
        assertEquals(oldWaterId, oldWater.id)
        assertEquals(oldFoodId, oldFood.id)
        assertEquals(losAngeles.id, oldWater.zoneId)
        assertEquals(losAngeles.id, oldFood.zoneId)
    }

    @Test
    fun concurrentSavesAtTheZoneBoundaryUseOnePeriodAndInsertEachEntryOnce() = runBlocking {
        val tokyo = ZoneId.of("Asia/Tokyo")
        val losAngeles = ZoneId.of("America/Los_Angeles")
        val now = Instant.parse("2026-12-10T00:00:00Z")
        val store = newStore()
        val water = WaterRepository(database.waterEntryDao())
        val food = FoodRepository(database.foodEventDao())
        store.currentAccountingDay(Clock.fixed(now, tokyo))
        val boundary = store.accountingDays(now, losAngeles).pending!!.start
        val date = store.accountingDays(boundary.minusMillis(1), losAngeles).pending!!.firstDate
        val clock = Clock.fixed(boundary, losAngeles)
        List(8) { index ->
            async(Dispatchers.Default) {
                val state = store.currentAccountingDay(clock)
                val expected = EntryPlacement(boundary.toEpochMilli(), date, losAngeles)
                assertEquals(EntryTime.Valid(expected), state.days.resolveHistoryTime(date, "00:00", boundary, losAngeles))
                val millis = state.now.toEpochMilli()
                val period = state.period
                water.addWaterPortion(
                    WaterPortion(WaterInputType.ML, 100L + index, 1, 100L + index),
                    millis, millis, period.zone, period.range.date,
                )
                food.addEvent(FoodEventType.SNACK, millis, millis, period.zone, period.range.date)
            }
        }.awaitAll()
        val waterRows = water.observeEntries(date.toEpochDay()).first()
        val foodRows = food.observeEvents(date).first()
        assertEquals((100L..107L).toList(), waterRows.map { it.totalVolumeMl }.sorted())
        assertEquals(8, foodRows.map { it.id }.distinct().size)
        assertEquals(8, foodRows.size)
        assertEquals(listOf(losAngeles.id), waterRows.map { it.zoneId }.distinct())
        assertEquals(listOf(losAngeles.id), foodRows.map { it.zoneId }.distinct())
        assertTrue(water.observeEntries(date.minusDays(1).toEpochDay()).first().isEmpty())
        assertTrue(food.observeEvents(date.minusDays(1)).first().isEmpty())
    }

    private fun openDatabase(): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, databaseName).build()

    private fun reopenDatabase() {
        database.close()
        database = openDatabase()
    }

    private fun newStore(): AppSettingsStore = createStore(newScope())

    private fun newScope(): CoroutineScope =
        CoroutineScope(Dispatchers.IO + SupervisorJob()).also(scopes::add)

    private fun createStore(scope: CoroutineScope): AppSettingsStore =
        AppSettingsStore(
            database.dailyWaterGoalDao(),
            PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { settingsFile },
            ),
        )

    private fun closeScope(scope: CoroutineScope) {
        scope.cancel()
        runBlocking {
            scope.coroutineContext[Job]?.cancelAndJoin()
        }
        scopes.remove(scope)
    }
}
