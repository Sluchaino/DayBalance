package com.example.daybalance.data.repository

import com.example.daybalance.data.local.dao.DailyWaterGoalDao
import com.example.daybalance.data.local.entity.DailyWaterGoalEntity
import com.example.daybalance.data.local.entity.toDomain
import com.example.daybalance.data.local.entity.toDomainOrNull
import com.example.daybalance.domain.progression.ProgressionConfig
import com.example.daybalance.domain.water.DailyGoalChange
import com.example.daybalance.domain.water.DailyWaterGoal
import com.example.daybalance.domain.water.HistoricalWaterGoals
import com.example.daybalance.domain.water.MAX_DAILY_WATER_GOAL_ML
import com.example.daybalance.domain.water.historicalWaterGoalMl
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class WaterGoalRepository(
    private val dailyWaterGoalDao: DailyWaterGoalDao,
) {
    /** Read a saved daily goal, or calculate a missing day with its effective progression. */
    fun observeHistoricalGoalMl(epochDay: Long): Flow<Long?> = combine(
        dailyWaterGoalDao.observeEffectiveGoal(epochDay),
        dailyWaterGoalDao.observeEffectiveConfig(epochDay),
    ) { goal, configEntity ->
        historicalWaterGoalMl(epochDay, goal?.toDomain()) { configEntity?.toDomain() }
    }.distinctUntilChanged()

    internal fun observeHistoricalGoals(range: LongRange): Flow<HistoricalWaterGoals> = combine(
        dailyWaterGoalDao.observeHistoricalGoals(range.first, range.last).distinctUntilChanged(),
        dailyWaterGoalDao.observeHistoricalConfigs(range.first, range.last).distinctUntilChanged(),
    ) { goals, configs ->
        HistoricalWaterGoals(
            goals.map { it.toDomain() },
            configs.map { it.toDomain() },
        )
    }

    fun observeGoalHistoryThrough(epochDay: Long): Flow<List<DailyWaterGoal>> =
        dailyWaterGoalDao.observeGoalHistoryThrough(epochDay)
            .distinctUntilChanged()
            .map { goals -> goals.map { it.toDomain() } }

    suspend fun getGoalForDate(epochDay: Long): DailyWaterGoal? =
        dailyWaterGoalDao.getEffectiveGoal(epochDay)?.toDomainOrNull()

    suspend fun getNextGoalAfter(epochDay: Long): DailyWaterGoal? =
        dailyWaterGoalDao.getNextGoalAfter(epochDay)?.toDomainOrNull()

    suspend fun getEffectiveProgression(epochDay: Long): ProgressionConfig? =
        dailyWaterGoalDao.getEffectiveConfig(epochDay)?.toDomainOrNull()

    suspend fun getNextProgressionAfter(epochDay: Long): ProgressionConfig? =
        dailyWaterGoalDao.getNextConfigAfter(epochDay)?.toDomainOrNull()

    /**
     * True when the goal history has at least one row. This is used only to keep
     * users who set a goal before onboarding existed from seeing the setup again.
     */
    suspend fun hasAnyGoal(): Boolean = dailyWaterGoalDao.getEarliestGoal() != null

    /**
     * Fills missing daily goals and initializes progression for a goal history
     * created before progression existed. The operation is idempotent.
     */
    suspend fun ensureProgression(todayEpochDay: Long) {
        dailyWaterGoalDao.ensureProgression(todayEpochDay)
    }

    suspend fun setGoal(todayEpochDay: Long, goalMl: Long): DailyGoalChange? =
        dailyWaterGoalDao.setGoal(todayEpochDay, goalMl)

    /**
     * Installs the first goal chosen after observation. Unlike [setGoal], it
     * always becomes effective on the given day, because the user is leaving a
     * state that deliberately had no goal.
     */
    suspend fun setInitialGoal(todayEpochDay: Long, goalMl: Long): DailyGoalChange =
        dailyWaterGoalDao.setInitialGoal(todayEpochDay, goalMl)

    suspend fun setInitialGoal(
        todayEpochDay: Long,
        goalMl: Long,
        stepMl: Long,
        periodDays: Int,
        maxGoalMl: Long,
    ): DailyGoalChange = dailyWaterGoalDao.setInitialGoalWithProgression(
        todayEpochDay = todayEpochDay,
        goalMl = goalMl,
        stepMl = stepMl,
        periodDays = periodDays,
        maxGoalMl = maxGoalMl,
    )

    /**
     * Schedules new progression settings for the next accounting day. The goal
     * from the parameters becomes the base goal of the new period.
     */
    suspend fun scheduleProgressionChange(
        todayEpochDay: Long,
        goalMl: Long,
        stepMl: Long,
        periodDays: Int,
        maxGoalMl: Long,
    ): DailyGoalChange = dailyWaterGoalDao.scheduleProgressionChange(
        todayEpochDay = todayEpochDay,
        goalMl = goalMl,
        stepMl = stepMl,
        periodDays = periodDays,
        maxGoalMl = maxGoalMl,
    )
}

private fun DailyWaterGoalEntity.toDomain(): DailyWaterGoal =
    DailyWaterGoal(effectiveDateEpochDay, goalMl)

private fun DailyWaterGoalEntity.toDomainOrNull(): DailyWaterGoal? =
    takeIf { goalMl in 1..MAX_DAILY_WATER_GOAL_ML }?.toDomain()
