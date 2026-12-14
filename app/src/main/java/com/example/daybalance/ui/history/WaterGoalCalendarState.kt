package com.example.daybalance.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.daybalance.data.repository.WaterGoalRepository
import com.example.daybalance.data.repository.WaterRepository
import com.example.daybalance.domain.statistics.WaterGoalCalendar
import com.example.daybalance.domain.statistics.firstCalendarMonth
import com.example.daybalance.domain.statistics.waterGoalCalendar
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

internal sealed interface WaterGoalCalendarLoad {
    data object Loading : WaterGoalCalendarLoad
    data object Error : WaterGoalCalendarLoad
    data class Ready(val calendar: WaterGoalCalendar) : WaterGoalCalendarLoad
}

@OptIn(ExperimentalCoroutinesApi::class)
internal class WaterGoalCalendarState(
    owner: ViewModel,
    private val today: StateFlow<LocalDate?>,
    water: WaterRepository,
    goals: WaterGoalRepository,
) {
    private val selectedMonth = MutableStateFlow<YearMonth?>(null)
    private val revision = MutableStateFlow(0L)

    val load = combine(today.filterNotNull(), selectedMonth, revision) { date, selected, _ ->
        val current = YearMonth.from(date)
        date to (selected?.coerceAtMost(current) ?: current)
    }.flatMapLatest { (date, month) ->
        flow<WaterGoalCalendarLoad> {
            emit(WaterGoalCalendarLoad.Loading)
            val range = month.atDay(1).toEpochDay()..month.atEndOfMonth().toEpochDay()
            combine(water.observeDailyTotals(range), goals.observeHistoricalGoals(range)) { totals, history ->
                waterGoalCalendar(month, date, totals, history)
            }.collect { emit(WaterGoalCalendarLoad.Ready(it)) }
        }.catch { failure ->
            if (failure !is Exception) throw failure
            emit(WaterGoalCalendarLoad.Error)
        }.flowOn(Dispatchers.Default)
    }.stateIn(owner.viewModelScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), WaterGoalCalendarLoad.Loading)

    fun selectMonth(month: YearMonth) {
        val current = today.value?.let(YearMonth::from) ?: return
        if (month in firstCalendarMonth..current) selectedMonth.value = month.takeIf { it < current }
    }

    fun retry() = revision.update { it + 1 }
}
