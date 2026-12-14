package com.example.daybalance.data.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.daybalance.MainActivity
import com.example.daybalance.R
import com.example.daybalance.data.local.AppDatabase
import com.example.daybalance.data.preferences.AppSettingsStore
import com.example.daybalance.data.preferences.WeightReminderState
import com.example.daybalance.data.repository.WeightRepository
import com.example.daybalance.domain.weight.WeightReminderSettings
import com.example.daybalance.domain.weight.nextOccurrence
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

internal enum class ReminderAccess { ALLOWED, PERMISSION_REQUIRED, BLOCKED }

internal class WeightReminderScheduler(
    private val app: Context,
    private val settingsStore: AppSettingsStore,
    private val weights: WeightRepository,
    private val now: () -> ZonedDateTime = ZonedDateTime::now,
) {
    private val alarms = app.getSystemService(AlarmManager::class.java)
    private val notifications = app.getSystemService(NotificationManager::class.java)
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var measurementObserver: Job? = null

    fun access(): ReminderAccess {
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, app.getString(R.string.weight_reminder_title), NotificationManager.IMPORTANCE_DEFAULT),
        )
        return when {
            notifications.getNotificationChannel(CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE ->
                ReminderAccess.BLOCKED
            Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED -> ReminderAccess.PERMISSION_REQUIRED
            !notifications.areNotificationsEnabled() -> ReminderAccess.BLOCKED
            else -> ReminderAccess.ALLOWED
        }
    }

    suspend fun readSettings() = settingsStore.readWeightReminder().settings

    suspend fun claimPermissionRequest() = settingsStore.claimWeightReminderPermissionRequest()

    suspend fun update(settings: WeightReminderSettings): Boolean = lock.withLock {
        val previous = settingsStore.readWeightReminder()
        if (previous.settings == settings) {
            restoreLocked(previous, now(), recalculate = false)
            return@withLock true
        }
        val allowed = access() == ReminderAccess.ALLOWED
        if (settings.enabled && !previous.settings.enabled && !allowed) return@withLock false
        val pending = if (settings.enabled && allowed) settings.nextOccurrence(now(), previous.handledDate) else null
        commit(previous, previous.copy(settings = settings, pending = pending))
        if (!settings.enabled || !allowed) dismissNotification()
        true
    }

    suspend fun restore(recalculate: Boolean = false) = lock.withLock {
        val state = settingsStore.readWeightReminder()
        restoreLocked(state, now(), recalculate)
    }

    suspend fun onAlarm() = lock.withLock {
        val state = settingsStore.readWeightReminder()
        val current = now()
        val today = current.toLocalDate()
        val pending = state.pending
        if (!state.settings.enabled || access() != ReminderAccess.ALLOWED ||
            pending == null || pending.zone != current.zone || pending.toLocalDate() != today ||
            pending.isAfter(current) || state.handledDate == today
        ) {
            restoreLocked(state, current, recalculate = false)
            return@withLock
        }

        // Claim this date and arm the next week before consulting Room or posting.
        val next = state.settings.nextOccurrence(current, handledDate = today)
        commit(state, state.copy(pending = next, handledDate = today))
        if (weights.observeEntry(today).first() == null &&
            now().toLocalDate() == today && access() == ReminderAccess.ALLOWED
        ) {
            postNotification(today)
            watchMeasurement(today)
        }
    }

    private suspend fun restoreLocked(state: WeightReminderState, current: ZonedDateTime, recalculate: Boolean) {
        if (!state.settings.enabled || access() != ReminderAccess.ALLOWED) {
            commit(state, state.copy(pending = null))
            dismissNotification()
            return
        }
        val today = current.toLocalDate()
        val dueToday = state.pending?.takeIf {
            !recalculate && it.zone == current.zone && it.toLocalDate() == today &&
                !it.isAfter(current) && today != state.handledDate
        }
        val pending = dueToday ?: state.settings.nextOccurrence(current, state.handledDate)
        commit(state, state.copy(pending = pending))
        if (state.handledDate == today && notifications.activeNotifications.any { it.id == NOTIFICATION_ID }) {
            watchMeasurement(today)
        } else {
            dismissNotification()
        }
    }

    private suspend fun commit(previous: WeightReminderState, next: WeightReminderState) {
        setAlarm(next.pending)
        if (next == previous) return
        try {
            settingsStore.saveWeightReminder(next)
        } catch (failure: Exception) {
            try {
                setAlarm(previous.pending)
            } catch (rollback: Exception) {
                failure.addSuppressed(rollback)
            }
            throw failure
        }
    }

    private fun setAlarm(occurrence: ZonedDateTime?) {
        val intent = Intent(app, WeightReminderReceiver::class.java).setAction(WeightReminderReceiver.ACTION_ALARM)
        val flags = PendingIntent.FLAG_IMMUTABLE
        if (occurrence == null) {
            PendingIntent.getBroadcast(app, 0, intent, flags or PendingIntent.FLAG_NO_CREATE)?.let {
                alarms.cancel(it)
                it.cancel()
            }
        } else {
            val operation = PendingIntent.getBroadcast(app, 0, intent, flags)
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, occurrence.toInstant().toEpochMilli(), operation)
        }
    }

    private fun postNotification(date: LocalDate) {
        val current = now()
        val expiry = date.plusDays(1).atStartOfDay(current.zone)
        val timeout = Duration.between(current, expiry).toMillis()
        if (timeout <= 0) return
        notifications.notify(
            NOTIFICATION_ID,
            Notification.Builder(app, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(app.getText(R.string.weight_reminder_notification_title))
                .setContentText(app.getText(R.string.weight_reminder_notification_text))
                .setStyle(Notification.BigTextStyle().bigText(app.getText(R.string.weight_reminder_notification_text)))
                .setContentIntent(todayIntent(quickEntry = false))
                .addAction(Notification.Action.Builder(
                    null, app.getText(R.string.weight_reminder_record), todayIntent(quickEntry = true),
                ).build())
                .setAutoCancel(true)
                .setTimeoutAfter(timeout)
                .build(),
        )
    }

    private fun todayIntent(quickEntry: Boolean): PendingIntent {
        val intent = Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_OPEN_WEIGHT, quickEntry)
        return PendingIntent.getActivity(app, if (quickEntry) 1 else 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    private fun watchMeasurement(date: LocalDate) {
        measurementObserver?.cancel()
        measurementObserver = scope.launch {
            try {
                val current = now()
                val untilTomorrow = Duration.between(current, date.plusDays(1).atStartOfDay(current.zone)).toMillis()
                val entry = withTimeoutOrNull(untilTomorrow) {
                    weights.observeEntry(date).first { it != null }
                }
                if (entry != null) lock.withLock {
                    if (settingsStore.readWeightReminder().handledDate == date) notifications.cancel(NOTIFICATION_ID)
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                Log.w(TAG, "Could not observe the measurement for the posted reminder", failure)
            }
        }
    }

    private fun dismissNotification() {
        measurementObserver?.cancel()
        measurementObserver = null
        notifications.cancel(NOTIFICATION_ID)
    }

    companion object {
        internal const val TAG = "WeightReminder"
        internal const val CHANNEL_ID = "weight_reminders"
        internal const val NOTIFICATION_ID = 210
        internal const val EXTRA_OPEN_WEIGHT = "com.example.daybalance.OPEN_WEIGHT_ENTRY"

        @Volatile private var instance: WeightReminderScheduler? = null

        fun getInstance(context: Context): WeightReminderScheduler = instance ?: synchronized(this) {
            instance ?: context.applicationContext.let { app ->
                WeightReminderScheduler(
                    app,
                    AppSettingsStore.getInstance(app),
                    WeightRepository(AppDatabase.getInstance(app).weightEntryDao()),
                ).also { instance = it }
            }
        }
    }
}
