package com.example.daybalance.ui.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.example.daybalance.ui.components.InitialMaximumDialog
import com.example.daybalance.domain.progression.ProgressionInputError
import com.example.daybalance.domain.water.MAX_DAILY_WATER_GOAL_ML
import com.example.daybalance.domain.water.MAX_GLASS_VOLUME_ML
import com.example.daybalance.domain.water.MAX_SIP_VOLUME_ML
import com.example.daybalance.domain.water.MIN_DAILY_WATER_GOAL_ML
import com.example.daybalance.domain.water.MIN_GLASS_VOLUME_ML
import com.example.daybalance.domain.water.MIN_SIP_VOLUME_ML
import com.example.daybalance.domain.water.WaterInputError
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun WaterSettingsScreen(
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    val context = LocalContext.current
    val viewModel: WaterSettingsViewModel = viewModel(
        factory = WaterSettingsViewModel.factory(context.applicationContext),
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val savedGoalChange = uiState.savedGoalChange
    val savedMessage = when {
        savedGoalChange == null -> stringResource(R.string.water_settings_saved)
        savedGoalChange.appliedImmediately ->
            stringResource(R.string.water_settings_saved_goal_now)
        uiState.savedGoalChanged -> stringResource(
            R.string.water_settings_saved_goal_scheduled,
            formatGoalDate(savedGoalChange.effectiveDateEpochDay),
        )
        else -> stringResource(
            R.string.water_settings_saved_progression_scheduled,
            formatGoalDate(savedGoalChange.effectiveDateEpochDay),
        )
    }

    LaunchedEffect(uiState.isSaved) {
        if (uiState.isSaved) {
            Toast.makeText(context, savedMessage, Toast.LENGTH_SHORT).show()
            onSaved()
        }
    }

    if (uiState.pendingMaximumGoalMl != null) {
        InitialMaximumDialog(viewModel::confirmInitialMaximum, viewModel::dismissInitialMaximum)
    }

    WaterSettingsScreenContent(
        uiState = uiState,
        onGoalChange = viewModel::updateGoalInput,
        onStepChange = viewModel::updateStepInput,
        onPeriodChange = viewModel::updatePeriodInput,
        onMaxGoalChange = viewModel::updateMaxGoalInput,
        onGlassVolumeChange = viewModel::updateGlassVolumeInput,
        onSipVolumeChange = viewModel::updateSipVolumeInput,
        onSave = viewModel::save,
        onBack = onBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WaterSettingsScreenContent(
    uiState: WaterSettingsUiState,
    onGoalChange: (String) -> Unit,
    onStepChange: (String) -> Unit,
    onPeriodChange: (String) -> Unit,
    onMaxGoalChange: (String) -> Unit,
    onGlassVolumeChange: (String) -> Unit,
    onSipVolumeChange: (String) -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().testTag("water_settings_screen"),
    ) {
        TopAppBar(
            title = { Text(stringResource(R.string.water_settings_title)) },
            actions = {
                TextButton(
                    onClick = onBack,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.testTag("water_settings_back"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.navigate_back))
                }
            },
            // The outer Scaffold already applies the system bar insets for the content.
            windowInsets = WindowInsets(0, 0, 0, 0),
        )
        if (uiState.isLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = stringResource(R.string.water_settings_description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (uiState.isObservationMode) {
                    Text(
                        text = stringResource(R.string.water_settings_observation_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("water_settings_observation_hint"),
                    )
                }

                Text(
                    text = stringResource(R.string.water_settings_progression_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.testTag("water_settings_progression_title"),
                )
                Text(
                    text = stringResource(R.string.water_settings_progression_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = uiState.goalInput,
                    onValueChange = onGoalChange,
                    label = { Text(stringResource(R.string.water_settings_goal_label)) },
                    singleLine = true,
                    enabled = !uiState.isSaving,
                    isError = uiState.goalError != null,
                    supportingText = {
                        GoalSupportingText(uiState = uiState)
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("water_settings_goal_input"),
                )
                OutlinedTextField(
                    value = uiState.stepInput,
                    onValueChange = onStepChange,
                    label = { Text(stringResource(R.string.water_settings_step_label)) },
                    singleLine = true,
                    enabled = !uiState.isSaving,
                    isError = uiState.stepError != null,
                    supportingText = uiState.stepError?.let { error ->
                        {
                            Text(
                                text = stepErrorText(error),
                                modifier = Modifier.testTag("water_settings_step_error"),
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("water_settings_step_input"),
                )
                OutlinedTextField(
                    value = uiState.periodInput,
                    onValueChange = onPeriodChange,
                    label = { Text(stringResource(R.string.water_settings_period_label)) },
                    singleLine = true,
                    enabled = !uiState.isSaving,
                    isError = uiState.periodError != null,
                    supportingText = uiState.periodError?.let { error ->
                        {
                            Text(
                                text = periodErrorText(error),
                                modifier = Modifier.testTag("water_settings_period_error"),
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("water_settings_period_input"),
                )
                OutlinedTextField(
                    value = uiState.maxGoalInput,
                    onValueChange = onMaxGoalChange,
                    label = { Text(stringResource(R.string.water_settings_max_label)) },
                    singleLine = true,
                    enabled = !uiState.isSaving,
                    isError = uiState.maxGoalError != null,
                    supportingText = uiState.maxGoalError?.let { error ->
                        {
                            Text(
                                text = maxGoalErrorText(error),
                                modifier = Modifier.testTag("water_settings_max_error"),
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("water_settings_max_input"),
                )
                if (uiState.nextIncreaseEpochDay != null) {
                    Text(
                        text = stringResource(
                            R.string.water_settings_next_increase,
                            formatGoalDate(uiState.nextIncreaseEpochDay),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("water_settings_next_increase"),
                    )
                }

                Text(
                    text = stringResource(R.string.water_settings_volumes_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                OutlinedTextField(
                    value = uiState.glassVolumeInput,
                    onValueChange = onGlassVolumeChange,
                    label = { Text(stringResource(R.string.water_settings_glass_label)) },
                    singleLine = true,
                    enabled = !uiState.isSaving,
                    isError = uiState.glassVolumeError != null,
                    supportingText = uiState.glassVolumeError?.let { error ->
                        {
                            Text(
                                text = glassVolumeErrorText(error),
                                modifier = Modifier.testTag("water_settings_glass_error"),
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("water_settings_glass_input"),
                )
                OutlinedTextField(
                    value = uiState.sipVolumeInput,
                    onValueChange = onSipVolumeChange,
                    label = { Text(stringResource(R.string.water_settings_sip_label)) },
                    singleLine = true,
                    enabled = !uiState.isSaving,
                    isError = uiState.sipVolumeError != null,
                    supportingText = uiState.sipVolumeError?.let { error ->
                        {
                            Text(
                                text = sipVolumeErrorText(error),
                                modifier = Modifier.testTag("water_settings_sip_error"),
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { if (!uiState.isSaving) onSave() },
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("water_settings_sip_input"),
                )
                Button(
                    onClick = onSave,
                    enabled = !uiState.isSaving,
                    modifier = Modifier.fillMaxWidth().testTag("water_settings_save"),
                ) {
                    Text(
                        stringResource(
                            if (uiState.isSaving) {
                                R.string.water_settings_saving
                            } else {
                                R.string.water_settings_save
                            },
                        ),
                    )
                }
                if (uiState.saveFailed) {
                    Text(
                        text = stringResource(R.string.water_settings_save_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("water_settings_save_error"),
                    )
                }
            }
        }
    }
}

@Composable
private fun GoalSupportingText(uiState: WaterSettingsUiState) {
    val error = uiState.goalError
    when {
        error != null -> Text(
            text = goalErrorText(error),
            modifier = Modifier.testTag("water_settings_goal_error"),
        )
        uiState.pendingGoal != null -> Text(
            text = stringResource(
                R.string.water_settings_goal_pending,
                formatGoalDate(uiState.pendingGoal.effectiveDateEpochDay),
                uiState.pendingGoal.goalMl,
            ),
            modifier = Modifier.testTag("water_settings_goal_pending"),
        )
        uiState.hasExistingGoal -> Text(
            text = stringResource(R.string.water_settings_goal_hint_change),
            modifier = Modifier.testTag("water_settings_goal_hint"),
        )
        else -> Text(
            text = stringResource(R.string.water_settings_goal_hint_unset),
            modifier = Modifier.testTag("water_settings_goal_hint"),
        )
    }
}

@Composable
private fun goalErrorText(error: WaterInputError): String = when (error) {
    WaterInputError.EMPTY -> stringResource(R.string.water_settings_goal_empty)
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
private fun stepErrorText(error: ProgressionInputError): String = when (error) {
    ProgressionInputError.EMPTY -> stringResource(R.string.water_settings_step_empty)
    ProgressionInputError.NOT_A_NUMBER -> stringResource(R.string.water_error_not_a_number)
    ProgressionInputError.NOT_INTEGER -> stringResource(R.string.water_error_not_integer)
    ProgressionInputError.NEGATIVE,
    ProgressionInputError.NOT_POSITIVE,
    -> stringResource(R.string.water_settings_step_negative)
    ProgressionInputError.TOO_LARGE -> stringResource(
        R.string.water_settings_step_range,
        MAX_DAILY_WATER_GOAL_ML,
    )
    ProgressionInputError.MAX_LESS_THAN_BASE -> stringResource(
        R.string.water_settings_step_negative,
    )
}

@Composable
private fun periodErrorText(error: ProgressionInputError): String = when (error) {
    ProgressionInputError.EMPTY -> stringResource(R.string.water_settings_period_empty)
    ProgressionInputError.NOT_A_NUMBER -> stringResource(R.string.water_error_not_a_number)
    ProgressionInputError.NOT_INTEGER -> stringResource(R.string.water_error_not_integer)
    ProgressionInputError.NEGATIVE,
    ProgressionInputError.NOT_POSITIVE,
    -> stringResource(R.string.water_settings_period_positive)
    ProgressionInputError.TOO_LARGE -> stringResource(R.string.water_settings_period_too_large)
    ProgressionInputError.MAX_LESS_THAN_BASE -> stringResource(
        R.string.water_settings_period_positive,
    )
}

@Composable
private fun maxGoalErrorText(error: ProgressionInputError): String = when (error) {
    ProgressionInputError.EMPTY -> stringResource(R.string.water_settings_max_empty)
    ProgressionInputError.NOT_A_NUMBER -> stringResource(R.string.water_error_not_a_number)
    ProgressionInputError.NOT_INTEGER -> stringResource(R.string.water_error_not_integer)
    ProgressionInputError.NEGATIVE,
    ProgressionInputError.NOT_POSITIVE,
    ProgressionInputError.TOO_LARGE,
    -> stringResource(
        R.string.water_settings_max_range,
        MIN_DAILY_WATER_GOAL_ML,
        MAX_DAILY_WATER_GOAL_ML,
    )
    ProgressionInputError.MAX_LESS_THAN_BASE ->
        stringResource(R.string.water_settings_max_below_goal)
}

@Composable
private fun glassVolumeErrorText(error: WaterInputError): String = when (error) {
    WaterInputError.EMPTY -> stringResource(R.string.water_settings_glass_empty)
    WaterInputError.NOT_INTEGER -> stringResource(R.string.water_error_not_integer)
    WaterInputError.NOT_A_NUMBER -> stringResource(R.string.water_error_not_a_number)
    WaterInputError.NOT_POSITIVE,
    WaterInputError.TOO_LARGE,
    -> stringResource(
        R.string.water_settings_glass_range,
        MIN_GLASS_VOLUME_ML,
        MAX_GLASS_VOLUME_ML,
    )
}

@Composable
private fun sipVolumeErrorText(error: WaterInputError): String = when (error) {
    WaterInputError.EMPTY -> stringResource(R.string.water_settings_sip_empty)
    WaterInputError.NOT_INTEGER -> stringResource(R.string.water_error_not_integer)
    WaterInputError.NOT_A_NUMBER -> stringResource(R.string.water_error_not_a_number)
    WaterInputError.NOT_POSITIVE,
    WaterInputError.TOO_LARGE,
    -> stringResource(
        R.string.water_settings_sip_range,
        MIN_SIP_VOLUME_ML,
        MAX_SIP_VOLUME_ML,
    )
}

private val goalDateFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")

private fun formatGoalDate(epochDay: Long): String =
    LocalDate.ofEpochDay(epochDay).format(goalDateFormatter)
