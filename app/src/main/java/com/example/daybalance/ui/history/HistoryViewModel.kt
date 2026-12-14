package com.example.daybalance.ui.history

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.daybalance.R
import com.example.daybalance.data.local.AppDatabase
import com.example.daybalance.data.preferences.AppSettingsStore
import com.example.daybalance.data.repository.WaterGoalRepository
import com.example.daybalance.data.repository.WaterRepository
import com.example.daybalance.data.repository.WeightRepository
import com.example.daybalance.domain.model.WaterEntry
import com.example.daybalance.domain.model.WaterInputType
import com.example.daybalance.domain.model.WeightEntry
import com.example.daybalance.domain.time.DeviceClock
import com.example.daybalance.domain.time.AccountingDays
import com.example.daybalance.domain.time.DeviceTimeChanges
import com.example.daybalance.domain.time.EntryTime
import com.example.daybalance.domain.time.EntryPlacement
import com.example.daybalance.domain.time.currentDayRangeFlow
import com.example.daybalance.domain.time.resolveHistoryTime
import com.example.daybalance.domain.time.entryTimeFormat
import com.example.daybalance.domain.water.WaterGoalProgress
import com.example.daybalance.domain.water.WaterInputError
import com.example.daybalance.domain.water.WaterPortionValidation
import com.example.daybalance.domain.water.WaterSettings
import com.example.daybalance.domain.water.calculateWaterGoalProgress
import com.example.daybalance.domain.water.validateWaterPortionInput
import com.example.daybalance.domain.statistics.waterStatistics
import com.example.daybalance.domain.weight.WeightAnalytics
import com.example.daybalance.domain.weight.WeightChartPoint
import com.example.daybalance.domain.weight.WeightChartSeries
import com.example.daybalance.domain.weight.WeightPeriod
import com.example.daybalance.domain.weight.WeightWeek
import com.example.daybalance.domain.weight.WeeklyWeightStatistics
import com.example.daybalance.ui.weight.WeightLoad
import java.time.Clock
import com.example.daybalance.ui.accounting.AccountingDayLoader
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface WaterHistory {
    data object Loading : WaterHistory
    data object Error : WaterHistory
    data class Loaded(
        val entries: List<WaterEntry>,
        val totalMl: Long,
        val progress: WaterGoalProgress?,
    ) : WaterHistory
}

internal data class WaterEntryForm(
    val date: LocalDate,
    val original: WaterEntry?,
    val time: String,
    val inputType: WaterInputType = original?.inputType ?: WaterInputType.ML,
    val quantity: String = original?.quantity?.toString().orEmpty(),
    val quantityError: WaterInputError? = null,
) {
    fun validatePortion(settings: WaterSettings): WaterPortionValidation =
        validateWaterPortionInput(
            quantity, inputType, settings,
            savedUnitVolumeMl = original?.takeIf { it.inputType == inputType }?.unitVolumeMl,
        )
}

internal sealed interface HistoryMutation {
    data class Save(val form: WaterEntryForm) : HistoryMutation
    data class Delete(val id: Long) : HistoryMutation
}

internal data class HistoryAction(
    val mutation: HistoryMutation,
    val busy: Boolean = false,
    val error: Int? = null,
    val previewMl: Long? = null,
)

internal data class WeightAnalyticsState(
    val statistics: WeeklyWeightStatistics,
    val initialGrams: Int?,
    val latestGrams: Int?,
    val changeGrams: Int?,
    val period: WeightPeriod,
    val measurements: List<WeightEntry>,
    val weeks: List<WeightWeek>,
    val measurementChart: WeightChartSeries,
    val weeklyChart: WeightChartSeries,
)

@OptIn(ExperimentalCoroutinesApi::class)
internal class HistoryViewModel(
    private val waterRepository: WaterRepository,
    private val waterGoalRepository: WaterGoalRepository,
    private val waterSettings: Flow<WaterSettings>,
    private val clock: Clock = DeviceClock,
    timeChanges: Flow<Unit> = DeviceTimeChanges.events,
    private val settingsStore: AppSettingsStore? = null,
    accountingDays: AccountingDayLoader? = null,
    weightDispatcher: CoroutineDispatcher = Dispatchers.Default,
    observeWeightEntries: () -> Flow<List<WeightEntry>>,
) : ViewModel() {
    private val schedule = settingsStore?.let {
        accountingDays ?: AccountingDayLoader(viewModelScope, it, clock, timeChanges)
    }
    private val canWrite get() = schedule?.state?.value?.canWrite != false
    private val weightPeriod = MutableStateFlow(WeightPeriod.WEEK)
    private val weightRevision = MutableStateFlow(0L)
    val weightAnalytics = weightRevision.flatMapLatest {
        val today = currentDayRangeFlow(clock, timeChanges).map { it.date }.distinctUntilChanged()
        val loaded: Flow<WeightLoad<WeightAnalyticsState>> = observeWeightEntries().combine(today) { entries, date ->
            WeightAnalytics(entries, date)
        }.combine(weightPeriod) { analytics, period ->
            val measurements = analytics.measurements(period)
            val weeks = analytics.weeks(period)
            WeightLoad.Ready(
                WeightAnalyticsState(
                    statistics = analytics.statistics,
                    initialGrams = analytics.initialGrams,
                    latestGrams = analytics.latestGrams,
                    changeGrams = analytics.changeGrams,
                    period = period,
                    measurements = measurements,
                    weeks = weeks,
                    measurementChart = WeightChartSeries(measurements.map {
                        WeightChartPoint(it.id, it.measurementDate, it.weightGrams.toDouble())
                    }),
                    weeklyChart = WeightChartSeries(weeks.asReversed().mapNotNull { week ->
                        week.averageGrams?.let { WeightChartPoint(week.monday.toEpochDay(), week.monday, it) }
                    }),
                ),
            )
        }
        loaded.onStart { emit(WeightLoad.Loading) }
            .catch { error ->
                if (error !is Exception) throw error
                emit(WeightLoad.Error)
            }
    }.flowOn(weightDispatcher)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WeightLoad.Loading)

    fun selectWeightPeriod(period: WeightPeriod) { weightPeriod.value = period }

    fun retryWeightAnalytics() = weightRevision.update { it + 1 }

    private val days = HistoryDaySelection<WaterHistory>(
        viewModelScope, clock, timeChanges, WaterHistory.Loading, WaterHistory.Error,
        loadWhileSubscribed = true,
        accountingDays = schedule?.state?.map { it.last?.period }?.filterNotNull(),
    ) { date ->
        val epochDay = date.toEpochDay()
        combine(
            waterRepository.observeEntries(epochDay),
            waterGoalRepository.observeHistoricalGoalMl(epochDay),
        ) { entries, goalMl ->
            val totalMl = entries.sumOf(WaterEntry::totalVolumeMl)
            WaterHistory.Loaded(
                entries = entries.asReversed(),
                totalMl = totalMl,
                progress = calculateWaterGoalProgress(totalMl, goalMl),
            )
        }
    }
    val uiState = days.state
    val goalCalendar = WaterGoalCalendarState(this, days.today, waterRepository, waterGoalRepository)
    val statistics = HistoryStatisticsState(this, days.today.filterNotNull()) { range, period ->
        combine(
            waterRepository.observeDailyTotals(range),
            waterGoalRepository.observeHistoricalGoals(range),
        ) { totals, goals -> waterStatistics(totals, goals, range, period) }
    }
    private val pendingAction = MutableStateFlow<HistoryAction?>(null)
    private val previewSettings = waterSettings
        .catch<WaterSettings?> { error ->
            if (error !is Exception) throw error
            emit(null)
        }
        .onStart { emit(null) }
    val action = combine(pendingAction, previewSettings) { pending, settings ->
        val form = (pending?.mutation as? HistoryMutation.Save)?.form
        val validation = if (form != null && settings != null) form.validatePortion(settings) else null
        pending?.copy(previewMl = (validation as? WaterPortionValidation.Valid)?.portion?.totalVolumeMl)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

    fun selectDate(date: LocalDate) = days.selectDate(date)

    fun previousDay() = days.previousDay()

    fun nextDay() = days.nextDay()

    fun retry() = days.retry()

    fun addWater() {
        if (!canWrite) return
        if (pendingAction.value != null) return
        val selected = uiState.value.date
        val today = days.today.value ?: return
        if (uiState.value.history !is WaterHistory.Loaded || selected > today) return
        val time = days.initialEntryTime(selected)
        pendingAction.value = HistoryAction(HistoryMutation.Save(WaterEntryForm(selected, null, time)))
    }

    fun editWater(entry: WaterEntry) {
        if (!canWrite) return
        if (pendingAction.value != null) return
        val time = Instant.ofEpochMilli(entry.occurredAt).atZone(ZoneId.of(entry.zoneId))
        val form = WaterEntryForm(
            date = LocalDate.ofEpochDay(entry.accountingEpochDay),
            original = entry,
            time = entryTimeFormat.format(time),
        )
        pendingAction.value = HistoryAction(HistoryMutation.Save(form))
    }

    fun deleteWater(entry: WaterEntry) {
        if (pendingAction.value != null) return
        pendingAction.value = HistoryAction(HistoryMutation.Delete(entry.id))
    }

    fun changeInputType(type: WaterInputType) = updateForm { it.copy(inputType = type) }

    fun changeQuantity(quantity: String) = updateForm { it.copy(quantity = quantity) }

    fun changeTime(time: String) = updateForm { it.copy(time = time) }

    fun changeEntryDate(date: LocalDate) = updateForm { it.copy(date = date) }

    fun dismissAction() {
        if (pendingAction.value?.busy == false) pendingAction.value = null
    }

    fun confirmAction() {
        val pending = pendingAction.value ?: return
        if (pending.busy || (pending.mutation is HistoryMutation.Save && !canWrite)) return
        pendingAction.value = pending.copy(busy = true, error = null)
        viewModelScope.launch {
            val mutation = pending.mutation
            pendingAction.value = try {
                when (mutation) {
                    is HistoryMutation.Save -> saveForm(mutation.form)
                    is HistoryMutation.Delete -> {
                        if (waterRepository.deleteWaterEntry(mutation.id)) null
                        else pending.copy(error = R.string.history_entry_missing)
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                val error = when (mutation) {
                    is HistoryMutation.Save -> R.string.water_error_save
                    is HistoryMutation.Delete -> R.string.history_delete_error
                }
                pending.copy(error = error)
            }
        }
    }

    private fun updateForm(transform: (WaterEntryForm) -> WaterEntryForm) {
        val pending = pendingAction.value ?: return
        val form = (pending.mutation as? HistoryMutation.Save)?.form ?: return
        if (!pending.busy) {
            pendingAction.value = HistoryAction(HistoryMutation.Save(transform(form).copy(quantityError = null)))
        }
    }

    private suspend fun saveForm(form: WaterEntryForm): HistoryAction? {
        val validation = form.validatePortion(waterSettings.first())
        if (validation is WaterPortionValidation.Invalid) {
            return HistoryAction(HistoryMutation.Save(form.copy(quantityError = validation.error)))
        }
        val portion = (validation as WaterPortionValidation.Valid).portion
        val pending = HistoryAction(HistoryMutation.Save(form.copy(quantityError = null)))
        val original = form.original
        val day = schedule?.readForWrite(clock)
        val now = day?.now ?: clock.instant()
        val deviceZone = day?.zone ?: clock.zone
        val rules = day?.days ?: AccountingDays()
        val saved = original?.let {
            EntryPlacement(it.occurredAt, LocalDate.ofEpochDay(it.accountingEpochDay), ZoneId.of(it.zoneId))
        }
        val fallbackZone = if (settingsStore == null) saved?.zone ?: deviceZone else deviceZone
        return when (val time = rules.resolveHistoryTime(form.date, form.time, now, fallbackZone, saved)) {
            EntryTime.Invalid -> pending.copy(error = R.string.history_invalid_time)
            EntryTime.Future -> pending.copy(error = R.string.history_future_time)
            is EntryTime.Valid -> {
                val (millis, date, zone) = time.value
                if (original == null) {
                    waterRepository.addWaterPortion(portion, millis, now.toEpochMilli(), zone, date)
                    null
                } else if (waterRepository.updateWaterPortion(original.id, portion, millis, date, zone)) {
                    null
                } else {
                    pending.copy(error = R.string.history_entry_missing)
                }
            }
        }
    }

    companion object {
        fun factory(context: Context, accountingDays: AccountingDayLoader): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val database = AppDatabase.getInstance(context.applicationContext)
                val settings = AppSettingsStore.getInstance(context.applicationContext)
                HistoryViewModel(
                    WaterRepository(database.waterEntryDao()),
                    WaterGoalRepository(database.dailyWaterGoalDao()),
                    waterSettings = settings.waterSettings,
                    settingsStore = settings,
                    accountingDays = accountingDays,
                    observeWeightEntries = WeightRepository(database.weightEntryDao())::observeHistory,
                )
            }
        }
    }
}
