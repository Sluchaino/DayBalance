package com.example.daybalance.domain.statistics

import com.example.daybalance.domain.model.FoodEvent
import java.time.Duration
import java.time.Instant

internal data class FoodHistoryEntry(
    val event: FoodEvent,
    val intervalSincePreviousMain: Duration?,
)

internal fun foodHistoryEntry(event: FoodEvent, previousMainAt: Long?): FoodHistoryEntry = FoodHistoryEntry(
    event,
    previousMainAt?.let {
        Duration.between(Instant.ofEpochMilli(it), Instant.ofEpochMilli(event.occurredAt))
    },
)
