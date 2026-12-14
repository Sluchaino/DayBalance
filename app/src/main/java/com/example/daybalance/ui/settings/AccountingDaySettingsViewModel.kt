package com.example.daybalance.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.daybalance.data.preferences.AppSettingsStore
import com.example.daybalance.domain.time.DeviceClock
import java.time.Clock
import java.time.Instant
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class AccountingDaySettingsState(
    val time: LocalTime? = null,
    val nextTransition: String = "",
    val nextAccountingDate: String? = null,
    val saving: Boolean = false,
    val failed: Boolean = false,
)

internal class AccountingDaySettingsViewModel(
    private val store: AppSettingsStore,
    private val clock: Clock = DeviceClock,
) : ViewModel() {
    private val mutableState = MutableStateFlow(AccountingDaySettingsState())
    val state = mutableState.asStateFlow()
    private var observation: Job? = null

    init {
        load()
    }

    fun load() {
        if (observation?.isActive == true) return
        mutableState.update { it.copy(failed = false) }
        observation = viewModelScope.launch {
            try {
                store.observeAccountingDay(clock).collect { day ->
                    val transition = Instant.ofEpochMilli(day.range.endMillisExclusive).atZone(day.zone)
                    val nextDate = day.days.dayAt(transition.toInstant(), day.zone).range.date
                    mutableState.update {
                        it.copy(
                            time = day.days.dayStartTime,
                            nextTransition = transitionFormat.format(transition),
                            nextAccountingDate = nextDate.takeIf { it != transition.toLocalDate() }?.format(dateFormat),
                        )
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                mutableState.update { it.copy(time = null, failed = true) }
            }
        }
    }

    fun save(time: LocalTime) {
        if (state.value.saving || state.value.time == null) return
        mutableState.update { it.copy(saving = true, failed = false) }
        viewModelScope.launch {
            try {
                store.saveDayStartTime(time, clock)
                mutableState.update { it.copy(saving = false) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                mutableState.update { it.copy(saving = false, failed = true) }
            }
        }
    }

    companion object {
        private val transitionFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm", Locale.ROOT)
        private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.ROOT)

        fun factory(context: Context) = viewModelFactory {
            initializer { AccountingDaySettingsViewModel(AppSettingsStore.getInstance(context)) }
        }
    }
}
