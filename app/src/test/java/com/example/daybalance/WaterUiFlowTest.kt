package com.example.daybalance

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
class WaterUiFlowTest {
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
    fun waterCanBeAddedMoreThanOnce() {
        addWater("100")
        composeRule.onNodeWithText("100 мл").assertExists()

        composeRule.onNodeWithTag("bottom_tab_history").performClick()
        composeRule.onNodeWithTag("bottom_tab_today").performClick()
        composeRule.onNodeWithText("100 мл").assertExists()

        addWater("100")
        composeRule.onNodeWithText("200 мл").assertExists()
        composeRule.onNodeWithText("Добавить воду").performClick()
        composeRule.onNode(hasSetTextAction()).assertExists()
    }

    private fun addWater(milliliters: String) {
        composeRule.onNodeWithText("Добавить воду").performClick()
        // The dialog lives in a separate window; wait until its field is part of
        // the semantics tree before typing.
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(hasSetTextAction()).performTextInput(milliliters)
        composeRule.onNodeWithText("Добавить").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Количество воды, мл")
                .fetchSemanticsNodes().isEmpty()
        }
    }
}
