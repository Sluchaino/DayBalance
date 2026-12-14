package com.example.daybalance.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.example.daybalance.data.local.entity.WaterEntryEntity
import com.example.daybalance.domain.model.WaterInputType
import com.example.daybalance.domain.statistics.DailyWaterTotal
import kotlinx.coroutines.flow.Flow

@Dao
interface WaterEntryDao {
    @Query(
        """
        SELECT accounting_epoch_day AS epochDay, SUM(total_volume_ml) AS totalMl
        FROM water_entries WHERE accounting_epoch_day BETWEEN :firstDay AND :lastDay
        GROUP BY accounting_epoch_day
        """,
    )
    fun observeDailyTotals(firstDay: Long, lastDay: Long): Flow<List<DailyWaterTotal>>

    @Query(
        """
        SELECT * FROM water_entries
        WHERE accounting_epoch_day >= :startDay AND accounting_epoch_day < :endDayExclusive
        ORDER BY occurred_at ASC, id ASC
        """,
    )
    fun observeEntriesByDay(startDay: Long, endDayExclusive: Long): Flow<List<WaterEntryEntity>>

    @Query(
        """
        SELECT COALESCE(SUM(total_volume_ml), 0)
        FROM water_entries WHERE accounting_epoch_day = :epochDay
        """,
    )
    fun observeTotalForDay(epochDay: Long): Flow<Long>

    @Query(
        """
        SELECT * FROM water_entries
        WHERE occurred_at >= :startInclusive AND occurred_at < :endExclusive
        ORDER BY occurred_at ASC, id ASC
        """,
    )
    fun observeEntriesBetween(startInclusive: Long, endExclusive: Long): Flow<List<WaterEntryEntity>>

    @Query(
        """
        SELECT COALESCE(SUM(total_volume_ml), 0) AS total_volume_ml
        FROM water_entries
        WHERE occurred_at >= :startInclusive AND occurred_at < :endExclusive
        """,
    )
    fun observeTotalVolumeMlBetween(startInclusive: Long, endExclusive: Long): Flow<Long>

    @Query(
        """
        SELECT * FROM water_entries
        WHERE occurred_at >= :startInclusive AND occurred_at < :endExclusive
        ORDER BY occurred_at ASC, id ASC
        """,
    )
    suspend fun getEntriesBetween(startInclusive: Long, endExclusive: Long): List<WaterEntryEntity>

    @Query(
        """
        SELECT COALESCE(SUM(total_volume_ml), 0) AS total_volume_ml
        FROM water_entries
        WHERE occurred_at >= :startInclusive AND occurred_at < :endExclusive
        """,
    )
    suspend fun getTotalVolumeMlBetween(startInclusive: Long, endExclusive: Long): Long

    @Insert
    suspend fun insert(entry: WaterEntryEntity): Long

    @Query(
        """
        UPDATE water_entries SET input_type = :inputType, quantity = :quantity,
            unit_volume_ml = :unitVolumeMl, total_volume_ml = :totalVolumeMl, occurred_at = :occurredAt,
            accounting_epoch_day = COALESCE(:epochDay, accounting_epoch_day),
            zone_id = COALESCE(:zoneId, zone_id)
        WHERE id = :id
        """,
    )
    suspend fun updatePortion(
        id: Long,
        inputType: WaterInputType,
        quantity: Long,
        unitVolumeMl: Int,
        totalVolumeMl: Long,
        occurredAt: Long,
        epochDay: Long?,
        zoneId: String?,
    ): Int

    @Query("DELETE FROM water_entries WHERE id = :id")
    suspend fun deleteById(id: Long): Int
}
