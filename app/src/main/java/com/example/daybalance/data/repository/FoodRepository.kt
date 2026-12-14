package com.example.daybalance.data.repository

import com.example.daybalance.data.local.dao.FoodEventDao
import com.example.daybalance.data.local.entity.FoodEventEntity
import com.example.daybalance.domain.model.FoodEvent
import com.example.daybalance.domain.model.FoodEventType
import com.example.daybalance.domain.statistics.foodHistoryEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class FoodRepository(
    private val foodEventDao: FoodEventDao,
) {
    internal fun observeDailyCounts(range: LongRange) =
        foodEventDao.observeDailyCounts(range.first, range.last).distinctUntilChanged()

    fun observeEvents(date: LocalDate): Flow<List<FoodEvent>> =
        foodEventDao.observeEventsForDay(date.toEpochDay())
            .map { entities -> entities.map(FoodEventEntity::toDomain) }

    internal fun observeHistory(date: LocalDate) =
        foodEventDao.observeHistoryForDay(date.toEpochDay()).distinctUntilChanged().map { rows ->
            rows.map { foodHistoryEntry(it.event.toDomain(), it.previousMainAt) }
        }

    suspend fun addEvent(
        eventType: FoodEventType,
        occurredAt: Long,
        createdAt: Long,
        zone: ZoneId,
        accountingDate: LocalDate = Instant.ofEpochMilli(occurredAt).atZone(zone).toLocalDate(),
    ): Long = foodEventDao.insert(
        FoodEventEntity(
            eventType = eventType,
            occurredAt = occurredAt,
            createdAt = createdAt,
            accountingEpochDay = accountingDate.toEpochDay(),
            zoneId = zone.id,
        ),
    )

    suspend fun updateEvent(
        id: Long,
        type: FoodEventType,
        occurredAt: Long,
        accountingDate: LocalDate? = null,
        zone: ZoneId? = null,
    ): Boolean = foodEventDao.updateEvent(id, type, occurredAt, accountingDate?.toEpochDay(), zone?.id) == 1

    suspend fun deleteEvent(id: Long): Boolean = foodEventDao.deleteEvent(id) == 1
}

private fun FoodEventEntity.toDomain(): FoodEvent = FoodEvent(
    id = id,
    eventType = eventType,
    occurredAt = occurredAt,
    createdAt = createdAt,
    accountingEpochDay = accountingEpochDay,
    zoneId = zoneId,
)
