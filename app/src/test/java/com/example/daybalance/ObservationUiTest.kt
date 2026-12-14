package com.example.daybalance

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.local.AppDatabase
import com.example.daybalance.data.local.entity.WaterEntryEntity
import com.example.daybalance.data.local.entity.WaterSettingsEntity
import com.example.daybalance.data.preferences.AppSettingsStore
import com.example.daybalance.data.repository.WaterRepository
import com.example.daybalance.domain.model.WaterInputType
import com.example.daybalance.domain.water.WaterPortion
import com.example.daybalance.domain.water.WaterTrackingMode
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-night-xxhdpi")
class ObservationUiTest {
    /**
     * The application must start from a clean, non-observation state before
     * MainActivity is launched, so this rule runs outside the activity rule.
     */
    @get:Rule(order = 0)
    val freshInstall: TestRule = TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                resetAppData(ApplicationProvider.getApplicationContext())
                base.evaluate()
            }
        }
    }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun enoughDaysShowAverageAndTheOffer() {
        seedObservation(3 to 800, 2 to 1_000, 1 to 900)
        waitForObservationCard()

        composeRule.onNodeWithTag("observation_title")
            .assertTextEquals("Наблюдение за водой")
        composeRule.onNodeWithTag("observation_mode_message")
            .assertTextEquals("Режим наблюдения. Записывайте воду как обычно.")
        composeRule.onNodeWithTag("observation_day_count")
            .assertTextEquals("Завершённых дней с записями: 3")
        composeRule.onNodeWithTag("observation_average")
            .assertTextEquals("Среднее потребление: 900 мл в день")
        composeRule.onNodeWithTag("observation_offer").assertTextEquals(
            "Ваше среднее потребление — 900 мл в день. " +
                "Установить это значение как дневную цель?",
        )
        composeRule.onNodeWithTag("observation_accept").assertExists()
        composeRule.onNodeWithTag("observation_continue").assertExists()
        composeRule.onNodeWithTag("observation_not_enough").assertDoesNotExist()
    }

    @Test
    fun installedAverageBecomesTodaysGoalAndEndsObservation() {
        seedObservation(3 to 800, 2 to 1_000, 1 to 900)
        waitForObservationCard()

        composeRule.onNodeWithTag("observation_accept").performClick()

        waitForInstalledGoal(900)
        composeRule.onNodeWithText("Дневная цель не установлена.").assertDoesNotExist()
        assertEquals(900L, storedGoalMl())
        assertEquals(WaterTrackingMode.GOAL, trackingMode())
        assertNull(storedObservationFirstDay())
    }

    @Test
    fun insufficientDataOffersManualGoalThatAppliesToday() {
        seedObservation(2 to 800, 1 to 1_000)
        waitForObservationCard()

        composeRule.onNodeWithTag("observation_not_enough")
            .assertTextEquals("Пока недостаточно данных для расчёта")
        composeRule.onNodeWithTag("observation_average").assertDoesNotExist()
        composeRule.onNodeWithTag("observation_accept").assertDoesNotExist()

        composeRule.onNodeWithTag("observation_manual_goal").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("manual_goal_dialog").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("manual_goal_input").performTextInput("1200")
        composeRule.onNodeWithTag("manual_goal_save").performClick()

        waitForInstalledGoal(1200)
        assertEquals(1_200L, storedGoalMl())
        assertEquals(WaterTrackingMode.GOAL, trackingMode())
    }

    @Test
    fun invalidManualGoalKeepsTheDialogAndObservation() {
        seedObservation(2 to 800, 1 to 1_000)
        waitForObservationCard()

        composeRule.onNodeWithTag("observation_manual_goal").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("manual_goal_dialog").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("manual_goal_input").performTextInput("0")
        composeRule.onNodeWithTag("manual_goal_save").performClick()

        composeRule.onNodeWithTag("manual_goal_dialog").assertExists()
        composeRule.onNodeWithTag("manual_goal_error", useUnmergedTree = true)
            .assertExists()
        assertEquals(WaterTrackingMode.OBSERVATION, trackingMode())
        assertNull(storedGoalMl())
    }

    @Test
    fun continuingObservationHidesTheOfferAndAllowsShowingItAgain() {
        seedObservation(3 to 800, 2 to 1_000, 1 to 900)
        waitForObservationCard()

        composeRule.onNodeWithTag("observation_continue").performClick()

        composeRule.onNodeWithTag("observation_offer").assertDoesNotExist()
        composeRule.onNodeWithTag("observation_continues").assertTextEquals(
            "Наблюдение продолжается. Записывайте воду как обычно.",
        )
        composeRule.onNodeWithTag("observation_average")
            .assertTextEquals("Среднее потребление: 900 мл в день")
        assertEquals(WaterTrackingMode.OBSERVATION, trackingMode())

        composeRule.onNodeWithTag("observation_offer_again").performClick()

        composeRule.onNodeWithTag("observation_offer").assertExists()
        composeRule.onNodeWithTag("observation_continues").assertDoesNotExist()
    }

    @Test
    fun observationStateSurvivesActivityRecreation() {
        seedObservation(3 to 800, 2 to 1_000, 1 to 900)
        waitForObservationCard()

        composeRule.activityRule.scenario.recreate()

        waitForObservationCard()
        composeRule.onNodeWithTag("observation_day_count")
            .assertTextEquals("Завершённых дней с записями: 3")
        composeRule.onNodeWithTag("observation_average")
            .assertTextEquals("Среднее потребление: 900 мл в день")
        assertEquals(WaterTrackingMode.OBSERVATION, trackingMode())
        assertEquals(
            LocalDate.now().minusDays(3).toEpochDay(),
            storedObservationFirstDay(),
        )
    }

    @Test
    @Config(qualifiers = "w320dp-h800dp-notnight-xhdpi")
    fun observationUpdatesWithoutDayConfirmationInLightTheme() = checkAutomaticObservation()

    @Test
    @Config(qualifiers = "w320dp-h800dp-night-xhdpi")
    fun observationUpdatesWithoutDayConfirmationInDarkTheme() = checkAutomaticObservation()

    private fun checkAutomaticObservation() {
        seedObservation(
            6 to 1_100, 5 to 500, 3 to 350, 3 to 350, 2 to 600, 0 to 2_400,
            firstDayOffset = 5,
        )
        waitForObservationCard()

        fun assertAverage(days: Int, ml: Long) {
            val text = "Среднее потребление: $ml мл в день"
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("observation_average").assertIsDisplayed()
            composeRule.onNodeWithTag("observation_day_count")
                .assertTextEquals("Завершённых дней с записями: $days")
            composeRule.onAllNodes(isDialog()).assertCountEquals(0)
        }

        assertAverage(3, 600)
        composeRule.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("observation_card")))
            .assertCountEquals(3)
        composeRule.onNodeWithTag("observation_accept").assertIsDisplayed()
        composeRule.onNodeWithTag("observation_edit_goal").assertIsDisplayed()
        composeRule.onNodeWithTag("observation_continue").performScrollTo().performClick()
        composeRule.onNodeWithTag("observation_offer").assertDoesNotExist()

        val context = ApplicationProvider.getApplicationContext<Context>()
        val water = WaterRepository(AppDatabase.getInstance(context).waterEntryDao())
        val zone = ZoneId.systemDefault()
        val yesterday = LocalDate.now(zone).minusDays(1)
        val timestamp = yesterday.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val entryId = runBlocking { water.addMilliliters(1_000, timestamp, System.currentTimeMillis(), zone) }
        assertAverage(4, 700)
        composeRule.onNodeWithTag("observation_offer").assertDoesNotExist()

        runBlocking {
            assertTrue(water.updateWaterPortion(entryId, WaterPortion(WaterInputType.ML, 200, 1, 200), timestamp))
        }
        assertAverage(4, 500)

        runBlocking { assertTrue(water.deleteWaterEntry(entryId)) }
        assertAverage(3, 600)
        assertEquals(WaterTrackingMode.OBSERVATION, trackingMode())
        assertNull(storedGoalMl())

        composeRule.onNodeWithTag("observation_offer_again").performScrollTo().performClick()
        composeRule.onNodeWithTag("observation_edit_goal").performScrollTo().performClick()
        assertEquals(
            "600",
            composeRule.onNodeWithTag("manual_goal_input").fetchSemanticsNode()
                .config[SemanticsProperties.EditableText].text,
        )
        composeRule.onNodeWithTag("manual_goal_input").performTextReplacement("650")
        composeRule.onNodeWithTag("manual_goal_save").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("observation_card").fetchSemanticsNodes().isEmpty()
        }
        assertEquals(650L, storedGoalMl())
        assertEquals(WaterTrackingMode.GOAL, trackingMode())
    }

    @Test
    fun manualGoalFromWaterSettingsEndsObservationAndAppliesToday() {
        seedObservation(2 to 800, 1 to 1_000)
        waitForObservationCard()

        composeRule.onNodeWithTag("water_set_goal_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("water_settings_screen").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag("water_settings_goal_input")
                    .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("water_settings_observation_hint", useUnmergedTree = true)
            .assertTextEquals(
                "Сохранение дневной цели завершит наблюдение. Цель начнёт действовать сегодня.",
            )

        composeRule.onNodeWithTag("water_settings_goal_input").performTextInput("1100")
        composeRule.onNodeWithTag("water_settings_save").performScrollTo().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("water_settings_screen").fetchSemanticsNodes().isEmpty() &&
                composeRule.onAllNodesWithText("0 / 1100 мл").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("observation_card").assertDoesNotExist()
        assertEquals(1_100L, storedGoalMl())
        assertEquals(WaterTrackingMode.GOAL, trackingMode())
    }

    private fun waitForObservationCard() {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("observation_card").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForInstalledGoal(goalMl: Long) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("observation_card").fetchSemanticsNodes().isEmpty() &&
                composeRule.onAllNodesWithText("0 / $goalMl мл").fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * Sets the first full observation day and adds one ML entry per pair.
     */
    private fun seedObservation(
        vararg entries: Pair<Int, Long>,
        firstDayOffset: Int = entries.maxOf { it.first },
    ) {
        runBlocking {
            withContext(Dispatchers.IO) {
                val context = ApplicationProvider.getApplicationContext<Context>()
                AppDatabase.getInstance(context).dailyWaterGoalDao().upsertSettings(
                    WaterSettingsEntity(
                        mode = WaterTrackingMode.OBSERVATION.name,
                        observationFirstDay = LocalDate.now().toEpochDay() - firstDayOffset,
                    ),
                )
                val dao = AppDatabase.getInstance(context).waterEntryDao()
                entries.forEach { (daysAgo, milliliters) ->
                    val millis = LocalDate.now()
                        .minusDays(daysAgo.toLong())
                        .atTime(12, 0)
                        .atZone(ZoneId.systemDefault())
                        .toInstant()
                        .toEpochMilli()
                    dao.insert(
                        WaterEntryEntity(
                            inputType = WaterInputType.ML,
                            quantity = milliliters,
                            unitVolumeMl = 1,
                            totalVolumeMl = milliliters,
                            occurredAt = millis,
                            createdAt = millis,
                            zoneId = java.time.ZoneId.systemDefault().id,
                            accountingEpochDay = java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay(),
                        ),
                    )
                }
            }
        }
    }

    private fun storedGoalMl(): Long? = runBlocking {
        withContext(Dispatchers.IO) {
            AppDatabase.getInstance(ApplicationProvider.getApplicationContext())
                .dailyWaterGoalDao()
                .getEffectiveGoal(LocalDate.now().toEpochDay())
                ?.goalMl
        }
    }

    private fun trackingMode(): WaterTrackingMode? = runBlocking {
        AppSettingsStore.getInstance(ApplicationProvider.getApplicationContext())
            .waterTrackingMode
            .first()
    }

    private fun storedObservationFirstDay(): Long? = runBlocking {
        AppSettingsStore.getInstance(ApplicationProvider.getApplicationContext())
            .observationFirstDayEpochDay
            .first()
    }
}
