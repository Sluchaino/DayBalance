package com.example.daybalance.ui.weight

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.daybalance.R
import com.example.daybalance.data.local.AppDatabase
import com.example.daybalance.data.local.dao.WeightHistoryEditResult
import com.example.daybalance.data.repository.WeightRepository
import com.example.daybalance.domain.model.WeightEntry
import com.example.daybalance.domain.model.WeightSummary
import com.example.daybalance.domain.model.parseWeightGrams
import com.example.daybalance.domain.time.DeviceClock
import com.example.daybalance.domain.time.DeviceTimeChanges
import com.example.daybalance.domain.time.currentDayRangeFlow
import com.example.daybalance.ui.history.HistoryDaySelection
import com.example.daybalance.ui.history.earliestHistoryDate
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface WeightLoad<out T> {
    data object Loading : WeightLoad<Nothing>
    data object Error : WeightLoad<Nothing>
    data class Ready<T>(val value: T) : WeightLoad<T>
}

internal sealed interface WeightMutation {
    data class Save(
        val date: LocalDate,
        val entryId: Long?,
        val input: String,
        val initialMeasurement: Boolean = false,
        val historyEntry: WeightEntry? = null,
    ) : WeightMutation {
        val moving: Boolean get() = historyEntry != null && date != historyEntry.measurementDate
    }
    data class Delete(val entry: WeightEntry) : WeightMutation
}

internal data class WeightAction(
    val mutation: WeightMutation,
    val busy: Boolean = false,
    @StringRes val error: Int? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
internal class WeightViewModel(
    private val repository: WeightRepository,
    private val clock: Clock = DeviceClock,
    private val timeChanges: Flow<Unit> = DeviceTimeChanges.events,
) : ViewModel() {
    private val summaryRevision = MutableStateFlow(0L)
    val summary by lazy {
        currentDayRangeFlow(clock, timeChanges).map { it.date }.distinctUntilChanged()
            .combine(summaryRevision) { date, revision -> date to revision }
            .flatMapLatest { (date, _) ->
                repository.observeSummary(date)
                    .map<WeightSummary, WeightLoad<WeightSummary>> { WeightLoad.Ready(it) }
                    .onStart { emit(WeightLoad.Loading) }
                    .catch { error ->
                        if (error !is Exception) throw error
                        emit(WeightLoad.Error)
                    }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WeightLoad.Loading)
    }

    private val days by lazy {
        HistoryDaySelection<WeightLoad<WeightEntry?>>(
            viewModelScope, clock, timeChanges, WeightLoad.Loading, WeightLoad.Error,
        ) { date -> repository.observeEntry(date).map { WeightLoad.Ready(it) } }
    }
    val history get() = days.state

    private val pending = MutableStateFlow<WeightAction?>(null)
    val action = pending.asStateFlow()

    fun retrySummary() = summaryRevision.update { it + 1 }
    fun selectDate(date: LocalDate) = days.selectDate(date)
    fun previousDay() = days.previousDay()
    fun nextDay() = days.nextDay()
    fun retryHistory() = days.retry()

    fun openToday() {
        val loaded = (summary.value as? WeightLoad.Ready)?.value ?: return
        if (loaded.today == LocalDate.now(clock)) openSave(loaded.today, loaded.todayEntry)
    }

    fun openInitialMeasurement() {
        if (pending.value == null) {
            pending.value = WeightAction(
                WeightMutation.Save(LocalDate.now(clock), entryId = null, input = "", initialMeasurement = true),
            )
        }
    }

    fun openSelectedDay() {
        val state = history.value
        val loaded = state.history as? WeightLoad.Ready ?: return
        openSave(state.date, loaded.value, fromHistory = true)
    }

    fun openDelete(entry: WeightEntry) {
        if (pending.value == null) pending.value = WeightAction(WeightMutation.Delete(entry))
    }

    fun changeInput(input: String) {
        val current = pending.value ?: return
        val form = current.mutation as? WeightMutation.Save ?: return
        if (!current.busy && !form.moving) pending.value = WeightAction(form.copy(input = input))
    }

    fun changeMeasurementDate(date: LocalDate) {
        val current = pending.value ?: return
        val form = current.mutation as? WeightMutation.Save ?: return
        if (!current.busy && form.historyEntry != null && date in earliestHistoryDate..LocalDate.now(clock)) {
            pending.value = WeightAction(form.copy(date = date))
        }
    }

    fun dismiss() {
        if (pending.value?.busy == false) pending.value = null
    }

    fun confirm(onSaved: () -> Unit = {}) {
        val current = pending.value ?: return
        if (current.busy) return
        pending.value = current.copy(busy = true, error = null)
        viewModelScope.launch {
            val error = try {
                when (val mutation = current.mutation) {
                    is WeightMutation.Save -> save(mutation)
                    is WeightMutation.Delete -> if (repository.delete(mutation.entry.id)) null else R.string.weight_entry_missing
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                when (current.mutation) {
                    is WeightMutation.Save -> R.string.weight_save_error
                    is WeightMutation.Delete -> R.string.weight_delete_error
                }
            }
            pending.value = error?.let { current.copy(error = it) }
            if (error == null && current.mutation is WeightMutation.Save) {
                if (current.mutation.moving) selectDate(current.mutation.date)
                onSaved()
            }
        }
    }

    private fun openSave(date: LocalDate, entry: WeightEntry?, fromHistory: Boolean = false) {
        if (pending.value == null && date <= LocalDate.now(clock)) {
            val input = entry?.let { formatWeightKilograms(it.weightGrams) }.orEmpty()
            pending.value = WeightAction(
                WeightMutation.Save(date, entry?.id, input, historyEntry = entry.takeIf { fromHistory }),
            )
        }
    }

    private suspend fun save(form: WeightMutation.Save): Int? {
        val grams = if (form.moving) {
            checkNotNull(form.historyEntry).weightGrams
        } else {
            parseWeightGrams(form.input) ?: return R.string.weight_invalid
        }
        val now = clock.instant()
        val today = now.atZone(clock.zone).toLocalDate()
        if (form.initialMeasurement) {
            if (form.date != today) return R.string.weight_initial_date_changed
            return if (repository.saveIfAbsent(form.date, grams, now)) null else R.string.weight_initial_already_saved
        }
        if (form.date > today) return R.string.weight_future_error
        form.historyEntry?.let { original ->
            return when (repository.editHistory(original, form.date, grams)) {
                WeightHistoryEditResult.Saved -> null
                WeightHistoryEditResult.Missing -> R.string.weight_entry_missing
                WeightHistoryEditResult.DateOccupied -> R.string.weight_date_occupied
            }
        }
        if (form.entryId == null) {
            repository.save(form.date, grams, now)
        } else if (!repository.edit(form.entryId, grams)) {
            return R.string.weight_entry_missing
        }
        return null
    }

    companion object {
        fun factory(context: Context) = viewModelFactory {
            initializer { WeightViewModel(WeightRepository(AppDatabase.getInstance(context).weightEntryDao())) }
        }
    }
}
