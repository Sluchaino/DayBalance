package com.example.daybalance

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.daybalance.data.local.AppDatabase
import com.example.daybalance.data.local.entity.WaterEntryEntity
import com.example.daybalance.data.preferences.AppSettingsStore
import com.example.daybalance.domain.model.WaterInputType
import com.example.daybalance.domain.water.WaterSettings
import com.example.daybalance.domain.water.WaterTrackingMode
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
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
class ExistingUserSkipsOnboardingUiTest {
    @get:Rule(order = 0)
    val existingUserData: TestRule = TestRule { base, _ ->
        object : Statement() {
            override fun evaluate() {
                val context = ApplicationProvider.getApplicationContext<android.content.Context>()
                resetAppData(context, completeOnboarding = false)
                runBlocking {
                    withContext(Dispatchers.IO) {
                        val database = AppDatabase.getInstance(context)
                        val now = System.currentTimeMillis()
                        database.dailyWaterGoalDao().setGoal(LocalDate.now().toEpochDay(), 1_000)
                        AppSettingsStore.getInstance(context).saveWaterSettings(WaterSettings(400, 25))
                        database.waterEntryDao().insert(
                            WaterEntryEntity(
                                inputType = WaterInputType.ML,
                                quantity = 250,
                                unitVolumeMl = 1,
                                totalVolumeMl = 250,
                                occurredAt = now,
                                createdAt = now,
                                zoneId = java.time.ZoneId.systemDefault().id,
                                accountingEpochDay = java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay(),
                            ),
                        )
                    }
                }
                base.evaluate()
            }
        }
    }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun existingGoalAndWaterOpenTodayWithoutSetupAndKeepSavedSettings() {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("250 / 1000 мл").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("Сколько обычной воды вы примерно выпиваете за день?")
            .assertDoesNotExist()
        composeRule.onNodeWithTag("onboarding_screen").assertDoesNotExist()
        composeRule.onNodeWithText("Прогресс: 25%").assertExists()
        assertEquals(250L, storedWaterTotalMl())
        assertEquals(WaterTrackingMode.GOAL, trackingMode())

        composeRule.onNodeWithTag("water_quick_glass").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("650 / 1000 мл").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(650L, storedWaterTotalMl())
    }

    private fun storedWaterTotalMl(): Long = runBlocking {
        withContext(Dispatchers.IO) {
            val context = ApplicationProvider.getApplicationContext<android.content.Context>()
            val today = LocalDate.now()
            val zone = java.time.ZoneId.systemDefault()
            val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            AppDatabase.getInstance(context)
                .waterEntryDao()
                .getTotalVolumeMlBetween(start, end)
        }
    }

    private fun trackingMode(): WaterTrackingMode? = runBlocking {
        AppSettingsStore.getInstance(ApplicationProvider.getApplicationContext<android.content.Context>())
            .waterTrackingMode
            .first()
    }
}
