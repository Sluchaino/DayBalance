package com.example.daybalance

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.local.AppDatabase
import com.example.daybalance.data.preferences.AppSettingsStore
import com.example.daybalance.data.reminders.WeightReminderReceiver
import com.example.daybalance.data.reminders.WeightReminderScheduler
import com.example.daybalance.data.repository.WeightRepository
import com.example.daybalance.domain.water.WaterTrackingMode
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
@Config(sdk = [34], qualifiers = "w360dp-h800dp-night-xxhdpi")
class OnboardingUiTest {
    /**
     * A fresh installation must exist before MainActivity is launched, so this
     * rule runs outside the activity rule.
     */
    @get:Rule(order = 0)
    val freshInstall: TestRule = TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                val context = ApplicationProvider.getApplicationContext<Context>()
                resetAppData(context, completeOnboarding = false)
                runBlocking { WeightReminderScheduler.getInstance(context).restore() }
                base.evaluate()
            }
        }
    }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val db get() = AppDatabase.getInstance(context)
    private val store get() = AppSettingsStore.getInstance(context)
    private val weights get() = WeightRepository(db.weightEntryDao())

    @Test
    fun freshUserSeesInitialSetupWithTwoChoices() {
        waitForOnboarding()

        composeRule.onNodeWithText(QUESTION).assertIsDisplayed()
        composeRule.onNodeWithText("Указать количество").assertIsDisplayed()
        composeRule.onNodeWithText("Не знаю").assertIsDisplayed()
        composeRule.onNodeWithTag("bottom_navigation").assertDoesNotExist()
    }

    @Test
    @Suppress("DEPRECATION")
    fun entering750AndSkippingBothOffersKeepsGoalAndDoesNotRepeatSetup() {
        waitForOnboarding()
        enterGoal("750")
        skipBothOffers()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("0 / 750 мл").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("bottom_navigation").assertExists()
        assertEquals(750L, storedGoalMl())
        assertTrue(measurements().isEmpty())
        assertReminderOff()
        assertNull(shadowOf(composeRule.activity).lastRequestedPermission)

        composeRule.activityRule.scenario.recreate()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("0 / 750 мл").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(QUESTION).assertDoesNotExist()
        composeRule.onNodeWithTag("onboarding_screen").assertDoesNotExist()
    }

    @Test
    fun goalEqualToMaximumSavesWithoutConfirmation() {
        waitForOnboarding()
        enterGoal("2000")
        skipBothOffers()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("0 / 2000 мл").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("initial_maximum_dialog").assertDoesNotExist()
        assertEquals(2_000L, storedMaximum())
    }

    @Test
    fun aboveMaximumRequiresConsentAndTheConfirmedMaximumSurvivesRecreation() {
        waitForOnboarding()
        enterGoal("2400")
        composeRule.onNodeWithTag("initial_maximum_dialog").assertIsDisplayed()
        assertNull(storedGoalMl())
        assertNull(storedMaximum())

        composeRule.onNodeWithTag("edit_initial_goal").performClick()
        composeRule.onNodeWithTag("onboarding_goal_input").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_save").performClick()
        composeRule.onNodeWithTag("cancel_initial_maximum").performClick()
        assertNull(storedGoalMl())
        assertNull(storedMaximum())

        composeRule.onNodeWithTag("onboarding_save").performClick()
        composeRule.onNodeWithTag("increase_initial_maximum").performClick()
        skipBothOffers()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("0 / 2400 мл").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.activityRule.scenario.recreate()
        assertEquals(2_400L, storedGoalMl())
        assertEquals(2_400L, storedMaximum())
        composeRule.onNodeWithTag("onboarding_screen").assertDoesNotExist()
    }

    @Test
    fun invalidValuesAreRejectedAndDoNotCompleteSetup() {
        waitForOnboarding()
        composeRule.onNodeWithTag("onboarding_enter_amount").performClick()

        val invalidValues = listOf("", "0", "-50", "750.5", "вода", "2147483648")
        invalidValues.forEach { value ->
            composeRule.onNodeWithTag("onboarding_goal_input").performTextClearance()
            if (value.isNotEmpty()) {
                composeRule.onNodeWithTag("onboarding_goal_input").performTextInput(value)
            }
            composeRule.onNodeWithTag("onboarding_save").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("onboarding_goal_error", useUnmergedTree = true)
                .assertExists()
            composeRule.onNodeWithTag("onboarding_screen").assertExists()
            composeRule.onNodeWithTag("bottom_navigation").assertDoesNotExist()
            assertNull(storedGoalMl())
        }
    }

    @Test
    fun unknownChoiceStartsObservationAndWaterCanBeRecorded() {
        waitForOnboarding()
        composeRule.onNodeWithTag("onboarding_unknown").performClick()
        skipBothOffers()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(OBSERVATION_MESSAGE).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Дневная цель не установлена.").assertExists()
        composeRule.onNodeWithTag("water_progress_percent").assertDoesNotExist()
        composeRule.onNodeWithTag("water_progress_bar").assertDoesNotExist()
        composeRule.onNodeWithTag("water_goal_hint").assertDoesNotExist()
        assertEquals(WaterTrackingMode.OBSERVATION, trackingMode())
        assertNull(storedGoalMl())

        composeRule.onNodeWithTag("water_quick_glass").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("350 мл").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(OBSERVATION_MESSAGE).assertExists()
        composeRule.onNodeWithTag("water_progress_percent").assertDoesNotExist()

        composeRule.activityRule.scenario.recreate()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("350 мл").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(QUESTION).assertDoesNotExist()
        composeRule.onNodeWithText(OBSERVATION_MESSAGE).assertExists()
        composeRule.onNodeWithTag("water_progress_percent").assertDoesNotExist()
        assertEquals(WaterTrackingMode.OBSERVATION, trackingMode())
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-notnight-xxhdpi")
    fun initialSetupWorksInLightTheme() {
        waitForOnboarding()
        composeRule.onNodeWithText(QUESTION).assertExists()

        enterGoal("1000")
        skipBothOffers()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("0 / 1000 мл").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("water_progress_percent").assertExists()
    }

    @Test
    fun savesInitialWeightAndSkipsReminder() {
        startObservation()
        val today = LocalDate.now()
        val beforeSave = Instant.now().truncatedTo(ChronoUnit.MILLIS)
        enterWeight("78,2")
        confirmWeight()
        clickEnabled("onboarding_reminder_skip")
        waitForMain()

        val saved = measurements().single()
        assertEquals(78_200, saved.weightGrams)
        assertEquals(today, saved.measurementDate)
        assertTrue(saved.occurredAt >= beforeSave)
        assertTrue(saved.occurredAt <= Instant.now())
        assertReminderOff()
    }

    @Test
    fun skipsWeightAndSchedulesOneReminderWithSelectedDayAndTime() {
        startObservation()
        shadowOf(composeRule.activity.application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        clickEnabled("onboarding_weight_skip")
        configureReminder()
        clickEnabled("weight_reminder_day")
        composeRule.onNodeWithText("Пятница").performClick()
        clickEnabled("weight_reminder_time")
        composeRule.onNodeWithTag("weight_reminder_hours_input").performTextReplacement("18")
        composeRule.onNodeWithTag("weight_reminder_minutes_input").performTextReplacement("45")
        composeRule.onNodeWithText("Сохранить").performClick()
        clickEnabled("weight_reminder_switch")
        respondToPermission(granted = true)
        clickEnabled("onboarding_reminder_finish")
        waitForMain()

        val saved = runBlocking { store.readWeightReminder() }
        assertTrue(saved.settings.enabled)
        assertEquals(DayOfWeek.FRIDAY, saved.settings.day)
        assertEquals(LocalTime.of(18, 45), saved.settings.time)
        assertEquals(DayOfWeek.FRIDAY, saved.pending?.dayOfWeek)
        assertEquals(LocalTime.of(18, 45), saved.pending?.toLocalTime())
        assertNotNull(reminderOperation())
        assertTrue(measurements().isEmpty())
    }

    @Test
    @Config(qualifiers = "en-rUS-w320dp-h568dp-notnight-xhdpi")
    fun savesWeightAndEnablesOneReminderAcrossActivityRecreation() {
        startObservation()
        enterWeight("77,4")
        composeRule.activityRule.scenario.recreate()
        composeRule.onNodeWithTag("weight_input").assertTextContains("77,4")
        assertTrue(measurements().isEmpty())
        confirmWeight()
        configureReminder()
        enableReminder()
        waitUntilEnabled("onboarding_reminder_finish")
        val saved = measurements().single()
        val pending = runBlocking { store.readWeightReminder().pending }
        assertNotNull(pending)
        val operation = reminderOperation()
        assertNotNull(operation)

        composeRule.activityRule.scenario.recreate()
        clickEnabled("onboarding_reminder_finish")
        waitForMain()
        assertEquals(saved, measurements().single())
        assertEquals(pending, runBlocking { store.readWeightReminder().pending })
        assertEquals(operation, reminderOperation())
    }

    @Test
    @Suppress("DEPRECATION")
    fun denialLeavesReminderOffAndAllowsOnboardingToFinish() {
        startObservation()
        shadowOf(composeRule.activity.application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        clickEnabled("onboarding_weight_skip")
        configureReminder()
        assertNull(shadowOf(composeRule.activity).lastRequestedPermission)
        clickEnabled("weight_reminder_switch")
        respondToPermission(granted = false)
        composeRule.onNodeWithTag("weight_reminder_switch").assertIsOff()
        composeRule.onNodeWithTag("onboarding_reminder_finish").assertIsNotEnabled()
        clickEnabled("onboarding_reminder_skip")
        waitForMain()
        assertReminderOff()
    }

    @Test
    fun reopeningWeightFormDoesNotReplaceAnExistingMeasurement() {
        startObservation()
        runBlocking { weights.save(LocalDate.now(), 73_100, Instant.EPOCH) }
        val existing = measurements().single()
        enterWeight("77,5")
        confirmWeight()
        waitForText("За сегодня уже есть запись веса. Закройте форму, чтобы продолжить.")
        composeRule.onNodeWithText("Отмена").performClick()
        enterWeight("80")
        confirmWeight()
        waitForText("За сегодня уже есть запись веса. Закройте форму, чтобы продолжить.")
        assertEquals(existing, measurements().single())
        composeRule.onNodeWithText("Отмена").performClick()
        skipBothOffers()
        waitForMain()
    }

    @Test
    fun roomFailureKeepsWeightFormAndRetryAdvancesOnlyAfterSaving() {
        startObservation()
        runBlocking(Dispatchers.IO) {
            db.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER fail_initial_weight BEFORE INSERT ON weight_entries " +
                    "BEGIN SELECT RAISE(ABORT, 'test insert failure'); END",
            )
        }
        try {
            enterWeight("77,5")
            confirmWeight()
            waitForText("Не удалось сохранить вес. Попробуйте ещё раз.")
            composeRule.onNodeWithTag("weight_input").assertTextContains("77,5")
            composeRule.onNodeWithTag("onboarding_reminder_skip").assertDoesNotExist()
            composeRule.onNodeWithTag("bottom_navigation").assertDoesNotExist()
            assertTrue(measurements().isEmpty())
        } finally {
            runBlocking(Dispatchers.IO) {
                db.openHelper.writableDatabase.execSQL("DROP TRIGGER IF EXISTS fail_initial_weight")
            }
        }
        confirmWeight()
        clickEnabled("onboarding_reminder_skip")
        waitForMain()
        assertEquals(77_500, measurements().single().weightGrams)
    }

    private fun startObservation() {
        waitForOnboarding()
        composeRule.onNodeWithTag("onboarding_unknown").performClick()
    }

    private fun skipBothOffers() {
        waitForText("Хотите записать свой текущий вес?")
        clickEnabled("onboarding_weight_skip")
        waitForText("Хотите получать напоминание о взвешивании раз в неделю?")
        clickEnabled("onboarding_reminder_skip")
    }

    private fun enterWeight(value: String) {
        clickEnabled("onboarding_weight_add")
        composeRule.onNodeWithTag("weight_input").performTextReplacement(value)
    }

    private fun confirmWeight() {
        composeRule.onNodeWithTag("weight_dialog_confirm").performClick()
    }

    private fun configureReminder() {
        clickEnabled("onboarding_reminder_configure")
    }

    private fun enableReminder() {
        shadowOf(composeRule.activity.application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        clickEnabled("weight_reminder_switch")
    }

    @Suppress("DEPRECATION")
    private fun respondToPermission(granted: Boolean) {
        composeRule.waitUntil(5_000) { shadowOf(composeRule.activity).lastRequestedPermission != null }
        val request = shadowOf(composeRule.activity).lastRequestedPermission
        composeRule.runOnIdle {
            if (granted) {
                shadowOf(composeRule.activity.application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
            }
            val result = if (granted) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
            composeRule.activity.onRequestPermissionsResult(
                request.requestCode, arrayOf(Manifest.permission.POST_NOTIFICATIONS), intArrayOf(result),
            )
        }
    }

    private fun clickEnabled(tag: String) {
        waitUntilEnabled(tag)
        val node = composeRule.onNodeWithTag(tag)
        if (tag.startsWith("weight_reminder_") || tag == "onboarding_reminder_finish" ||
            tag == "onboarding_reminder_skip"
        ) {
            node.performScrollTo()
        }
        node.performClick()
    }

    private fun waitUntilEnabled(tag: String) {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(hasTestTag(tag) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForMain() {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("bottom_navigation").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("onboarding_screen").assertDoesNotExist()
    }

    private fun measurements() = runBlocking { weights.observeHistory().first() }

    private fun assertReminderOff() {
        val saved = runBlocking { store.readWeightReminder() }
        assertEquals(false, saved.settings.enabled)
        assertNull(saved.pending)
        assertNull(reminderOperation())
    }

    private fun reminderOperation(): PendingIntent? = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, WeightReminderReceiver::class.java).setAction(WeightReminderReceiver.ACTION_ALARM),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
    )

    private fun waitForOnboarding() = waitForText(QUESTION)

    private fun waitForText(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun enterGoal(value: String) {
        composeRule.onNodeWithTag("onboarding_enter_amount").performClick()
        composeRule.onNodeWithTag("onboarding_goal_input").performTextInput(value)
        composeRule.onNodeWithTag("onboarding_save").performClick()
    }

    private fun storedMaximum(): Long? = runBlocking {
        withContext(Dispatchers.IO) {
            AppDatabase.getInstance(ApplicationProvider.getApplicationContext())
                .dailyWaterGoalDao().getEffectiveConfig(LocalDate.now().toEpochDay())?.maxGoalMl
        }
    }

    private fun storedGoalMl(): Long? = runBlocking {
        withContext(Dispatchers.IO) {
            val today = LocalDate.now().toEpochDay()
            AppDatabase.getInstance(ApplicationProvider.getApplicationContext())
                .dailyWaterGoalDao()
                .getEffectiveGoal(today)
                ?.goalMl
        }
    }

    private fun trackingMode(): WaterTrackingMode? = runBlocking {
        AppSettingsStore.getInstance(ApplicationProvider.getApplicationContext())
            .waterTrackingMode
            .first()
    }

    private companion object {
        const val QUESTION = "Сколько обычной воды вы примерно выпиваете за день?"
        const val OBSERVATION_MESSAGE = "Режим наблюдения. Записывайте воду как обычно."
    }
}
