package com.example.daybalance

import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertRangeInfoEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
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
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-night-xxhdpi")
class WaterSettingsUiTest {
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
    fun waterCardGearOpensSettingsAndButtonBackReturnsToToday() {
        openWaterSettings()

        composeRule.onNodeWithTag("bottom_navigation").assertExists()
        composeRule.onNodeWithTag("bottom_tab_today").assertIsSelected()
        composeRule.onNodeWithText("Объём стакана, мл").assertExists()
        composeRule.onNodeWithText("Объём глотка, мл").assertExists()
        composeRule.onNodeWithText("Сохранить").assertExists()

        composeRule.onNodeWithText("Назад").performClick()

        assertOnTodayScreen()
    }

    @Test
    fun systemBackDiscardsUnsavedChanges() {
        openWaterSettings()
        val originalGlass = fieldText("water_settings_glass_input")
        val originalSip = fieldText("water_settings_sip_input")

        setField("water_settings_glass_input", "777")
        setField("water_settings_sip_input", "99")
        assertEquals("777", fieldText("water_settings_glass_input"))
        assertEquals("99", fieldText("water_settings_sip_input"))

        pressSystemBack()
        assertOnTodayScreen()

        openWaterSettings()
        assertEquals(originalGlass, fieldText("water_settings_glass_input"))
        assertEquals(originalSip, fieldText("water_settings_sip_input"))
    }

    @Test
    fun savedVolumesAreConfirmedAndLoadedAfterReopeningScreen() {
        openWaterSettings()

        setField("water_settings_glass_input", "400")
        setField("water_settings_sip_input", "25")
        clickSave()

        assertOnTodayScreen()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            ShadowToast.getTextOfLatestToast() == "Настройки воды сохранены."
        }

        openWaterSettings()
        assertEquals("400", fieldText("water_settings_glass_input"))
        assertEquals("25", fieldText("water_settings_sip_input"))
    }

    @Test
    fun invalidValuesShowFieldErrorsAndAreNotSaved() {
        openWaterSettings()
        val originalGlass = fieldText("water_settings_glass_input")
        val originalSip = fieldText("water_settings_sip_input")

        setField("water_settings_glass_input", "0")
        setField("water_settings_sip_input", "201")
        clickSave()

        composeRule.onNodeWithTag("water_settings_screen").assertExists()
        composeRule.onNodeWithTag("water_settings_glass_error", useUnmergedTree = true)
            .assertTextEquals("Допустимый объём стакана — от 1 до 2000 мл.")
        composeRule.onNodeWithTag("water_settings_sip_error", useUnmergedTree = true)
            .assertTextEquals("Допустимый объём глотка — от 1 до 200 мл.")

        pressSystemBack()
        assertOnTodayScreen()

        openWaterSettings()
        assertEquals(originalGlass, fieldText("water_settings_glass_input"))
        assertEquals(originalSip, fieldText("water_settings_sip_input"))
    }

    @Test
    fun withoutGoalWaterCardAsksToSetOneAndShowsNoPercentage() {
        composeRule.onNodeWithText("Дневная цель не установлена.").assertExists()
        composeRule.onNodeWithTag("water_set_goal_button").assertExists()
        val goalButtonBounds = composeRule.onNodeWithTag("water_set_goal_button")
            .getUnclippedBoundsInRoot()
        val settingsButtonBounds = composeRule.onNodeWithTag("water_settings_button")
            .getUnclippedBoundsInRoot()
        assertTrue(goalButtonBounds.right <= settingsButtonBounds.left)
        assertTrue(
            composeRule.onAllNodesWithText("Прогресс:", substring = true)
                .fetchSemanticsNodes().isEmpty(),
        )
        composeRule.onNodeWithText("0 мл").assertExists()
    }

    @Test
    fun goalProgressUpdatesAfterAddingWaterAndWhenExceedingTheGoal() {
        setGoal("1000")

        composeRule.onNodeWithText("0 / 1000 мл").assertExists()
        composeRule.onNodeWithText("Прогресс: 0%").assertExists()
        composeRule.onNodeWithTag("water_goal_hint")
            .assertTextEquals("≈ 2 стакана и 15 глотков")
        composeRule.onNodeWithText("Осталось", substring = true).assertDoesNotExist()

        addWater("750")
        composeRule.onNodeWithText("750 / 1000 мл").assertExists()
        composeRule.onNodeWithText("Прогресс: 75%").assertExists()
        composeRule.onNodeWithTag("water_goal_hint")
            .assertTextEquals("≈ 2 стакана и 15 глотков")
        composeRule.onNodeWithTag("water_progress_bar")
            .assertRangeInfoEquals(ProgressBarRangeInfo(0.75f, 0f..1f))

        addWater("250")
        composeRule.onNodeWithText("1000 / 1000 мл").assertExists()
        composeRule.onNodeWithText("Прогресс: 100%").assertExists()
        composeRule.onNodeWithText("Цель выполнена").assertExists()
        composeRule.onNodeWithTag("water_goal_hint").assertTextEquals("≈ 2 стакана и 15 глотков")
        composeRule.onNodeWithTag("water_progress_bar")
            .assertRangeInfoEquals(ProgressBarRangeInfo(1f, 0f..1f))

        addWater("200")
        composeRule.onNodeWithText("1200 / 1000 мл").assertExists()
        composeRule.onNodeWithText("Прогресс: 120%").assertExists()
        composeRule.onNodeWithText("Цель выполнена").assertExists()
        composeRule.onNodeWithTag("water_goal_hint").assertTextEquals("≈ 2 стакана и 15 глотков")
        composeRule.onNodeWithTag("water_progress_bar")
            .assertRangeInfoEquals(ProgressBarRangeInfo(1f, 0f..1f))
    }

    @Test
    fun changingTheGoalKeepsTodayAndSchedulesTheNextDay() {
        setGoal("1000")
        composeRule.onNodeWithText("0 / 1000 мл").assertExists()

        openWaterSettings()
        assertEquals("1000", fieldText("water_settings_goal_input"))
        setField("water_settings_goal_input", "1200")
        clickSave()

        assertOnTodayScreen()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            ShadowToast.getTextOfLatestToast()
                ?.startsWith("Настройки сохранены. Новая цель начнёт действовать с ") == true
        }
        composeRule.onNodeWithText("0 / 1000 мл").assertExists()

        openWaterSettings()
        assertEquals("1000", fieldText("water_settings_goal_input"))
        composeRule.onNodeWithTag("water_settings_goal_pending", useUnmergedTree = true)
            .assertExists()
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-notnight-xxhdpi")
    fun goalProgressRendersInLightTheme() {
        setGoal("1000")
        addWater("500")

        composeRule.onNodeWithText("500 / 1000 мл").assertExists()
        composeRule.onNodeWithText("Прогресс: 50%").assertExists()
        composeRule.onNodeWithTag("water_goal_hint")
            .assertTextEquals("≈ 2 стакана и 15 глотков")
        composeRule.onNodeWithTag("water_progress_bar").assertExists()
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-notnight-xxhdpi")
    fun waterSettingsScreenRendersInLightTheme() {
        openWaterSettings()

        composeRule.onNodeWithText("Дневная цель, мл").assertExists()
        composeRule.onNodeWithText("Объём стакана, мл").assertExists()
        composeRule.onNodeWithText("Объём глотка, мл").assertExists()
        composeRule.onNodeWithTag("water_settings_save").assertExists()
        composeRule.onNodeWithTag("bottom_navigation").assertExists()
    }

    @Test
    fun progressionSectionShowsCurrentSettingsAndNextIncreaseDate() {
        setGoal("1000")
        openWaterSettings()

        composeRule.onNodeWithTag("water_settings_progression_title").assertExists()
        assertEquals("1000", fieldText("water_settings_goal_input"))
        assertEquals("250", fieldText("water_settings_step_input"))
        assertEquals("7", fieldText("water_settings_period_input"))
        assertEquals("2000", fieldText("water_settings_max_input"))

        val expectedDate = LocalDate.now().plusDays(7).format(goalDateFormatter)
        composeRule.onNodeWithTag("water_settings_next_increase")
            .assertTextEquals("Следующее увеличение: $expectedDate")
    }

    @Test
    fun invalidProgressionValuesShowFieldErrorsAndAreNotSaved() {
        setGoal("1000")
        openWaterSettings()

        setField("water_settings_step_input", "-5")
        setField("water_settings_period_input", "0")
        setField("water_settings_max_input", "500")
        clickSave()

        composeRule.onNodeWithTag("water_settings_screen").assertExists()
        composeRule.onNodeWithTag("water_settings_step_error", useUnmergedTree = true)
            .assertTextEquals("Шаг не может быть отрицательным.")
        composeRule.onNodeWithTag("water_settings_period_error", useUnmergedTree = true)
            .assertTextEquals("Период должен быть больше нуля.")
        composeRule.onNodeWithTag("water_settings_max_error", useUnmergedTree = true)
            .assertTextEquals("Максимальная цель не может быть меньше дневной цели.")
        composeRule.onNodeWithText("0 / 1000 мл").assertDoesNotExist()
    }

    @Test
    fun changingProgressionParametersSchedulesTomorrowAndShowsPendingChange() {
        setGoal("1000")
        openWaterSettings()

        setField("water_settings_step_input", "300")
        clickSave()

        assertOnTodayScreen()
        val expectedDate = LocalDate.now().plusDays(1).format(goalDateFormatter)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            ShadowToast.getTextOfLatestToast() ==
                "Настройки сохранены. Изменения прогрессии начнут действовать с $expectedDate."
        }
        composeRule.onNodeWithText("0 / 1000 мл").assertExists()

        openWaterSettings()
        assertEquals("300", fieldText("water_settings_step_input"))
        composeRule.onNodeWithTag("water_settings_goal_pending", useUnmergedTree = true)
            .assertExists()

        val nextIncreaseDate = LocalDate.now().plusDays(8).format(goalDateFormatter)
        composeRule.onNodeWithTag("water_settings_next_increase")
            .assertTextEquals("Следующее увеличение: $nextIncreaseDate")
    }

    @Test
    fun zeroStepStopsProgressionAndHidesTheNextIncrease() {
        setGoal("1000")
        openWaterSettings()

        setField("water_settings_step_input", "0")
        clickSave()
        assertOnTodayScreen()

        openWaterSettings()
        assertEquals("0", fieldText("water_settings_step_input"))
        composeRule.onNodeWithTag("water_settings_next_increase").assertDoesNotExist()
    }

    private fun setGoal(value: String) {
        openWaterSettings()
        setField("water_settings_goal_input", value)
        clickSave()
        assertOnTodayScreen()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("0 / ${value} мл").fetchSemanticsNodes().isNotEmpty()
        }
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

    private fun clickSave() {
        composeRule.onNodeWithTag("water_settings_save").performScrollTo().performClick()
    }

    private fun fieldText(tag: String): String =
        composeRule.onNodeWithTag(tag)
            .fetchSemanticsNode()
            .config[SemanticsProperties.EditableText]
            .text

    private fun assertOnTodayScreen() {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Добавить воду").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag("water_settings_screen")
                    .fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("bottom_tab_today").assertIsSelected()
    }

    private fun pressSystemBack() {
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
    }

    private companion object {
        val goalDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    }
}
