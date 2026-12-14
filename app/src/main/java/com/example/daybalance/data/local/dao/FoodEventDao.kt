package com.example.daybalance.data.local.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import com.example.daybalance.data.local.entity.FoodEventEntity
import com.example.daybalance.domain.model.FoodEventType
import com.example.daybalance.domain.statistics.DailyFoodCount
import kotlinx.coroutines.flow.Flow

@Dao
interface FoodEventDao {
    @Query(
        """
        SELECT accounting_epoch_day AS epochDay,
            COUNT(CASE WHEN event_type = 'MAIN' THEN 1 END) AS main,
            COUNT(CASE WHEN event_type = 'SNACK' THEN 1 END) AS snack
        FROM food_events WHERE accounting_epoch_day BETWEEN :firstDay AND :lastDay
        GROUP BY accounting_epoch_day
        """,
    )
    fun observeDailyCounts(firstDay: Long, lastDay: Long): Flow<List<DailyFoodCount>>

    @Query(
        """
        SELECT * FROM food_events
        WHERE accounting_epoch_day = :epochDay
        ORDER BY occurred_at ASC, id ASC
        """,
    )
    fun observeEventsForDay(epochDay: Long): Flow<List<FoodEventEntity>>

    @Query(
        """
        SELECT event.*, CASE WHEN event.event_type = 'MAIN' THEN COALESCE(
            (SELECT previous.occurred_at FROM food_events AS previous
             WHERE previous.event_type = 'MAIN' AND previous.occurred_at = event.occurred_at
                 AND previous.id < event.id
             ORDER BY previous.id DESC LIMIT 1),
            (SELECT previous.occurred_at FROM food_events AS previous
             WHERE previous.event_type = 'MAIN' AND previous.occurred_at < event.occurred_at
             ORDER BY previous.occurred_at DESC LIMIT 1)
        ) END AS previousMainAt
        FROM food_events AS event
        WHERE event.accounting_epoch_day = :epochDay
        ORDER BY event.occurred_at ASC, event.id ASC
        """,
    )
    fun observeHistoryForDay(epochDay: Long): Flow<List<FoodHistoryRow>>

    @Query(
        """
        SELECT * FROM food_events
        WHERE occurred_at >= :startInclusive AND occurred_at < :endExclusive
        ORDER BY occurred_at ASC, id ASC
        """,
    )
    fun observeEventsBetween(startInclusive: Long, endExclusive: Long): Flow<List<FoodEventEntity>>

    @Query(
        """
        SELECT * FROM food_events
        WHERE occurred_at >= :startInclusive AND occurred_at < :endExclusive
        ORDER BY occurred_at ASC, id ASC
        """,
    )
    suspend fun getEventsBetween(startInclusive: Long, endExclusive: Long): List<FoodEventEntity>

    @Insert
    suspend fun insert(event: FoodEventEntity): Long

    @Query(
        """
        UPDATE food_events SET event_type = :type, occurred_at = :occurredAt,
            accounting_epoch_day = COALESCE(:epochDay, accounting_epoch_day),
            zone_id = COALESCE(:zoneId, zone_id)
        WHERE id = :id
        """,
    )
    suspend fun updateEvent(id: Long, type: FoodEventType, occurredAt: Long, epochDay: Long?, zoneId: String?): Int

    @Query("DELETE FROM food_events WHERE id = :id")
    suspend fun deleteEvent(id: Long): Int
}

data class FoodHistoryRow(
    @Embedded val event: FoodEventEntity,
    val previousMainAt: Long?,
)
