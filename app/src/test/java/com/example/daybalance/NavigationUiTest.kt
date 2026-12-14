package com.example.daybalance

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
class NavigationUiTest {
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
    fun bottomNavigationHasExactlyTodayAndHistory() {
        composeRule.onNodeWithTag("bottom_navigation").assertExists()
        composeRule.onNodeWithTag("bottom_tab_today").assertExists().assertIsSelected()
        composeRule.onNodeWithTag("bottom_tab_history").assertExists()
        composeRule.onAllNodes(isSelectable()).assertCountEquals(2)
        composeRule.onNodeWithTag("bottom_tab_weight").assertDoesNotExist()
        composeRule.onNodeWithTag("bottom_tab_statistics").assertDoesNotExist()
        composeRule.onNodeWithTag("bottom_tab_settings").assertDoesNotExist()
    }

    @Test
    fun historyCategoriesCanBeSwitched() {
        openHistory()

        composeRule.onNodeWithTag("history_tab_water").assertIsSelected()
        composeRule.onNodeWithTag("water_history").assertExists()

        composeRule.onNodeWithTag("history_tab_weight").performClick()
        composeRule.onNodeWithTag("history_tab_weight").assertIsSelected()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("За этот день вес не записан").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("water_history").assertDoesNotExist()

        composeRule.onNodeWithTag("history_tab_food").performClick()
        composeRule.onNodeWithTag("history_tab_food").assertIsSelected()
        composeRule.onNodeWithTag("food_history").assertExists()

        composeRule.onNodeWithTag("history_tab_water").performClick()
        composeRule.onNodeWithTag("water_history").assertExists()
    }

    @Test
    fun settingsOpenFromGearAndBackReturnToToday() {
        composeRule.onNodeWithContentDescription("Открыть настройки").performClick()
        composeRule.onNodeWithText("Тема оформления").assertExists()
        // Settings are shown above Today; the bottom bar must stay visible and not overlap content.
        composeRule.onNodeWithTag("bottom_navigation").assertExists()
        composeRule.onNodeWithTag("bottom_tab_today").assertIsSelected()

        composeRule.onNodeWithText("Назад").performClick()
        composeRule.onNodeWithText("Тема оформления").assertDoesNotExist()
        assertOnTodayScreen()

        composeRule.onNodeWithContentDescription("Открыть настройки").performClick()
        composeRule.onNodeWithText("Тема оформления").assertExists()
        pressSystemBack()
        composeRule.onNodeWithText("Тема оформления").assertDoesNotExist()
        assertOnTodayScreen()
    }

    @Test
    fun repeatedTabClicksDoNotStackDestinations() {
        repeat(3) {
            openHistory()
        }
        pressSystemBack()
        assertOnTodayScreen()

        openHistory()
        repeat(2) {
            openToday()
        }
        composeRule.onNodeWithTag("bottom_tab_today").assertIsSelected()
        openHistory()
        pressSystemBack()
        assertOnTodayScreen()
    }

    @Test
    fun waterAndFoodStillWorkAfterReturningFromHistory() {
        openHistory()
        openToday()

        assertOnTodayScreen()
        composeRule.onNodeWithText("Добавить воду").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Количество воды, мл").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Количество воды, мл").assertExists()
        composeRule.onNodeWithText("Отмена").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Количество воды, мл").fetchSemanticsNodes().isEmpty()
        }

        composeRule.onNodeWithText("Перекус").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Перекус", substring = true)
                .fetchSemanticsNodes().size >= 2
        }
    }

    private fun openHistory() {
        composeRule.onNodeWithTag("bottom_tab_history").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("water_history").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("bottom_tab_history").assertIsSelected()
    }

    private fun openToday() {
        composeRule.onNodeWithTag("bottom_tab_today").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Добавить воду").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag("water_history").fetchSemanticsNodes().isEmpty()
        }
        assertOnTodayScreen()
    }

    private fun assertOnTodayScreen() {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Добавить воду").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Добавить воду").assertExists()
        composeRule.onNodeWithTag("bottom_tab_today").assertIsSelected()
    }

    private fun pressSystemBack() {
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
    }
}
