package com.example.daybalance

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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-night-xxhdpi")
class WaterPortionsUiTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun resetState() {
        resetAppData(ApplicationProvider.getApplicationContext())
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("0 мл").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun quickButtonsAddGlassesAndSipsAndUpdateTheTotal() {
        composeRule.onNodeWithTag("water_quick_glass").performClick()
        waitForTotal("350 мл")

        composeRule.onNodeWithTag("water_quick_glass").performClick()
        waitForTotal("700 мл")

        repeat(3) {
            composeRule.onNodeWithTag("water_quick_sip").performClick()
        }
        waitForTotal("760 мл")
    }

    @Test
    fun dialogAddsTwoGlassesWithCalculatedVolume() {
        openWaterDialog()
        composeRule.onNodeWithTag("water_input_type_glass").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("2")

        composeRule.onNodeWithText("Количество стаканов").assertExists()
        composeRule.onNodeWithTag("water_dialog_total").assertTextEquals("Итого: 700 мл")
        composeRule.onNodeWithText("Добавить").performClick()

        waitForDialogClosed()
        composeRule.onNodeWithText("700 мл").assertExists()
    }

    @Test
    fun dialogAddsThreeSipsWithCalculatedVolume() {
        openWaterDialog()
        composeRule.onNodeWithTag("water_input_type_sip").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("3")

        composeRule.onNodeWithText("Количество глотков").assertExists()
        composeRule.onNodeWithTag("water_dialog_total").assertTextEquals("Итого: 60 мл")
        composeRule.onNodeWithText("Добавить").performClick()

        waitForDialogClosed()
        composeRule.onNodeWithText("60 мл").assertExists()
    }

    @Test
    fun dialogRejectsZeroGlassesAndStaysOpen() {
        openWaterDialog()
        composeRule.onNodeWithTag("water_input_type_glass").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("0")
        composeRule.onNodeWithText("Добавить").performClick()

        composeRule.onNodeWithText("Количество должно быть больше нуля.").assertExists()
        composeRule.onNodeWithText("Количество стаканов").assertExists()
        composeRule.onNodeWithTag("water_dialog_total").assertDoesNotExist()
    }

    @Test
    fun savedGlassVolumeIsUsedByTheNextQuickAdd() {
        composeRule.onNodeWithContentDescription("Настройки воды").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("water_settings_glass_input")
                .fetchSemanticsNodes().isNotEmpty()
        }
        val field = composeRule.onNodeWithTag("water_settings_glass_input")
        field.performScrollTo().performTextClearance()
        field.performTextInput("400")
        composeRule.onNodeWithTag("water_settings_save").performScrollTo().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Добавить воду").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag("water_settings_screen")
                    .fetchSemanticsNodes().isEmpty()
        }

        composeRule.onNodeWithTag("water_quick_glass").performClick()
        waitForTotal("400 мл")
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-notnight-xxhdpi")
    fun waterControlsAndDialogRenderInLightTheme() {
        composeRule.onNodeWithTag("water_quick_glass").assertExists()
        composeRule.onNodeWithTag("water_quick_sip").assertExists()

        openWaterDialog()
        composeRule.onNodeWithTag("water_input_type_ml").assertExists()
        composeRule.onNodeWithTag("water_input_type_glass").assertExists()
        composeRule.onNodeWithTag("water_input_type_sip").assertExists()
        composeRule.onNodeWithText("Количество воды, мл").assertExists()

        composeRule.onNodeWithTag("water_input_type_glass").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("2")
        composeRule.onNodeWithTag("water_dialog_total").assertTextEquals("Итого: 700 мл")
        composeRule.onNodeWithText("Отмена").performClick()
        waitForDialogClosed()
    }

    private fun openWaterDialog() {
        composeRule.onNodeWithText("Добавить воду").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("water_input_type_ml")
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForDialogClosed() {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("water_input_type_ml")
                .fetchSemanticsNodes().isEmpty()
        }
    }

    private fun waitForTotal(expected: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(expected).assertExists()
    }
}
