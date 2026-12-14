package com.example.daybalance.data.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.os.Looper
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.MainActivity
import com.example.daybalance.data.local.AppDatabase
import com.example.daybalance.data.preferences.AppSettingsStore
import com.example.daybalance.data.preferences.WeightReminderState
import com.example.daybalance.data.repository.WeightRepository
import com.example.daybalance.domain.weight.WeightReminderSettings
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.rules.TemporaryFolder
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WeightReminderSchedulerTest {
    @get:Rule val folder = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val database = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
    private val weights = WeightRepository(database.weightEntryDao())
    private val file by lazy { folder.root.resolve("test.preferences_pb") }
    private var storeJob = SupervisorJob()
    private lateinit var preferences: DataStore<Preferences>
    private val store get() = AppSettingsStore(database.dailyWaterGoalDao(), preferences)
    private val alarmManager = app.getSystemService(AlarmManager::class.java)
    private val alarms = shadowOf(alarmManager)
    private val notificationManager = app.getSystemService(NotificationManager::class.java)
    private val notifications = shadowOf(notificationManager)
    private var now = ZonedDateTime.parse("2026-12-07T08:00Z")
    private lateinit var scheduler: WeightReminderScheduler
    private val enabled = WeightReminderSettings(enabled = true)

    @Before
    fun openStore() {
        preferences = createStore()
        scheduler = newScheduler()
    }

    @After
    fun closeStore() = runBlocking {
        scheduler.update(scheduler.readSettings().copy(enabled = false))
        storeJob.cancelAndJoin()
        database.close()
    }

    @Test
    fun enablingChangingDisablingAndReenablingKeepsAtMostOneAlarm() = runBlocking {
        grantPermission()
        assertEquals(WeightReminderSettings(), scheduler.readSettings())
        scheduler.restore()
        assertTrue(alarms.scheduledAlarms.isEmpty())
        assertTrue(scheduler.update(enabled))
        assertAlarm("2026-12-07T09:00Z")
        val friday = enabled.copy(day = DayOfWeek.FRIDAY)
        scheduler.update(friday)
        assertAlarm("2026-12-11T09:00Z")
        val evening = friday.copy(time = LocalTime.of(19, 30))
        scheduler.update(evening)
        assertAlarm("2026-12-11T19:30Z")
        scheduler.restore()
        assertAlarm("2026-12-11T19:30Z")
        scheduler.update(evening.copy(enabled = false))
        assertTrue(alarms.scheduledAlarms.isEmpty())
        assertNull(store.readWeightReminder().pending)
        scheduler.update(evening)
        assertAlarm("2026-12-11T19:30Z")
    }

    @Test
    fun missingMeasurementPostsOnceAndSchedulesNextWeek() = runBlocking {
        grantPermission()
        scheduler.update(enabled)
        now = now.plusHours(1).plusMinutes(14)
        scheduler.onAlarm()
        assertEquals(1, notifications.size())
        val notification = notifications.getNotification(WeightReminderScheduler.NOTIFICATION_ID)
        assertEquals("Пора записать вес", notification.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Не забудьте внести сегодняшнее измерение в DayBalance", notification.extras.getString(Notification.EXTRA_TEXT))
        assertEquals(MainActivity::class.java.name, shadowOf(notification.contentIntent).savedIntent.component?.className)
        assertTrue(shadowOf(notification.actions.single().actionIntent).savedIntent.getBooleanExtra(
            WeightReminderScheduler.EXTRA_OPEN_WEIGHT, false,
        ))
        assertAlarm("2026-12-14T09:00Z")
        notificationManager.cancelAll()
        newScheduler().onAlarm()
        assertEquals(0, notifications.size())
        assertAlarm("2026-12-14T09:00Z")
        assertNull(weights.observeEntry(now.toLocalDate()).first())
    }

    @Test
    fun alreadyRecordedWeightSkipsTheNotification() = runBlocking {
        grantPermission()
        scheduler.update(enabled)
        weights.save(now.toLocalDate(), 75_000, now.toInstant())
        now = now.plusHours(1)
        scheduler.onAlarm()
        assertEquals(0, notifications.size())
        assertAlarm("2026-12-14T09:00Z")
    }

    @Test
    fun todaysMeasurementDismissesThePostedNotification() = runBlocking {
        grantPermission()
        scheduler.update(enabled)
        now = now.plusHours(1)
        scheduler.onAlarm()
        weights.save(now.toLocalDate().minusDays(1), 75_500, now.toInstant())
        assertEquals(1, notifications.size())
        weights.save(now.toLocalDate(), 75_000, now.toInstant())
        await { notifications.size() == 0 }
        assertAlarm("2026-12-14T09:00Z")
    }

    @Test
    fun disablingAlsoDismissesAnAlreadyPostedNotification() = runBlocking {
        grantPermission()
        scheduler.update(enabled)
        now = now.plusHours(1)
        scheduler.onAlarm()
        assertEquals(1, notifications.size())
        scheduler.update(enabled.copy(enabled = false))
        assertEquals(0, notifications.size())
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test
    fun lateAlarmFromYesterdayIsSkipped() = runBlocking {
        grantPermission()
        scheduler.update(enabled)
        now = now.plusDays(1)
        scheduler.onAlarm()
        assertEquals(0, notifications.size())
        assertAlarm("2026-12-14T09:00Z")
    }

    @Test
    fun recreatingSchedulerRecoversSavedSettingsAndAnOverdueAlarmOnTheSameDay() = runBlocking {
        grantPermission()
        val selected = enabled.copy(time = LocalTime.of(15, 30))
        scheduler.update(selected)
        alarmManager.cancelAll()
        now = now.plusHours(8)
        storeJob.cancelAndJoin()
        storeJob = SupervisorJob()
        preferences = createStore()
        scheduler = newScheduler()
        assertEquals(selected, scheduler.readSettings())
        scheduler.restore()
        assertAlarm("2026-12-07T15:30Z")
        scheduler.onAlarm()
        assertEquals(1, notifications.size())
        assertAlarm("2026-12-14T15:30Z")
    }

    @Test
    fun bootBroadcastRearmsTheSavedSchedule() = runBlocking {
        grantPermission()
        val sharedStore = AppSettingsStore.getInstance(app)
        sharedStore.saveWeightReminder(WeightReminderState(WeightReminderSettings(), null, null))
        val actualScheduler = WeightReminderScheduler.getInstance(app)
        val local = ZonedDateTime.now()
        actualScheduler.update(enabled.copy(day = local.dayOfWeek.plus(2)))
        val expected = sharedStore.readWeightReminder().pending
        assertNotNull(expected)
        alarmManager.cancelAll()
        app.sendBroadcast(Intent(Intent.ACTION_BOOT_COMPLETED))
        await { alarms.scheduledAlarms.size == 1 }
        assertAlarm(checkNotNull(expected).toString())
    }

    @Test
    fun clockAndTimeZoneChangesRecalculateFromLocalTime() = runBlocking {
        grantPermission()
        scheduler.update(enabled)
        now = now.withZoneSameInstant(ZoneId.of("Europe/Moscow"))
        scheduler.restore(recalculate = true)
        assertAlarm("2026-12-14T09:00+03:00[Europe/Moscow]")
        now = now.minusHours(3)
        scheduler.restore(recalculate = true)
        assertAlarm("2026-12-07T09:00+03:00[Europe/Moscow]")
    }

    @Test
    fun denyingAndThenGrantingPermissionAllowsAnExplicitEnable() = runBlocking {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertEquals(ReminderAccess.PERMISSION_REQUIRED, scheduler.access())
        assertTrue(scheduler.claimPermissionRequest())
        assertFalse(newScheduler().claimPermissionRequest())
        assertFalse(scheduler.update(enabled))
        assertFalse(scheduler.readSettings().enabled)
        assertTrue(alarms.scheduledAlarms.isEmpty())
        grantPermission()
        assertTrue(scheduler.update(enabled))
        assertAlarm("2026-12-07T09:00Z")
    }

    @Test
    fun systemBlockingPausesAndRestoringAccessRecoversExistingSchedule() = runBlocking {
        grantPermission()
        scheduler.update(enabled)
        notifications.setNotificationsEnabled(false)
        assertEquals(ReminderAccess.BLOCKED, scheduler.access())
        now = now.plusHours(1)
        scheduler.onAlarm()
        assertEquals(0, notifications.size())
        assertTrue(alarms.scheduledAlarms.isEmpty())
        assertTrue(scheduler.readSettings().enabled)
        notifications.setNotificationsEnabled(true)
        now = now.plusMinutes(10)
        scheduler.restore()
        assertAlarm("2026-12-14T09:00Z")
    }

    private fun createStore() = PreferenceDataStoreFactory.create(
        scope = CoroutineScope(Dispatchers.IO + storeJob),
        produceFile = { file },
    )

    private fun newScheduler() = WeightReminderScheduler(app, store, weights) { now }
    private fun grantPermission() = shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    private fun assertAlarm(expected: String) {
        val alarm = alarms.scheduledAlarms.single()
        assertEquals(ZonedDateTime.parse(expected).toInstant().toEpochMilli(), alarm.triggerAtMs)
    }

    private suspend fun await(condition: () -> Boolean) {
        withTimeout(5_000) {
            while (!condition()) {
                shadowOf(Looper.getMainLooper()).idle()
                delay(10)
            }
        }
    }
}
