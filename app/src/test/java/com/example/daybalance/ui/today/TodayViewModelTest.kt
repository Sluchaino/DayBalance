package com.example.daybalance.ui.today

import com.example.daybalance.data.local.FakeDailyWaterGoalDao
import com.example.daybalance.data.local.dao.FoodEventDao
import com.example.daybalance.data.local.dao.WaterEntryDao
import com.example.daybalance.data.local.entity.DailyWaterGoalEntity
import com.example.daybalance.data.local.entity.FoodEventEntity
import com.example.daybalance.data.local.entity.WaterEntryEntity
import com.example.daybalance.data.preferences.AppSettingsStore
import com.example.daybalance.data.repository.FoodRepository
import com.example.daybalance.data.repository.WaterGoalRepository
import com.example.daybalance.data.repository.WaterRepository
import com.example.daybalance.domain.model.FoodEventType
import com.example.daybalance.domain.model.WaterInputType
import com.example.daybalance.domain.time.DayRange
import com.example.daybalance.domain.time.dayRangeFor
import com.example.daybalance.domain.water.MAX_WATER_ENTRY_ML
import com.example.daybalance.domain.water.WaterGoalHint
import com.example.daybalance.domain.water.WaterGoalStreak
import com.example.daybalance.domain.water.WaterInputError
import com.example.daybalance.domain.water.WaterSettings
import com.example.daybalance.domain.water.WaterTrackingMode
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModelTest {
    private val zone = ZoneId.of("Europe/Moscow")
    private lateinit var clock: MutableClock
    private lateinit var dao: FakeFoodEventDao
    private lateinit var waterDao: FakeWaterEntryDao
    private lateinit var goalDao: FakeDailyWaterGoalDao
    private lateinit var settingsStore: AppSettingsStore
    private lateinit var dayRanges: MutableStateFlow<DayRange>

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        clock = MutableClock(Instant.parse("2026-11-17T06:15:00Z"), zone)
        dao = FakeFoodEventDao()
        waterDao = FakeWaterEntryDao()
        goalDao = FakeDailyWaterGoalDao()
        settingsStore = AppSettingsStore(goalDao, FakePreferencesDataStore())
        dayRanges = MutableStateFlow(today())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun emptyCurrentDayHasNoEvents() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.foodEvents.isEmpty())
        assertEquals(0L, viewModel.uiState.value.waterTotalMl)
        assertNull(viewModel.uiState.value.waterGoalProgress)
    }

    @Test
    fun addMainMealStoresMainEventWithCurrentTime() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.addMainMeal()
        advanceUntilIdle()

        val event = viewModel.uiState.value.foodEvents.single()
        assertEquals(FoodEventType.MAIN, event.eventType)
        assertEquals(clock.millis(), event.occurredAt)
        assertEquals(clock.millis(), event.createdAt)
        assertEquals(LocalDate.now(clock).toEpochDay(), event.accountingEpochDay)
        assertEquals(zone.id, event.zoneId)
        assertTrue(event.id > 0)
    }

    @Test
    fun addSnackStoresSnackEventWithCurrentTime() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        progressClockBy(30 * MINUTE)
        viewModel.addSnack()
        advanceUntilIdle()

        val event = viewModel.uiState.value.foodEvents.single()
        assertEquals(FoodEventType.SNACK, event.eventType)
        assertEquals(clock.millis(), event.occurredAt)
        assertEquals(clock.millis(), event.createdAt)
    }

    @Test
    fun rapidRepeatedClicksStoreEveryEvent() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.addMainMeal()
        viewModel.addMainMeal()
        progressClockBy(MINUTE)
        viewModel.addSnack()
        advanceUntilIdle()

        val events = viewModel.uiState.value.foodEvents
        assertEquals(3, events.size)
        assertEquals(
            listOf(FoodEventType.MAIN, FoodEventType.MAIN, FoodEventType.SNACK),
            events.map { it.eventType },
        )
        assertEquals(events.map { it.id }.distinct().size, events.size)
    }

    @Test
    fun stateFlowUpdatesAfterEveryInsertAndKeepsChronologicalOrder() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        progressClockBy(3 * HOUR)
        viewModel.addMainMeal()
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.foodEvents.size)

        progressClockBy(2 * HOUR)
        viewModel.addSnack()
        advanceUntilIdle()
        assertEquals(2, viewModel.uiState.value.foodEvents.size)

        progressClockBy(HOUR)
        viewModel.addMainMeal()
        advanceUntilIdle()
        assertEquals(3, viewModel.uiState.value.foodEvents.size)
        assertEquals(
            viewModel.uiState.value.foodEvents.sortedBy { it.occurredAt },
            viewModel.uiState.value.foodEvents,
        )
    }

    @Test
    fun eventsFromPreviousDayAreHiddenButKeptInStorage() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.addMainMeal()
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.foodEvents.size)

        dayRanges.value = tomorrow()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.foodEvents.isEmpty())
        assertEquals(1, dao.allEvents.size)
    }

    @Test
    fun newDayShowsOnlyNewEvents() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.addMainMeal()
        advanceUntilIdle()

        dayRanges.value = tomorrow()
        clock.set(Instant.parse("2026-11-18T04:00:00Z"))
        advanceUntilIdle()

        viewModel.addSnack()
        advanceUntilIdle()

        val events = viewModel.uiState.value.foodEvents
        assertEquals(1, events.size)
        assertEquals(FoodEventType.SNACK, events.single().eventType)
        assertEquals(2, dao.allEvents.size)
    }

    @Test
    fun addOneHundredMillilitersStoresMlEntryAndUpdatesTotal() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        addWater(viewModel, "100")

        val entry = waterDao.allEntries.single()
        assertEquals(WaterInputType.ML, entry.inputType)
        assertEquals(100L, entry.quantity)
        assertEquals(1, entry.unitVolumeMl)
        assertEquals(100L, entry.totalVolumeMl)
        assertEquals(clock.millis(), entry.occurredAt)
        assertEquals(clock.millis(), entry.createdAt)
        assertEquals(100L, viewModel.uiState.value.waterTotalMl)
        assertFalse(viewModel.uiState.value.isWaterDialogVisible)
    }

    @Test
    fun severalWaterEntriesAreSummed() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        addWater(viewModel, "100")
        progressClockBy(HOUR)
        addWater(viewModel, "250")
        progressClockBy(HOUR)
        addWater(viewModel, "50")

        assertEquals(400L, viewModel.uiState.value.waterTotalMl)
        assertEquals(3, waterDao.allEntries.size)
        assertEquals(400L, waterDao.allEntries.sumOf { it.totalVolumeMl })
    }

    @Test
    fun waterFromPreviousDayIsHiddenButKept() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        addWater(viewModel, "100")
        assertEquals(100L, viewModel.uiState.value.waterTotalMl)

        dayRanges.value = tomorrow()
        advanceUntilIdle()
        assertEquals(0L, viewModel.uiState.value.waterTotalMl)

        clock.set(Instant.parse("2026-11-18T04:00:00Z"))
        addWater(viewModel, "75")

        assertEquals(75L, viewModel.uiState.value.waterTotalMl)
        assertEquals(2, waterDao.allEntries.size)
    }

    @Test
    fun withoutGoalWaterIsTrackedButNoPercentageIsShown() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        addWater(viewModel, "500")

        assertEquals(500L, viewModel.uiState.value.waterTotalMl)
        assertNull(viewModel.uiState.value.waterGoalProgress)
    }

    @Test
    fun observationModeRecordsWaterAndHidesGoalProgress() = runTest {
        settingsStore.startObservation(todayEpochDay() + 1)
        // A goal should not normally exist in observation, but even a stale row
        // must not make a percentage visible in this mode.
        goalDao.upsert(DailyWaterGoalEntity(todayEpochDay(), 1_000))
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isObservationMode)

        addWater(viewModel, "350")

        assertEquals(350L, viewModel.uiState.value.waterTotalMl)
        assertNull(viewModel.uiState.value.waterGoalProgress)
        assertNull(viewModel.uiState.value.waterGoalHint)
        assertEquals(350L, waterDao.allEntries.single().totalVolumeMl)
    }

    @Test
    fun observationAverageCountsOnlyCompletedDaysWithEntries() = runTest {
        settingsStore.startObservation(todayEpochDay() - 3L)
        waterDao.insert(entryOn(14, 800))
        waterDao.insert(entryOn(15, 1_000))
        waterDao.insert(entryOn(16, 900))
        // The current day is still in progress and must not contribute.
        waterDao.insert(entryOn(17, 500))

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        val average = viewModel.uiState.value.observationAverage
        assertEquals(3, average.completedDaysWithData)
        assertEquals(2_700L, average.totalMl)
        assertEquals(900L, average.averageMl)
        assertTrue(viewModel.uiState.value.isObservationMode)
        assertNull(viewModel.uiState.value.waterGoalProgress)
    }

    @Test
    fun observationAverageSkipsDaysWithoutEntries() = runTest {
        settingsStore.startObservation(todayEpochDay() - 4L)
        waterDao.insert(entryOn(13, 800))
        // 14 November has no entries and is not a zero-consumption day.
        waterDao.insert(entryOn(15, 1_000))
        waterDao.insert(entryOn(16, 900))

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        val average = viewModel.uiState.value.observationAverage
        assertEquals(3, average.completedDaysWithData)
        assertEquals(2_700L, average.totalMl)
        assertEquals(900L, average.averageMl)
    }

    @Test
    fun observationAverageSumsSeveralEntriesOfOneDay() = runTest {
        settingsStore.startObservation(todayEpochDay() - 3L)
        waterDao.insert(entryOn(14, 350))
        waterDao.insert(entryOn(14, 250))
        waterDao.insert(entryOn(14, 200))
        waterDao.insert(entryOn(15, 1_000))
        waterDao.insert(entryOn(16, 900))

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        val average = viewModel.uiState.value.observationAverage
        assertEquals(3, average.completedDaysWithData)
        assertEquals(2_700L, average.totalMl)
        assertEquals(900L, average.averageMl)
    }

    @Test
    fun observationAverageExcludesDaysBeforeTheObservationStart() = runTest {
        settingsStore.startObservation(todayEpochDay() - 2L)
        waterDao.insert(entryOn(14, 500))
        waterDao.insert(entryOn(15, 800))
        waterDao.insert(entryOn(16, 1_000))

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        val average = viewModel.uiState.value.observationAverage
        assertEquals(2, average.completedDaysWithData)
        assertEquals(1_800L, average.totalMl)
        assertNull(average.averageMl)
    }

    @Test
    fun observationAverageIsAbsentUntilThreeCompletedDaysExist() = runTest {
        settingsStore.startObservation(todayEpochDay() - 2L)
        waterDao.insert(entryOn(15, 800))
        waterDao.insert(entryOn(16, 1_000))

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        val average = viewModel.uiState.value.observationAverage
        assertEquals(2, average.completedDaysWithData)
        assertNull(average.averageMl)
        assertFalse(average.hasEnoughData)
        assertTrue(viewModel.uiState.value.isObservationMode)
    }

    @Test
    fun observationAverageIgnoresTheCurrentIncompleteDayAtMidnight() = runTest {
        settingsStore.startObservation(todayEpochDay() - 1L)
        val todayStart = today().startMillis
        waterDao.insert(waterEntry(100, todayStart - 1))
        waterDao.insert(waterEntry(200, todayStart))

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        val average = viewModel.uiState.value.observationAverage
        assertEquals(1, average.completedDaysWithData)
        assertEquals(100L, average.totalMl)
        assertNull(average.averageMl)
    }

    @Test
    fun observationAverageIncludesThePreviousDayAfterMidnightRollover() = runTest {
        settingsStore.startObservation(todayEpochDay() - 2L)
        waterDao.insert(entryOn(15, 800))
        waterDao.insert(entryOn(16, 1_000))
        waterDao.insert(entryOn(17, 900))

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.observationAverage.averageMl)

        dayRanges.value = tomorrow()
        clock.set(Instant.parse("2026-11-18T06:15:00Z"))
        advanceUntilIdle()

        val average = viewModel.uiState.value.observationAverage
        assertEquals(3, average.completedDaysWithData)
        assertEquals(900L, average.averageMl)
    }

    @Test
    fun zeroVolumeHistoryCannotActivateTheSuggestedGoal() = runTest {
        settingsStore.startObservation(todayEpochDay() - 3L)
        for (day in 14..16) {
            waterDao.insert(entryOn(day, 0))
        }
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        assertEquals(0, viewModel.uiState.value.observationAverage.completedDaysWithData)
        assertNull(viewModel.uiState.value.observationAverage.averageMl)
        viewModel.installObservationGoal()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isObservationMode)
        assertNull(goalDao.getEffectiveGoal(todayEpochDay()))
        assertNull(goalDao.getEffectiveConfig(todayEpochDay()))
    }

    @Test
    fun installingObservedAverageSetsTodaysGoalAndEndsObservation() = runTest {
        settingsStore.startObservation(todayEpochDay() - 3L)
        waterDao.insert(entryOn(14, 800))
        waterDao.insert(entryOn(15, 1_000))
        waterDao.insert(entryOn(16, 900))
        val historyBefore = waterDao.allEntries

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.installObservationGoal()
        advanceUntilIdle()

        assertEquals(WaterTrackingMode.GOAL, settingsStore.waterTrackingMode.first())
        assertEquals(900L, goalDao.getEffectiveGoal(todayEpochDay())?.goalMl)
        assertFalse(viewModel.uiState.value.isObservationMode)
        assertEquals(900L, viewModel.uiState.value.waterGoalProgress?.goalMl)
        assertEquals(historyBefore, waterDao.allEntries)
        assertNull(settingsStore.observationFirstDayEpochDay.first())
    }

    @Test
    fun failedObservedGoalInstallationKeepsObservationAndReportsTheError() = runTest {
        settingsStore.startObservation(todayEpochDay() - 3L)
        waterDao.insert(entryOn(14, 800))
        waterDao.insert(entryOn(15, 1_000))
        waterDao.insert(entryOn(16, 900))

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        goalDao.failNextUpsert = true
        viewModel.installObservationGoal()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isInstallingObservationGoal)
        assertTrue(viewModel.uiState.value.observationGoalSaveFailed)
        assertTrue(viewModel.uiState.value.isObservationMode)
        assertEquals(WaterTrackingMode.OBSERVATION, settingsStore.waterTrackingMode.first())
        assertNull(goalDao.getEffectiveGoal(todayEpochDay()))
        assertEquals(900L, viewModel.uiState.value.observationAverage.averageMl)

        // Retrying after a storage error still installs the same average.
        viewModel.installObservationGoal()
        advanceUntilIdle()

        assertEquals(WaterTrackingMode.GOAL, settingsStore.waterTrackingMode.first())
        assertEquals(900L, goalDao.getEffectiveGoal(todayEpochDay())?.goalMl)
        assertFalse(viewModel.uiState.value.observationGoalSaveFailed)
    }

    @Test
    fun continuingObservationKeepsTheModeAndCanOfferTheGoalAgain() = runTest {
        settingsStore.startObservation(todayEpochDay() - 3L)
        waterDao.insert(entryOn(14, 800))
        waterDao.insert(entryOn(15, 1_000))
        waterDao.insert(entryOn(16, 900))

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.continueObservation()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isObservationOfferDismissed)
        assertEquals(900L, viewModel.uiState.value.observationAverage.averageMl)
        assertTrue(viewModel.uiState.value.isObservationMode)

        viewModel.showObservationOffer()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isObservationOfferDismissed)
        assertTrue(viewModel.uiState.value.isObservationMode)
    }

    @Test
    fun manualGoalDuringObservationSetsTodaysGoalAndEndsObservation() = runTest {
        settingsStore.startObservation(todayEpochDay() - 1L)

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.openManualGoalDialog()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isManualGoalDialogVisible)
        viewModel.updateManualGoalInput("1200")
        viewModel.saveManualGoal()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isManualGoalDialogVisible)
        assertEquals(WaterTrackingMode.GOAL, settingsStore.waterTrackingMode.first())
        assertEquals(1_200L, goalDao.getEffectiveGoal(todayEpochDay())?.goalMl)
        assertEquals(1_200L, viewModel.uiState.value.waterGoalProgress?.goalMl)
        assertNull(viewModel.uiState.value.manualGoalError)
    }

    @Test
    fun invalidManualGoalIsRejectedAndObservationContinues() = runTest {
        settingsStore.startObservation(todayEpochDay() - 1L)

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.openManualGoalDialog()
        viewModel.updateManualGoalInput("0")
        viewModel.saveManualGoal()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isManualGoalDialogVisible)
        assertEquals(WaterInputError.NOT_POSITIVE, viewModel.uiState.value.manualGoalError)
        assertEquals(WaterTrackingMode.OBSERVATION, settingsStore.waterTrackingMode.first())
        assertNull(goalDao.getEffectiveGoal(todayEpochDay()))
    }

    @Test
    fun observationStateAndAverageSurviveViewModelRecreation() = runTest {
        settingsStore.startObservation(todayEpochDay() - 3L)
        waterDao.insert(entryOn(14, 800))
        waterDao.insert(entryOn(15, 1_000))
        waterDao.insert(entryOn(16, 900))

        val first = viewModel()
        collectUiState(first)
        advanceUntilIdle()
        val firstAverage = first.uiState.value.observationAverage

        val recreated = viewModel()
        collectUiState(recreated)
        advanceUntilIdle()

        assertEquals(firstAverage, recreated.uiState.value.observationAverage)
        assertEquals(WaterTrackingMode.OBSERVATION, settingsStore.waterTrackingMode.first())
        assertEquals(
            todayEpochDay() - 3L,
            settingsStore.observationFirstDayEpochDay.first(),
        )
    }

    @Test
    fun progressUpdatesImmediatelyAfterAddingWater() = runTest {
        goalDao.upsert(DailyWaterGoalEntity(todayEpochDay(), 1_000))
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        assertEquals(0L, viewModel.uiState.value.waterGoalProgress?.percentage)

        addWater(viewModel, "500")
        assertEquals(50L, viewModel.uiState.value.waterGoalProgress?.percentage)
        assertEquals(500L, viewModel.uiState.value.waterGoalProgress?.remainingMl)

        addWater(viewModel, "250")
        assertEquals(75L, viewModel.uiState.value.waterGoalProgress?.percentage)
        assertEquals(250L, viewModel.uiState.value.waterGoalProgress?.remainingMl)
        assertFalse(viewModel.uiState.value.waterGoalProgress!!.isGoalReached)

        addWater(viewModel, "250")
        assertEquals(100L, viewModel.uiState.value.waterGoalProgress?.percentage)
        assertEquals(0L, viewModel.uiState.value.waterGoalProgress?.remainingMl)
        assertTrue(viewModel.uiState.value.waterGoalProgress!!.isGoalReached)

        addWater(viewModel, "200")
        val exceeded = viewModel.uiState.value.waterGoalProgress!!
        assertEquals(1_200L, exceeded.consumedMl)
        assertEquals(120L, exceeded.percentage)
        assertEquals(1f, exceeded.indicatorProgress, 0.0001f)
        assertTrue(exceeded.isGoalReached)
    }

    @Test
    fun newlySetGoalAppearsWithoutRecreatingTheScreen() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.waterGoalProgress)

        goalDao.setGoal(todayEpochDay(), 1_000)
        advanceUntilIdle()

        assertEquals(1_000L, viewModel.uiState.value.waterGoalProgress?.goalMl)
        assertEquals(0L, viewModel.uiState.value.waterGoalProgress?.percentage)
    }

    @Test
    fun nextDayUsesTheGoalScheduledForThatDay() = runTest {
        goalDao.setGoal(todayEpochDay(), 1_000)
        goalDao.setGoal(todayEpochDay(), 1_200)

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()
        assertEquals(1_000L, viewModel.uiState.value.waterGoalProgress?.goalMl)

        dayRanges.value = tomorrow()
        advanceUntilIdle()

        assertEquals(1_200L, viewModel.uiState.value.waterGoalProgress?.goalMl)
    }

    @Test
    fun highManualObservationGoalWaitsForExplicitMaximumIncrease() = runTest {
        settingsStore.startObservation(todayEpochDay() + 1)
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.openManualGoalDialog()
        viewModel.updateManualGoalInput("2400")
        viewModel.saveManualGoal()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isInitialMaximumConfirmationVisible)
        assertNull(goalDao.getEarliestGoal())
        assertEquals(WaterTrackingMode.OBSERVATION, settingsStore.waterTrackingMode.first())

        viewModel.dismissInitialMaximum()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isManualGoalDialogVisible)
        assertEquals("2400", viewModel.uiState.value.manualGoalInput)
        viewModel.saveManualGoal()
        viewModel.confirmInitialMaximum()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isObservationMode)
        assertEquals(2400L, goalDao.getEffectiveConfig(todayEpochDay())?.maxGoalMl)
        assertEquals(2400L, viewModel.uiState.value.waterGoalProgress?.goalMl)
    }

    @Test
    fun goalHintIsAbsentWithoutGoalAndAppearsWhenGoalIsSet() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.waterGoalHint)

        goalDao.setGoal(todayEpochDay(), 1_000)
        advanceUntilIdle()

        assertEquals(2L, viewModel.uiState.value.waterGoalHint?.glasses)
        assertEquals(15L, viewModel.uiState.value.waterGoalHint?.sips)
    }

    @Test
    fun goalHintUpdatesImmediatelyWhenUnitVolumesChange() = runTest {
        goalDao.setGoal(todayEpochDay(), 1_000)
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        assertEquals(2L, viewModel.uiState.value.waterGoalHint?.glasses)
        assertEquals(15L, viewModel.uiState.value.waterGoalHint?.sips)

        settingsStore.saveWaterSettings(WaterSettings(glassVolumeMl = 400, sipVolumeMl = 25))
        advanceUntilIdle()

        assertEquals(2L, viewModel.uiState.value.waterGoalHint?.glasses)
        assertEquals(8L, viewModel.uiState.value.waterGoalHint?.sips)
    }

    @Test
    fun goalHintIsUnchangedByWaterIntake() = runTest {
        goalDao.setGoal(todayEpochDay(), 1_000)
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        assertEquals(WaterGoalHint(glasses = 2, sips = 15), viewModel.uiState.value.waterGoalHint)

        addWater(viewModel, "750")
        assertEquals(WaterGoalHint(glasses = 2, sips = 15), viewModel.uiState.value.waterGoalHint)

        addWater(viewModel, "250")
        assertEquals(WaterGoalHint(glasses = 2, sips = 15), viewModel.uiState.value.waterGoalHint)

        addWater(viewModel, "200")
        assertEquals(WaterGoalHint(glasses = 2, sips = 15), viewModel.uiState.value.waterGoalHint)
    }

    @Test
    fun nextDayRecalculatesGoalHintForTheNewGoal() = runTest {
        goalDao.setGoal(todayEpochDay(), 1_000)
        goalDao.setGoal(todayEpochDay(), 700)

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()
        assertEquals(2L, viewModel.uiState.value.waterGoalHint?.glasses)
        assertEquals(15L, viewModel.uiState.value.waterGoalHint?.sips)

        dayRanges.value = tomorrow()
        advanceUntilIdle()

        assertEquals(2L, viewModel.uiState.value.waterGoalHint?.glasses)
        assertEquals(0L, viewModel.uiState.value.waterGoalHint?.sips)
    }

    @Test
    fun waterEntryExactlyAtMidnightBelongsToNewDay() = runTest {
        val todayStart = today().startMillis
        waterDao.insert(waterEntry(100, todayStart - 1))
        waterDao.insert(waterEntry(200, todayStart))

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        assertEquals(200L, viewModel.uiState.value.waterTotalMl)
        assertEquals(2, waterDao.allEntries.size)
    }

    @Test
    fun invalidWaterInputShowsErrorAndKeepsDialogOpen() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        val cases = listOf(
            "" to WaterInputError.EMPTY,
            "   " to WaterInputError.EMPTY,
            "0" to WaterInputError.NOT_POSITIVE,
            "-50" to WaterInputError.NOT_POSITIVE,
            "12.5" to WaterInputError.NOT_INTEGER,
            "12,5" to WaterInputError.NOT_INTEGER,
            "вода" to WaterInputError.NOT_A_NUMBER,
            "1 000" to WaterInputError.NOT_A_NUMBER,
            (MAX_WATER_ENTRY_ML + 1).toString() to WaterInputError.TOO_LARGE,
        )

        cases.forEach { (input, expectedError) ->
            viewModel.openWaterDialog()
            viewModel.updateWaterInput(input)
            viewModel.confirmWater()
            advanceUntilIdle()

            assertEquals(expectedError, viewModel.uiState.value.waterInputError)
            assertTrue(viewModel.uiState.value.isWaterDialogVisible)
            assertFalse(viewModel.uiState.value.isSavingWater)
            viewModel.dismissWaterDialog()
            advanceUntilIdle()
        }

        assertEquals(0, waterDao.insertCalls)
        assertEquals(0L, viewModel.uiState.value.waterTotalMl)
    }

    @Test
    fun doubleTapOnConfirmSavesOnlyOnce() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.openWaterDialog()
        viewModel.updateWaterInput("100")
        viewModel.confirmWater()
        viewModel.confirmWater()
        advanceUntilIdle()

        assertEquals(1, waterDao.insertCalls)
        assertEquals(1, waterDao.allEntries.size)
        assertEquals(100L, viewModel.uiState.value.waterTotalMl)
        assertFalse(viewModel.uiState.value.isWaterDialogVisible)
    }

    @Test
    fun storageFailureKeepsDialogOpenAndAllowsRetry() = runTest {
        waterDao.failNextInsert = true
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.openWaterDialog()
        viewModel.updateWaterInput("100")
        viewModel.confirmWater()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.waterSaveFailed)
        assertTrue(viewModel.uiState.value.isWaterDialogVisible)
        assertFalse(viewModel.uiState.value.isSavingWater)
        assertEquals(0L, viewModel.uiState.value.waterTotalMl)
        assertTrue(waterDao.allEntries.isEmpty())

        viewModel.confirmWater()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.waterSaveFailed)
        assertFalse(viewModel.uiState.value.isWaterDialogVisible)
        assertEquals(100L, viewModel.uiState.value.waterTotalMl)
        assertEquals(1, waterDao.allEntries.size)
    }

    @Test
    fun cancelledSaveDoesNotLeaveDialogDisabled() = runTest {
        waterDao.cancelNextInsert = true
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.openWaterDialog()
        viewModel.updateWaterInput("100")
        viewModel.confirmWater()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isWaterDialogVisible)
        assertFalse(viewModel.uiState.value.isSavingWater)
        assertEquals(0L, viewModel.uiState.value.waterTotalMl)

        viewModel.confirmWater()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isWaterDialogVisible)
        assertEquals(100L, viewModel.uiState.value.waterTotalMl)
        assertEquals(1, waterDao.allEntries.size)
    }

    @Test
    fun cancelClosesDialogWithoutSaving() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.openWaterDialog()
        viewModel.updateWaterInput("100")
        viewModel.dismissWaterDialog()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isWaterDialogVisible)
        assertEquals("", viewModel.uiState.value.waterInput)
        assertEquals(0, waterDao.insertCalls)
    }

    @Test
    fun quickGlassAddsOneGlassWithDefaultVolume() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.addGlass()
        advanceUntilIdle()

        val entry = waterDao.allEntries.single()
        assertEquals(WaterInputType.GLASS, entry.inputType)
        assertEquals(1L, entry.quantity)
        assertEquals(350, entry.unitVolumeMl)
        assertEquals(350L, entry.totalVolumeMl)
        assertEquals(clock.millis(), entry.occurredAt)
        assertEquals(clock.millis(), entry.createdAt)
        assertEquals(350L, viewModel.uiState.value.waterTotalMl)
    }

    @Test
    fun twoGlassesAndThreeSipsAreSummedInMilliliters() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.addGlass()
        viewModel.addGlass()
        viewModel.addSip()
        viewModel.addSip()
        viewModel.addSip()
        advanceUntilIdle()

        val entries = waterDao.allEntries
        assertEquals(5, entries.size)
        assertEquals(
            listOf(
                WaterInputType.GLASS,
                WaterInputType.GLASS,
                WaterInputType.SIP,
                WaterInputType.SIP,
                WaterInputType.SIP,
            ),
            entries.map { it.inputType },
        )
        assertEquals(listOf(350L, 350L, 20L, 20L, 20L), entries.map { it.totalVolumeMl })
        assertEquals(700L, entries.filter { it.inputType == WaterInputType.GLASS }
            .sumOf { it.totalVolumeMl })
        assertEquals(60L, entries.filter { it.inputType == WaterInputType.SIP }
            .sumOf { it.totalVolumeMl })
        assertEquals(760L, viewModel.uiState.value.waterTotalMl)
        assertEquals(760L, entries.sumOf { it.totalVolumeMl })
    }

    @Test
    fun rapidGlassClicksStoreEveryEntry() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        repeat(5) { viewModel.addGlass() }
        advanceUntilIdle()

        assertEquals(5, waterDao.allEntries.size)
        assertEquals(1_750L, viewModel.uiState.value.waterTotalMl)
        assertEquals(5, waterDao.allEntries.map { it.id }.distinct().size)
    }

    @Test
    fun settingsChangeKeepsHistoryAndNewEntriesUseUpdatedVolumes() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.addGlass()
        advanceUntilIdle()
        val oldEntry = waterDao.allEntries.single()
        assertEquals(350, oldEntry.unitVolumeMl)
        assertEquals(350L, oldEntry.totalVolumeMl)

        settingsStore.saveWaterSettings(WaterSettings(glassVolumeMl = 400, sipVolumeMl = 25))
        advanceUntilIdle()

        assertEquals(350L, viewModel.uiState.value.waterTotalMl)
        assertEquals(oldEntry, waterDao.allEntries.single())
        assertEquals(400, viewModel.uiState.value.glassVolumeMl)
        assertEquals(25, viewModel.uiState.value.sipVolumeMl)

        viewModel.addGlass()
        viewModel.addSip()
        advanceUntilIdle()

        val entries = waterDao.allEntries
        assertEquals(3, entries.size)
        assertEquals(350L, entries[0].totalVolumeMl)
        assertEquals(350, entries[0].unitVolumeMl)
        assertEquals(400L, entries[1].totalVolumeMl)
        assertEquals(400, entries[1].unitVolumeMl)
        assertEquals(25L, entries[2].totalVolumeMl)
        assertEquals(25, entries[2].unitVolumeMl)
        assertEquals(775L, viewModel.uiState.value.waterTotalMl)
    }

    @Test
    fun dialogGlassQuantityShowsPreviewAndStoresSnapshot() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.openWaterDialog()
        viewModel.updateWaterInputType(WaterInputType.GLASS)
        viewModel.updateWaterInput("2")
        advanceUntilIdle()

        assertEquals(700L, viewModel.uiState.value.waterDialogVolumeMl)

        viewModel.confirmWater()
        advanceUntilIdle()

        val entry = waterDao.allEntries.single()
        assertEquals(WaterInputType.GLASS, entry.inputType)
        assertEquals(2L, entry.quantity)
        assertEquals(350, entry.unitVolumeMl)
        assertEquals(700L, entry.totalVolumeMl)
        assertEquals(700L, viewModel.uiState.value.waterTotalMl)
        assertFalse(viewModel.uiState.value.isWaterDialogVisible)
    }

    @Test
    fun dialogSipQuantityShowsPreviewAndStoresSnapshot() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.openWaterDialog()
        viewModel.updateWaterInputType(WaterInputType.SIP)
        viewModel.updateWaterInput("3")
        advanceUntilIdle()

        assertEquals(60L, viewModel.uiState.value.waterDialogVolumeMl)

        viewModel.confirmWater()
        advanceUntilIdle()

        val entry = waterDao.allEntries.single()
        assertEquals(WaterInputType.SIP, entry.inputType)
        assertEquals(3L, entry.quantity)
        assertEquals(20, entry.unitVolumeMl)
        assertEquals(60L, entry.totalVolumeMl)
        assertEquals(60L, viewModel.uiState.value.waterTotalMl)
        assertFalse(viewModel.uiState.value.isWaterDialogVisible)
    }

    @Test
    fun dialogRejectsZeroNegativeAndNonIntegerQuantities() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        val cases = listOf(
            Triple(WaterInputType.GLASS, "0", WaterInputError.NOT_POSITIVE),
            Triple(WaterInputType.GLASS, "-2", WaterInputError.NOT_POSITIVE),
            Triple(WaterInputType.SIP, "0", WaterInputError.NOT_POSITIVE),
            Triple(WaterInputType.SIP, "-3", WaterInputError.NOT_POSITIVE),
            Triple(WaterInputType.GLASS, "1.5", WaterInputError.NOT_INTEGER),
            Triple(WaterInputType.SIP, "2,5", WaterInputError.NOT_INTEGER),
            Triple(WaterInputType.GLASS, "вода", WaterInputError.NOT_A_NUMBER),
        )

        cases.forEach { (inputType, input, expectedError) ->
            viewModel.openWaterDialog()
            viewModel.updateWaterInputType(inputType)
            viewModel.updateWaterInput(input)
            viewModel.confirmWater()
            advanceUntilIdle()

            assertEquals(expectedError, viewModel.uiState.value.waterInputError)
            assertTrue(viewModel.uiState.value.isWaterDialogVisible)
            assertFalse(viewModel.uiState.value.isSavingWater)
            viewModel.dismissWaterDialog()
            advanceUntilIdle()
        }

        assertEquals(0, waterDao.insertCalls)
        assertEquals(0L, viewModel.uiState.value.waterTotalMl)
    }

    @Test
    fun dialogRejectsQuantitiesThatWouldOverflow() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        listOf(
            "9223372036854775807",
            "9223372036854775808",
            "999999999",
        ).forEach { input ->
            viewModel.openWaterDialog()
            viewModel.updateWaterInputType(WaterInputType.GLASS)
            viewModel.updateWaterInput(input)
            viewModel.confirmWater()
            advanceUntilIdle()

            assertEquals(WaterInputError.TOO_LARGE, viewModel.uiState.value.waterInputError)
            assertTrue(viewModel.uiState.value.isWaterDialogVisible)
            viewModel.dismissWaterDialog()
            advanceUntilIdle()
        }

        assertEquals(0, waterDao.insertCalls)
        assertTrue(waterDao.allEntries.isEmpty())
    }

    @Test
    fun doubleTapOnDialogGlassConfirmSavesOnlyOnce() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.openWaterDialog()
        viewModel.updateWaterInputType(WaterInputType.GLASS)
        viewModel.updateWaterInput("1")
        viewModel.confirmWater()
        viewModel.confirmWater()
        advanceUntilIdle()

        assertEquals(1, waterDao.insertCalls)
        assertEquals(350L, viewModel.uiState.value.waterTotalMl)
        assertFalse(viewModel.uiState.value.isWaterDialogVisible)
    }

    @Test
    fun quickAddFailureShowsErrorAndRetrySucceeds() = runTest {
        waterDao.failNextInsert = true
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.addGlass()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.waterQuickAddFailed)
        assertEquals(0L, viewModel.uiState.value.waterTotalMl)
        assertTrue(waterDao.allEntries.isEmpty())

        viewModel.addGlass()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.waterQuickAddFailed)
        assertEquals(350L, viewModel.uiState.value.waterTotalMl)
        assertEquals(1, waterDao.allEntries.size)
    }

    @Test
    fun automaticProgressionIncreaseUpdatesGoalProgressAndHint() = runTest {
        goalDao.upsertSettings(com.example.daybalance.data.local.entity.WaterSettingsEntity(mode = "GOAL"))
        val start = todayEpochDay() - 7
        goalDao.setInitialGoalWithProgression(
            todayEpochDay = start,
            goalMl = 500,
            stepMl = 250,
            periodDays = 7,
            maxGoalMl = 2_000,
        )

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        val progress = viewModel.uiState.value.waterGoalProgress!!
        assertEquals(750L, progress.goalMl)
        assertEquals(0L, progress.percentage)
        assertEquals(WaterGoalHint(glasses = 2, sips = 3), viewModel.uiState.value.waterGoalHint)
    }

    @Test
    fun openingTodayAgainDoesNotIncreaseTheGoalTwice() = runTest {
        goalDao.upsertSettings(com.example.daybalance.data.local.entity.WaterSettingsEntity(mode = "GOAL"))
        val start = todayEpochDay() - 7
        goalDao.setInitialGoalWithProgression(
            todayEpochDay = start,
            goalMl = 500,
            stepMl = 250,
            periodDays = 7,
            maxGoalMl = 2_000,
        )

        val first = viewModel()
        collectUiState(first)
        advanceUntilIdle()
        val second = viewModel()
        collectUiState(second)
        advanceUntilIdle()

        assertEquals(750L, first.uiState.value.waterGoalProgress?.goalMl)
        assertEquals(750L, second.uiState.value.waterGoalProgress?.goalMl)
        assertEquals(1, goalDao.storedConfigs.size)
        assertNull(goalDao.getNextGoalAfter(todayEpochDay()))
    }

    @Test
    fun tenMissedDaysAreAppliedWhenTheAppOpens() = runTest {
        goalDao.upsertSettings(com.example.daybalance.data.local.entity.WaterSettingsEntity(mode = "GOAL"))
        val start = todayEpochDay() - 10
        goalDao.setInitialGoalWithProgression(
            todayEpochDay = start,
            goalMl = 500,
            stepMl = 250,
            periodDays = 7,
            maxGoalMl = 2_000,
        )

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        assertEquals(750L, viewModel.uiState.value.waterGoalProgress?.goalMl)
        assertEquals(500L, goalDao.getEffectiveGoal(start + 6)?.goalMl)
        assertEquals(750L, goalDao.getEffectiveGoal(start + 7)?.goalMl)
        assertEquals(750L, goalDao.getEffectiveGoal(todayEpochDay())?.goalMl)
    }

    @Test
    fun observationModeDoesNotCreateAProgressionConfiguration() = runTest {
        settingsStore.startObservation(todayEpochDay() + 1)
        goalDao.upsert(DailyWaterGoalEntity(todayEpochDay(), 1_000))

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isObservationMode)
        assertNull(viewModel.uiState.value.waterGoalProgress)
        assertTrue(goalDao.storedConfigs.isEmpty())
        assertEquals(1_000L, goalDao.getEffectiveGoal(todayEpochDay())?.goalMl)
    }

    @Test
    fun nextDayBoundaryAppliesProgressionWhileTheScreenIsOpen() = runTest {
        goalDao.upsertSettings(com.example.daybalance.data.local.entity.WaterSettingsEntity(mode = "GOAL"))
        val start = todayEpochDay() - 6
        goalDao.setInitialGoalWithProgression(
            todayEpochDay = start,
            goalMl = 500,
            stepMl = 250,
            periodDays = 7,
            maxGoalMl = 2_000,
        )

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()
        assertEquals(500L, viewModel.uiState.value.waterGoalProgress?.goalMl)

        clock.set(Instant.parse("2026-11-18T06:15:00Z"))
        dayRanges.value = tomorrow()
        advanceUntilIdle()

        assertEquals(750L, viewModel.uiState.value.waterGoalProgress?.goalMl)
        assertEquals(WaterGoalHint(glasses = 2, sips = 3), viewModel.uiState.value.waterGoalHint)
        assertEquals(500L, goalDao.getEffectiveGoal(todayEpochDay())?.goalMl)
    }

    @Test
    fun progressionIncreaseKeepsWaterHistoryUnchanged() = runTest {
        goalDao.upsertSettings(com.example.daybalance.data.local.entity.WaterSettingsEntity(mode = "GOAL"))
        val start = todayEpochDay() - 6
        goalDao.setInitialGoalWithProgression(
            todayEpochDay = start,
            goalMl = 500,
            stepMl = 250,
            periodDays = 7,
            maxGoalMl = 2_000,
        )

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()
        addWater(viewModel, "300")
        val historyBefore = waterDao.allEntries

        clock.set(Instant.parse("2026-11-18T06:15:00Z"))
        dayRanges.value = tomorrow()
        advanceUntilIdle()

        assertEquals(750L, viewModel.uiState.value.waterGoalProgress?.goalMl)
        assertEquals(0L, viewModel.uiState.value.waterTotalMl)
        assertEquals(historyBefore, waterDao.allEntries)
    }

    @Test
    fun waterStreakUpdatesWhenWaterIsAddedAndWhenAnUnmetDayEnds() = runTest {
        goalDao.upsertSettings(com.example.daybalance.data.local.entity.WaterSettingsEntity(mode = "GOAL"))
        goalDao.setGoal(todayEpochDay() - 1, 500)
        waterDao.insert(entryOn(16, 500))
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()
        assertEquals(WaterGoalStreak(1, 1), viewModel.uiState.value.waterGoalStreak)

        addWater(viewModel, "499")
        assertEquals(WaterGoalStreak(1, 1), viewModel.uiState.value.waterGoalStreak)
        addWater(viewModel, "1")
        assertEquals(WaterGoalStreak(2, 2), viewModel.uiState.value.waterGoalStreak)

        clock.set(Instant.ofEpochMilli(tomorrow().startMillis))
        dayRanges.value = tomorrow()
        advanceUntilIdle()
        assertEquals(WaterGoalStreak(2, 2), viewModel.uiState.value.waterGoalStreak)

        val followingDay = dayRangeFor(LocalDate.of(2026, 11, 19), zone)
        clock.set(Instant.ofEpochMilli(followingDay.startMillis))
        dayRanges.value = followingDay
        advanceUntilIdle()
        assertEquals(WaterGoalStreak(0, 2), viewModel.uiState.value.waterGoalStreak)

        addWater(viewModel, "500")
        assertEquals(WaterGoalStreak(1, 2), viewModel.uiState.value.waterGoalStreak)
    }

    @Test
    fun missingSnapshotAtProgressionIncreaseDoesNotCount600Of750Ml() = runTest {
        val today = todayEpochDay()
        goalDao.upsertSettings(com.example.daybalance.data.local.entity.WaterSettingsEntity(mode = "GOAL"))
        goalDao.setInitialGoalWithProgression(today - 1, 500, 250, 1, 2_000)
        goalDao.failNextGoalInsert = true
        waterDao.insert(entryOn(16, 500))
        waterDao.insert(entryOn(17, 600))
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        assertEquals(setOf(today - 1), goalDao.storedGoals.keys)
        assertEquals(600L, viewModel.uiState.value.waterTotalMl)
        assertEquals(WaterGoalStreak(1, 1), viewModel.uiState.value.waterGoalStreak)
        assertEquals(750L, viewModel.uiState.value.waterGoalProgress?.goalMl)

        goalDao.failNextGoalInsert = true
        clock.set(Instant.ofEpochMilli(tomorrow().startMillis))
        dayRanges.value = tomorrow()
        advanceUntilIdle()

        assertEquals(setOf(today - 1), goalDao.storedGoals.keys)
        assertEquals(1_000L, viewModel.uiState.value.waterGoalProgress?.goalMl)
        assertEquals(WaterGoalStreak(0, 1), viewModel.uiState.value.waterGoalStreak)
    }

    @Test
    fun waterStreakUsesSavedGoalsAfterAutomaticAndScheduledProgressionChanges() = runTest {
        val today = todayEpochDay()
        goalDao.upsertSettings(com.example.daybalance.data.local.entity.WaterSettingsEntity(mode = "GOAL"))
        goalDao.setInitialGoalWithProgression(today - 2, 500, 100, 1, 2_000)
        waterDao.insert(entryOn(15, 500))
        waterDao.insert(entryOn(16, 600))
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()
        assertEquals(700L, viewModel.uiState.value.waterGoalProgress?.goalMl)
        assertEquals(WaterGoalStreak(2, 2), viewModel.uiState.value.waterGoalStreak)

        goalDao.scheduleProgressionChange(today, 1_000, 50, 2, 2_000)
        addWater(viewModel, "700")
        assertEquals(WaterGoalStreak(3, 3), viewModel.uiState.value.waterGoalStreak)

        clock.set(Instant.ofEpochMilli(tomorrow().startMillis))
        dayRanges.value = tomorrow()
        advanceUntilIdle()
        assertEquals(1_000L, viewModel.uiState.value.waterGoalProgress?.goalMl)
        addWater(viewModel, "999")
        assertEquals(WaterGoalStreak(3, 3), viewModel.uiState.value.waterGoalStreak)
        addWater(viewModel, "1")
        assertEquals(WaterGoalStreak(4, 4), viewModel.uiState.value.waterGoalStreak)
    }

    @Test
    fun reopeningAfterMissedDaysRestoresOnlyTheRecord() = runTest {
        goalDao.upsertSettings(com.example.daybalance.data.local.entity.WaterSettingsEntity(mode = "GOAL"))
        goalDao.setInitialGoalWithProgression(todayEpochDay() - 5, 500, 100, 1, 2_000)
        waterDao.insert(entryOn(12, 500))
        waterDao.insert(entryOn(13, 600))
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()
        assertEquals(WaterGoalStreak(0, 2), viewModel.uiState.value.waterGoalStreak)
        assertEquals(1_000L, viewModel.uiState.value.waterGoalProgress?.goalMl)

        addWater(viewModel, "1000")
        assertEquals(WaterGoalStreak(1, 2), viewModel.uiState.value.waterGoalStreak)
    }

    @Test
    fun observationWaterFromEarlierDaysDoesNotStartAStreakAfterSettingFirstGoal() = runTest {
        settingsStore.startObservation(todayEpochDay() - 2)
        waterDao.insert(entryOn(15, 1_000))
        waterDao.insert(entryOn(16, 1_000))
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()
        assertEquals(WaterGoalStreak(), viewModel.uiState.value.waterGoalStreak)

        viewModel.openManualGoalDialog()
        viewModel.updateManualGoalInput("500")
        viewModel.saveManualGoal()
        advanceUntilIdle()
        assertEquals(WaterGoalStreak(), viewModel.uiState.value.waterGoalStreak)

        addWater(viewModel, "500")
        assertEquals(WaterGoalStreak(1, 1), viewModel.uiState.value.waterGoalStreak)
    }

    private fun viewModel(): TodayViewModel = TodayViewModel(
        foodRepository = FoodRepository(dao),
        waterRepository = WaterRepository(waterDao),
        waterGoalRepository = WaterGoalRepository(goalDao),
        appSettingsStore = settingsStore,
        clock = clock,
        dayRanges = dayRanges,
    )

    private fun todayEpochDay(): Long = LocalDate.of(2026, 11, 17).toEpochDay()

    private fun TestScope.collectUiState(viewModel: TodayViewModel) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
    }

    private fun TestScope.addWater(viewModel: TodayViewModel, input: String) {
        viewModel.openWaterDialog()
        viewModel.updateWaterInput(input)
        viewModel.confirmWater()
        advanceUntilIdle()
    }

    private fun progressClockBy(millis: Long) {
        clock.set(Instant.ofEpochMilli(clock.millis() + millis))
    }

    private fun today(): DayRange = dayRangeFor(LocalDate.of(2026, 11, 17), zone)

    private fun tomorrow(): DayRange = dayRangeFor(LocalDate.of(2026, 11, 18), zone)

    private fun entryOn(dayOfMonth: Int, milliliters: Long): WaterEntryEntity =
        waterEntry(
            milliliters = milliliters,
            occurredAt = LocalDate.of(2026, 11, dayOfMonth)
                .atTime(12, 0)
                .atZone(zone)
                .toInstant()
                .toEpochMilli(),
        )

    private fun waterEntry(milliliters: Long, occurredAt: Long): WaterEntryEntity =
        WaterEntryEntity(
            inputType = WaterInputType.ML,
            quantity = milliliters,
            unitVolumeMl = 1,
            totalVolumeMl = milliliters,
            occurredAt = occurredAt,
            createdAt = occurredAt,
            zoneId = zone.id,
            accountingEpochDay = Instant.ofEpochMilli(occurredAt).atZone(zone).toLocalDate().toEpochDay(),
        )

    private class MutableClock(
        private var current: Instant,
        private val zone: ZoneId,
    ) : Clock() {
        override fun getZone(): ZoneId = zone

        override fun withZone(zone: ZoneId): Clock = MutableClock(current, zone)

        override fun instant(): Instant = current

        fun set(instant: Instant) {
            current = instant
        }
    }

    private class FakeFoodEventDao : FoodEventDao {
        override fun observeDailyCounts(firstDay: Long, lastDay: Long) = error("Unused statistics query")
        override fun observeHistoryForDay(epochDay: Long) = error("Unused history query")

        private val stored = MutableStateFlow<List<FoodEventEntity>>(emptyList())
        private var nextId = 1L

        val allEvents: List<FoodEventEntity>
            get() = stored.value

        override fun observeEventsForDay(epochDay: Long): Flow<List<FoodEventEntity>> = stored.map { events ->
            events.filter { it.accountingEpochDay == epochDay }
                .sortedWith(compareBy<FoodEventEntity> { it.occurredAt }.thenBy { it.id })
        }

        override suspend fun updateEvent(
            id: Long, type: FoodEventType, occurredAt: Long, epochDay: Long?, zoneId: String?,
        ): Int =
            error("Updates are exercised via Room")

        override suspend fun deleteEvent(id: Long): Int = error("Deletes are exercised via Room")

        override fun observeEventsBetween(
            startInclusive: Long,
            endExclusive: Long,
        ): Flow<List<FoodEventEntity>> = stored.map { events ->
            events.inRange(startInclusive, endExclusive)
        }

        override suspend fun getEventsBetween(
            startInclusive: Long,
            endExclusive: Long,
        ): List<FoodEventEntity> = stored.value.inRange(startInclusive, endExclusive)

        override suspend fun insert(event: FoodEventEntity): Long {
            val id = nextId++
            stored.update { events -> events + event.copy(id = id) }
            return id
        }

        private fun List<FoodEventEntity>.inRange(
            startInclusive: Long,
            endExclusive: Long,
        ): List<FoodEventEntity> = filter {
            it.occurredAt >= startInclusive && it.occurredAt < endExclusive
        }.sortedWith(compareBy<FoodEventEntity> { it.occurredAt }.thenBy { it.id })
    }

    private class FakeWaterEntryDao : WaterEntryDao {
        override fun observeDailyTotals(firstDay: Long, lastDay: Long) = error("Unused statistics query")

        override suspend fun updatePortion(
            id: Long,
            inputType: WaterInputType,
            quantity: Long,
            unitVolumeMl: Int,
            totalVolumeMl: Long,
            occurredAt: Long,
            epochDay: Long?,
            zoneId: String?,
        ): Int = error("History mutations are not used by TodayViewModel")

        override suspend fun deleteById(id: Long): Int = error("History mutations are not used by TodayViewModel")

        override fun observeEntriesByDay(startDay: Long, endDayExclusive: Long) =
            stored.map { entries ->
                entries.filter { it.accountingEpochDay in startDay until endDayExclusive }
                    .sortedWith(compareBy(WaterEntryEntity::occurredAt, WaterEntryEntity::id))
            }

        override fun observeTotalForDay(epochDay: Long) =
            observeEntriesByDay(epochDay, epochDay + 1).map { entries -> entries.sumOf { it.totalVolumeMl } }

        private val stored = MutableStateFlow<List<WaterEntryEntity>>(emptyList())
        private var nextId = 1L

        var failNextInsert = false
        var cancelNextInsert = false
        var insertCalls = 0

        val allEntries: List<WaterEntryEntity>
            get() = stored.value

        override fun observeEntriesBetween(
            startInclusive: Long,
            endExclusive: Long,
        ): Flow<List<WaterEntryEntity>> = stored.map { entries ->
            entries.inRange(startInclusive, endExclusive)
        }

        override fun observeTotalVolumeMlBetween(
            startInclusive: Long,
            endExclusive: Long,
        ): Flow<Long> = stored.map { entries ->
            entries.inRange(startInclusive, endExclusive).sumOf { it.totalVolumeMl }
        }

        override suspend fun getEntriesBetween(
            startInclusive: Long,
            endExclusive: Long,
        ): List<WaterEntryEntity> = stored.value.inRange(startInclusive, endExclusive)

        override suspend fun getTotalVolumeMlBetween(
            startInclusive: Long,
            endExclusive: Long,
        ): Long = stored.value.inRange(startInclusive, endExclusive).sumOf { it.totalVolumeMl }

        override suspend fun insert(entry: WaterEntryEntity): Long {
            insertCalls++
            if (cancelNextInsert) {
                cancelNextInsert = false
                throw CancellationException("Simulated save cancellation")
            }
            if (failNextInsert) {
                failNextInsert = false
                throw IllegalStateException("Simulated storage failure")
            }
            val id = nextId++
            stored.update { entries -> entries + entry.copy(id = id) }
            return id
        }

        private fun List<WaterEntryEntity>.inRange(
            startInclusive: Long,
            endExclusive: Long,
        ): List<WaterEntryEntity> = filter {
            it.occurredAt >= startInclusive && it.occurredAt < endExclusive
        }.sortedWith(compareBy<WaterEntryEntity> { it.occurredAt }.thenBy { it.id })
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
        const val HOUR = 3_600_000L
        const val MINUTE = 60_000L
    }
}
