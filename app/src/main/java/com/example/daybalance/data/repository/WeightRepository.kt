package com.example.daybalance.data.repository

import com.example.daybalance.data.local.dao.WeightEntryDao
import com.example.daybalance.data.local.entity.WeightEntryEntity
import com.example.daybalance.domain.model.WeightEntry
import com.example.daybalance.domain.model.WeightSummary
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.map

internal class WeightRepository(private val dao: WeightEntryDao) {
    fun observeEntry(date: LocalDate) = dao.observeDay(date.toEpochDay()).map { it?.toDomain() }

    fun observeHistory() = dao.observeHistory().map { rows -> rows.map(WeightEntryEntity::toDomain) }

    fun observeSummary(today: LocalDate) = dao.observeSummary(today.toEpochDay()).map { rows ->
        val entries = rows.map(WeightEntryEntity::toDomain)
        WeightSummary(
            today = today,
            latest = entries.firstOrNull(),
            previous = entries.getOrNull(1),
            todayEntry = entries.firstOrNull { it.measurementDate == today },
        )
    }

    suspend fun save(date: LocalDate, grams: Int, occurredAt: Instant) {
        dao.saveForDate(measurement(date, grams, occurredAt))
    }

    suspend fun saveIfAbsent(date: LocalDate, grams: Int, occurredAt: Instant): Boolean =
        dao.insertIfAbsent(measurement(date, grams, occurredAt))

    suspend fun edit(id: Long, grams: Int): Boolean = dao.updateWeight(id, grams) == 1

    suspend fun editHistory(original: WeightEntry, date: LocalDate, grams: Int) = dao.editHistory(
        original.id,
        original.measurementDate.toEpochDay(),
        date.toEpochDay(),
        newGrams = grams.takeIf { date == original.measurementDate && it != original.weightGrams },
    )

    suspend fun delete(id: Long): Boolean = dao.delete(id) == 1

    private fun measurement(date: LocalDate, grams: Int, occurredAt: Instant) =
        WeightEntryEntity(weightGrams = grams, measurementDate = date.toEpochDay(), occurredAt = occurredAt.toEpochMilli())
}

private fun WeightEntryEntity.toDomain() =
    WeightEntry(id, weightGrams, LocalDate.ofEpochDay(measurementDate), Instant.ofEpochMilli(occurredAt))
