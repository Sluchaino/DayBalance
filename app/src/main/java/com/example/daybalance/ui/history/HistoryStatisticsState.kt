package com.example.daybalance.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.daybalance.domain.statistics.HistoryPeriod
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

internal sealed interface StatisticsLoad<out T> {
    data object Loading : StatisticsLoad<Nothing>
    data object Error : StatisticsLoad<Nothing>
    data class Ready<T>(val period: HistoryPeriod, val data: T) : StatisticsLoad<T>
}

@OptIn(ExperimentalCoroutinesApi::class)
internal class HistoryStatisticsState<T>(
    owner: ViewModel,
    today: Flow<LocalDate>,
    observe: (LongRange, HistoryPeriod) -> Flow<T>,
) {
    private val selectedPeriod = MutableStateFlow(HistoryPeriod.WEEK)
    private val revision = MutableStateFlow(0L)
    val period = selectedPeriod.asStateFlow()

    val load = combine(today.distinctUntilChanged(), period, revision) { date, period, _ -> date to period }
        .flatMapLatest { (date, period) ->
            flow<StatisticsLoad<T>> {
                emit(StatisticsLoad.Loading)
                observe(period.datesThrough(date), period).collect { data ->
                    emit(StatisticsLoad.Ready(period, data))
                }
            }.catch { failure ->
                if (failure !is Exception) throw failure
                emit(StatisticsLoad.Error)
            }.flowOn(Dispatchers.Default)
        }.stateIn(owner.viewModelScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), StatisticsLoad.Loading)

    fun selectPeriod(period: HistoryPeriod) {
        selectedPeriod.value = period
    }

    fun retry() = revision.update { it + 1 }
}
