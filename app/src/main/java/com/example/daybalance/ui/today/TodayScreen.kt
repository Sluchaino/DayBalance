package com.example.daybalance.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.daybalance.R
import com.example.daybalance.ui.accounting.AccountingDayLoad
import com.example.daybalance.ui.accounting.AccountingDayLoadNotice
import com.example.daybalance.ui.accounting.AccountingDayLoader
import com.example.daybalance.ui.components.InitialMaximumDialog
import com.example.daybalance.ui.components.WaterDialog
import com.example.daybalance.domain.model.FoodEvent
import com.example.daybalance.domain.model.FoodEventType
import com.example.daybalance.domain.time.entryTimeFormat
import com.example.daybalance.domain.model.WaterInputType
import com.example.daybalance.domain.water.MAX_DAILY_WATER_GOAL_ML
import com.example.daybalance.domain.water.MIN_DAILY_WATER_GOAL_ML
import com.example.daybalance.domain.water.ObservationAverage
import com.example.daybalance.domain.water.WaterGoalHint
import com.example.daybalance.domain.water.WaterGoalProgress
import com.example.daybalance.domain.water.WaterGoalStreak
import com.example.daybalance.domain.water.WaterInputError
import com.example.daybalance.ui.weight.WeightCard

@Composable
internal fun TodayScreen(
    accountingDays: AccountingDayLoader,
    onOpenSettings: () -> Unit,
    onOpenWaterSettings: () -> Unit,
    openWeightEntry: Boolean = false,
    onWeightEntryOpened: () -> Unit = {},
) {
    val context = LocalContext.current
    val viewModel: TodayViewModel = viewModel(
        factory = TodayViewModel.factory(context.applicationContext, accountingDays),
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val schedule by accountingDays.state.collectAsStateWithLifecycle()

    if (schedule.canWrite && uiState.isInitialMaximumConfirmationVisible) {
        InitialMaximumDialog(viewModel::confirmInitialMaximum, viewModel::dismissInitialMaximum)
    }

    TodayScreenContent(
        onOpenSettings = onOpenSettings,
        onOpenWaterSettings = onOpenWaterSettings,
        uiState = uiState,
        schedule = schedule,
        onRetrySchedule = accountingDays::retry,
        onAddMainMeal = viewModel::addMainMeal,
        onAddSnack = viewModel::addSnack,
        onAddGlass = viewModel::addGlass,
        onAddSip = viewModel::addSip,
        onOpenWaterDialog = viewModel::openWaterDialog,
        onDismissWaterDialog = viewModel::dismissWaterDialog,
        onWaterInputTypeChange = viewModel::updateWaterInputType,
        onWaterInputChange = viewModel::updateWaterInput,
        onConfirmWater = viewModel::confirmWater,
        onContinueObservation = viewModel::continueObservation,
        onShowObservationOffer = viewModel::showObservationOffer,
        onInstallObservationGoal = viewModel::installObservationGoal,
        onOpenManualGoal = viewModel::openManualGoalDialog,
        onDismissManualGoal = viewModel::dismissManualGoalDialog,
        onManualGoalInputChange = viewModel::updateManualGoalInput,
        onSaveManualGoal = viewModel::saveManualGoal,
        openWeightEntry = openWeightEntry,
        onWeightEntryOpened = onWeightEntryOpened,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TodayScreenContent(
    onOpenSettings: () -> Unit,
    onOpenWaterSettings: () -> Unit,
    uiState: TodayUiState,
    schedule: AccountingDayLoad,
    onRetrySchedule: () -> Unit,
    onAddMainMeal: () -> Unit,
    onAddSnack: () -> Unit,
    onAddGlass: () -> Unit,
    onAddSip: () -> Unit,
    onOpenWaterDialog: () -> Unit,
    onDismissWaterDialog: () -> Unit,
    onWaterInputTypeChange: (WaterInputType) -> Unit,
    onWaterInputChange: (String) -> Unit,
    onConfirmWater: () -> Unit,
    onContinueObservation: () -> Unit,
    onShowObservationOffer: () -> Unit,
    onInstallObservationGoal: () -> Unit,
    onOpenManualGoal: () -> Unit,
    onDismissManualGoal: () -> Unit,
    onManualGoalInputChange: (String) -> Unit,
    onSaveManualGoal: () -> Unit,
    openWeightEntry: Boolean,
    onWeightEntryOpened: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.screen_today)) },
            actions = {
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = stringResource(R.string.open_settings),
                    )
                }
            },
            // The outer Scaffold already applies the system bar insets for the content.
            windowInsets = WindowInsets(0, 0, 0, 0),
        )
        AccountingDayLoadNotice(schedule, onRetrySchedule)
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (uiState.isObservationMode) {
                ObservationCard(
                    average = uiState.observationAverage,
                    offerDismissed = uiState.isObservationOfferDismissed,
                    isInstalling = uiState.isInstallingObservationGoal,
                    canWrite = schedule.canWrite,
                    saveFailed = uiState.observationGoalSaveFailed,
                    onAccept = onInstallObservationGoal,
                    onContinue = onContinueObservation,
                    onShowOffer = onShowObservationOffer,
                    onOpenManualGoal = onOpenManualGoal,
                )
            }
            if (uiState.hasDayData) {
                WaterCard(
                    totalVolumeMl = uiState.waterTotalMl,
                    progress = uiState.waterGoalProgress,
                    goalHint = uiState.waterGoalHint,
                    streak = uiState.waterGoalStreak,
                    quickAddFailed = uiState.waterQuickAddFailed,
                    canWrite = schedule.canWrite,
                    onAddGlass = onAddGlass,
                    onAddSip = onAddSip,
                    onAddWater = onOpenWaterDialog,
                    onOpenWaterSettings = onOpenWaterSettings,
                )
            }
            WeightCard(openWeightEntry, onWeightEntryOpened)
            if (uiState.hasDayData) {
                FoodCard(
                    events = uiState.foodEvents,
                    saveFailed = uiState.foodSaveFailed,
                    canWrite = schedule.canWrite,
                    onAddMainMeal = onAddMainMeal,
                    onAddSnack = onAddSnack,
                )
            }
            Text(
                text = stringResource(R.string.section_in_development),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }

    if (schedule.canWrite && uiState.isWaterDialogVisible) {
        WaterDialog(
            inputType = uiState.waterInputType,
            input = uiState.waterInput,
            inputError = uiState.waterInputError,
            calculatedVolumeMl = uiState.waterDialogVolumeMl,
            saveFailed = uiState.waterSaveFailed,
            isSaving = uiState.isSavingWater,
            onInputTypeChange = onWaterInputTypeChange,
            onInputChange = onWaterInputChange,
            onConfirm = onConfirmWater,
            onDismiss = onDismissWaterDialog,
        )
    }

    if (schedule.canWrite && uiState.isManualGoalDialogVisible) {
        ManualGoalDialog(
            input = uiState.manualGoalInput,
            inputError = uiState.manualGoalError,
            saveFailed = uiState.manualGoalSaveFailed,
            isSaving = uiState.isSavingManualGoal,
            onInputChange = onManualGoalInputChange,
            onSave = onSaveManualGoal,
            onDismiss = onDismissManualGoal,
        )
    }
}

@Composable
private fun ObservationCard(
    average: ObservationAverage,
    offerDismissed: Boolean,
    isInstalling: Boolean,
    canWrite: Boolean,
    saveFailed: Boolean,
    onAccept: () -> Unit,
    onContinue: () -> Unit,
    onShowOffer: () -> Unit,
    onOpenManualGoal: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
        modifier = Modifier.fillMaxWidth().testTag("observation_card"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.observation_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.testTag("observation_title"),
            )
            Text(
                text = stringResource(R.string.observation_mode_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.testTag("observation_mode_message"),
            )
            Text(
                text = stringResource(
                    R.string.observation_day_count,
                    average.completedDaysWithData,
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.testTag("observation_day_count"),
            )

            if (average.hasEnoughData) {
                Text(
                    text = stringResource(
                        R.string.observation_average,
                        average.averageMl ?: 0L,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.testTag("observation_average"),
                )
                if (!offerDismissed) {
                    Text(
                        text = stringResource(
                            R.string.observation_offer,
                            average.averageMl ?: 0L,
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.testTag("observation_offer"),
                    )
                    Button(
                        onClick = onAccept,
                        enabled = !isInstalling && canWrite,
                        modifier = Modifier.fillMaxWidth().testTag("observation_accept"),
                    ) {
                        Text(
                            stringResource(
                                if (isInstalling) {
                                    R.string.observation_installing
                                } else {
                                    R.string.observation_accept
                                },
                            ),
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenManualGoal,
                        enabled = !isInstalling && canWrite,
                        modifier = Modifier.fillMaxWidth().testTag("observation_edit_goal"),
                    ) {
                        Text(stringResource(R.string.observation_edit_goal))
                    }
                    OutlinedButton(
                        onClick = onContinue,
                        enabled = !isInstalling,
                        modifier = Modifier.fillMaxWidth().testTag("observation_continue"),
                    ) {
                        Text(stringResource(R.string.observation_continue))
                    }
                } else {
                    Text(
                        text = stringResource(R.string.observation_continues),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.testTag("observation_continues"),
                    )
                    TextButton(
                        onClick = onShowOffer,
                        enabled = !isInstalling,
                        modifier = Modifier.testTag("observation_offer_again"),
                    ) {
                        Text(stringResource(R.string.observation_offer_again))
                    }
                }
            } else {
                if (!offerDismissed) {
                    Text(
                        text = stringResource(R.string.observation_not_enough),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.testTag("observation_not_enough"),
                    )
                    Text(
                        text = stringResource(R.string.observation_need_more),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Button(
                        onClick = onOpenManualGoal,
                        enabled = !isInstalling && canWrite,
                        modifier = Modifier.fillMaxWidth().testTag("observation_manual_goal"),
                    ) {
                        Text(stringResource(R.string.observation_manual_goal))
                    }
                    TextButton(
                        onClick = onContinue,
                        enabled = !isInstalling,
                        modifier = Modifier.testTag("observation_continue"),
                    ) {
                        Text(stringResource(R.string.observation_continue))
                    }
                } else {
                    Text(
                        text = stringResource(R.string.observation_continues),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.testTag("observation_continues"),
                    )
                    TextButton(
                        onClick = onOpenManualGoal,
                        enabled = !isInstalling && canWrite,
                        modifier = Modifier.testTag("observation_manual_goal"),
                    ) {
                        Text(stringResource(R.string.observation_manual_goal))
                    }
                }
            }

            if (saveFailed) {
                Text(
                    text = stringResource(R.string.observation_save_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("observation_save_error"),
                )
            }
        }
    }
}

@Composable
private fun ManualGoalDialog(
    input: String,
    inputError: WaterInputError?,
    saveFailed: Boolean,
    isSaving: Boolean,
    onInputChange: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(0.9f).testTag("manual_goal_dialog"),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(stringResource(R.string.manual_goal_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.manual_goal_description),
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = onInputChange,
                    label = { Text(stringResource(R.string.water_settings_goal_label)) },
                    singleLine = true,
                    enabled = !isSaving,
                    isError = inputError != null,
                    supportingText = inputError?.let { error ->
                        {
                            Text(
                                text = manualGoalErrorText(error),
                                modifier = Modifier.testTag("manual_goal_error"),
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { if (!isSaving) onSave() },
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("manual_goal_input"),
                )
                if (saveFailed) {
                    Text(
                        text = stringResource(R.string.observation_save_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("manual_goal_save_error"),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onSave,
                enabled = !isSaving,
                modifier = Modifier.testTag("manual_goal_save"),
            ) {
                Text(stringResource(R.string.onboarding_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSaving,
                modifier = Modifier.testTag("manual_goal_cancel"),
            ) {
                Text(stringResource(R.string.water_dialog_cancel))
            }
        },
    )
}

@Composable
private fun manualGoalErrorText(error: WaterInputError): String = when (error) {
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

@Composable
private fun WaterCard(
    totalVolumeMl: Long,
    progress: WaterGoalProgress?,
    goalHint: WaterGoalHint?,
    streak: WaterGoalStreak,
    quickAddFailed: Boolean,
    canWrite: Boolean,
    onAddGlass: () -> Unit,
    onAddSip: () -> Unit,
    onAddWater: () -> Unit,
    onOpenWaterSettings: () -> Unit,
) {
    val resources = LocalContext.current.resources
    val goalHintText = goalHint?.let { formatWaterGoalHint(resources, it) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.water_card_title),
                    style = MaterialTheme.typography.titleLarge,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (progress == null) {
                        TextButton(
                            onClick = onOpenWaterSettings,
                            enabled = canWrite,
                            modifier = Modifier.testTag("water_set_goal_button"),
                        ) {
                            Text(stringResource(R.string.water_goal_set_button))
                        }
                    }
                    IconButton(
                        onClick = onOpenWaterSettings,
                        modifier = Modifier.testTag("water_settings_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = stringResource(R.string.open_water_settings),
                        )
                    }
                }
            }
            if (progress == null) {
                Text(
                    text = stringResource(R.string.water_today_volume, totalVolumeMl),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    text = stringResource(R.string.water_goal_not_set),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("water_goal_not_set"),
                )
            } else {
                Text(
                    text = stringResource(
                        R.string.water_progress_volume,
                        progress.consumedMl,
                        progress.goalMl,
                    ),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.testTag("water_progress_volume"),
                )
                if (goalHintText != null) {
                    Text(
                        text = goalHintText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().testTag("water_goal_hint"),
                    )
                }
                LinearProgressIndicator(
                    progress = { progress.indicatorProgress },
                    modifier = Modifier.fillMaxWidth().testTag("water_progress_bar"),
                )
                Text(
                    text = stringResource(R.string.water_progress_percent, progress.percentage),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.testTag("water_progress_percent"),
                )
                if (progress.isGoalReached) {
                    Text(
                        text = stringResource(R.string.water_goal_reached),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("water_goal_reached"),
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(
                        R.string.water_streak_current,
                        formatWaterStreakDays(resources, streak.currentDays),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(
                        R.string.water_streak_best,
                        formatWaterStreakDays(resources, streak.bestDays),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (streak.bestDays == 0L) {
                    Text(
                        text = stringResource(R.string.water_streak_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onAddGlass,
                    enabled = canWrite,
                    modifier = Modifier.weight(1f).testTag("water_quick_glass"),
                ) {
                    Text(stringResource(R.string.water_add_glass))
                }
                OutlinedButton(
                    onClick = onAddSip,
                    enabled = canWrite,
                    modifier = Modifier.weight(1f).testTag("water_quick_sip"),
                ) {
                    Text(stringResource(R.string.water_add_sip))
                }
            }
            Button(
                onClick = onAddWater,
                enabled = canWrite,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.water_add_button))
            }
            if (quickAddFailed) {
                Text(
                    text = stringResource(R.string.water_error_save),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("water_quick_add_error"),
                )
            }
        }
    }
}

@Composable
private fun FoodCard(
    events: List<FoodEvent>,
    saveFailed: Boolean,
    canWrite: Boolean,
    onAddMainMeal: () -> Unit,
    onAddSnack: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.food_card_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onAddMainMeal,
                    enabled = canWrite,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.food_button_main))
                }
                OutlinedButton(
                    onClick = onAddSnack,
                    enabled = canWrite,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.food_button_snack))
                }
            }
            if (saveFailed) {
                Text(
                    text = stringResource(R.string.food_history_save_error),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (events.isEmpty()) {
                Text(
                    text = stringResource(R.string.food_empty_today),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    events.forEach { event ->
                        FoodEventRow(event = event)
                    }
                }
            }
        }
    }
}

@Composable
private fun FoodEventRow(event: FoodEvent) {
    val time = entryTimeFormat.format(event.localTime)
    val type = stringResource(
        when (event.eventType) {
            FoodEventType.MAIN -> R.string.food_type_main
            FoodEventType.SNACK -> R.string.food_type_snack
        },
    )
    Text(
        text = stringResource(R.string.food_event_label, time, type),
        style = MaterialTheme.typography.bodyLarge,
    )
}
