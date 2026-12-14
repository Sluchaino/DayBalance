package com.example.daybalance

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import org.junit.Before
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
class WaterGoalHintUiTest {
    @get:Rule(order = 0)
    val completedSetup = TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                resetAppData(ApplicationProvider.getApplicationContext())
                base.evaluate()
            }
        }
    }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun waitForToday() {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("0 мл").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun hintIsHiddenWithoutAGoal() {
        composeRule.onNodeWithTag("water_goal_hint").assertDoesNotExist()
        composeRule.onNodeWithText("Дневная цель не установлена.").assertExists()
    }

    @Test
    fun waterStreakShowsZeroAndUpdatesAfterReachingGoal() {
        composeRule.onNodeWithText("🔥 Текущая серия: 0 дней").assertIsDisplayed()
        composeRule.onNodeWithText("🏆 Рекорд: 0 дней").assertIsDisplayed()
        composeRule.onNodeWithText("Серия начнётся после первого выполнения дневной цели.")
            .assertIsDisplayed()

        setGoal("500")
        addWater("500")

        composeRule.onNodeWithText("🔥 Текущая серия: 1 день").assertIsDisplayed()
        composeRule.onNodeWithText("🏆 Рекорд: 1 день").assertIsDisplayed()
        composeRule.onNodeWithText("Серия начнётся после первого выполнения дневной цели.")
            .assertDoesNotExist()
    }

    @Test
    fun goalAndDefaultVolumesShowCombinedHint() {
        setGoal("1000")

        composeRule.onNodeWithText("Выпито сегодня").assertDoesNotExist()
        composeRule.onNodeWithTag("water_goal_hint")
            .assertTextEquals("≈ 2 стакана и 15 глотков")
        composeRule.onNodeWithText("Осталось", substring = true).assertDoesNotExist()
    }

    @Test
    fun hintShowsTheFullGoalBeforeAndAfterReachingIt() {
        setGoal("1000")
        addWater("750")

        composeRule.onNodeWithTag("water_goal_hint").assertTextEquals("≈ 2 стакана и 15 глотков")
        composeRule.onNodeWithText("Осталось", substring = true).assertDoesNotExist()
        composeRule.onNodeWithTag("water_goal_reached").assertDoesNotExist()

        addWater("250")

        composeRule.onNodeWithTag("water_goal_hint").assertTextEquals("≈ 2 стакана и 15 глотков")
        composeRule.onNodeWithTag("water_goal_reached").assertTextEquals("Цель выполнена")
    }

    @Test
    fun hintUpdatesAfterSavingNewUnitVolumes() {
        setGoal("1000")
        composeRule.onNodeWithTag("water_goal_hint")
            .assertTextEquals("≈ 2 стакана и 15 глотков")

        openWaterSettings()
        setField("water_settings_glass_input", "400")
        setField("water_settings_sip_input", "25")
        composeRule.onNodeWithTag("water_settings_save").performScrollTo().performClick()
        assertOnTodayScreen()

        composeRule.onNodeWithTag("water_goal_hint")
            .assertTextEquals("≈ 2 стакана и 8 глотков")
    }

    @Test
    fun hintOmitsZeroSips() {
        setGoal("700")

        composeRule.onNodeWithTag("water_goal_hint").assertTextEquals("≈ 2 стакана")
        composeRule.onNodeWithText("глоток", substring = true).assertDoesNotExist()
    }

    @Test
    fun hintOmitsZeroGlasses() {
        setGoal("100")

        composeRule.onNodeWithTag("water_goal_hint").assertTextEquals("≈ 5 глотков")
        composeRule.onNodeWithText("стакан", substring = true).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-night-xxhdpi")
    fun hintIsVisibleOnASmallScreen() {
        setGoal("1000")

        composeRule.onNodeWithTag("water_goal_hint")
            .assertTextEquals("≈ 2 стакана и 15 глотков")
            .assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-notnight-xxhdpi")
    fun hintRendersInLightTheme() {
        setGoal("1000")

        composeRule.onNodeWithTag("water_goal_hint")
            .assertTextEquals("≈ 2 стакана и 15 глотков")
            .assertIsDisplayed()
    }

    private fun setGoal(value: String) {
        openWaterSettings()
        setField("water_settings_goal_input", value)
        composeRule.onNodeWithTag("water_settings_save").performScrollTo().performClick()
        assertOnTodayScreen()
    }

    private fun addWater(milliliters: String) {
        composeRule.onNodeWithText("Добавить воду").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Количество воды, мл")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(hasSetTextAction()).performTextInput(milliliters)
        composeRule.onNodeWithText("Добавить").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Количество воды, мл")
                .fetchSemanticsNodes().isEmpty()
        }
    }

    private fun openWaterSettings() {
        composeRule.onNodeWithContentDescription("Настройки воды").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("water_settings_screen")
                .fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag("water_settings_glass_input")
                    .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun setField(tag: String, value: String) {
        composeRule.onNodeWithTag(tag).performScrollTo().performTextClearance()
        composeRule.onNodeWithTag(tag).performTextInput(value)
    }

    private fun assertOnTodayScreen() {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Добавить воду").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag("water_settings_screen")
                    .fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("bottom_tab_today").assertIsDisplayed()
    }
}
