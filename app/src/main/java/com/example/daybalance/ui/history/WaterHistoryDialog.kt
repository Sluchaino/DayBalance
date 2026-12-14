package com.example.daybalance.ui.history

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.daybalance.R
import com.example.daybalance.ui.components.WaterDialog

@Composable
internal fun WaterHistoryDialog(action: HistoryAction, viewModel: HistoryViewModel) {
    when (val mutation = action.mutation) {
        is HistoryMutation.Save -> {
            val form = mutation.form
            WaterDialog(
                inputType = form.inputType,
                input = form.quantity,
                inputError = form.quantityError,
                calculatedVolumeMl = action.previewMl,
                saveFailed = false,
                isSaving = action.busy,
                onInputTypeChange = viewModel::changeInputType,
                onInputChange = viewModel::changeQuantity,
                onConfirm = viewModel::confirmAction,
                onDismiss = viewModel::dismissAction,
                title = if (form.original == null) R.string.water_dialog_title else R.string.history_edit_water,
                confirmLabel = R.string.history_save_water,
                operationError = action.error,
                compactUnits = true,
            ) {
                if (form.original == null) {
                    Text(historyDateFormatter.format(form.date))
                } else {
                    val history by viewModel.uiState.collectAsStateWithLifecycle()
                    HistoryDateSelector(
                        date = form.date,
                        today = history.today,
                        calendarTag = "water_entry_calendar",
                        onSelectDate = viewModel::changeEntryDate,
                        onPreviousDay = { viewModel.changeEntryDate(form.date.minusDays(1)) },
                        onNextDay = { viewModel.changeEntryDate(form.date.plusDays(1)) },
                        enabled = !action.busy,
                    )
                }
                OutlinedTextField(
                    value = form.time,
                    onValueChange = viewModel::changeTime,
                    label = { Text(stringResource(R.string.history_time_label)) },
                    enabled = !action.busy,
                    singleLine = true,
                    isError = action.error == R.string.history_invalid_time ||
                        action.error == R.string.history_future_time,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { viewModel.confirmAction() }),
                    modifier = Modifier.fillMaxWidth().testTag("water_history_time"),
                )
            }
        }
        is HistoryMutation.Delete -> AlertDialog(
            onDismissRequest = viewModel::dismissAction,
            title = { Text(stringResource(R.string.history_delete_confirmation)) },
            text = action.error?.let { error ->
                {
                    Text(stringResource(error), color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::confirmAction, enabled = !action.busy) {
                    Text(stringResource(R.string.history_delete_action))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissAction, enabled = !action.busy) {
                    Text(stringResource(R.string.water_dialog_cancel))
                }
            },
        )
    }
}
