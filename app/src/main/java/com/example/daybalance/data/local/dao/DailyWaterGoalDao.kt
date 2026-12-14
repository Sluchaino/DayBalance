package com.example.daybalance.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.daybalance.data.local.entity.DailyWaterGoalEntity
import com.example.daybalance.data.local.entity.ProgressionConfigEntity
import com.example.daybalance.data.local.entity.toDomainOrNull
import com.example.daybalance.data.local.entity.toEntity
import com.example.daybalance.domain.progression.ProgressionConfig
import com.example.daybalance.domain.progression.calculateProgressionGoalForDate
import com.example.daybalance.domain.progression.defaultProgressionConfig
import com.example.daybalance.data.local.entity.WaterSettingsEntity
import com.example.daybalance.domain.water.WaterSettings
import com.example.daybalance.domain.water.WaterTrackingMode
import com.example.daybalance.domain.water.DailyGoalChange
import com.example.daybalance.domain.water.MAX_DAILY_WATER_GOAL_ML
import kotlinx.coroutines.flow.Flow

@Dao
abstract class DailyWaterGoalDao {
    @Query("SELECT * FROM water_settings WHERE id = 1")
    abstract fun observeSettings(): Flow<WaterSettingsEntity?>

    @Query("SELECT * FROM water_settings WHERE id = 1")
    abstract suspend fun getSettings(): WaterSettingsEntity?

    @Query(
        """
        UPDATE water_settings SET reconciledThroughDay = :day
        WHERE id = 1 AND (reconciledThroughDay IS NULL OR reconciledThroughDay < :day)
        """,
    )
    abstract suspend fun advanceReconciledThrough(day: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertSettingsIfAbsent(settings: WaterSettingsEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertSettings(settings: WaterSettingsEntity)

    @Transaction
    open suspend fun importSettings(legacy: WaterSettingsEntity, tomorrow: Long) {
        if (getSettings() != null) return
        val mode = legacy.mode ?: if (getEarliestGoal() != null) WaterTrackingMode.GOAL.name else null
        insertSettingsIfAbsent(
            legacy.copy(
                mode = mode,
                observationFirstDay = if (mode == WaterTrackingMode.OBSERVATION.name) {
                    legacy.observationFirstDay ?: tomorrow
                } else {
                    null
                },
            ),
        )
    }

    @Transaction
    open suspend fun startObservation(firstDay: Long) {
        val settings = checkNotNull(getSettings())
        if (settings.mode == null) {
            upsertSettings(
                settings.copy(mode = WaterTrackingMode.OBSERVATION.name, observationFirstDay = firstDay),
            )
        }
    }

    @Transaction
    open suspend fun saveWaterSettings(
        volumes: WaterSettings?,
        progression: ProgressionConfig?,
        initialGoal: Boolean,
    ): DailyGoalChange? {
        val settings = checkNotNull(getSettings())
        // A repeated initial submission cannot replace the first committed goal.
        if (initialGoal && settings.mode == WaterTrackingMode.GOAL.name && getEarliestGoal() != null) {
            return null
        }
        val goalChange = if (progression == null) {
            null
        } else if (initialGoal) {
            setInitialGoalWithProgression(
                progression.effectiveFromEpochDay, progression.baseGoalMl, progression.stepMl, progression.periodDays,
                progression.maxGoalMl,
            )
        } else {
            scheduleProgressionChange(
                progression.effectiveFromEpochDay, progression.baseGoalMl, progression.stepMl, progression.periodDays,
                progression.maxGoalMl,
            )
        }
        val current = checkNotNull(getSettings())
        val updated = current.copy(
            glassVolumeMl = volumes?.glassVolumeMl ?: settings.glassVolumeMl,
            sipVolumeMl = volumes?.sipVolumeMl ?: settings.sipVolumeMl,
            mode = if (initialGoal && goalChange != null) WaterTrackingMode.GOAL.name else settings.mode,
            observationFirstDay = if (initialGoal && goalChange != null) null else settings.observationFirstDay,
        )
        if (updated != current) upsertSettings(updated)
        return goalChange
    }

    @Query(
        """
        SELECT * FROM daily_water_goals
        WHERE effective_date_epoch_day <= :epochDay
        ORDER BY effective_date_epoch_day DESC
        LIMIT 1
        """,
    )
    abstract fun observeEffectiveGoal(epochDay: Long): Flow<DailyWaterGoalEntity?>

    @Query(
        """
        SELECT * FROM daily_water_goals
        WHERE effective_date_epoch_day <= :epochDay
        ORDER BY effective_date_epoch_day ASC
        """,
    )
    abstract fun observeGoalHistoryThrough(epochDay: Long): Flow<List<DailyWaterGoalEntity>>

    @Query(
        """
        SELECT * FROM daily_water_goals
        WHERE effective_date_epoch_day BETWEEN COALESCE(
            (SELECT MAX(effective_date_epoch_day) FROM daily_water_goals
             WHERE effective_date_epoch_day <= :firstDay), :firstDay
        ) AND :lastDay
        ORDER BY effective_date_epoch_day
        """,
    )
    abstract fun observeHistoricalGoals(firstDay: Long, lastDay: Long): Flow<List<DailyWaterGoalEntity>>

    @Query(
        """
        SELECT * FROM progression_configs
        WHERE effective_from_epoch_day BETWEEN COALESCE(
            (SELECT MAX(effective_from_epoch_day) FROM progression_configs
             WHERE effective_from_epoch_day <= :firstDay), :firstDay
        ) AND :lastDay
        ORDER BY effective_from_epoch_day
        """,
    )
    abstract fun observeHistoricalConfigs(firstDay: Long, lastDay: Long): Flow<List<ProgressionConfigEntity>>

    @Query(
        """
        SELECT * FROM daily_water_goals
        WHERE effective_date_epoch_day <= :epochDay
        ORDER BY effective_date_epoch_day DESC
        LIMIT 1
        """,
    )
    abstract suspend fun getEffectiveGoal(epochDay: Long): DailyWaterGoalEntity?

    @Query(
        """
        SELECT * FROM daily_water_goals
        WHERE effective_date_epoch_day > :epochDay
        ORDER BY effective_date_epoch_day ASC
        LIMIT 1
        """,
    )
    abstract suspend fun getNextGoalAfter(epochDay: Long): DailyWaterGoalEntity?

    @Query(
        """
        SELECT * FROM daily_water_goals
        ORDER BY effective_date_epoch_day ASC
        LIMIT 1
        """,
    )
    abstract suspend fun getEarliestGoal(): DailyWaterGoalEntity?

    @Query("SELECT MAX(effective_date_epoch_day) FROM daily_water_goals")
    abstract suspend fun getLatestGoalDay(): Long?

    @Query(EFFECTIVE_PROGRESSION_QUERY)
    abstract suspend fun getEffectiveConfig(epochDay: Long): ProgressionConfigEntity?

    @Query(EFFECTIVE_PROGRESSION_QUERY)
    abstract fun observeEffectiveConfig(epochDay: Long): Flow<ProgressionConfigEntity?>

    @Query(
        """
        SELECT * FROM progression_configs
        WHERE effective_from_epoch_day <= :epochDay
        ORDER BY effective_from_epoch_day ASC
        """,
    )
    abstract suspend fun getConfigsUpTo(epochDay: Long): List<ProgressionConfigEntity>

    @Query(
        """
        SELECT * FROM progression_configs
        WHERE effective_from_epoch_day > :epochDay
        ORDER BY effective_from_epoch_day ASC
        LIMIT 1
        """,
    )
    abstract suspend fun getNextConfigAfter(epochDay: Long): ProgressionConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsert(goal: DailyWaterGoalEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertGoalIfAbsent(goal: DailyWaterGoalEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertConfig(config: ProgressionConfigEntity)

    @Query("DELETE FROM daily_water_goals WHERE effective_date_epoch_day >= :epochDay")
    abstract suspend fun deleteGoalsFrom(epochDay: Long)

    @Query("DELETE FROM progression_configs WHERE effective_from_epoch_day >= :epochDay")
    abstract suspend fun deleteConfigsFrom(epochDay: Long)

    /**
     * Creates the progression configuration for an existing installation and
     * materializes every missing daily goal up to today. Repeated calls only add
     * absent days, so a restart can never increase the goal twice.
     */
    @Transaction
    open suspend fun ensureProgression(todayEpochDay: Long) {
        val currentGoal = getEffectiveGoal(todayEpochDay)?.takeIfValidGoal() ?: return
        var activeConfig = getEffectiveConfig(todayEpochDay)?.toDomainOrNull()

        if (activeConfig == null) {
            // A calendar rollback can put today before the first saved configuration.
            if (getNextConfigAfter(todayEpochDay) != null) return
            val pendingGoal = getNextGoalAfter(todayEpochDay)?.takeIfValidGoal()
            // A goal history from an older app version has no configuration.
            // Start it today and preserve a legacy goal already scheduled for
            // tomorrow as the first configuration change.
            val initialConfig = defaultProgressionConfig(
                effectiveFromEpochDay = todayEpochDay,
                baseGoalMl = currentGoal.goalMl,
            )
            upsertConfig(initialConfig.toEntity())
            if (currentGoal.effectiveDateEpochDay < todayEpochDay) {
                insertGoalIfAbsent(
                    DailyWaterGoalEntity(
                        effectiveDateEpochDay = todayEpochDay,
                        goalMl = currentGoal.goalMl,
                    ),
                )
            }
            if (pendingGoal != null) {
                upsertConfig(
                    defaultProgressionConfig(
                        effectiveFromEpochDay = pendingGoal.effectiveDateEpochDay,
                        baseGoalMl = pendingGoal.goalMl,
                    ).toEntity(),
                )
                insertGoalIfAbsent(pendingGoal)
            }
            activeConfig = initialConfig
        }

        val configs = getConfigsUpTo(todayEpochDay)
            .mapNotNull { it.toDomainOrNull() }
            .sortedBy { it.effectiveFromEpochDay }
        if (configs.isEmpty()) {
            return
        }

        val lastGoalDay = getEffectiveGoal(todayEpochDay)?.effectiveDateEpochDay ?: return
        advanceReconciledThrough(todayEpochDay)
        if (lastGoalDay >= todayEpochDay) {
            return
        }

        var day = try {
            Math.addExact(lastGoalDay, 1L)
        } catch (_: ArithmeticException) {
            return
        }
        if (day < configs.first().effectiveFromEpochDay) {
            day = configs.first().effectiveFromEpochDay
        }
        if (day > todayEpochDay) {
            return
        }

        var configIndex = 0
        while (day <= todayEpochDay) {
            while (
                configIndex + 1 < configs.size &&
                configs[configIndex + 1].effectiveFromEpochDay <= day
            ) {
                configIndex++
            }
            val config = configs[configIndex]
            val goalMl = calculateProgressionGoalForDate(config, day)
            insertGoalIfAbsent(
                DailyWaterGoalEntity(
                    effectiveDateEpochDay = day,
                    goalMl = goalMl,
                ),
            )
            if (day == Long.MAX_VALUE) {
                return
            }
            day++
        }
    }

    /**
     * The initial goal chosen after observation takes effect on the day it is
     * accepted. Any goal or progression configuration stored for today or a
     * later day is replaced, while completed historical days keep their data.
     */
    @Transaction
    open suspend fun setInitialGoalWithProgression(
        todayEpochDay: Long,
        goalMl: Long,
        stepMl: Long,
        periodDays: Int,
        maxGoalMl: Long,
    ): DailyGoalChange {
        val config = ProgressionConfig(
            effectiveFromEpochDay = todayEpochDay,
            baseGoalMl = goalMl,
            stepMl = stepMl,
            periodDays = periodDays,
            maxGoalMl = maxGoalMl,
        )
        require(config.isValid()) { "Invalid initial daily goal progression" }

        deleteGoalsFrom(todayEpochDay)
        deleteConfigsFrom(todayEpochDay)
        upsert(
            DailyWaterGoalEntity(
                effectiveDateEpochDay = todayEpochDay,
                goalMl = goalMl,
            ),
        )
        upsertConfig(config.toEntity())
        advanceReconciledThrough(todayEpochDay)
        return DailyGoalChange(
            effectiveDateEpochDay = todayEpochDay,
            goalMl = goalMl,
            appliedImmediately = true,
        )
    }

    /**
     * Stores a new progression configuration for the next accounting day. The
     * new base goal starts a fresh period; today and all earlier days stay as
     * they were.
     */
    @Transaction
    open suspend fun scheduleProgressionChange(
        todayEpochDay: Long,
        goalMl: Long,
        stepMl: Long,
        periodDays: Int,
        maxGoalMl: Long,
    ): DailyGoalChange {
        ensureProgression(todayEpochDay)
        val reconciledThrough = getSettings()?.reconciledThroughDay ?: todayEpochDay
        val knownDay = maxOf(todayEpochDay, reconciledThrough)
        // Old databases can have dated goals before the first reconciliation on v5.
        val lastProtectedDay = if (getEffectiveGoal(knownDay) != null) {
            knownDay
        } else {
            getLatestGoalDay()
        }
        if (lastProtectedDay == null) {
            return setInitialGoalWithProgression(
                todayEpochDay = todayEpochDay,
                goalMl = goalMl,
                stepMl = stepMl,
                periodDays = periodDays,
                maxGoalMl = maxGoalMl,
            )
        }

        val effectiveDay = try {
            Math.addExact(lastProtectedDay, 1L)
        } catch (_: ArithmeticException) {
            throw IllegalArgumentException("The next accounting day is out of range")
        }
        val config = ProgressionConfig(
            effectiveFromEpochDay = effectiveDay,
            baseGoalMl = goalMl,
            stepMl = stepMl,
            periodDays = periodDays,
            maxGoalMl = maxGoalMl,
        )
        require(config.isValid()) { "Invalid daily goal progression" }

        deleteGoalsFrom(effectiveDay)
        deleteConfigsFrom(effectiveDay)
        upsert(
            DailyWaterGoalEntity(
                effectiveDateEpochDay = effectiveDay,
                goalMl = goalMl,
            ),
        )
        upsertConfig(config.toEntity())
        return DailyGoalChange(
            effectiveDateEpochDay = effectiveDay,
            goalMl = goalMl,
            appliedImmediately = false,
        )
    }

    /**
     * The initial goal chosen after observation takes effect on the day it is
     * accepted. Any goal stored for today or a later day is replaced, while
     * completed historical days keep their goals.
     */
    @Transaction
    open suspend fun setInitialGoal(todayEpochDay: Long, goalMl: Long): DailyGoalChange {
        val defaults = defaultProgressionConfig(todayEpochDay, goalMl)
        return setInitialGoalWithProgression(
            todayEpochDay = todayEpochDay,
            goalMl = goalMl,
            stepMl = defaults.stepMl,
            periodDays = defaults.periodDays,
            maxGoalMl = defaults.maxGoalMl,
        )
    }

    /**
     * The first goal applies immediately. A later change to a day that already has
     * a goal is stored for the next calendar day and never rewrites existing days.
     *
     * @return the applied change, or null when the requested goal is already active.
     */
    @Transaction
    open suspend fun setGoal(todayEpochDay: Long, goalMl: Long): DailyGoalChange? {
        require(goalMl in 1..MAX_DAILY_WATER_GOAL_ML) {
            "Daily goal must be between 1 and $MAX_DAILY_WATER_GOAL_ML ml"
        }

        val current = getEffectiveGoal(todayEpochDay)
            ?.takeIf { it.goalMl in 1..MAX_DAILY_WATER_GOAL_ML }
        if (current?.goalMl == goalMl) {
            return null
        }

        val effectiveDateEpochDay = if (current == null) {
            todayEpochDay
        } else {
            Math.addExact(todayEpochDay, 1L)
        }
        upsert(
            DailyWaterGoalEntity(
                effectiveDateEpochDay = effectiveDateEpochDay,
                goalMl = goalMl,
            ),
        )
        return DailyGoalChange(
            effectiveDateEpochDay = effectiveDateEpochDay,
            goalMl = goalMl,
            appliedImmediately = current == null,
        )
    }
}

private const val EFFECTIVE_PROGRESSION_QUERY = """
    SELECT * FROM progression_configs
    WHERE effective_from_epoch_day <= :epochDay
    ORDER BY effective_from_epoch_day DESC
    LIMIT 1
"""

private fun DailyWaterGoalEntity.takeIfValidGoal(): DailyWaterGoalEntity? =
    takeIf { it.goalMl in 1..MAX_DAILY_WATER_GOAL_ML }
