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
import com.example.daybalance.data.repository.FoodRepository
import com.example.daybalance.domain.model.FoodEvent
import com.example.daybalance.domain.model.FoodEventType
import com.example.daybalance.domain.statistics.FoodHistoryEntry
import com.example.daybalance.domain.statistics.foodStatistics
import com.example.daybalance.domain.time.DeviceClock
import com.example.daybalance.domain.time.AccountingDays
import com.example.daybalance.domain.time.DeviceTimeChanges
import com.example.daybalance.domain.time.EntryTime
import com.example.daybalance.domain.time.EntryPlacement
import com.example.daybalance.domain.time.resolveHistoryTime
import com.example.daybalance.domain.time.entryTimeFormat
import java.time.Clock
import com.example.daybalance.ui.accounting.AccountingDayLoader
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal sealed interface FoodHistory {
    data object Loading : FoodHistory
    data object Error : FoodHistory
    data class Loaded(val entries: List<FoodHistoryEntry>) : FoodHistory {
        val mainCount: Int = entries.count { it.event.eventType == FoodEventType.MAIN }
        val snackCount: Int = entries.size - mainCount
    }
}

internal sealed interface FoodHistoryMutation {
    data class Save(
        val date: LocalDate,
        val time: String,
        val original: FoodEvent? = null,
        val type: FoodEventType = original?.eventType ?: FoodEventType.MAIN,
    ) : FoodHistoryMutation

    data class Delete(val id: Long) : FoodHistoryMutation
}

internal data class FoodHistoryAction(
    val mutation: FoodHistoryMutation,
    val busy: Boolean = false,
    val error: Int? = null,
)

internal class FoodHistoryViewModel(
    private val repository: FoodRepository,
    private val clock: Clock = DeviceClock,
    timeChanges: Flow<Unit> = DeviceTimeChanges.events,
    private val settingsStore: AppSettingsStore? = null,
    accountingDays: AccountingDayLoader? = null,
    historyDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val schedule = settingsStore?.let {
        accountingDays ?: AccountingDayLoader(viewModelScope, it, clock, timeChanges)
    }
    private val canWrite get() = schedule?.state?.value?.canWrite != false
    private val days = HistoryDaySelection<FoodHistory>(
        viewModelScope, clock, timeChanges, FoodHistory.Loading, FoodHistory.Error,
        loadWhileSubscribed = true,
        accountingDays = schedule?.state?.map { it.last?.period }?.filterNotNull(),
    ) { date -> repository.observeHistory(date).map { FoodHistory.Loaded(it) }.flowOn(historyDispatcher) }
    val uiState = days.state
    val statistics = HistoryStatisticsState(this, days.today.filterNotNull()) { range, period ->
        repository.observeDailyCounts(range).map { counts -> foodStatistics(counts, range, period) }
    }

    private val pending = MutableStateFlow<FoodHistoryAction?>(null)
    val action = pending.asStateFlow()

    fun selectDate(date: LocalDate) = days.selectDate(date)

    fun previousDay() = days.previousDay()

    fun nextDay() = days.nextDay()

    fun retry() = days.retry()

    fun addEvent() {
        if (!canWrite) return
        val state = uiState.value
        val today = days.today.value ?: return
        if (state.history !is FoodHistory.Loaded || state.date > today) return
        val time = days.initialEntryTime(state.date)
        open(FoodHistoryMutation.Save(state.date, time))
    }

    fun editEvent(event: FoodEvent) = open(
        FoodHistoryMutation.Save(
            date = LocalDate.ofEpochDay(event.accountingEpochDay),
            time = entryTimeFormat.format(event.localTime),
            original = event,
        ),
    )

    fun deleteEvent(event: FoodEvent) = open(FoodHistoryMutation.Delete(event.id))

    fun changeType(type: FoodEventType) = changeForm { it.copy(type = type) }

    fun changeTime(time: String) = changeForm { it.copy(time = time) }

    fun changeEntryDate(date: LocalDate) = changeForm { it.copy(date = date) }

    fun dismissAction() {
        if (pending.value?.busy == false) pending.value = null
    }

    fun confirmAction() {
        val current = pending.value ?: return
        if (current.busy || (current.mutation is FoodHistoryMutation.Save && !canWrite)) return
        pending.value = current.copy(busy = true, error = null)
        viewModelScope.launch {
            val mutation = current.mutation
            val error = try {
                when (mutation) {
                    is FoodHistoryMutation.Save -> save(mutation)
                    is FoodHistoryMutation.Delete -> {
                        if (repository.deleteEvent(mutation.id)) null else R.string.food_history_missing
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                when (mutation) {
                    is FoodHistoryMutation.Save -> R.string.food_history_save_error
                    is FoodHistoryMutation.Delete -> R.string.food_history_delete_error
                }
            }
            pending.value = error?.let { current.copy(error = it) }
        }
    }

    private fun open(mutation: FoodHistoryMutation) {
        if (mutation is FoodHistoryMutation.Save && !canWrite) return
        if (pending.value == null) pending.value = FoodHistoryAction(mutation)
    }

    private fun changeForm(transform: (FoodHistoryMutation.Save) -> FoodHistoryMutation.Save) {
        val current = pending.value ?: return
        val form = current.mutation as? FoodHistoryMutation.Save ?: return
        if (!current.busy) pending.value = FoodHistoryAction(transform(form))
    }

    private suspend fun save(form: FoodHistoryMutation.Save): Int? {
        val day = schedule?.readForWrite(clock)
        val now = day?.now ?: clock.instant()
        val deviceZone = day?.zone ?: clock.zone
        val rules = day?.days ?: AccountingDays()
        val original = form.original
        val saved = original?.let {
            EntryPlacement(it.occurredAt, LocalDate.ofEpochDay(it.accountingEpochDay), ZoneId.of(it.zoneId))
        }
        val fallbackZone = if (settingsStore == null) saved?.zone ?: deviceZone else deviceZone
        return when (val time = rules.resolveHistoryTime(form.date, form.time, now, fallbackZone, saved)) {
            EntryTime.Invalid -> R.string.history_invalid_time
            EntryTime.Future -> R.string.food_history_future_time
            is EntryTime.Valid -> {
                val (millis, date, zone) = time.value
                when {
                    original == null -> {
                        repository.addEvent(form.type, millis, now.toEpochMilli(), zone, date)
                        null
                    }
                    repository.updateEvent(original.id, form.type, millis, date, zone) -> null
                    else -> R.string.food_history_missing
                }
            }
        }
    }

    companion object {
        fun factory(context: Context, accountingDays: AccountingDayLoader): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                FoodHistoryViewModel(
                    FoodRepository(AppDatabase.getInstance(context).foodEventDao()),
                    settingsStore = AppSettingsStore.getInstance(context),
                    accountingDays = accountingDays,
                )
            }
        }
    }
}
