package com.example.daybalance.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.daybalance.data.local.entity.WeightEntryEntity
import kotlinx.coroutines.flow.Flow

enum class WeightHistoryEditResult {
    Saved,
    Missing,
    DateOccupied,
}

@Dao
abstract class WeightEntryDao {
    @Query("SELECT * FROM weight_entries WHERE measurementDate = :epochDay")
    abstract fun observeDay(epochDay: Long): Flow<WeightEntryEntity?>

    @Query("SELECT * FROM weight_entries ORDER BY measurementDate ASC")
    abstract fun observeHistory(): Flow<List<WeightEntryEntity>>

    @Query(
        """
        SELECT * FROM weight_entries
        WHERE measurementDate = :today OR measurementDate IN (
            SELECT measurementDate FROM weight_entries ORDER BY measurementDate DESC LIMIT 2
        )
        ORDER BY measurementDate DESC
        """,
    )
    abstract fun observeSummary(today: Long): Flow<List<WeightEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insert(entry: WeightEntryEntity): Long

    suspend fun insertIfAbsent(entry: WeightEntryEntity): Boolean = insert(entry) != -1L

    @Query("UPDATE weight_entries SET weightGrams = :grams WHERE measurementDate = :epochDay")
    protected abstract suspend fun updateDay(epochDay: Long, grams: Int): Int

    @Transaction
    open suspend fun saveForDate(entry: WeightEntryEntity) {
        if (insert(entry) == -1L) {
            check(updateDay(entry.measurementDate, entry.weightGrams) == 1)
        }
    }

    @Query("UPDATE weight_entries SET weightGrams = :grams WHERE id = :id")
    abstract suspend fun updateWeight(id: Long, grams: Int): Int

    @Query("SELECT * FROM weight_entries WHERE measurementDate = :epochDay")
    protected abstract suspend fun findDay(epochDay: Long): WeightEntryEntity?

    @Query("UPDATE weight_entries SET measurementDate = :targetDay WHERE id = :id")
    protected abstract suspend fun updateMeasurementDate(id: Long, targetDay: Long): Int

    @Transaction
    open suspend fun editHistory(
        id: Long,
        sourceDay: Long,
        targetDay: Long,
        newGrams: Int?,
    ): WeightHistoryEditResult {
        val original = findDay(sourceDay)
        if (original?.id != id) return WeightHistoryEditResult.Missing
        if (sourceDay != targetDay) {
            if (findDay(targetDay) != null) return WeightHistoryEditResult.DateOccupied
            check(updateMeasurementDate(id, targetDay) == 1)
        } else if (newGrams != null && original.weightGrams != newGrams) {
            check(updateWeight(id, newGrams) == 1)
        }
        return WeightHistoryEditResult.Saved
    }

    @Query("DELETE FROM weight_entries WHERE id = :id")
    abstract suspend fun delete(id: Long): Int
}
