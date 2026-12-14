package com.example.daybalance.domain.time

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

internal object DeviceTimeChanges {
    private val revision = MutableStateFlow(0L)
    val events = revision.map { Unit }

    fun invalidate() {
        revision.update { it + 1 }
    }
}
