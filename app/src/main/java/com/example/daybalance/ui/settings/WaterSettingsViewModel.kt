package com.example.daybalance.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.daybalance.data.local.AppDatabase
import com.example.daybalance.data.preferences.AppSettingsStore
import com.example.daybalance.data.repository.WaterGoalRepository
import com.example.daybalance.domain.progression.DEFAULT_PROGRESSION_MAX_GOAL_ML
import com.example.daybalance.domain.progression.DEFAULT_PROGRESSION_PERIOD_DAYS
import com.example.daybalance.domain.progression.DEFAULT_PROGRESSION_STEP_ML
import com.example.daybalance.domain.progression.ProgressionConfig
import com.example.daybalance.domain.progression.ProgressionInputError
import com.example.daybalance.domain.progression.ProgressionValueValidation
import com.example.daybalance.domain.progression.defaultProgressionMaxGoalMl
import com.example.daybalance.domain.progression.nextProgressionIncreaseEpochDay
import com.example.daybalance.domain.progression.validateProgressionMaxGoalInput
import com.example.daybalance.domain.progression.validateProgressionPeriodInput
import com.example.daybalance.domain.progression.validateProgressionStepInput
import com.example.daybalance.domain.water.DailyGoalChange
import com.example.daybalance.domain.water.DailyWaterGoal
import com.example.daybalance.domain.water.DailyWaterGoalValidation
import com.example.daybalance.domain.water.WaterAmountValidation
import com.example.daybalance.domain.water.WaterInputError
import com.example.daybalance.domain.water.WaterSettings
import com.example.daybalance.domain.water.WaterTrackingMode
import com.example.daybalance.domain.water.validateDailyWaterGoalInput
import com.example.daybalance.domain.water.validateWaterSettingsInput
import com.example.daybalance.domain.time.DeviceClock
import java.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WaterSettingsUiState(
    val isLoading: Boolean = true,
    val goalInput: String = "",
    val stepInput: String = DEFAULT_PROGRESSION_STEP_ML.toString(),
    val periodInput: String = DEFAULT_PROGRESSION_PERIOD_DAYS.toString(),
    val maxGoalInput: String = DEFAULT_PROGRESSION_MAX_GOAL_ML.toString(),
    val glassVolumeInput: String = "",
    val sipVolumeInput: String = "",
    val goalError: WaterInputError? = null,
    val stepError: ProgressionInputError? = null,
    val periodError: ProgressionInputError? = null,
    val maxGoalError: ProgressionInputError? = null,
    val glassVolumeError: WaterInputError? = null,
    val sipVolumeError: WaterInputError? = null,
    val hasExistingGoal: Boolean = false,
    val isObservationMode: Boolean = false,
    val pendingGoal: DailyWaterGoal? = null,
    val nextIncreaseEpochDay: Long? = null,
    val isSaving: Boolean = false,
    val saveFailed: Boolean = false,
    val isSaved: Boolean = false,
    val savedGoalChange: DailyGoalChange? = null,
    val savedGoalChanged: Boolean = false,
    val pendingMaximumGoalMl: Long? = null,
)

class WaterSettingsViewModel(
    private val appSettingsStore: AppSettingsStore,
    private val waterGoalRepository: WaterGoalRepository,
    private val clock: Clock = DeviceClock,
) : ViewModel() {
    private val _uiState = MutableStateFlow(WaterSettingsUiState())
    val uiState: StateFlow<WaterSettingsUiState> = _uiState.asStateFlow()

    /**
     * The values loaded from storage. A field is written only when the user
     * actually edits it, so saving unit volumes cannot overwrite a pending
     * progression change.
     */
    private var initialGoalInput = ""
    private var initialStepInput = DEFAULT_PROGRESSION_STEP_ML.toString()
    private var initialPeriodInput = DEFAULT_PROGRESSION_PERIOD_DAYS.toString()
    private var initialMaxGoalInput = DEFAULT_PROGRESSION_MAX_GOAL_ML.toString()
    private var loadedEpochDay: Long = Long.MIN_VALUE
    private var currentGoalMl: Long? = null

    init {
        viewModelScope.launch {
            try {
                val settings = appSettingsStore.waterSettings.first()
                val trackingMode = appSettingsStore.waterTrackingMode.first()
                val todayEpochDay = todayEpochDay()
                val snapshot = loadGoalSnapshot(todayEpochDay, trackingMode)
                val goalInput = goalInputForSnapshot(snapshot)
                val stepInput = snapshot.displayConfig?.stepMl?.toString()
                    ?: DEFAULT_PROGRESSION_STEP_ML.toString()
                val periodInput = snapshot.displayConfig?.periodDays?.toString()
                    ?: DEFAULT_PROGRESSION_PERIOD_DAYS.toString()
                val maxGoalInput = snapshot.displayConfig?.maxGoalMl?.toString()
                    ?: defaultMaxInput(snapshot.currentGoal)

                initialGoalInput = goalInput
                initialStepInput = stepInput
                initialPeriodInput = periodInput
                initialMaxGoalInput = maxGoalInput
                loadedEpochDay = todayEpochDay
                currentGoalMl = snapshot.currentGoal?.goalMl

                _uiState.update { state ->
                    if (state.isLoading) {
                        state.copy(
                            isLoading = false,
                            goalInput = goalInput,
                            stepInput = stepInput,
                            periodInput = periodInput,
                            maxGoalInput = maxGoalInput,
                            glassVolumeInput = settings.glassVolumeMl.toString(),
                            sipVolumeInput = settings.sipVolumeMl.toString(),
                            hasExistingGoal = snapshot.currentGoal != null,
                            isObservationMode = snapshot.observationMode,
                            pendingGoal = snapshot.pendingGoal,
                            nextIncreaseEpochDay = snapshot.nextIncreaseEpochDay,
                        )
                    } else {
                        state
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _uiState.update { state ->
                    if (state.isLoading) {
                        state.copy(isLoading = false, saveFailed = true)
                    } else {
                        state
                    }
                }
            }
        }
    }

    fun updateGoalInput(value: String) {
        _uiState.update { state ->
            if (state.isSaving || state.isSaved) {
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

    fun updateStepInput(value: String) {
        _uiState.update { state ->
            if (state.isSaving || state.isSaved) {
                state
            } else {
                state.copy(
                    stepInput = value,
                    stepError = null,
                    saveFailed = false,
                )
            }
        }
    }

    fun updatePeriodInput(value: String) {
        _uiState.update { state ->
            if (state.isSaving || state.isSaved) {
                state
            } else {
                state.copy(
                    periodInput = value,
                    periodError = null,
                    saveFailed = false,
                )
            }
        }
    }

    fun updateMaxGoalInput(value: String) {
        _uiState.update { state ->
            if (state.isSaving || state.isSaved) {
                state
            } else {
                state.copy(
                    maxGoalInput = value,
                    maxGoalError = null,
                    saveFailed = false,
                )
            }
        }
    }

    fun updateGlassVolumeInput(value: String) {
        _uiState.update { state ->
            if (state.isSaving || state.isSaved) {
                state
            } else {
                state.copy(
                    glassVolumeInput = value,
                    glassVolumeError = null,
                    saveFailed = false,
                )
            }
        }
    }

    fun updateSipVolumeInput(value: String) {
        _uiState.update { state ->
            if (state.isSaving || state.isSaved) {
                state
            } else {
                state.copy(
                    sipVolumeInput = value,
                    sipVolumeError = null,
                    saveFailed = false,
                )
            }
        }
    }

    fun dismissInitialMaximum() {
        _uiState.update { it.copy(pendingMaximumGoalMl = null) }
    }

    fun confirmInitialMaximum() {
        val goalMl = _uiState.value.pendingMaximumGoalMl ?: return
        save(confirmedMax = goalMl)
    }

    fun save() = save(confirmedMax = null)

    private fun save(confirmedMax: Long?) {
        val current = _uiState.value
        if (current.isLoading || current.isSaving || current.isSaved) {
            return
        }

        _uiState.update { state ->
            state.copy(isSaving = true, saveFailed = false, pendingMaximumGoalMl = null)
        }
        viewModelScope.launch {
            try {
                // The screen can stay open across midnight. Read fresh goals and
                // progression before validating, but keep fields the user edited.
                refreshAfterDayChange()

                val state = _uiState.value
                val volumeValidation = validateWaterSettingsInput(
                    glassInput = state.glassVolumeInput,
                    sipInput = state.sipVolumeInput,
                )
                val glassError = (volumeValidation.glass as? WaterAmountValidation.Invalid)?.error
                val sipError = (volumeValidation.sip as? WaterAmountValidation.Invalid)?.error

                val goalChanged = state.goalInput != initialGoalInput
                val goalValidation = if (goalChanged) {
                    validateDailyWaterGoalInput(
                        input = state.goalInput,
                        hasExistingGoal = state.hasExistingGoal,
                    )
                } else {
                    null
                }
                val goalError = (goalValidation as? DailyWaterGoalValidation.Invalid)?.error

                val resultingBaseGoalMl = when (goalValidation) {
                    is DailyWaterGoalValidation.Valid -> goalValidation.goalMl
                    is DailyWaterGoalValidation.Invalid -> null
                    DailyWaterGoalValidation.Unset -> null
                    null -> currentGoalMl
                }
                val progressionRequired = resultingBaseGoalMl != null
                val stepValidation = if (progressionRequired) {
                    validateProgressionStepInput(state.stepInput)
                } else {
                    null
                }
                val periodValidation = if (progressionRequired) {
                    validateProgressionPeriodInput(state.periodInput)
                } else {
                    null
                }
                val maxValidation = if (resultingBaseGoalMl != null) {
                    validateProgressionMaxGoalInput(
                        input = if (confirmedMax == resultingBaseGoalMl) confirmedMax.toString() else state.maxGoalInput,
                        baseGoalMl = resultingBaseGoalMl,
                    )
                } else {
                    null
                }

                val stepError = (stepValidation as? ProgressionValueValidation.Invalid)?.error
                val periodError = (periodValidation as? ProgressionValueValidation.Invalid)?.error
                val maxGoalError = (maxValidation as? ProgressionValueValidation.Invalid)?.error

                val mustStartProgression = state.isObservationMode ||
                    (currentGoalMl == null && state.pendingGoal == null)
                if (mustStartProgression && resultingBaseGoalMl != null &&
                    maxGoalError == ProgressionInputError.MAX_LESS_THAN_BASE &&
                    volumeValidation.isValid && goalError == null && stepError == null && periodError == null
                ) {
                    _uiState.update { it.copy(isSaving = false, pendingMaximumGoalMl = resultingBaseGoalMl) }
                    return@launch
                }

                if (
                    !volumeValidation.isValid ||
                    goalError != null ||
                    stepError != null ||
                    periodError != null ||
                    maxGoalError != null
                ) {
                    _uiState.update { currentState ->
                        currentState.copy(
                            glassVolumeError = glassError,
                            sipVolumeError = sipError,
                            goalError = goalError,
                            stepError = stepError,
                            periodError = periodError,
                            maxGoalError = maxGoalError,
                            isSaving = false,
                            saveFailed = false,
                        )
                    }
                    return@launch
                }

                val settings = WaterSettings(
                    glassVolumeMl = volumeValidation.glassVolumeMl!!,
                    sipVolumeMl = volumeValidation.sipVolumeMl!!,
                )
                val paramsChanged =
                    state.stepInput != initialStepInput ||
                        state.periodInput != initialPeriodInput ||
                        state.maxGoalInput != initialMaxGoalInput
                val goalValueChanged = resultingBaseGoalMl != null && resultingBaseGoalMl != currentGoalMl
                val progression = if (
                    resultingBaseGoalMl != null && (mustStartProgression || goalValueChanged || paramsChanged)
                ) {
                    ProgressionConfig(
                        effectiveFromEpochDay = loadedEpochDay,
                        baseGoalMl = resultingBaseGoalMl,
                        stepMl = (stepValidation as ProgressionValueValidation.Valid).value,
                        periodDays = (periodValidation as ProgressionValueValidation.Valid).value.toInt(),
                        maxGoalMl = (maxValidation as ProgressionValueValidation.Valid).value,
                    )
                } else {
                    null
                }
                val goalChange = appSettingsStore.saveWaterSettings(
                    volumes = settings,
                    progression = progression,
                    initialGoal = mustStartProgression && progression != null,
                )

                _uiState.update { currentState ->
                    currentState.copy(
                        isSaving = false,
                        isSaved = true,
                        saveFailed = false,
                        savedGoalChange = goalChange,
                        savedGoalChanged = goalChange != null && goalValueChanged,
                        isObservationMode = if (goalChange != null) {
                            false
                        } else {
                            currentState.isObservationMode
                        },
                        goalError = null,
                        stepError = null,
                        periodError = null,
                        maxGoalError = null,
                        glassVolumeError = null,
                        sipVolumeError = null,
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _uiState.update { state ->
                    state.copy(isSaving = false, saveFailed = true)
                }
            }
        }
    }

    /**
     * A save started after the accounting boundary must not use the previous day's goal as the base
     * for a new period. Values the user has not edited are replaced with fresh
     * storage values; edited values stay exactly as entered.
     */
    private suspend fun refreshAfterDayChange() {
        val today = todayEpochDay()
        if (today == loadedEpochDay) {
            return
        }
        val trackingMode = appSettingsStore.waterTrackingMode.first()
        val snapshot = loadGoalSnapshot(today, trackingMode)
        val state = _uiState.value

        val freshGoalInput = goalInputForSnapshot(snapshot)
        val freshStepInput = snapshot.displayConfig?.stepMl?.toString()
            ?: DEFAULT_PROGRESSION_STEP_ML.toString()
        val freshPeriodInput = snapshot.displayConfig?.periodDays?.toString()
            ?: DEFAULT_PROGRESSION_PERIOD_DAYS.toString()
        val freshMaxGoalInput = snapshot.displayConfig?.maxGoalMl?.toString()
            ?: defaultMaxInput(snapshot.currentGoal)

        val goalWasEdited = state.goalInput != initialGoalInput
        val stepWasEdited = state.stepInput != initialStepInput
        val periodWasEdited = state.periodInput != initialPeriodInput
        val maxWasEdited = state.maxGoalInput != initialMaxGoalInput

        initialGoalInput = freshGoalInput
        initialStepInput = freshStepInput
        initialPeriodInput = freshPeriodInput
        initialMaxGoalInput = freshMaxGoalInput
        currentGoalMl = snapshot.currentGoal?.goalMl
        loadedEpochDay = today

        _uiState.update { currentState ->
            currentState.copy(
                goalInput = if (goalWasEdited) currentState.goalInput else freshGoalInput,
                stepInput = if (stepWasEdited) currentState.stepInput else freshStepInput,
                periodInput = if (periodWasEdited) currentState.periodInput else freshPeriodInput,
                maxGoalInput = if (maxWasEdited) currentState.maxGoalInput else freshMaxGoalInput,
                goalError = null,
                stepError = null,
                periodError = null,
                maxGoalError = null,
                hasExistingGoal = snapshot.currentGoal != null,
                isObservationMode = snapshot.observationMode,
                pendingGoal = snapshot.pendingGoal,
                nextIncreaseEpochDay = snapshot.nextIncreaseEpochDay,
                saveFailed = false,
            )
        }
    }

    private suspend fun loadGoalSnapshot(
        todayEpochDay: Long,
        trackingMode: WaterTrackingMode?,
    ): GoalSnapshot {
        val observationMode = trackingMode == WaterTrackingMode.OBSERVATION
        if (!observationMode) {
            waterGoalRepository.ensureProgression(todayEpochDay)
        }
        val currentGoal = if (observationMode) {
            null
        } else {
            waterGoalRepository.getGoalForDate(todayEpochDay)
        }
        val pendingGoal = if (observationMode) {
            null
        } else {
            waterGoalRepository.getNextGoalAfter(todayEpochDay)
        }
        val activeConfig = if (observationMode) {
            null
        } else {
            waterGoalRepository.getEffectiveProgression(todayEpochDay)
        }
        val pendingConfig = if (observationMode) {
            null
        } else {
            waterGoalRepository.getNextProgressionAfter(todayEpochDay)
        }
        val displayConfig = pendingConfig ?: activeConfig
        return GoalSnapshot(
            observationMode = observationMode,
            currentGoal = currentGoal,
            pendingGoal = pendingGoal,
            displayConfig = displayConfig,
            nextIncreaseEpochDay = if (observationMode) {
                null
            } else {
                displayConfig?.let {
                    nextProgressionIncreaseEpochDay(it, todayEpochDay)
                }
            },
        )
    }

    private fun goalInputForSnapshot(snapshot: GoalSnapshot): String =
        if (snapshot.observationMode) {
            ""
        } else {
            snapshot.currentGoal?.goalMl?.toString().orEmpty()
        }

    private fun defaultMaxInput(currentGoal: DailyWaterGoal?): String =
        currentGoal?.goalMl
            ?.let(::defaultProgressionMaxGoalMl)
            ?.toString()
            ?: DEFAULT_PROGRESSION_MAX_GOAL_ML.toString()

    private suspend fun todayEpochDay(): Long =
        appSettingsStore.currentAccountingDay(clock).range.date.toEpochDay()

    private data class GoalSnapshot(
        val observationMode: Boolean,
        val currentGoal: DailyWaterGoal?,
        val pendingGoal: DailyWaterGoal?,
        val displayConfig: ProgressionConfig?,
        val nextIncreaseEpochDay: Long?,
    )

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val database = AppDatabase.getInstance(context.applicationContext)
                WaterSettingsViewModel(
                    appSettingsStore = AppSettingsStore.getInstance(context.applicationContext),
                    waterGoalRepository = WaterGoalRepository(database.dailyWaterGoalDao()),
                )
            }
        }
    }
}
