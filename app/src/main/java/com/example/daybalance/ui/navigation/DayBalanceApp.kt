package com.example.daybalance.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.daybalance.R
import com.example.daybalance.data.preferences.AppSettingsStore
import com.example.daybalance.ui.accounting.AccountingDayViewModel
import com.example.daybalance.ui.history.HistoryScreen
import com.example.daybalance.ui.settings.SettingsScreen
import com.example.daybalance.ui.settings.WaterSettingsScreen
import com.example.daybalance.ui.theme.ThemeMode
import com.example.daybalance.ui.today.TodayScreen

private enum class TopLevelDestination(
    val route: String,
    val label: Int,
    val icon: ImageVector,
    val testTag: String,
) {
    TODAY("today", R.string.screen_today, Icons.Default.Home, "bottom_tab_today"),
    HISTORY("history", R.string.screen_history, Icons.Default.DateRange, "bottom_tab_history"),
}

private const val SETTINGS_ROUTE = "settings"
private const val WATER_SETTINGS_ROUTE = "water_settings"

@Composable
fun DayBalanceApp(
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    reminderOpensWeight: Boolean?,
    onReminderNavigationHandled: () -> Unit,
) {
    val context = LocalContext.current
    val accountingDays = viewModel { AccountingDayViewModel(AppSettingsStore.getInstance(context)) }.loader
    val navController = rememberNavController()
    val entry by navController.currentBackStackEntryAsState()
    val currentRoute = entry?.destination?.route
    LaunchedEffect(reminderOpensWeight, currentRoute) {
        if (reminderOpensWeight != null && currentRoute != null) {
            if (currentRoute != TopLevelDestination.TODAY.route) {
                navController.popBackStack(TopLevelDestination.TODAY.route, inclusive = false)
            } else if (!reminderOpensWeight) {
                onReminderNavigationHandled()
            }
        }
    }
    Scaffold(
        bottomBar = {
            NavigationBar(modifier = Modifier.testTag("bottom_navigation")) {
                TopLevelDestination.entries.forEach { destination ->
                    NavigationBarItem(
                        selected = when (destination) {
                            // Settings are opened from Today, so Today stays selected underneath.
                            TopLevelDestination.TODAY ->
                                currentRoute == TopLevelDestination.TODAY.route ||
                                    currentRoute == SETTINGS_ROUTE ||
                                    currentRoute == WATER_SETTINGS_ROUTE
                            TopLevelDestination.HISTORY ->
                                currentRoute == TopLevelDestination.HISTORY.route
                        },
                        onClick = {
                            when (destination) {
                                TopLevelDestination.TODAY -> {
                                    // Return to the existing Today entry instead of pushing
                                    // another copy of the start destination.
                                    if (currentRoute != TopLevelDestination.TODAY.route) {
                                        navController.popBackStack(
                                            TopLevelDestination.TODAY.route,
                                            inclusive = false,
                                        )
                                    }
                                }

                                TopLevelDestination.HISTORY -> {
                                    if (currentRoute != TopLevelDestination.HISTORY.route) {
                                        navController.navigate(destination.route) {
                                            // Keep only Today and History in the back stack.
                                            popUpTo(TopLevelDestination.TODAY.route) { inclusive = false }
                                            launchSingleTop = true
                                        }
                                    }
                                }
                            }
                        },
                        icon = { Icon(destination.icon, contentDescription = null) },
                        label = { Text(stringResource(destination.label)) },
                        modifier = Modifier.testTag(destination.testTag),
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = TopLevelDestination.TODAY.route,
            modifier = Modifier.padding(padding),
        ) {
            composable(TopLevelDestination.TODAY.route) {
                TodayScreen(
                    accountingDays = accountingDays,
                    openWeightEntry = reminderOpensWeight == true && currentRoute == TopLevelDestination.TODAY.route,
                    onWeightEntryOpened = onReminderNavigationHandled,
                    onOpenSettings = {
                        navController.navigate(SETTINGS_ROUTE) {
                            // Repeated taps on the gear must not duplicate the settings screen.
                            launchSingleTop = true
                        }
                    },
                    onOpenWaterSettings = {
                        navController.navigate(WATER_SETTINGS_ROUTE) {
                            // Repeated taps on the water card gear must not duplicate the screen.
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable(TopLevelDestination.HISTORY.route) { HistoryScreen(accountingDays) }
            composable(SETTINGS_ROUTE) {
                SettingsScreen(
                    themeMode = themeMode,
                    onThemeModeChange = onThemeModeChange,
                    onBack = { navController.navigateUp() },
                )
            }
            composable(WATER_SETTINGS_ROUTE) {
                WaterSettingsScreen(
                    onBack = { navController.navigateUp() },
                    onSaved = { navController.popBackStack() },
                )
            }
        }
    }
}
