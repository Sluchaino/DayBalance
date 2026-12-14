package com.example.daybalance.ui.onboarding

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.daybalance.data.local.FakeDailyWaterGoalDao
import com.example.daybalance.data.preferences.AppSettingsStore
import com.example.daybalance.data.repository.WaterGoalRepository
import com.example.daybalance.domain.water.WaterInputError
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
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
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
class OnboardingViewModelTest {
    private lateinit var goalDao: FakeDailyWaterGoalDao
    private lateinit var dataStore: FakePreferencesDataStore
    private lateinit var settingsStore: AppSettingsStore
    private val clock: Clock = Clock.fixed(
        Instant.parse("2026-11-18T09:00:00Z"),
        ZoneId.of("Europe/Moscow"),
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        goalDao = FakeDailyWaterGoalDao()
        dataStore = FakePreferencesDataStore()
        settingsStore = AppSettingsStore(goalDao, dataStore) { LocalDate.now(clock) }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun freshInstallShowsOnboardingAndHasNoGoal() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(AppStartupState.ONBOARDING, state.startupState)
        assertEquals(OnboardingStep.CHOICE, state.step)
        assertEquals("", state.goalInput)
        assertNull(goalDao.getEffectiveGoal(todayEpochDay()))
        assertNull(settingsStore.waterTrackingMode.first())
        assertNull(settingsStore.observationFirstDayEpochDay.first())
    }

    @Test
    fun existingGoalSkipsOnboardingAndStoresGoalMode() = runTest {
        goalDao.setGoal(todayEpochDay(), 1_000)

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        assertEquals(AppStartupState.READY, viewModel.uiState.value.startupState)
        assertEquals(WaterTrackingMode.GOAL, settingsStore.waterTrackingMode.first())
        assertEquals(1_000L, goalDao.getEffectiveGoal(todayEpochDay())?.goalMl)
    }

    @Test
    fun saving750SetsTodaysGoalAndOpensWeightSetup() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.chooseEnterAmount()
        assertEquals(OnboardingStep.ENTER_AMOUNT, viewModel.uiState.value.step)
        viewModel.updateGoalInput("750")
        viewModel.saveGoal()
        advanceUntilIdle()

        assertEquals(OnboardingStep.WEIGHT, viewModel.uiState.value.step)
        assertEquals(750L, goalDao.getEffectiveGoal(todayEpochDay())?.goalMl)
        assertEquals(WaterTrackingMode.GOAL, settingsStore.waterTrackingMode.first())

        val config = goalDao.getEffectiveConfig(todayEpochDay())
        assertEquals(750L, config?.baseGoalMl)
        assertEquals(250L, config?.stepMl)
        assertEquals(7, config?.periodDays)
        assertEquals(2_000L, config?.maxGoalMl)
    }

    @Test
    fun invalidGoalValuesAreRejectedWithoutSaving() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()
        viewModel.chooseEnterAmount()

        val cases = mapOf(
            "" to WaterInputError.EMPTY,
            "0" to WaterInputError.NOT_POSITIVE,
            "-50" to WaterInputError.NOT_POSITIVE,
            "750.5" to WaterInputError.NOT_INTEGER,
            "вода" to WaterInputError.NOT_A_NUMBER,
            "2147483648" to WaterInputError.TOO_LARGE,
        )

        cases.forEach { (input, expectedError) ->
            viewModel.updateGoalInput(input)
            viewModel.saveGoal()
            advanceUntilIdle()

            assertEquals(expectedError, viewModel.uiState.value.goalError)
            assertEquals(AppStartupState.ONBOARDING, viewModel.uiState.value.startupState)
            assertTrue(goalDao.storedGoals.isEmpty())
            assertNull(settingsStore.waterTrackingMode.first())
        }
    }

    @Test
    fun unknownChoiceStoresObservationModeWithoutAGoal() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.chooseObservation()
        advanceUntilIdle()

        assertEquals(OnboardingStep.WEIGHT, viewModel.uiState.value.step)
        assertEquals(WaterTrackingMode.OBSERVATION, settingsStore.waterTrackingMode.first())
        assertEquals(
            todayEpochDay() + 1L,
            settingsStore.observationFirstDayEpochDay.first(),
        )
        assertTrue(goalDao.storedGoals.isEmpty())
        assertNull(goalDao.getEffectiveGoal(todayEpochDay()))
    }

    @Test
    fun modeSavedByPreviousVersionSkipsOnboardingAfterUpgrade() = runTest {
        settingsStore.startObservation(todayEpochDay() + 1L)

        val restarted = viewModel()
        collectUiState(restarted)
        advanceUntilIdle()

        assertEquals(AppStartupState.READY, restarted.uiState.value.startupState)
        assertEquals(WaterTrackingMode.OBSERVATION, settingsStore.waterTrackingMode.first())
        assertEquals(
            todayEpochDay() + 1L,
            settingsStore.observationFirstDayEpochDay.first(),
        )
        assertNull(goalDao.getEffectiveGoal(todayEpochDay()))
    }

    @Test
    fun newStartupResumesPendingStepsAndSkipsCompletedSetup() = runTest {
        val first = viewModel()
        advanceUntilIdle()
        first.chooseObservation()
        advanceUntilIdle()

        val weight = viewModel()
        advanceUntilIdle()
        assertEquals(OnboardingStep.WEIGHT, weight.uiState.value.step)
        weight.completeWeightStep()
        advanceUntilIdle()

        val reminder = viewModel()
        advanceUntilIdle()
        assertEquals(OnboardingStep.REMINDER, reminder.uiState.value.step)
        reminder.completeReminderStep()
        advanceUntilIdle()
        assertEquals(AppStartupState.READY, reminder.uiState.value.startupState)

        val completed = viewModel()
        advanceUntilIdle()
        assertEquals(AppStartupState.READY, completed.uiState.value.startupState)
    }

    @Test
    fun failureToPersistProgressKeepsTheCurrentStepAndAllowsRetry() = runTest {
        val model = viewModel()
        advanceUntilIdle()
        model.chooseObservation()
        advanceUntilIdle()
        dataStore.failNextUpdate = true
        model.completeWeightStep()
        advanceUntilIdle()
        assertEquals(OnboardingStep.WEIGHT, model.uiState.value.step)
        assertTrue(model.uiState.value.saveFailed)

        model.completeWeightStep()
        advanceUntilIdle()
        dataStore.failNextUpdate = true
        model.completeReminderStep()
        advanceUntilIdle()
        assertEquals(AppStartupState.ONBOARDING, model.uiState.value.startupState)
        assertEquals(OnboardingStep.REMINDER, model.uiState.value.step)
        assertTrue(model.uiState.value.saveFailed)

        val restarted = viewModel()
        advanceUntilIdle()
        assertEquals(OnboardingStep.REMINDER, restarted.uiState.value.step)
        restarted.completeReminderStep()
        advanceUntilIdle()
        assertEquals(AppStartupState.READY, restarted.uiState.value.startupState)
    }

    @Test
    fun observationWithoutStoredStartDayIsRestartedFromTomorrow() = runTest {
        dataStore.updateData { preferencesOf(stringPreferencesKey("water_tracking_mode") to "OBSERVATION") }

        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        assertEquals(AppStartupState.READY, viewModel.uiState.value.startupState)
        assertEquals(
            todayEpochDay() + 1L,
            settingsStore.observationFirstDayEpochDay.first(),
        )
    }

    @Test
    fun observationSaveFailureKeepsOnboardingAndRetrySucceeds() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()
        goalDao.failNextSettingsWrite = true

        viewModel.chooseObservation()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.saveFailed)
        assertEquals(AppStartupState.ONBOARDING, viewModel.uiState.value.startupState)
        assertFalse(viewModel.uiState.value.isSaving)
        assertNull(settingsStore.waterTrackingMode.first())

        viewModel.chooseObservation()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.saveFailed)
        assertEquals(OnboardingStep.WEIGHT, viewModel.uiState.value.step)
        assertEquals(WaterTrackingMode.OBSERVATION, settingsStore.waterTrackingMode.first())
        assertEquals(
            todayEpochDay() + 1L,
            settingsStore.observationFirstDayEpochDay.first(),
        )
    }

    @Test
    fun goalIsRolledBackWhenModeWriteFailsAndRetryOpensWeightSetup() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()
        viewModel.chooseEnterAmount()
        viewModel.updateGoalInput("750")
        goalDao.failNextSettingsWrite = true

        viewModel.saveGoal()
        advanceUntilIdle()

        assertNull(goalDao.getEffectiveGoal(todayEpochDay()))
        assertNull(settingsStore.waterTrackingMode.first())
        assertTrue(viewModel.uiState.value.saveFailed)
        assertEquals(AppStartupState.ONBOARDING, viewModel.uiState.value.startupState)

        viewModel.saveGoal()
        advanceUntilIdle()

        assertEquals(OnboardingStep.WEIGHT, viewModel.uiState.value.step)
        assertEquals(WaterTrackingMode.GOAL, settingsStore.waterTrackingMode.first())
        assertEquals(750L, goalDao.getEffectiveGoal(todayEpochDay())?.goalMl)
    }

    @Test
    fun backReturnsFromAmountInputToTheTwoChoices() = runTest {
        val viewModel = viewModel()
        collectUiState(viewModel)
        advanceUntilIdle()

        viewModel.chooseEnterAmount()
        viewModel.updateGoalInput("750")
        viewModel.backToChoice()

        assertEquals(OnboardingStep.CHOICE, viewModel.uiState.value.step)
        assertEquals("750", viewModel.uiState.value.goalInput)
        assertEquals(AppStartupState.ONBOARDING, viewModel.uiState.value.startupState)
    }

    private fun viewModel(): OnboardingViewModel = OnboardingViewModel(
        appSettingsStore = settingsStore,
        clock = clock,
    )

    private fun todayEpochDay(): Long =
        LocalDate.of(2026, 11, 18).toEpochDay()

    private fun TestScope.collectUiState(viewModel: OnboardingViewModel) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }
    }

    private class FakePreferencesDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())

        var failNextUpdate = false

        override val data: Flow<Preferences> = state

        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences,
        ): Preferences {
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
