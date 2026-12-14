package com.example.daybalance.ui.settings

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.daybalance.data.reminders.ReminderAccess
import com.example.daybalance.data.reminders.WeightReminderScheduler
import com.example.daybalance.domain.weight.WeightReminderSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class WeightReminderUiState(
    val settings: WeightReminderSettings = WeightReminderSettings(),
    val access: ReminderAccess? = null,
    val loaded: Boolean = false,
    val busy: Boolean = false,
    val failed: Boolean = false,
    val requestingPermission: Boolean = false,
)

internal class WeightReminderViewModel(app: Application) : AndroidViewModel(app) {
    private val scheduler = WeightReminderScheduler.getInstance(app)
    private val mutableState = MutableStateFlow(WeightReminderUiState())
    val state = mutableState.asStateFlow()
    private var activeOperation: Job? = null

    fun refresh() = runOperation {
        mutableState.update { it.copy(settings = scheduler.readSettings(), access = scheduler.access(), loaded = true) }
    }

    fun setEnabled(enabled: Boolean, requestPermission: () -> Unit) = runOperation {
        if (enabled && scheduler.access() == ReminderAccess.PERMISSION_REQUIRED &&
            scheduler.claimPermissionRequest()
        ) {
            mutableState.update { it.copy(requestingPermission = true) }
            requestPermission()
        } else {
            save(state.value.settings.copy(enabled = enabled))
        }
    }

    fun onPermissionResult(granted: Boolean) {
        viewModelScope.launch {
            activeOperation?.join()
            runOperation {
                mutableState.update { it.copy(requestingPermission = false) }
                val settings = scheduler.readSettings()
                mutableState.update { it.copy(settings = settings, access = scheduler.access(), loaded = true) }
                if (granted) save(settings.copy(enabled = true))
            }
        }
    }

    fun update(settings: WeightReminderSettings) = runOperation { save(settings) }

    fun finishSetup(onFinished: () -> Unit) {
        if (state.value.failed || state.value.requestingPermission) return
        runOperation {
            val access = scheduler.access()
            mutableState.update { it.copy(access = access) }
            if (access == ReminderAccess.ALLOWED && state.value.settings.enabled) onFinished()
        }
    }

    fun skipSetup(onSkipped: () -> Unit) {
        if (state.value.requestingPermission) return
        runOperation {
            val settings = scheduler.readSettings()
            if (settings.enabled) save(settings.copy(enabled = false))
            onSkipped()
        }
    }

    private suspend fun save(settings: WeightReminderSettings) {
        val saved = scheduler.update(settings)
        mutableState.update {
            it.copy(settings = if (saved) settings else it.settings, access = scheduler.access())
        }
    }

    private fun runOperation(operation: suspend () -> Unit) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, failed = false) }
        activeOperation = viewModelScope.launch {
            try {
                operation()
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                Log.w(WeightReminderScheduler.TAG, "Could not update reminder settings", failure)
                mutableState.update { it.copy(failed = true, requestingPermission = false) }
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }
}
