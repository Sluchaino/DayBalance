package com.example.daybalance.ui.accounting

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.daybalance.data.preferences.AccountingDayState
import com.example.daybalance.data.preferences.AppSettingsStore
import com.example.daybalance.domain.time.DeviceClock
import com.example.daybalance.domain.time.DeviceTimeChanges
import java.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class AccountingDayLoadStatus { LOADING, READY, ERROR }

internal data class AccountingDayLoad(
    val status: AccountingDayLoadStatus = AccountingDayLoadStatus.LOADING,
    val last: AccountingDayState? = null,
) {
    val canWrite get() = status == AccountingDayLoadStatus.READY
}

/** Owned by the main navigation ViewModel. Calls and state transitions run on Main. */
internal class AccountingDayLoader(
    private val scope: CoroutineScope,
    private val observe: () -> Flow<AccountingDayState>,
    private val read: suspend (Clock) -> AccountingDayState,
) {
    constructor(
        scope: CoroutineScope,
        store: AppSettingsStore,
        clock: Clock = DeviceClock,
        timeChanges: Flow<Unit> = DeviceTimeChanges.events,
    ) : this(scope, { store.observeAccountingDay(clock, timeChanges) }, store::currentAccountingDay)

    private val mutableState = MutableStateFlow(AccountingDayLoad())
    val state = mutableState.asStateFlow()
    private var observation: Job? = null

    init {
        start()
    }

    fun retry() {
        if (state.value.status != AccountingDayLoadStatus.ERROR) return
        mutableState.value = state.value.copy(status = AccountingDayLoadStatus.LOADING)
        start()
    }

    private fun start() {
        val previous = observation
        observation = scope.launch {
            previous?.cancelAndJoin()
            try {
                observe().collect { day ->
                    mutableState.value = AccountingDayLoad(AccountingDayLoadStatus.READY, day)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                showError()
            }
        }
    }

    suspend fun readForWrite(clock: Clock): AccountingDayState {
        check(state.value.canWrite)
        val attempt = observation
        val day = try {
            read(clock)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            if (observation === attempt && state.value.canWrite) {
                observation?.cancel()
                showError()
            }
            throw failure
        }
        check(observation === attempt && state.value.canWrite)
        return day
    }

    private fun showError() {
        mutableState.value = state.value.copy(status = AccountingDayLoadStatus.ERROR)
    }
}

internal class AccountingDayViewModel(store: AppSettingsStore) : ViewModel() {
    val loader = AccountingDayLoader(viewModelScope, store)
}
