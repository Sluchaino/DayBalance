package com.example.daybalance.data.local

import com.example.daybalance.data.local.dao.DailyWaterGoalDao
import com.example.daybalance.data.local.entity.DailyWaterGoalEntity
import com.example.daybalance.data.local.entity.ProgressionConfigEntity
import com.example.daybalance.data.local.entity.WaterSettingsEntity
import com.example.daybalance.domain.progression.ProgressionConfig
import com.example.daybalance.domain.water.DailyGoalChange
import com.example.daybalance.domain.water.WaterSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * Shared in-memory DAO for ViewModel tests. Transaction methods are inherited
 * from the production DAO and operate on these query implementations.
 */
class FakeDailyWaterGoalDao : DailyWaterGoalDao() {
    private val goals = MutableStateFlow<Map<Long, DailyWaterGoalEntity>>(emptyMap())
    private val configs = MutableStateFlow<Map<Long, ProgressionConfigEntity>>(emptyMap())

    private val settings = MutableStateFlow<WaterSettingsEntity?>(null)
    var settingsWriteCalls = 0
    var failNextSettingsWrite = false

    override fun observeSettings() = settings

    override suspend fun getSettings(): WaterSettingsEntity? = settings.value

    override suspend fun advanceReconciledThrough(day: Long) {
        settings.update { current ->
            if (current != null && day > (current.reconciledThroughDay ?: Long.MIN_VALUE)) {
                current.copy(reconciledThroughDay = day)
            } else {
                current
            }
        }
    }

    override suspend fun insertSettingsIfAbsent(settings: WaterSettingsEntity) {
        this.settings.update { it ?: settings }
    }

    override suspend fun upsertSettings(settings: WaterSettingsEntity) {
        settingsWriteCalls++
        if (failNextSettingsWrite) {
            failNextSettingsWrite = false
            error("Simulated Room settings write failure")
        }
        this.settings.value = settings
    }

    override suspend fun saveWaterSettings(
        volumes: WaterSettings?,
        progression: ProgressionConfig?,
        initialGoal: Boolean,
    ): DailyGoalChange? {
        val previousGoals = goals.value
        val previousConfigs = configs.value
        val previousSettings = settings.value
        return try {
            super.saveWaterSettings(volumes, progression, initialGoal)
        } catch (error: Exception) {
            goals.value = previousGoals
            configs.value = previousConfigs
            settings.value = previousSettings
            throw error
        }
    }

    var failNextUpsert = false
    var failNextConfigUpsert = false
    var failNextGoalInsert = false

    val storedGoals: Map<Long, DailyWaterGoalEntity>
        get() = goals.value

    val storedConfigs: Map<Long, ProgressionConfigEntity>
        get() = configs.value

    override fun observeEffectiveGoal(epochDay: Long): Flow<DailyWaterGoalEntity?> =
        goals.map { stored -> stored.effectiveOn(epochDay) }

    override fun observeGoalHistoryThrough(epochDay: Long): Flow<List<DailyWaterGoalEntity>> =
        goals.map { stored ->
            stored.values
                .filter { it.effectiveDateEpochDay <= epochDay }
                .sortedBy { it.effectiveDateEpochDay }
        }

    override fun observeHistoricalGoals(firstDay: Long, lastDay: Long): Flow<List<DailyWaterGoalEntity>> =
        goals.map { stored ->
            val start = stored.effectiveOn(firstDay)?.effectiveDateEpochDay ?: firstDay
            stored.values.filter { it.effectiveDateEpochDay in start..lastDay }
                .sortedBy { it.effectiveDateEpochDay }
        }

    override fun observeHistoricalConfigs(firstDay: Long, lastDay: Long): Flow<List<ProgressionConfigEntity>> =
        configs.map { stored ->
            val start = stored.effectiveOn(firstDay)?.effectiveFromEpochDay ?: firstDay
            stored.values.filter { it.effectiveFromEpochDay in start..lastDay }
                .sortedBy { it.effectiveFromEpochDay }
        }

    override suspend fun getEffectiveGoal(epochDay: Long): DailyWaterGoalEntity? =
        goals.value.effectiveOn(epochDay)

    override suspend fun getNextGoalAfter(epochDay: Long): DailyWaterGoalEntity? =
        goals.value.values
            .filter { it.effectiveDateEpochDay > epochDay }
            .minByOrNull { it.effectiveDateEpochDay }

    override suspend fun getEarliestGoal(): DailyWaterGoalEntity? =
        goals.value.values.minByOrNull { it.effectiveDateEpochDay }

    override suspend fun getLatestGoalDay(): Long? = goals.value.keys.maxOrNull()

    override suspend fun getEffectiveConfig(epochDay: Long): ProgressionConfigEntity? =
        configs.value.effectiveOn(epochDay)

    override fun observeEffectiveConfig(epochDay: Long): Flow<ProgressionConfigEntity?> =
        configs.map { stored -> stored.effectiveOn(epochDay) }

    override suspend fun getConfigsUpTo(epochDay: Long): List<ProgressionConfigEntity> =
        configs.value.values
            .filter { it.effectiveFromEpochDay <= epochDay }
            .sortedBy { it.effectiveFromEpochDay }

    override suspend fun getNextConfigAfter(epochDay: Long): ProgressionConfigEntity? =
        configs.value.values
            .filter { it.effectiveFromEpochDay > epochDay }
            .minByOrNull { it.effectiveFromEpochDay }

    override suspend fun upsert(goal: DailyWaterGoalEntity) {
        if (failNextUpsert) {
            failNextUpsert = false
            throw IllegalStateException("Simulated goal storage failure")
        }
        goals.update { stored -> stored + (goal.effectiveDateEpochDay to goal) }
    }

    override suspend fun insertGoalIfAbsent(goal: DailyWaterGoalEntity) {
        if (failNextGoalInsert) {
            failNextGoalInsert = false
            throw IllegalStateException("Simulated goal insert failure")
        }
        goals.update { stored ->
            if (stored.containsKey(goal.effectiveDateEpochDay)) stored
            else stored + (goal.effectiveDateEpochDay to goal)
        }
    }

    override suspend fun upsertConfig(config: ProgressionConfigEntity) {
        if (failNextConfigUpsert) {
            failNextConfigUpsert = false
            throw IllegalStateException("Simulated progression storage failure")
        }
        configs.update { stored ->
            stored + (config.effectiveFromEpochDay to config)
        }
    }

    override suspend fun deleteGoalsFrom(epochDay: Long) {
        goals.update { stored -> stored.filterKeys { it < epochDay } }
    }

    override suspend fun deleteConfigsFrom(epochDay: Long) {
        configs.update { stored -> stored.filterKeys { it < epochDay } }
    }

    private fun Map<Long, DailyWaterGoalEntity>.effectiveOn(
        epochDay: Long,
    ): DailyWaterGoalEntity? = values
        .filter { it.effectiveDateEpochDay <= epochDay }
        .maxByOrNull { it.effectiveDateEpochDay }

    private fun Map<Long, ProgressionConfigEntity>.effectiveOn(
        epochDay: Long,
    ): ProgressionConfigEntity? = values
        .filter { it.effectiveFromEpochDay <= epochDay }
        .maxByOrNull { it.effectiveFromEpochDay }
}
