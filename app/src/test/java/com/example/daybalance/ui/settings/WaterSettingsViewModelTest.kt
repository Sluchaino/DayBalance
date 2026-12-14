package com.example.daybalance.ui.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.example.daybalance.data.local.FakeDailyWaterGoalDao
import com.example.daybalance.data.local.entity.DailyWaterGoalEntity
import com.example.daybalance.data.preferences.AppSettingsStore
import com.example.daybalance.data.repository.WaterGoalRepository
import com.example.daybalance.domain.progression.DEFAULT_PROGRESSION_MAX_GOAL_ML
import com.example.daybalance.domain.progression.DEFAULT_PROGRESSION_PERIOD_DAYS
import com.example.daybalance.domain.progression.DEFAULT_PROGRESSION_STEP_ML
import com.example.daybalance.domain.progression.ProgressionInputError
import com.example.daybalance.domain.water.DEFAULT_GLASS_VOLUME_ML
import com.example.daybalance.domain.water.DEFAULT_SIP_VOLUME_ML
import com.example.daybalance.domain.water.MAX_DAILY_WATER_GOAL_ML
import com.example.daybalance.domain.water.WaterInputError
import com.example.daybalance.domain.water.WaterSettings
import com.example.daybalance.domain.water.WaterTrackingMode
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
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
class WaterSettingsViewModelTest {
    private lateinit var goalDao: FakeDailyWaterGoalDao
    private val clock: Clock = Clock.fixed(
        Instant.parse("2026-11-17T09:00:00Z"),
        ZoneId.of("Europe/Moscow"),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        goalDao = FakeDailyWaterGoalDao()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun firstOpenLoadsDefaultVolumes() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals("", state.goalInput)
        assertEquals(DEFAULT_GLASS_VOLUME_ML.toString(), state.glassVolumeInput)
        assertEquals(DEFAULT_SIP_VOLUME_ML.toString(), state.sipVolumeInput)
        assertNull(state.goalError)
        assertNull(state.glassVolumeError)
        assertNull(state.sipVolumeError)
        assertFalse(state.hasExistingGoal)
        assertFalse(state.isSaved)
    }

    @Test
    fun firstGoalAppliesImmediately() = runTest {
        val store = AppSettingsStore(goalDao, FakePreferencesDataStore())
        val viewModel = viewModel(store)
        advanceUntilIdle()

        viewModel.updateGoalInput("1000")
        viewModel.save()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        assertEquals(1_000L, goalDao.getEffectiveGoal(todayEpochDay())?.goalMl)
        assertEquals(
            WaterSettings(DEFAULT_GLASS_VOLUME_ML, DEFAULT_SIP_VOLUME_ML),
            store.waterSettings.first(),
        )
    }

    @Test
    fun savingGoalDuringObservationAppliesTodayAndEndsObservation() = runTest {
        val store = AppSettingsStore(goalDao, FakePreferencesDataStore())
        store.startObservation(todayEpochDay() + 1L)
        goalDao.upsert(DailyWaterGoalEntity(todayEpochDay(), 800))
        val viewModel = viewModel(store)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isObservationMode)
        assertEquals("", viewModel.uiState.value.goalInput)

        viewModel.updateGoalInput("1000")
        viewModel.save()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        assertFalse(viewModel.uiState.value.isObservationMode)
        assertEquals(1_000L, goalDao.getEffectiveGoal(todayEpochDay())?.goalMl)
        assertEquals(WaterTrackingMode.GOAL, store.waterTrackingMode.first())
        assertTrue(viewModel.uiState.value.savedGoalChange?.appliedImmediately == true)
    }

    @Test
    fun initialMaximumConfirmationAlsoProtectsVolumesUntilAccepted() = runTest {
        val store = AppSettingsStore(goalDao, FakePreferencesDataStore())
        store.startObservation(todayEpochDay() + 1)
        val viewModel = viewModel(store)
        advanceUntilIdle()
        viewModel.updateGoalInput("2400")
        viewModel.updateGlassVolumeInput("400")

        viewModel.save()
        advanceUntilIdle()
        assertEquals(2400L, viewModel.uiState.value.pendingMaximumGoalMl)
        viewModel.dismissInitialMaximum()
        assertEquals(WaterSettings(), store.waterSettings.first())
        assertNull(goalDao.getEarliestGoal())
        assertEquals(WaterTrackingMode.OBSERVATION, store.waterTrackingMode.first())

        viewModel.save()
        advanceUntilIdle()
        viewModel.confirmInitialMaximum()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isSaved)
        assertEquals(400, store.waterSettings.first().glassVolumeMl)
        assertEquals(2400L, goalDao.getEffectiveConfig(todayEpochDay())?.maxGoalMl)
        assertEquals(WaterTrackingMode.GOAL, store.waterTrackingMode.first())
    }

    @Test
    fun savingOnlyVolumesDuringObservationKeepsObservationWithoutGoal() = runTest {
        val store = AppSettingsStore(goalDao, FakePreferencesDataStore())
        store.startObservation(todayEpochDay() + 1L)
        val viewModel = viewModel(store)
        advanceUntilIdle()

        viewModel.updateGlassVolumeInput("400")
        viewModel.save()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        assertTrue(viewModel.uiState.value.isObservationMode)
        assertNull(goalDao.getEffectiveGoal(todayEpochDay()))
        assertEquals(WaterTrackingMode.OBSERVATION, store.waterTrackingMode.first())
    }

    @Test
    fun changingAnExistingGoalAppliesFromTomorrowAndKeepsToday() = runTest {
        goalDao.setGoal(todayEpochDay(), 1_000)
        val viewModel = viewModel()
        advanceUntilIdle()

        assertEquals("1000", viewModel.uiState.value.goalInput)
        assertTrue(viewModel.uiState.value.hasExistingGoal)

        viewModel.updateGoalInput("1200")
        viewModel.save()
        advanceUntilIdle()

        assertEquals(1_000L, goalDao.getEffectiveGoal(todayEpochDay())?.goalMl)
        assertEquals(1_200L, goalDao.getEffectiveGoal(todayEpochDay() + 1)?.goalMl)
    }

    @Test
    fun pendingGoalIsShownWhenSettingsAreReopened() = runTest {
        goalDao.setGoal(todayEpochDay(), 1_000)
        goalDao.setGoal(todayEpochDay(), 1_200)

        val viewModel = viewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("1000", state.goalInput)
        assertEquals(1_200L, state.pendingGoal?.goalMl)
        assertEquals(todayEpochDay() + 1, state.pendingGoal?.effectiveDateEpochDay)
    }

    @Test
    fun savingVolumesDoesNotOverwritePendingGoalChange() = runTest {
        goalDao.setGoal(todayEpochDay(), 1_000)
        goalDao.setGoal(todayEpochDay(), 1_200)
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.updateGlassVolumeInput("400")
        viewModel.updateSipVolumeInput("25")
        viewModel.save()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        assertEquals(1_000L, goalDao.getEffectiveGoal(todayEpochDay())?.goalMl)
        assertEquals(1_200L, goalDao.getEffectiveGoal(todayEpochDay() + 1)?.goalMl)
    }

    @Test
    fun blankGoalWithoutAnExistingGoalIsAllowed() = runTest {
        val store = AppSettingsStore(goalDao, FakePreferencesDataStore())
        val viewModel = viewModel(store)
        advanceUntilIdle()

        viewModel.updateGlassVolumeInput("400")
        viewModel.save()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isSaved)
        assertNull(state.goalError)
        assertNull(goalDao.getEffectiveGoal(todayEpochDay()))
    }

    @Test
    fun existingGoalCannotBeCleared() = runTest {
        goalDao.setGoal(todayEpochDay(), 1_000)
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.updateGoalInput("")
        viewModel.save()
        advanceUntilIdle()

        assertEquals(WaterInputError.EMPTY, viewModel.uiState.value.goalError)
        assertFalse(viewModel.uiState.value.isSaved)
        assertEquals(1_000L, goalDao.getEffectiveGoal(todayEpochDay())?.goalMl)
    }

    @Test
    fun invalidGoalValuesShowErrorsAndAreNotSaved() = runTest {
        val cases = listOf(
            "0" to WaterInputError.NOT_POSITIVE,
            "-100" to WaterInputError.NOT_POSITIVE,
            "1.5" to WaterInputError.NOT_INTEGER,
            "1,5" to WaterInputError.NOT_INTEGER,
            "1000 мл" to WaterInputError.NOT_A_NUMBER,
            "2147483648" to WaterInputError.TOO_LARGE,
        )

        cases.forEach { (input, expectedError) ->
            val viewModel = viewModel()
            advanceUntilIdle()
            viewModel.updateGoalInput(input)
            viewModel.save()
            advanceUntilIdle()

            assertEquals(expectedError, viewModel.uiState.value.goalError)
            assertFalse(viewModel.uiState.value.isSaved)
            assertNull(goalDao.getEffectiveGoal(todayEpochDay()))
        }
    }

    @Test
    fun openingScreenLoadsPreviouslySavedVolumes() = runTest {
        val store = AppSettingsStore(goalDao, FakePreferencesDataStore())
        store.saveWaterSettings(WaterSettings(glassVolumeMl = 400, sipVolumeMl = 25))

        val viewModel = viewModel(store)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals("400", state.glassVolumeInput)
        assertEquals("25", state.sipVolumeInput)
    }

    @Test
    fun validVolumesAreSaved() = runTest {
        val store = AppSettingsStore(goalDao, FakePreferencesDataStore())
        val viewModel = viewModel(store)
        advanceUntilIdle()

        viewModel.updateGlassVolumeInput("400")
        viewModel.updateSipVolumeInput("25")
        viewModel.save()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isSaved)
        assertFalse(state.isSaving)
        assertFalse(state.saveFailed)
        assertEquals(WaterSettings(400, 25), store.waterSettings.first())
    }

    @Test
    fun minimumAndMaximumVolumesAreSaved() = runTest {
        val store = AppSettingsStore(goalDao, FakePreferencesDataStore())

        val viewModel = viewModel(store)
        advanceUntilIdle()
        viewModel.updateGlassVolumeInput("1")
        viewModel.updateSipVolumeInput("1")
        viewModel.save()
        advanceUntilIdle()
        assertEquals(WaterSettings(1, 1), store.waterSettings.first())

        val secondViewModel = viewModel(store)
        advanceUntilIdle()
        secondViewModel.updateGlassVolumeInput("2000")
        secondViewModel.updateSipVolumeInput("200")
        secondViewModel.save()
        advanceUntilIdle()
        assertEquals(WaterSettings(2_000, 200), store.waterSettings.first())
    }

    @Test
    fun invalidValuesShowErrorsAndDoNotSaveEitherField() = runTest {
        val store = AppSettingsStore(goalDao, FakePreferencesDataStore())
        val viewModel = viewModel(store)
        advanceUntilIdle()

        val cases = listOf(
            InvalidCase("", "25", WaterInputError.EMPTY, null),
            InvalidCase("400", "", null, WaterInputError.EMPTY),
            InvalidCase("0", "25", WaterInputError.NOT_POSITIVE, null),
            InvalidCase("-1", "25", WaterInputError.NOT_POSITIVE, null),
            InvalidCase("400", "0", null, WaterInputError.NOT_POSITIVE),
            InvalidCase("400", "-20", null, WaterInputError.NOT_POSITIVE),
            InvalidCase("350.5", "25", WaterInputError.NOT_INTEGER, null),
            InvalidCase("400", "20,5", null, WaterInputError.NOT_INTEGER),
            InvalidCase("2001", "25", WaterInputError.TOO_LARGE, null),
            InvalidCase("400", "201", null, WaterInputError.TOO_LARGE),
            InvalidCase("350 мл", "25", WaterInputError.NOT_A_NUMBER, null),
            InvalidCase("400", "+20", null, WaterInputError.NOT_A_NUMBER),
            InvalidCase("0", "201", WaterInputError.NOT_POSITIVE, WaterInputError.TOO_LARGE),
        )

        cases.forEach { case ->
            viewModel.updateGlassVolumeInput(case.glass)
            viewModel.updateSipVolumeInput(case.sip)
            viewModel.save()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(case.glassError, state.glassVolumeError)
            assertEquals(case.sipError, state.sipVolumeError)
            assertFalse(state.isSaving)
            assertFalse(state.isSaved)
        }

        assertEquals(0, goalDao.settingsWriteCalls)
        assertEquals(
            WaterSettings(DEFAULT_GLASS_VOLUME_ML, DEFAULT_SIP_VOLUME_ML),
            store.waterSettings.first(),
        )
    }

    @Test
    fun invalidFieldDoesNotOverwritePreviouslySavedVolumes() = runTest {
        val store = AppSettingsStore(goalDao, FakePreferencesDataStore())
        store.saveWaterSettings(WaterSettings(400, 25))
        val viewModel = viewModel(store)
        advanceUntilIdle()

        viewModel.updateGlassVolumeInput("500")
        viewModel.updateSipVolumeInput("201")
        viewModel.save()
        advanceUntilIdle()

        assertEquals(WaterInputError.TOO_LARGE, viewModel.uiState.value.sipVolumeError)
        assertFalse(viewModel.uiState.value.isSaved)
        assertEquals(WaterSettings(400, 25), store.waterSettings.first())
        assertEquals(1, goalDao.settingsWriteCalls)
    }

    @Test
    fun changingInputClearsItsError() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.updateGlassVolumeInput("0")
        viewModel.save()
        advanceUntilIdle()
        assertEquals(WaterInputError.NOT_POSITIVE, viewModel.uiState.value.glassVolumeError)

        viewModel.updateGlassVolumeInput("350")
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.glassVolumeError)
    }

    @Test
    fun leavingWithoutSavingKeepsPreviousVolumes() = runTest {
        val store = AppSettingsStore(goalDao, FakePreferencesDataStore())
        store.saveWaterSettings(WaterSettings(350, 20))

        val editedViewModel = viewModel(store)
        advanceUntilIdle()
        editedViewModel.updateGlassVolumeInput("777")
        editedViewModel.updateSipVolumeInput("99")
        advanceUntilIdle()
        // The ViewModel is simply discarded, as it is when the route is popped.
        assertFalse(editedViewModel.uiState.value.isSaved)

        val reopenedViewModel = viewModel(store)
        advanceUntilIdle()

        assertEquals("350", reopenedViewModel.uiState.value.glassVolumeInput)
        assertEquals("20", reopenedViewModel.uiState.value.sipVolumeInput)
        assertEquals(WaterSettings(350, 20), store.waterSettings.first())
    }

    @Test
    fun storageFailureIsShownAndRetryCanSucceed() = runTest {
        val store = AppSettingsStore(goalDao, FakePreferencesDataStore())
        val viewModel = viewModel(store)
        advanceUntilIdle()
        goalDao.failNextSettingsWrite = true

        viewModel.updateGlassVolumeInput("400")
        viewModel.updateSipVolumeInput("25")
        viewModel.save()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.saveFailed)
        assertFalse(viewModel.uiState.value.isSaving)
        assertFalse(viewModel.uiState.value.isSaved)
        assertEquals(
            WaterSettings(DEFAULT_GLASS_VOLUME_ML, DEFAULT_SIP_VOLUME_ML),
            store.waterSettings.first(),
        )

        viewModel.save()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.saveFailed)
        assertTrue(viewModel.uiState.value.isSaved)
        assertEquals(WaterSettings(400, 25), store.waterSettings.first())
    }

    @Test
    fun repeatedSaveTapWritesOnlyOnce() = runTest {
        val viewModel = viewModel(AppSettingsStore(goalDao, FakePreferencesDataStore()))
        advanceUntilIdle()

        viewModel.updateGlassVolumeInput("400")
        viewModel.updateSipVolumeInput("25")
        viewModel.save()
        viewModel.save()
        advanceUntilIdle()

        assertEquals(1, goalDao.settingsWriteCalls)
        assertTrue(viewModel.uiState.value.isSaved)
    }

    @Test
    fun firstOpenShowsDefaultProgressionAndNextIncreaseDate() = runTest {
        goalDao.setInitialGoalWithProgression(
            todayEpochDay = todayEpochDay(),
            goalMl = 1_000,
            stepMl = DEFAULT_PROGRESSION_STEP_ML,
            periodDays = DEFAULT_PROGRESSION_PERIOD_DAYS,
            maxGoalMl = DEFAULT_PROGRESSION_MAX_GOAL_ML,
        )

        val viewModel = viewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("1000", state.goalInput)
        assertEquals("250", state.stepInput)
        assertEquals("7", state.periodInput)
        assertEquals("2000", state.maxGoalInput)
        assertEquals(todayEpochDay() + 7, state.nextIncreaseEpochDay)
        assertNull(state.pendingGoal)
    }

    @Test
    fun automaticIncreaseIsLoadedAfterSevenDays() = runTest {
        val start = todayEpochDay() - 7
        goalDao.setInitialGoalWithProgression(
            todayEpochDay = start,
            goalMl = 500,
            stepMl = 250,
            periodDays = 7,
            maxGoalMl = 2_000,
        )

        val viewModel = viewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("750", state.goalInput)
        assertEquals(todayEpochDay() + 7, state.nextIncreaseEpochDay)
        assertEquals(750L, goalDao.getEffectiveGoal(todayEpochDay())?.goalMl)
    }

    @Test
    fun openingTheScreenAgainDoesNotIncreaseTheGoalTwice() = runTest {
        val start = todayEpochDay() - 7
        goalDao.setInitialGoalWithProgression(
            todayEpochDay = start,
            goalMl = 500,
            stepMl = 250,
            periodDays = 7,
            maxGoalMl = 2_000,
        )

        val first = viewModel()
        advanceUntilIdle()
        val second = viewModel()
        advanceUntilIdle()

        assertEquals("750", first.uiState.value.goalInput)
        assertEquals("750", second.uiState.value.goalInput)
        assertEquals(1, goalDao.storedConfigs.size)
        assertEquals(750L, goalDao.getEffectiveGoal(todayEpochDay())?.goalMl)
    }

    @Test
    fun changingOnlyStepSchedulesItForTomorrowAndRestartsThePeriod() = runTest {
        goalDao.setInitialGoalWithProgression(
            todayEpochDay = todayEpochDay(),
            goalMl = 1_000,
            stepMl = 250,
            periodDays = 7,
            maxGoalMl = 2_000,
        )
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.updateStepInput("300")
        viewModel.save()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isSaved)
        assertFalse(state.savedGoalChanged)
        assertEquals(todayEpochDay() + 1, state.savedGoalChange?.effectiveDateEpochDay)
        assertEquals(1_000L, goalDao.getEffectiveGoal(todayEpochDay())?.goalMl)
        assertEquals(1_000L, goalDao.getEffectiveGoal(todayEpochDay() + 1)?.goalMl)
        assertEquals(300L, goalDao.getEffectiveConfig(todayEpochDay() + 1)?.stepMl)
        assertEquals(todayEpochDay() + 1, goalDao.getEffectiveConfig(todayEpochDay() + 1)?.effectiveFromEpochDay)

        val reopened = viewModel()
        advanceUntilIdle()
        assertEquals("300", reopened.uiState.value.stepInput)
        assertEquals(todayEpochDay() + 8, reopened.uiState.value.nextIncreaseEpochDay)
    }

    @Test
    fun changingGoalAndParametersStartsANewPeriodTomorrow() = runTest {
        goalDao.setInitialGoalWithProgression(
            todayEpochDay = todayEpochDay(),
            goalMl = 1_000,
            stepMl = 250,
            periodDays = 7,
            maxGoalMl = 2_000,
        )
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.updateGoalInput("1200")
        viewModel.updateStepInput("100")
        viewModel.updatePeriodInput("3")
        viewModel.updateMaxGoalInput("1500")
        viewModel.save()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isSaved)
        assertTrue(state.savedGoalChanged)
        assertEquals(1_000L, goalDao.getEffectiveGoal(todayEpochDay())?.goalMl)
        assertEquals(1_200L, goalDao.getEffectiveGoal(todayEpochDay() + 1)?.goalMl)
        val config = goalDao.getEffectiveConfig(todayEpochDay() + 1)!!
        assertEquals(1_200L, config.baseGoalMl)
        assertEquals(100L, config.stepMl)
        assertEquals(3, config.periodDays)
        assertEquals(1_500L, config.maxGoalMl)
    }

    @Test
    fun zeroStepStopsProgressionAndHidesTheNextIncrease() = runTest {
        goalDao.setInitialGoalWithProgression(
            todayEpochDay = todayEpochDay(),
            goalMl = 1_000,
            stepMl = 250,
            periodDays = 7,
            maxGoalMl = 2_000,
        )
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.updateStepInput("0")
        viewModel.save()
        advanceUntilIdle()

        val reopened = viewModel()
        advanceUntilIdle()

        assertEquals("0", reopened.uiState.value.stepInput)
        assertNull(reopened.uiState.value.nextIncreaseEpochDay)
        assertEquals(0L, goalDao.getEffectiveConfig(todayEpochDay() + 1)?.stepMl)
    }

    @Test
    fun maximumGoalHidesTheNextIncrease() = runTest {
        val start = todayEpochDay() - 7
        goalDao.setInitialGoalWithProgression(
            todayEpochDay = start,
            goalMl = 1_900,
            stepMl = 250,
            periodDays = 7,
            maxGoalMl = 2_000,
        )

        val viewModel = viewModel()
        advanceUntilIdle()

        assertEquals("2000", viewModel.uiState.value.goalInput)
        assertNull(viewModel.uiState.value.nextIncreaseEpochDay)
    }

    @Test
    fun invalidProgressionValuesShowExplanationsAndAreNotSaved() = runTest {
        goalDao.setInitialGoalWithProgression(
            todayEpochDay = todayEpochDay(),
            goalMl = 1_000,
            stepMl = 250,
            periodDays = 7,
            maxGoalMl = 2_000,
        )
        val store = AppSettingsStore(goalDao, FakePreferencesDataStore())
        val viewModel = viewModel(store)
        advanceUntilIdle()

        viewModel.updateStepInput("-1")
        viewModel.updatePeriodInput("0")
        viewModel.updateMaxGoalInput("500")
        viewModel.save()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(ProgressionInputError.NEGATIVE, state.stepError)
        assertEquals(ProgressionInputError.NOT_POSITIVE, state.periodError)
        assertEquals(ProgressionInputError.MAX_LESS_THAN_BASE, state.maxGoalError)
        assertFalse(state.isSaved)
        assertFalse(state.isSaving)
        assertNull(goalDao.getNextGoalAfter(todayEpochDay()))
        assertNull(goalDao.getNextConfigAfter(todayEpochDay()))
        assertEquals(DEFAULT_GLASS_VOLUME_ML, store.waterSettings.first().glassVolumeMl)
    }

    @Test
    fun invalidProgressionPreventsSavingValidVolumeChanges() = runTest {
        goalDao.setInitialGoalWithProgression(
            todayEpochDay = todayEpochDay(),
            goalMl = 1_000,
            stepMl = 250,
            periodDays = 7,
            maxGoalMl = 2_000,
        )
        val store = AppSettingsStore(goalDao, FakePreferencesDataStore())
        val viewModel = viewModel(store)
        advanceUntilIdle()

        viewModel.updateGlassVolumeInput("400")
        viewModel.updatePeriodInput("0")
        viewModel.save()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isSaved)
        assertEquals(ProgressionInputError.NOT_POSITIVE, viewModel.uiState.value.periodError)
        assertEquals(
            WaterSettings(DEFAULT_GLASS_VOLUME_ML, DEFAULT_SIP_VOLUME_ML),
            store.waterSettings.first(),
        )
    }

    @Test
    fun savingOnlyVolumesDoesNotScheduleAProgressionChange() = runTest {
        goalDao.setInitialGoalWithProgression(
            todayEpochDay = todayEpochDay(),
            goalMl = 1_000,
            stepMl = 250,
            periodDays = 7,
            maxGoalMl = 2_000,
        )
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.updateGlassVolumeInput("400")
        viewModel.save()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        assertNull(goalDao.getNextGoalAfter(todayEpochDay()))
        assertNull(goalDao.getNextConfigAfter(todayEpochDay()))
        assertEquals(1_000L, goalDao.getEffectiveGoal(todayEpochDay())?.goalMl)
    }

    @Test
    fun observationDoesNotCreateProgressionUntilAGoalIsChosen() = runTest {
        val store = AppSettingsStore(goalDao, FakePreferencesDataStore())
        store.startObservation(todayEpochDay() + 1)
        goalDao.upsert(DailyWaterGoalEntity(todayEpochDay(), 1_000))
        val viewModel = viewModel(store)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isObservationMode)
        assertTrue(goalDao.storedConfigs.isEmpty())

        viewModel.updateGlassVolumeInput("400")
        viewModel.save()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSaved)
        assertTrue(viewModel.uiState.value.isObservationMode)
        assertTrue(goalDao.storedConfigs.isEmpty())
        assertEquals(WaterTrackingMode.OBSERVATION, store.waterTrackingMode.first())
    }

    @Test
    fun midnightSaveRefreshesTheAutomaticallyIncreasedGoal() = runTest {
        val start = todayEpochDay()
        val mutableClock = MutableClock(
            Instant.parse("2026-11-17T09:00:00Z"),
            ZoneId.of("Europe/Moscow"),
        )
        goalDao.setInitialGoalWithProgression(
            todayEpochDay = start,
            goalMl = 500,
            stepMl = 250,
            periodDays = 7,
            maxGoalMl = 2_000,
        )
        val viewModel = viewModel(clockOverride = mutableClock)
        advanceUntilIdle()
        assertEquals("500", viewModel.uiState.value.goalInput)

        mutableClock.set(Instant.parse("2026-11-24T09:00:00Z"))
        viewModel.updateGlassVolumeInput("400")
        viewModel.save()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isSaved)
        assertEquals("750", state.goalInput)
        assertEquals(750L, goalDao.getEffectiveGoal(start + 7)?.goalMl)
        assertNull(goalDao.getNextGoalAfter(start + 7))
    }

    @Test
    fun invalidNumericProgressionInputsAreExplained() = runTest {
        goalDao.setInitialGoalWithProgression(
            todayEpochDay = todayEpochDay(),
            goalMl = 1_000,
            stepMl = 250,
            periodDays = 7,
            maxGoalMl = 2_000,
        )
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.updateStepInput("шаг")
        viewModel.updatePeriodInput("7.5")
        viewModel.updateMaxGoalInput((MAX_DAILY_WATER_GOAL_ML + 1).toString())
        viewModel.save()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(ProgressionInputError.NOT_A_NUMBER, state.stepError)
        assertEquals(ProgressionInputError.NOT_INTEGER, state.periodError)
        assertEquals(ProgressionInputError.TOO_LARGE, state.maxGoalError)
        assertFalse(state.isSaved)
    }

    private fun viewModel(
        store: AppSettingsStore = AppSettingsStore(goalDao, FakePreferencesDataStore()),
        clockOverride: Clock = clock,
    ): WaterSettingsViewModel = WaterSettingsViewModel(
        appSettingsStore = store,
        waterGoalRepository = WaterGoalRepository(goalDao),
        clock = clockOverride,
    )

    private fun todayEpochDay(): Long = LocalDate.of(2026, 11, 17).toEpochDay()

    private data class InvalidCase(
        val glass: String,
        val sip: String,
        val glassError: WaterInputError?,
        val sipError: WaterInputError?,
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

    private class FakePreferencesDataStore(
        initial: Preferences = emptyPreferences(),
    ) : DataStore<Preferences> {
        private val state = MutableStateFlow(initial)

        var updateCalls = 0
        var failNextUpdate = false

        override val data: Flow<Preferences> = state

        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences,
        ): Preferences {
            updateCalls++
            if (failNextUpdate) {
                failNextUpdate = false
                throw IOException("Simulated DataStore failure")
            }
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }
}
