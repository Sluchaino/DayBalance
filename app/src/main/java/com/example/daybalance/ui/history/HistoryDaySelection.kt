package com.example.daybalance.ui.history

import com.example.daybalance.domain.time.AccountingDay
import com.example.daybalance.domain.time.currentDayRangeFlow
import com.example.daybalance.domain.time.entryTimeFormat
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal val earliestHistoryDate: LocalDate = LocalDate.of(1, 1, 1)

internal data class HistoryUiState<T>(
    val date: LocalDate,
    val today: LocalDate,
    val history: T,
    val hasDay: Boolean = true,
)

internal class HistoryDaySelection<T>(
    scope: CoroutineScope,
    private val clock: Clock,
    timeChanges: Flow<Unit>,
    private val loading: T,
    error: T,
    loadWhileSubscribed: Boolean = false,
    private val accountingDays: Flow<AccountingDay>? = null,
    observe: (LocalDate) -> Flow<T>,
) {
    // A distinct request also covers retries and fast A → B → A navigation.
    private class DayRequest(val date: LocalDate)

    private val initialDate = LocalDate.now(clock)
    private val request = MutableStateFlow(if (accountingDays == null) DayRequest(initialDate) else null)
    private val mutableState = MutableStateFlow(
        HistoryUiState(initialDate, initialDate, loading, hasDay = accountingDays == null),
    )
    val state = mutableState.asStateFlow()
    private val currentDate = MutableStateFlow(initialDate.takeIf { accountingDays == null })
    val today = currentDate.asStateFlow()
    private var currentPeriod: AccountingDay? = null

    init {
        scope.launch {
            val visible = if (loadWhileSubscribed) {
                mutableState.subscriptionCount.map { it > 0 }.distinctUntilChanged()
            } else {
                flowOf(true)
            }
            combine(request, visible) { selected, subscribed -> selected.takeIf { subscribed } }
                .distinctUntilChanged()
                .collectLatest { selected ->
                    if (selected == null) return@collectLatest
                    observe(selected.date).catch { failure ->
                        if (failure !is Exception) throw failure
                        emit(error)
                    }.collect { history ->
                        if (request.value === selected) mutableState.update { it.copy(history = history) }
                    }
                }
        }
        scope.launch {
            val periods = accountingDays ?: currentDayRangeFlow(clock, timeChanges).map { AccountingDay(it, clock.zone) }
            periods.collect { period ->
                currentPeriod = period
                val today = period.range.date
                currentDate.value = today
                val previous = state.value
                if (!previous.hasDay ||
                    (today != previous.today && (previous.date == previous.today || previous.date > today))
                ) {
                    load(today, today)
                } else {
                    mutableState.update { it.copy(today = today) }
                }
            }
        }
    }

    fun initialEntryTime(date: LocalDate): String {
        val zone = currentPeriod?.zone ?: clock.zone
        return if (date == today.value) entryTimeFormat.format(clock.instant().atZone(zone)) else "12:00"
    }

    fun selectDate(date: LocalDate) {
        val today = selectionLimit() ?: return
        if (date in earliestHistoryDate..today && date != request.value?.date) load(date, today)
    }

    fun previousDay() {
        request.value?.let { selectDate(it.date.minusDays(1)) }
    }

    fun nextDay() {
        request.value?.let { selectDate(it.date.plusDays(1)) }
    }

    fun retry() {
        val today = selectionLimit() ?: return
        request.value?.let { load(it.date.coerceAtMost(today), today) }
    }

    private fun load(date: LocalDate, today: LocalDate) {
        mutableState.value = HistoryUiState(date, today, loading)
        request.value = DayRequest(date)
    }

    private fun selectionLimit(): LocalDate? =
        if (accountingDays == null) LocalDate.now(clock) else currentDate.value
}
