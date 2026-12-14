package com.example.daybalance.ui.onboarding

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.daybalance.data.preferences.AppSettingsStore
import com.example.daybalance.data.preferences.PendingWeightSetup
import com.example.daybalance.domain.progression.DEFAULT_PROGRESSION_MAX_GOAL_ML
import com.example.daybalance.domain.progression.defaultProgressionConfig
import com.example.daybalance.domain.time.DeviceClock
import com.example.daybalance.domain.water.MAX_DAILY_WATER_GOAL_ML
import com.example.daybalance.domain.water.WaterAmountValidation
import com.example.daybalance.domain.water.WaterInputError
import com.example.daybalance.domain.water.validateWaterAmountMl
import java.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppStartupState {
    LOADING,
    ONBOARDING,
    READY,
}

enum class OnboardingStep {
    CHOICE,
    ENTER_AMOUNT,
    WEIGHT,
    REMINDER,
}

data class OnboardingUiState(
    val startupState: AppStartupState = AppStartupState.LOADING,
    val step: OnboardingStep = OnboardingStep.CHOICE,
    val goalInput: String = "",
    val goalError: WaterInputError? = null,
    val isSaving: Boolean = false,
    val saveFailed: Boolean = false,
    val pendingMaximumGoalMl: Long? = null,
)

/**
 * Owns the one-time initial setup and decides whether the app starts on the
 * onboarding screen or on the main screen.
 *
 * A saved tracking mode with no pending weight setup opens the main screen.
 */
class OnboardingViewModel(
    private val appSettingsStore: AppSettingsStore,
    private val clock: Clock = DeviceClock,
) : ViewModel() {
    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    init {
        loadStartup()
    }

    fun loadStartup() {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(isSaving = true, saveFailed = false) }
        viewModelScope.launch {
            try {
                _uiState.value = if (appSettingsStore.waterTrackingMode.first() == null) {
                    onboarding(OnboardingStep.CHOICE)
                } else {
                    when (appSettingsStore.readPendingWeightSetup()) {
                        PendingWeightSetup.WEIGHT -> onboarding(OnboardingStep.WEIGHT)
                        PendingWeightSetup.REMINDER -> onboarding(OnboardingStep.REMINDER)
                        null -> OnboardingUiState(startupState = AppStartupState.READY)
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _uiState.update { it.copy(isSaving = false, saveFailed = true) }
            }
        }
    }

    fun chooseEnterAmount() {
        _uiState.update { state ->
            if (state.isSaving || state.startupState != AppStartupState.ONBOARDING) {
                state
            } else {
                state.copy(
                    step = OnboardingStep.ENTER_AMOUNT,
                    goalError = null,
                    saveFailed = false,
                )
            }
        }
    }

    fun backToChoice() {
        _uiState.update { state ->
            if (state.isSaving) {
                state
            } else {
                state.copy(
                    step = OnboardingStep.CHOICE,
                    goalError = null,
                    saveFailed = false,
                )
            }
        }
    }

    fun updateGoalInput(value: String) {
        _uiState.update { state ->
            if (state.isSaving) {
                state
            } else {
                state.copy(
                    goalInput = value,
                    goalError = null,
                    saveFailed = false,
                )
            }
        }
    }

    fun saveGoal() {
        val current = _uiState.value
        if (current.startupState != AppStartupState.ONBOARDING || current.isSaving) {
            return
        }

        when (val validation = validateWaterAmountMl(current.goalInput, MAX_DAILY_WATER_GOAL_ML)) {
            is WaterAmountValidation.Invalid -> {
                _uiState.update { state ->
                    state.copy(goalError = validation.error, saveFailed = false)
                }
            }

            is WaterAmountValidation.Valid -> {
                val goalMl = validation.milliliters
                if (goalMl > DEFAULT_PROGRESSION_MAX_GOAL_ML) {
                    _uiState.update {
                        it.copy(goalError = null, saveFailed = false, pendingMaximumGoalMl = goalMl)
                    }
                } else {
                    persistGoal(goalMl)
                }
            }
        }
    }

    fun dismissInitialMaximum() {
        _uiState.update { it.copy(pendingMaximumGoalMl = null) }
    }

    fun confirmInitialMaximum() {
        val goalMl = _uiState.value.pendingMaximumGoalMl ?: return
        persistGoal(goalMl)
    }

    private fun persistGoal(goalMl: Long) {
        saveSetup {
            appSettingsStore.saveWaterSettings(
                progression = defaultProgressionConfig(todayEpochDay(), goalMl),
                initialGoal = true,
            )
        }
    }

    fun chooseObservation() {
        saveSetup { appSettingsStore.startObservation(todayEpochDay() + 1L) }
    }

    fun completeWeightStep() = advanceFrom(OnboardingStep.WEIGHT) {
        appSettingsStore.savePendingWeightSetup(PendingWeightSetup.REMINDER)
        onboarding(OnboardingStep.REMINDER)
    }

    fun completeReminderStep() = advanceFrom(OnboardingStep.REMINDER) {
        appSettingsStore.savePendingWeightSetup(null)
        OnboardingUiState(startupState = AppStartupState.READY)
    }

    private fun saveSetup(save: suspend () -> Unit) {
        val step = _uiState.value.step
        if (step != OnboardingStep.CHOICE && step != OnboardingStep.ENTER_AMOUNT) return
        advanceFrom(step) {
            // Record the pending step first. Startup still shows water setup until Room commits the mode.
            appSettingsStore.savePendingWeightSetup(PendingWeightSetup.WEIGHT)
            save()
            onboarding(OnboardingStep.WEIGHT)
        }
    }

    private fun advanceFrom(step: OnboardingStep, save: suspend () -> OnboardingUiState) {
        val current = _uiState.value
        if (current.startupState != AppStartupState.ONBOARDING || current.step != step || current.isSaving) return
        _uiState.update {
            it.copy(goalError = null, saveFailed = false, isSaving = true, pendingMaximumGoalMl = null)
        }
        viewModelScope.launch {
            try {
                _uiState.value = save()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _uiState.update { it.copy(isSaving = false, saveFailed = true) }
            }
        }
    }

    private fun onboarding(step: OnboardingStep) = OnboardingUiState(
        startupState = AppStartupState.ONBOARDING,
        step = step,
    )

    private suspend fun todayEpochDay(): Long =
        appSettingsStore.currentAccountingDay(clock).range.date.toEpochDay()

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                OnboardingViewModel(
                    appSettingsStore = AppSettingsStore.getInstance(context.applicationContext),
                )
            }
        }
    }
}
