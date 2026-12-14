package com.example.daybalance.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.daybalance.data.local.AppDatabase
import com.example.daybalance.data.local.dao.DailyWaterGoalDao
import com.example.daybalance.data.local.entity.WaterSettingsEntity
import com.example.daybalance.domain.progression.ProgressionConfig
import com.example.daybalance.domain.time.AccountingDays
import com.example.daybalance.domain.time.DeviceClock
import com.example.daybalance.domain.time.DeviceTimeChanges
import com.example.daybalance.domain.water.DEFAULT_GLASS_VOLUME_ML
import com.example.daybalance.domain.water.DEFAULT_SIP_VOLUME_ML
import com.example.daybalance.domain.water.MAX_GLASS_VOLUME_ML
import com.example.daybalance.domain.water.MAX_SIP_VOLUME_ML
import com.example.daybalance.domain.water.MIN_GLASS_VOLUME_ML
import com.example.daybalance.domain.water.MIN_SIP_VOLUME_ML
import com.example.daybalance.domain.water.DailyGoalChange
import com.example.daybalance.domain.water.WaterSettings
import com.example.daybalance.domain.water.WaterTrackingMode
import com.example.daybalance.domain.weight.WeightReminderSettings
import java.time.DayOfWeek
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

internal val Context.appSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "app_settings",
)

private val GLASS_VOLUME_ML = intPreferencesKey("glass_volume_ml")
private val SIP_VOLUME_ML = intPreferencesKey("sip_volume_ml")
private val WATER_TRACKING_MODE = stringPreferencesKey("water_tracking_mode")
private val OBSERVATION_FIRST_DAY_EPOCH_DAY = longPreferencesKey("observation_first_day_epoch_day")
private val PENDING_WEIGHT_SETUP = stringPreferencesKey("pending_weight_setup")
private val REMINDER_ENABLED = booleanPreferencesKey("weight_reminder_enabled")
private val REMINDER_DAY = intPreferencesKey("weight_reminder_day")
private val REMINDER_MINUTE = intPreferencesKey("weight_reminder_minute")
private val REMINDER_PENDING = stringPreferencesKey("weight_reminder_pending")
private val REMINDER_HANDLED_DATE = longPreferencesKey("weight_reminder_handled_date")
private val REMINDER_PERMISSION_REQUESTED = booleanPreferencesKey("weight_reminder_permission_requested")

internal enum class PendingWeightSetup { WEIGHT, REMINDER }

internal data class WeightReminderState(
    val settings: WeightReminderSettings,
    val pending: ZonedDateTime?,
    val handledDate: LocalDate?,
)

internal data class AccountingDayState(
    val days: AccountingDays,
    val now: Instant,
    val zone: ZoneId,
) {
    val period = days.dayAt(now, zone)
    val range get() = period.range
}

class AppSettingsStore internal constructor(
    private val dao: DailyWaterGoalDao,
    private val preferences: DataStore<Preferences>,
    private val today: () -> LocalDate = LocalDate::now,
) {
    internal suspend fun currentAccountingDay(clock: Clock): AccountingDayState {
        val now = clock.instant()
        val zone = clock.zone
        return AccountingDayState(accountingDays(now, zone), now, zone)
    }

    internal suspend fun accountingDays(now: Instant, zone: ZoneId): AccountingDays {
        val saved = preferences.data.first().accountingDays()
        if (saved.reconcile(now, zone) == saved) return saved
        return preferences.edit { prefs ->
            val current = prefs.accountingDays()
            val reconciled = current.reconcile(now, zone)
            if (reconciled != current) prefs.saveAccountingDays(reconciled)
        }.accountingDays()
    }

    internal suspend fun saveDayStartTime(time: LocalTime, clock: Clock = DeviceClock) {
        require(time.second == 0 && time.nano == 0)
        preferences.edit { prefs ->
            prefs.saveAccountingDays(prefs.accountingDays().changeTime(clock.instant(), time, clock.zone))
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    internal fun observeAccountingDay(
        clock: Clock = DeviceClock,
        timeChanges: Flow<Unit> = DeviceTimeChanges.events,
    ): Flow<AccountingDayState> = combine(
        preferences.data.map { it.accountingDays() }.distinctUntilChanged(), timeChanges,
    ) { _, _ -> Unit }.flatMapLatest {
        flow {
            while (true) {
                val state = currentAccountingDay(clock)
                emit(state)
                delay((state.range.endMillisExclusive - clock.millis()).coerceAtLeast(1L))
            }
        }
    }

    // The singleton Room row is also the migration marker. An unreadable legacy
    // store leaves it absent so the next attempt can import the original values.
    private suspend fun initialize() {
        if (dao.getSettings() != null) return
        val legacy = preferences.data.first()
        dao.importSettings(
            legacy = WaterSettingsEntity(
                glassVolumeMl = legacy[GLASS_VOLUME_ML]
                    ?.takeIf { it in MIN_GLASS_VOLUME_ML..MAX_GLASS_VOLUME_ML }
                    ?: DEFAULT_GLASS_VOLUME_ML,
                sipVolumeMl = legacy[SIP_VOLUME_ML]
                    ?.takeIf { it in MIN_SIP_VOLUME_ML..MAX_SIP_VOLUME_ML }
                    ?: DEFAULT_SIP_VOLUME_ML,
                mode = legacy[WATER_TRACKING_MODE]?.takeIf { saved ->
                    WaterTrackingMode.entries.any { it.name == saved }
                },
                observationFirstDay = legacy[OBSERVATION_FIRST_DAY_EPOCH_DAY],
            ),
            tomorrow = today().plusDays(1).toEpochDay(),
        )
    }

    private val settings: Flow<WaterSettingsEntity> = flow {
        initialize()
        emitAll(dao.observeSettings().filterNotNull())
    }

    val waterSettings: Flow<WaterSettings> = settings.map {
        WaterSettings(it.glassVolumeMl, it.sipVolumeMl)
    }.distinctUntilChanged()

    val waterTrackingMode: Flow<WaterTrackingMode?> = settings.map {
        it.mode?.let(WaterTrackingMode::valueOf)
    }.distinctUntilChanged()

    val observationFirstDayEpochDay: Flow<Long?> = settings.map {
        it.observationFirstDay
    }.distinctUntilChanged()

    internal suspend fun readPendingWeightSetup(): PendingWeightSetup? {
        val saved = preferences.data.first()[PENDING_WEIGHT_SETUP]
        return PendingWeightSetup.entries.firstOrNull { it.name == saved }
    }

    internal suspend fun savePendingWeightSetup(step: PendingWeightSetup?) {
        preferences.edit {
            if (step == null) it.remove(PENDING_WEIGHT_SETUP)
            else it[PENDING_WEIGHT_SETUP] = step.name
        }
    }

    internal suspend fun readWeightReminder(): WeightReminderState {
        val prefs = preferences.data.first()
        val defaults = WeightReminderSettings()
        return WeightReminderState(
            settings = WeightReminderSettings(
                enabled = prefs[REMINDER_ENABLED] ?: defaults.enabled,
                day = prefs[REMINDER_DAY]?.takeIf { it in 1..7 }?.let(DayOfWeek::of) ?: defaults.day,
                time = prefs[REMINDER_MINUTE]?.takeIf { it in 0 until 1440 }
                    ?.let { LocalTime.of(it / 60, it % 60) } ?: defaults.time,
            ),
            pending = prefs[REMINDER_PENDING]?.let(ZonedDateTime::parse),
            handledDate = prefs[REMINDER_HANDLED_DATE]?.let(LocalDate::ofEpochDay),
        )
    }

    internal suspend fun saveWeightReminder(state: WeightReminderState) {
        preferences.edit { prefs ->
            prefs[REMINDER_ENABLED] = state.settings.enabled
            prefs[REMINDER_DAY] = state.settings.day.value
            prefs[REMINDER_MINUTE] = state.settings.time.hour * 60 + state.settings.time.minute
            if (state.pending == null) prefs.remove(REMINDER_PENDING)
            else prefs[REMINDER_PENDING] = state.pending.toString()
            if (state.handledDate == null) prefs.remove(REMINDER_HANDLED_DATE)
            else prefs[REMINDER_HANDLED_DATE] = state.handledDate.toEpochDay()
        }
    }

    internal suspend fun claimWeightReminderPermissionRequest(): Boolean {
        var shouldRequest = false
        preferences.edit { prefs ->
            shouldRequest = prefs[REMINDER_PERMISSION_REQUESTED] != true
            prefs[REMINDER_PERMISSION_REQUESTED] = true
        }
        return shouldRequest
    }

    suspend fun saveWaterSettings(
        volumes: WaterSettings? = null,
        progression: ProgressionConfig? = null,
        initialGoal: Boolean = false,
    ): DailyGoalChange? {
        if (volumes != null) {
            require(volumes.glassVolumeMl in MIN_GLASS_VOLUME_ML..MAX_GLASS_VOLUME_ML)
            require(volumes.sipVolumeMl in MIN_SIP_VOLUME_ML..MAX_SIP_VOLUME_ML)
        }
        require(progression == null || progression.isValid())
        initialize()
        return dao.saveWaterSettings(volumes, progression, initialGoal)
    }

    suspend fun startObservation(firstDayEpochDay: Long) {
        initialize()
        dao.startObservation(firstDayEpochDay)
    }

    companion object {
        fun getInstance(context: Context): AppSettingsStore {
            val app = context.applicationContext
            return AppSettingsStore(AppDatabase.getInstance(app).dailyWaterGoalDao(), app.appSettingsDataStore)
        }
    }
}
