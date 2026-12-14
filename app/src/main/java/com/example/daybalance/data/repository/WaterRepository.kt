package com.example.daybalance.data.repository

import com.example.daybalance.data.local.dao.WaterEntryDao
import com.example.daybalance.data.local.entity.WaterEntryEntity
import com.example.daybalance.domain.model.WaterEntry
import com.example.daybalance.domain.model.WaterInputType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import com.example.daybalance.domain.water.MAX_WATER_ENTRY_ML
import com.example.daybalance.domain.water.WaterPortion
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class WaterRepository(
    private val waterEntryDao: WaterEntryDao,
) {
    internal fun observeDailyTotals(range: LongRange) =
        waterEntryDao.observeDailyTotals(range.first, range.last).distinctUntilChanged()

    fun observeDailyTotalMl(epochDay: Long): Flow<Long> =
        waterEntryDao.observeTotalForDay(epochDay)

    fun observeEntries(startDay: Long, endDayExclusive: Long = startDay + 1): Flow<List<WaterEntry>> =
        waterEntryDao.observeEntriesByDay(startDay, endDayExclusive)
            .map { entities -> entities.map(WaterEntryEntity::toDomain) }

    suspend fun addMilliliters(
        milliliters: Long,
        occurredAt: Long,
        createdAt: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long = addWaterPortion(
        portion = WaterPortion(
            inputType = WaterInputType.ML,
            quantity = milliliters,
            unitVolumeMl = 1,
            totalVolumeMl = milliliters,
        ),
        occurredAt = occurredAt,
        createdAt = createdAt,
        zone = zone,
    )

    suspend fun addWaterPortion(
        portion: WaterPortion,
        occurredAt: Long,
        createdAt: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        accountingDate: LocalDate = Instant.ofEpochMilli(occurredAt).atZone(zone).toLocalDate(),
    ): Long {
        requireValidPortion(portion)
        return waterEntryDao.insert(
            WaterEntryEntity(
                inputType = portion.inputType,
                quantity = portion.quantity,
                unitVolumeMl = portion.unitVolumeMl,
                totalVolumeMl = portion.totalVolumeMl,
                occurredAt = occurredAt,
                createdAt = createdAt,
                zoneId = zone.id,
                accountingEpochDay = accountingDate.toEpochDay(),
            ),
        )
    }

    suspend fun updateWaterPortion(
        id: Long,
        portion: WaterPortion,
        occurredAt: Long,
        accountingDate: LocalDate? = null,
        zone: ZoneId? = null,
    ): Boolean {
        requireValidPortion(portion)
        return waterEntryDao.updatePortion(
            id, portion.inputType, portion.quantity, portion.unitVolumeMl, portion.totalVolumeMl, occurredAt,
            accountingDate?.toEpochDay(), zone?.id,
        ) == 1
    }

    suspend fun deleteWaterEntry(id: Long): Boolean = waterEntryDao.deleteById(id) == 1

    private fun requireValidPortion(portion: WaterPortion) {
        require(portion.quantity > 0L) {
            "Water quantity must be positive"
        }
        require(portion.unitVolumeMl > 0) {
            "Water unit volume must be positive"
        }
        require(portion.totalVolumeMl in 1..MAX_WATER_ENTRY_ML) {
            "Water volume must be between 1 and $MAX_WATER_ENTRY_ML ml"
        }
        if (portion.inputType == WaterInputType.ML) {
            require(portion.unitVolumeMl == 1 && portion.totalVolumeMl == portion.quantity) {
                "A milliliter entry must store the quantity as its total volume"
            }
        } else {
            require(portion.quantity <= MAX_WATER_ENTRY_ML / portion.unitVolumeMl) {
                "Water quantity is too large for the selected unit volume"
            }
            require(portion.totalVolumeMl == portion.quantity * portion.unitVolumeMl) {
                "Water total volume must match quantity and unit volume"
            }
        }
    }
}

private fun WaterEntryEntity.toDomain(): WaterEntry = WaterEntry(
    id = id,
    inputType = inputType,
    quantity = quantity,
    unitVolumeMl = unitVolumeMl,
    totalVolumeMl = totalVolumeMl,
    occurredAt = occurredAt,
    createdAt = createdAt,
    zoneId = zoneId,
    accountingEpochDay = accountingEpochDay,
)
