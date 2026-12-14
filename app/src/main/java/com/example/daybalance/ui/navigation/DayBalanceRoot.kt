package com.example.daybalance.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.daybalance.ui.onboarding.AppStartupState
import com.example.daybalance.ui.onboarding.OnboardingScreen
import com.example.daybalance.ui.onboarding.OnboardingViewModel
import com.example.daybalance.ui.onboarding.StartupLoadingScreen
import com.example.daybalance.ui.theme.ThemeMode

/** Chooses between the one-time initial setup and the main navigation. */
@Composable
fun DayBalanceRoot(
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    reminderOpensWeight: Boolean?,
    onReminderNavigationHandled: () -> Unit,
) {
    val context = LocalContext.current
    val onboardingViewModel: OnboardingViewModel = viewModel(
        factory = OnboardingViewModel.factory(context.applicationContext),
    )
    val onboardingState by onboardingViewModel.uiState.collectAsStateWithLifecycle()

    when (onboardingState.startupState) {
        AppStartupState.LOADING -> StartupLoadingScreen(
            failed = onboardingState.saveFailed,
            onRetry = onboardingViewModel::loadStartup,
        )

        AppStartupState.ONBOARDING -> OnboardingScreen(
            uiState = onboardingState,
            onChooseEnterAmount = onboardingViewModel::chooseEnterAmount,
            onChooseObservation = onboardingViewModel::chooseObservation,
            onGoalInputChange = onboardingViewModel::updateGoalInput,
            onSaveGoal = onboardingViewModel::saveGoal,
            onBackToChoice = onboardingViewModel::backToChoice,
            onConfirmInitialMaximum = onboardingViewModel::confirmInitialMaximum,
            onDismissInitialMaximum = onboardingViewModel::dismissInitialMaximum,
            onCompleteWeight = onboardingViewModel::completeWeightStep,
            onCompleteReminder = onboardingViewModel::completeReminderStep,
        )

        AppStartupState.READY -> DayBalanceApp(
            themeMode = themeMode,
            onThemeModeChange = onThemeModeChange,
            reminderOpensWeight = reminderOpensWeight,
            onReminderNavigationHandled = onReminderNavigationHandled,
        )
    }
}
