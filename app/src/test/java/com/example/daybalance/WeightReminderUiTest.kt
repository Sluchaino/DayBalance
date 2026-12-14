package com.example.daybalance

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.inspector.WindowInspector
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.preferences.AppSettingsStore
import com.example.daybalance.data.reminders.WeightReminderScheduler
import java.io.File
import java.time.DayOfWeek
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-rUS-w320dp-h568dp-notnight-xhdpi")
class WeightReminderUiTest {
    @get:Rule(order = 0)
    val completedSetup = TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                val context = ApplicationProvider.getApplicationContext<Context>()
                resetAppData(context)
                runBlocking { WeightReminderScheduler.getInstance(context).restore() }
                base.evaluate()
            }
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private val store get() = AppSettingsStore.getInstance(compose.activity)

    @Test
    @Suppress("DEPRECATION")
    fun lightSettingsExplainDeniedPermissionAndKeepReminderOff() {
        shadowOf(compose.activity.application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        openSettings()
        compose.onNodeWithTag("weight_reminder_warning").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Открыть настройки уведомлений").performScrollTo().assertIsDisplayed()
        screenshot("weight-reminder-permission-light")
        val toggle = compose.onNodeWithTag("weight_reminder_switch")
        toggle.performScrollTo().assertIsOff().performClick()
        compose.waitUntil(5_000) { shadowOf(compose.activity).lastRequestedPermission != null }
        val request = shadowOf(compose.activity).lastRequestedPermission
        compose.runOnIdle {
            compose.activity.onRequestPermissionsResult(
                request.requestCode, arrayOf(Manifest.permission.POST_NOTIFICATIONS), intArrayOf(-1),
            )
        }
        toggle.assertIsOff()
        compose.onNodeWithTag("weight_reminder_warning").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h568dp-night-xhdpi")
    fun darkSettingsEditDayAndValidateTwentyFourHourTime() {
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        openSettings()
        val toggle = compose.onNodeWithTag("weight_reminder_switch")
        toggle.performScrollTo().performClick()
        compose.waitUntil(5_000) { runBlocking { store.readWeightReminder().settings.enabled } }
        toggle.assertIsOn()
        compose.onNodeWithTag("weight_reminder_day").performScrollTo().performClick()
        compose.onNodeWithText("Пятница").performClick()
        compose.waitUntil(5_000) { runBlocking { store.readWeightReminder().settings.day == DayOfWeek.FRIDAY } }
        compose.onNodeWithTag("weight_reminder_time").performScrollTo().performClick()
        val hours = compose.onNodeWithTag("weight_reminder_hours_input")
        val minutes = compose.onNodeWithTag("weight_reminder_minutes_input")
        hours.assertIsDisplayed().performTextReplacement("24")
        compose.onNodeWithText("Сохранить").assertIsNotEnabled()
        hours.performTextReplacement("18")
        minutes.performTextReplacement("45")
        screenshot("weight-reminder-time-dark", dialog = true)
        compose.onNodeWithText("Сохранить").performClick()
        compose.waitUntil(5_000) { runBlocking { store.readWeightReminder().settings.time == LocalTime.of(18, 45) } }
        compose.onNodeWithText("18:45").assertIsDisplayed()
        screenshot("weight-reminder-settings-dark")
        toggle.performScrollTo().performClick()
        compose.waitUntil(5_000) { runBlocking { !store.readWeightReminder().settings.enabled } }
        toggle.assertIsOff()
    }

    @Test
    fun systemNotificationSwitchShowsBlockedStateAndOpensAndroidSettings() {
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val notifications = compose.activity.getSystemService(NotificationManager::class.java)
        shadowOf(notifications).setNotificationsEnabled(false)
        openSettings()
        compose.onNodeWithText("Уведомления о взвешивании отключены в настройках Android.")
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Открыть настройки уведомлений").performScrollTo().performClick()
        assertEquals(
            android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS,
            shadowOf(compose.activity).nextStartedActivity.action,
        )
    }

    @Test
    fun notificationOpensTodayAndItsActionOpensTheExistingWeightForm() {
        waitForToday()
        val history = compose.onNodeWithTag("bottom_tab_history")
        history.performClick()
        sendNotificationIntent(quickEntry = false)
        compose.onNodeWithContentDescription("Открыть настройки").assertIsDisplayed()
        compose.onNodeWithTag("weight_input").assertDoesNotExist()
        history.performClick()
        sendNotificationIntent(quickEntry = true)
        compose.waitUntil(5_000) { compose.onNodeWithTag("weight_input").isDisplayed() }
    }

    private fun sendNotificationIntent(quickEntry: Boolean) {
        compose.runOnIdle {
            val activity = compose.activity
            val intent = Intent(activity, MainActivity::class.java)
                .putExtra(WeightReminderScheduler.EXTRA_OPEN_WEIGHT, quickEntry)
            InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(activity, intent)
        }
    }

    private fun openSettings() {
        waitForToday()
        compose.onNodeWithContentDescription("Открыть настройки").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasTestTag("weight_reminder_switch") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForToday() {
        compose.waitUntil(5_000) {
            compose.onNodeWithContentDescription("Открыть настройки").isDisplayed()
        }
    }

    private fun screenshot(name: String, dialog: Boolean = false) {
        val path = System.getenv("DAYBALANCE_WEIGHT_REMINDER_SCREENSHOTS") ?: return
        val directory = File(path).apply { mkdirs() }
        val bitmap = compose.runOnIdle {
            val activityView = compose.activity.window.decorView
            val view = if (dialog) {
                WindowInspector.getGlobalWindowViews().single { it !== activityView && it.isShown }
            } else activityView
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        }
        File(directory, "$name.png").outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        bitmap.recycle()
    }
}
