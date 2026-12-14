package com.example.daybalance.ui.today

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.daybalance.data.local.AppDatabase
import com.example.daybalance.data.preferences.AppSettingsStore
import com.example.daybalance.data.repository.FoodRepository
import com.example.daybalance.data.repository.WaterGoalRepository
import com.example.daybalance.data.repository.WaterRepository
import com.example.daybalance.domain.model.FoodEvent
import com.example.daybalance.domain.model.FoodEventType
import com.example.daybalance.domain.model.WaterInputType
import com.example.daybalance.domain.time.DayRange
import com.example.daybalance.domain.time.DeviceClock
import com.example.daybalance.domain.progression.DEFAULT_PROGRESSION_MAX_GOAL_ML
import com.example.daybalance.domain.progression.defaultProgressionConfig
import com.example.daybalance.domain.water.DEFAULT_GLASS_VOLUME_ML
import com.example.daybalance.domain.water.DEFAULT_SIP_VOLUME_ML
import com.example.daybalance.domain.water.MAX_DAILY_WATER_GOAL_ML
import com.example.daybalance.domain.water.ObservationAverage
import com.example.daybalance.domain.water.WaterAmountValidation
import com.example.daybalance.domain.water.WaterGoalHint
import com.example.daybalance.domain.water.WaterGoalProgress
import com.example.daybalance.domain.water.WaterGoalStreak
import com.example.daybalance.domain.water.WaterInputError
import com.example.daybalance.domain.water.WaterPortion
import com.example.daybalance.domain.water.WaterPortionValidation
import com.example.daybalance.domain.water.WaterSettings
import com.example.daybalance.domain.water.WaterTrackingMode
import com.example.daybalance.domain.water.calculateObservationAverage
import com.example.daybalance.domain.water.calculateWaterGoalHint
import com.example.daybalance.domain.water.calculateWaterGoalProgress
import com.example.daybalance.domain.water.calculateWaterGoalStreak
import com.example.daybalance.domain.water.calculateWaterPortion
import com.example.daybalance.domain.water.validateWaterAmountMl
import com.example.daybalance.domain.water.validateWaterPortionInput
import com.example.daybalance.ui.accounting.AccountingDayLoader
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TodayUiState(
    val hasDayData: Boolean = false,
    val foodEvents: List<FoodEvent> = emptyList(),
    val foodSaveFailed: Boolean = false,
    val waterTotalMl: Long = 0,
    val glassVolumeMl: Int = DEFAULT_GLASS_VOLUME_ML,
    val sipVolumeMl: Int = DEFAULT_SIP_VOLUME_ML,
    val isWaterDialogVisible: Boolean = false,
    val waterInputType: WaterInputType = WaterInputType.ML,
    val waterInput: String = "",
    val waterInputError: WaterInputError? = null,
    val waterDialogVolumeMl: Long? = null,
    val waterSaveFailed: Boolean = false,
    val isSavingWater: Boolean = false,
    val waterQuickAddFailed: Boolean = false,
    val waterGoalProgress: WaterGoalProgress? = null,
    val waterGoalHint: WaterGoalHint? = null,
    val waterGoalStreak: WaterGoalStreak = WaterGoalStreak(),
    val isObservationMode: Boolean = false,
    val observationAverage: ObservationAverage = ObservationAverage.Empty,
    val isObservationOfferDismissed: Boolean = false,
    val isInstallingObservationGoal: Boolean = false,
    val observationGoalSaveFailed: Boolean = false,
    val isManualGoalDialogVisible: Boolean = false,
    val manualGoalInput: String = "",
    val manualGoalError: WaterInputError? = null,
    val isSavingManualGoal: Boolean = false,
    val manualGoalSaveFailed: Boolean = false,
    val isInitialMaximumConfirmationVisible: Boolean = false,
)

private data class DayData(
    val foodEvents: List<FoodEvent>,
    val water: WaterDayData,
    val observationAverage: ObservationAverage,
    val isObservationMode: Boolean,
)

private data class WaterDayData(
    val totalMl: Long,
    val goalMl: Long?,
    val streak: WaterGoalStreak,
)

private data class ObservationActionState(
    val offerDismissed: Boolean = false,
    val installing: Boolean = false,
    val installFailed: Boolean = false,
    val manualDialogVisible: Boolean = false,
    val manualInput: String = "",
    val manualError: WaterInputError? = null,
    val manualSaving: Boolean = false,
    val pendingGoalMl: Long? = null,
    val pendingGoalIsManual: Boolean = false,
    val manualSaveFailed: Boolean = false,
)

private data class ScreenData(
    val dayData: DayData,
    val dialog: WaterDialogState,
    val settings: WaterSettings,
    val quickAddFailed: Boolean,
)

private data class WaterDialogState(
    val visible: Boolean = false,
    val inputType: WaterInputType = WaterInputType.ML,
    val input: String = "",
    val inputError: WaterInputError? = null,
    val saveFailed: Boolean = false,
    val saving: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel internal constructor(
    private val foodRepository: FoodRepository,
    private val waterRepository: WaterRepository,
    private val waterGoalRepository: WaterGoalRepository,
    private val appSettingsStore: AppSettingsStore,
    private val clock: Clock = DeviceClock,
    dayRanges: Flow<DayRange>? = null,
    accountingDays: AccountingDayLoader? = null,
) : ViewModel() {
    private val schedule = accountingDays ?: if (dayRanges == null) {
        AccountingDayLoader(viewModelScope, appSettingsStore, clock)
    } else {
        null
    }
    private val canWrite get() = schedule?.state?.value?.canWrite != false
    private val waterDialog = MutableStateFlow(WaterDialogState())
    private val quickAddFailed = MutableStateFlow(false)
    private val foodSaveFailed = MutableStateFlow(false)
    private val waterSettings = appSettingsStore.waterSettings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = WaterSettings(),
    )

    private val observationAction = MutableStateFlow(ObservationActionState())

    /**
     * Progression is reconciled before the new day's goal is observed. The mode
     * check prevents creating a goal or configuration while the user is in
     * OBSERVATION; a null mode is the initial loading state and is treated as
     * not yet eligible for reconciliation.
     */
    private val reconciledDayRanges = combine(
        dayRanges ?: checkNotNull(schedule).state.map { load ->
            load.last?.range?.takeIf { load.canWrite }
        }.distinctUntilChanged(),
        appSettingsStore.waterTrackingMode,
    ) { range, mode ->
        range to mode
    }.mapLatest { (range, mode) ->
        if (range != null && mode == WaterTrackingMode.GOAL) {
            try {
                waterGoalRepository.ensureProgression(epochDayFor(range))
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // Read the goal from history while reconciliation is unavailable.
                // The next day-range emission or app start retries the write.
            }
        }
        range to mode
    }

    private val dayData = combine(
        reconciledDayRanges,
        appSettingsStore.observationFirstDayEpochDay,
    ) { range, firstDay ->
        range to firstDay
    }.flatMapLatest { (day, firstObservationDay) ->
        val (range, mode) = day
        if (range == null) return@flatMapLatest emptyFlow()
        val observationMode = mode == WaterTrackingMode.OBSERVATION
        val todayEpochDay = epochDayFor(range)
        val observationEntries = if (
            observationMode && firstObservationDay != null && firstObservationDay < todayEpochDay
        ) {
            waterRepository.observeEntries(
                firstObservationDay, todayEpochDay,
            )
        } else {
            flowOf(emptyList())
        }
        combine(
            foodRepository.observeEvents(range.date),
            observeWaterDay(todayEpochDay),
            observationEntries,
        ) { events, water, entries ->
            DayData(
                foodEvents = events,
                water = water,
                isObservationMode = observationMode,
                observationAverage = if (observationMode && firstObservationDay != null) {
                    calculateObservationAverage(
                        entries = entries,
                        firstObservationDayEpochDay = firstObservationDay,
                        todayEpochDay = todayEpochDay,
                    )
                } else {
                    ObservationAverage.Empty
                },
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

    private val screenData: Flow<ScreenData> = combine(
        dayData.filterNotNull(),
        waterDialog,
        waterSettings,
        quickAddFailed,
    ) { data, dialog, settings, quickFailed ->
        ScreenData(
            dayData = data,
            dialog = dialog,
            settings = settings,
            quickAddFailed = quickFailed,
        )
    }

    val uiState: StateFlow<TodayUiState> = combine(
        screenData,
        observationAction,
        foodSaveFailed,
    ) { screen, observation, foodFailed ->
        val data = screen.dayData
        val dialog = screen.dialog
        val settings = screen.settings
        val observationMode = data.isObservationMode
        // Observation deliberately has no effective daily goal, so a stale or
        // manually written goal must not leak a percentage into the screen.
        val progress = if (observationMode) {
            null
        } else {
            calculateWaterGoalProgress(
                consumedMl = data.water.totalMl,
                goalMl = data.water.goalMl,
            )
        }
        TodayUiState(
            hasDayData = true,
            foodEvents = data.foodEvents,
            foodSaveFailed = foodFailed,
            waterTotalMl = data.water.totalMl,
            glassVolumeMl = settings.glassVolumeMl,
            sipVolumeMl = settings.sipVolumeMl,
            isWaterDialogVisible = dialog.visible,
            waterInputType = dialog.inputType,
            waterInput = dialog.input,
            waterInputError = dialog.inputError,
            waterDialogVolumeMl = dialogVolumeMl(dialog, settings),
            waterSaveFailed = dialog.saveFailed,
            isSavingWater = dialog.saving,
            waterQuickAddFailed = screen.quickAddFailed,
            waterGoalProgress = progress,
            waterGoalStreak = if (observationMode) WaterGoalStreak() else data.water.streak,
            waterGoalHint = calculateWaterGoalHint(
                goalMl = progress?.goalMl,
                glassVolumeMl = settings.glassVolumeMl,
                sipVolumeMl = settings.sipVolumeMl,
            ),
            isObservationMode = observationMode,
            observationAverage = data.observationAverage,
            isObservationOfferDismissed = observation.offerDismissed,
            isInstallingObservationGoal = observation.installing,
            observationGoalSaveFailed = observation.installFailed,
            isManualGoalDialogVisible =
                observationMode && observation.manualDialogVisible && observation.pendingGoalMl == null,
            manualGoalInput = observation.manualInput,
            manualGoalError = observation.manualError,
            isSavingManualGoal = observation.manualSaving,
            manualGoalSaveFailed = observation.manualSaveFailed,
            isInitialMaximumConfirmationVisible = observationMode && observation.pendingGoalMl != null,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TodayUiState(),
    )

    fun addMainMeal() {
        addFoodEvent(FoodEventType.MAIN)
    }

    fun addSnack() {
        addFoodEvent(FoodEventType.SNACK)
    }

    fun addGlass() {
        addUnit(WaterInputType.GLASS)
    }

    fun addSip() {
        addUnit(WaterInputType.SIP)
    }

    fun continueObservation() {
        observationAction.update { state ->
            if (state.installing || state.manualSaving) {
                state
            } else {
                state.copy(offerDismissed = true)
            }
        }
    }

    fun showObservationOffer() {
        observationAction.update { state ->
            if (state.installing || state.manualSaving) {
                state
            } else {
                state.copy(offerDismissed = false)
            }
        }
    }

    fun installObservationGoal() {
        if (!canWrite) return
        val current = observationAction.value
        if (current.installing || current.manualSaving) {
            return
        }
        // Install exactly the value the user saw in the offer. Recalculation
        // here could silently replace it after a midnight rollover.
        val averageMl = uiState.value.observationAverage.averageMl
        if (averageMl == null || averageMl <= 0L) {
            observationAction.update { state ->
                state.copy(installFailed = true)
            }
            return
        }
        requestInitialGoal(averageMl, manual = false)
    }

    fun dismissInitialMaximum() {
        observationAction.update { it.copy(pendingGoalMl = null) }
    }

    fun confirmInitialMaximum() {
        val state = observationAction.value
        val goalMl = state.pendingGoalMl ?: return
        persistInitialGoal(goalMl, state.pendingGoalIsManual)
    }

    private fun requestInitialGoal(goalMl: Long, manual: Boolean) {
        if (goalMl > DEFAULT_PROGRESSION_MAX_GOAL_ML) {
            observationAction.update {
                it.copy(pendingGoalMl = goalMl, pendingGoalIsManual = manual)
            }
        } else {
            persistInitialGoal(goalMl, manual)
        }
    }

    private fun persistInitialGoal(goalMl: Long, manual: Boolean) {
        if (!canWrite) return
        observationAction.update {
            it.copy(
                pendingGoalMl = null,
                installing = !manual,
                manualSaving = manual,
                installFailed = false,
                manualError = null,
                manualSaveFailed = false,
            )
        }
        viewModelScope.launch {
            try {
                appSettingsStore.saveWaterSettings(
                    progression = defaultProgressionConfig(todayEpochDay(), goalMl),
                    initialGoal = true,
                )
                observationAction.value = ObservationActionState()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                observationAction.update {
                    it.copy(
                        installing = false,
                        manualSaving = false,
                        installFailed = !manual,
                        manualSaveFailed = manual,
                    )
                }
            }
        }
    }

    fun openManualGoalDialog() {
        if (!canWrite) return
        observationAction.update { state ->
            if (state.installing || state.manualSaving) {
                state
            } else {
                state.copy(
                    manualDialogVisible = true,
                    manualInput = uiState.value.observationAverage.averageMl?.toString().orEmpty(),
                    manualError = null,
                    manualSaveFailed = false,
                )
            }
        }
    }

    fun dismissManualGoalDialog() {
        observationAction.update { state ->
            if (state.manualSaving) {
                state
            } else {
                state.copy(
                    manualDialogVisible = false,
                    manualInput = "",
                    manualError = null,
                    manualSaveFailed = false,
                )
            }
        }
    }

    fun updateManualGoalInput(value: String) {
        observationAction.update { state ->
            if (state.manualSaving) {
                state
            } else {
                state.copy(
                    manualInput = value,
                    manualError = null,
                    manualSaveFailed = false,
                )
            }
        }
    }

    fun saveManualGoal() {
        if (!canWrite) return
        val current = observationAction.value
        if (!current.manualDialogVisible || current.manualSaving) {
            return
        }

        when (
            val validation = validateWaterAmountMl(
                input = current.manualInput,
                maxMl = MAX_DAILY_WATER_GOAL_ML,
            )
        ) {
            is WaterAmountValidation.Invalid -> {
                observationAction.update { state ->
                    state.copy(
                        manualError = validation.error,
                        manualSaveFailed = false,
                    )
                }
            }

            is WaterAmountValidation.Valid -> {
                requestInitialGoal(validation.milliliters, manual = true)
            }
        }
    }

    fun openWaterDialog() {
        if (!canWrite) return
        waterDialog.update { state ->
            // A saving flag without a visible dialog is stale (for example, after a
            // cancelled save) and must not block every following attempt to add water.
            if (state.visible && state.saving) state else WaterDialogState(visible = true)
        }
    }

    fun dismissWaterDialog() {
        waterDialog.update { state ->
            if (state.saving) state else WaterDialogState()
        }
    }

    fun updateWaterInputType(inputType: WaterInputType) {
        waterDialog.update { state ->
            if (state.saving || state.inputType == inputType) {
                state
            } else {
                state.copy(
                    inputType = inputType,
                    input = "",
                    inputError = null,
                    saveFailed = false,
                )
            }
        }
    }

    fun updateWaterInput(value: String) {
        waterDialog.update { state ->
            if (state.saving) {
                state
            } else {
                state.copy(input = value, inputError = null, saveFailed = false)
            }
        }
    }

    fun confirmWater() {
        if (!canWrite) return
        val current = waterDialog.value
        if (!current.visible || current.saving) {
            return
        }

        when (
            val validation = validateWaterPortionInput(
                input = current.input,
                inputType = current.inputType,
                settings = waterSettings.value,
            )
        ) {
            is WaterPortionValidation.Invalid -> {
                waterDialog.value = current.copy(
                    inputError = validation.error,
                    saveFailed = false,
                )
            }

            is WaterPortionValidation.Valid -> {
                waterDialog.value = current.copy(
                    inputError = null,
                    saveFailed = false,
                    saving = true,
                )
                saveWaterPortion(validation.portion)
            }
        }
    }

    private fun saveWaterPortion(portion: WaterPortion) {
        viewModelScope.launch {
            try {
                val day = readAccountingDay()
                waterRepository.addWaterPortion(
                    portion = portion,
                    occurredAt = day.now.toEpochMilli(),
                    createdAt = day.now.toEpochMilli(),
                    zone = day.period.zone,
                    accountingDate = day.range.date,
                )
                waterDialog.value = WaterDialogState()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                waterDialog.update { state ->
                    state.copy(saving = false, saveFailed = true)
                }
            } finally {
                // Never leave the dialog disabled if the save ended unexpectedly.
                waterDialog.update { state ->
                    if (state.saving) state.copy(saving = false) else state
                }
            }
        }
    }

    private fun addUnit(inputType: WaterInputType) {
        if (!canWrite) return
        quickAddFailed.value = false
        viewModelScope.launch {
            try {
                // Read the latest saved volumes, not a value remembered at screen start.
                val settings = appSettingsStore.waterSettings.first()
                val portion = when (
                    val validation = calculateWaterPortion(
                        quantity = 1,
                        inputType = inputType,
                        settings = settings,
                    )
                ) {
                    is WaterPortionValidation.Valid -> validation.portion
                    is WaterPortionValidation.Invalid -> {
                        quickAddFailed.value = true
                        return@launch
                    }
                }
                val day = readAccountingDay()
                waterRepository.addWaterPortion(
                    portion = portion,
                    occurredAt = day.now.toEpochMilli(),
                    createdAt = day.now.toEpochMilli(),
                    zone = day.period.zone,
                    accountingDate = day.range.date,
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                quickAddFailed.value = true
            }
        }
    }

    private fun addFoodEvent(eventType: FoodEventType) {
        if (!canWrite) return
        viewModelScope.launch {
            foodSaveFailed.value = false
            try {
                val day = readAccountingDay()
                foodRepository.addEvent(
                    eventType = eventType,
                    occurredAt = day.now.toEpochMilli(),
                    createdAt = day.now.toEpochMilli(),
                    zone = day.period.zone,
                    accountingDate = day.range.date,
                )
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                foodSaveFailed.value = true
            }
        }
    }

    private fun epochDayFor(range: DayRange): Long = range.date.toEpochDay()

    private suspend fun readAccountingDay() =
        schedule?.readForWrite(clock) ?: appSettingsStore.currentAccountingDay(clock)

    private suspend fun todayEpochDay(): Long = readAccountingDay().range.date.toEpochDay()

    private fun observeWaterDay(todayEpochDay: Long): Flow<WaterDayData> =
        waterGoalRepository.observeHistoricalGoals(LocalDate.MIN.toEpochDay()..todayEpochDay).flatMapLatest { goals ->
            val firstGoalDay = goals.firstGoalDay
            val previousEntries = if (firstGoalDay != null && firstGoalDay < todayEpochDay) {
                waterRepository.observeEntries(firstGoalDay, todayEpochDay).distinctUntilChanged()
            } else {
                flowOf(emptyList())
            }
            combine(waterRepository.observeDailyTotalMl(todayEpochDay), previousEntries) { totalMl, entries ->
                WaterDayData(
                    totalMl = totalMl,
                    goalMl = goals.goalOn(todayEpochDay),
                    streak = calculateWaterGoalStreak(
                        previousEntries = entries,
                        goals = goals,
                        todayEpochDay = todayEpochDay,
                        todayTotalMl = totalMl,
                    ),
                )
            }
        }

    companion object {
        internal fun factory(context: Context, accountingDays: AccountingDayLoader): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val database = AppDatabase.getInstance(context.applicationContext)
                TodayViewModel(
                    foodRepository = FoodRepository(database.foodEventDao()),
                    waterRepository = WaterRepository(database.waterEntryDao()),
                    waterGoalRepository = WaterGoalRepository(database.dailyWaterGoalDao()),
                    appSettingsStore = AppSettingsStore.getInstance(context.applicationContext),
                    accountingDays = accountingDays,
                )
            }
        }
    }
}

private fun dialogVolumeMl(dialog: WaterDialogState, settings: WaterSettings): Long? {
    if (dialog.input.isBlank()) return null
    return when (
        val validation = validateWaterPortionInput(
            input = dialog.input,
            inputType = dialog.inputType,
            settings = settings,
        )
    ) {
        is WaterPortionValidation.Valid -> validation.portion.totalVolumeMl
        is WaterPortionValidation.Invalid -> null
    }
}
