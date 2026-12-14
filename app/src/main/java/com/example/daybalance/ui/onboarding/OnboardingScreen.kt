package com.example.daybalance.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.daybalance.R
import com.example.daybalance.data.reminders.ReminderAccess
import com.example.daybalance.domain.water.MAX_DAILY_WATER_GOAL_ML
import com.example.daybalance.domain.water.MIN_DAILY_WATER_GOAL_ML
import com.example.daybalance.domain.water.WaterInputError
import com.example.daybalance.ui.components.InitialMaximumDialog
import com.example.daybalance.ui.settings.WeightReminderSettingsSection
import com.example.daybalance.ui.settings.WeightReminderViewModel
import com.example.daybalance.ui.weight.WeightCancelButton
import com.example.daybalance.ui.weight.WeightConfirmButton
import com.example.daybalance.ui.weight.WeightMutation
import com.example.daybalance.ui.weight.WeightSaveFields
import com.example.daybalance.ui.weight.WeightViewModel

@Composable
fun StartupLoadingScreen(failed: Boolean = false, onRetry: () -> Unit = {}) {
    Box(
        modifier = Modifier.fillMaxSize().testTag("startup_loading"),
        contentAlignment = Alignment.Center,
    ) {
        if (failed) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.startup_water_settings_error))
                TextButton(onClick = onRetry) { Text(stringResource(R.string.history_retry)) }
            }
        } else {
            CircularProgressIndicator()
        }
    }
}

@Composable
fun OnboardingScreen(
    uiState: OnboardingUiState,
    onChooseEnterAmount: () -> Unit,
    onChooseObservation: () -> Unit,
    onGoalInputChange: (String) -> Unit,
    onSaveGoal: () -> Unit,
    onBackToChoice: () -> Unit,
    onConfirmInitialMaximum: () -> Unit,
    onDismissInitialMaximum: () -> Unit,
    onCompleteWeight: () -> Unit,
    onCompleteReminder: () -> Unit,
) {
    if (uiState.pendingMaximumGoalMl != null) {
        InitialMaximumDialog(onConfirmInitialMaximum, onDismissInitialMaximum)
    }
    BackHandler(enabled = uiState.step == OnboardingStep.ENTER_AMOUNT) {
        onBackToChoice()
    }

    Scaffold(modifier = Modifier.fillMaxSize().testTag("onboarding_screen")) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(
                    when (uiState.step) {
                        OnboardingStep.CHOICE, OnboardingStep.ENTER_AMOUNT -> R.string.onboarding_question
                        OnboardingStep.WEIGHT -> R.string.onboarding_weight_question
                        OnboardingStep.REMINDER -> R.string.onboarding_reminder_question
                    },
                ),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.testTag("onboarding_question"),
            )
            when (uiState.step) {
                OnboardingStep.CHOICE -> ChoiceStep(
                    isSaving = uiState.isSaving,
                    saveFailed = uiState.saveFailed,
                    onChooseEnterAmount = onChooseEnterAmount,
                    onChooseObservation = onChooseObservation,
                )
                OnboardingStep.ENTER_AMOUNT -> AmountStep(
                    uiState = uiState,
                    onGoalInputChange = onGoalInputChange,
                    onSaveGoal = onSaveGoal,
                    onBackToChoice = onBackToChoice,
                )
                OnboardingStep.WEIGHT -> WeightStep(uiState, onCompleteWeight)
                OnboardingStep.REMINDER -> ReminderStep(uiState, onCompleteReminder)
            }
        }
    }
}

@Composable
private fun WeightStep(uiState: OnboardingUiState, onComplete: () -> Unit) {
    val model: WeightViewModel = viewModel(
        key = "onboarding_weight",
        factory = WeightViewModel.factory(LocalContext.current),
    )
    val action by model.action.collectAsStateWithLifecycle()
    val current = action
    val form = current?.mutation as? WeightMutation.Save
    if (form != null) {
        WeightSaveFields(form, current, model, onComplete)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WeightConfirmButton(current, model, onComplete)
            WeightCancelButton(current, model)
        }
    } else {
        Button(
            onClick = model::openInitialMeasurement,
            enabled = !uiState.isSaving,
            modifier = Modifier.fillMaxWidth().testTag("onboarding_weight_add"),
        ) {
            Text(stringResource(R.string.weight_add))
        }
        SkipButton("onboarding_weight_skip", !uiState.isSaving, onComplete)
    }
    if (uiState.saveFailed) SetupSaveError()
}

@Composable
private fun ReminderStep(uiState: OnboardingUiState, onComplete: () -> Unit) {
    val model: WeightReminderViewModel = viewModel(key = "onboarding_weight_reminder")
    val reminder by model.state.collectAsStateWithLifecycle()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val canContinue = !uiState.isSaving && !reminder.busy && !reminder.requestingPermission

    if (showSettings) {
        WeightReminderSettingsSection(model, duringOnboarding = true, canEdit = !uiState.isSaving)
        Button(
            onClick = { model.finishSetup(onComplete) },
            enabled = canContinue && !reminder.failed &&
                reminder.settings.enabled && reminder.access == ReminderAccess.ALLOWED,
            modifier = Modifier.fillMaxWidth().testTag("onboarding_reminder_finish"),
        ) {
            Text(stringResource(R.string.onboarding_finish))
        }
    } else {
        Button(
            onClick = { showSettings = true },
            enabled = canContinue,
            modifier = Modifier.fillMaxWidth().testTag("onboarding_reminder_configure"),
        ) {
            Text(stringResource(R.string.onboarding_reminder_configure))
        }
        if (reminder.failed) SetupSaveError()
    }
    SkipButton("onboarding_reminder_skip", canContinue) { model.skipSetup(onComplete) }
    if (uiState.saveFailed) SetupSaveError()
}

@Composable
private fun SkipButton(tag: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().testTag(tag),
    ) {
        Text(stringResource(R.string.onboarding_skip))
    }
}

@Composable
private fun SetupSaveError() {
    Text(
        text = stringResource(R.string.onboarding_save_failed),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.testTag("onboarding_save_error"),
    )
}

@Composable
private fun ChoiceStep(
    isSaving: Boolean,
    saveFailed: Boolean,
    onChooseEnterAmount: () -> Unit,
    onChooseObservation: () -> Unit,
) {
    Button(
        onClick = onChooseEnterAmount,
        enabled = !isSaving,
        modifier = Modifier.fillMaxWidth().testTag("onboarding_enter_amount"),
    ) {
        Text(stringResource(R.string.onboarding_enter_amount))
    }
    OutlinedButton(
        onClick = onChooseObservation,
        enabled = !isSaving,
        modifier = Modifier.fillMaxWidth().testTag("onboarding_unknown"),
    ) {
        Text(stringResource(R.string.onboarding_unknown))
    }
    if (saveFailed) SetupSaveError()
}

@Composable
private fun AmountStep(
    uiState: OnboardingUiState,
    onGoalInputChange: (String) -> Unit,
    onSaveGoal: () -> Unit,
    onBackToChoice: () -> Unit,
) {
    OutlinedTextField(
        value = uiState.goalInput,
        onValueChange = onGoalInputChange,
        label = { Text(stringResource(R.string.onboarding_amount_label)) },
        singleLine = true,
        enabled = !uiState.isSaving,
        isError = uiState.goalError != null,
        supportingText = uiState.goalError?.let { error ->
            {
                Text(
                    text = goalErrorText(error),
                    modifier = Modifier.testTag("onboarding_goal_error"),
                )
            }
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(
            onDone = { if (!uiState.isSaving) onSaveGoal() },
        ),
        modifier = Modifier.fillMaxWidth().testTag("onboarding_goal_input"),
    )
    Button(
        onClick = onSaveGoal,
        enabled = !uiState.isSaving,
        modifier = Modifier.fillMaxWidth().testTag("onboarding_save"),
    ) {
        Text(stringResource(R.string.onboarding_save))
    }
    TextButton(
        onClick = onBackToChoice,
        enabled = !uiState.isSaving,
        modifier = Modifier.testTag("onboarding_back"),
    ) {
        Text(stringResource(R.string.onboarding_back))
    }
    if (uiState.saveFailed) SetupSaveError()
}

@Composable
private fun goalErrorText(error: WaterInputError): String = when (error) {
    WaterInputError.EMPTY -> stringResource(R.string.onboarding_amount_empty)
    WaterInputError.NOT_INTEGER -> stringResource(R.string.water_error_not_integer)
    WaterInputError.NOT_A_NUMBER -> stringResource(R.string.water_error_not_a_number)
    WaterInputError.NOT_POSITIVE,
    WaterInputError.TOO_LARGE,
    -> stringResource(
        R.string.water_settings_goal_range,
        MIN_DAILY_WATER_GOAL_ML,
        MAX_DAILY_WATER_GOAL_ML,
    )
}
