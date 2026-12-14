package com.example.daybalance.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.daybalance.R
import com.example.daybalance.domain.model.WaterInputType
import com.example.daybalance.domain.water.WaterInputError

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WaterDialog(
    inputType: WaterInputType,
    input: String,
    inputError: WaterInputError?,
    calculatedVolumeMl: Long?,
    saveFailed: Boolean,
    isSaving: Boolean,
    onInputTypeChange: (WaterInputType) -> Unit,
    onInputChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    title: Int = R.string.water_dialog_title,
    confirmLabel: Int = R.string.water_dialog_add,
    operationError: Int? = null,
    compactUnits: Boolean = false,
    additionalFields: (@Composable () -> Unit)? = null,
) {
    val errorRes = waterErrorResource(inputError, saveFailed, inputType)
    val inputTypes = listOf(
        WaterInputType.ML,
        WaterInputType.GLASS,
        WaterInputType.SIP,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(0.9f),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(stringResource(title)) },
        text = {
            Column(
                modifier = if (additionalFields != null) Modifier.verticalScroll(rememberScrollState()) else Modifier,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    inputTypes.forEachIndexed { index, type ->
                        SegmentedButton(
                            selected = inputType == type,
                            onClick = { onInputTypeChange(type) },
                            enabled = !isSaving,
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = inputTypes.size,
                            ),
                            modifier = Modifier.testTag(
                                "water_input_type_${type.name.lowercase()}",
                            ),
                            icon = {
                                if (!compactUnits) SegmentedButtonDefaults.Icon(inputType == type)
                            },
                        ) {
                            val label = stringResource(waterInputTypeResource(type))
                            if (compactUnits) {
                                val display = if (type == WaterInputType.ML) stringResource(R.string.water_unit_ml) else label
                                Text(
                                    display,
                                    modifier = Modifier.clearAndSetSemantics { contentDescription = label },
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                )
                            } else {
                                Text(label)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = onInputChange,
                    label = { Text(stringResource(waterInputLabelResource(inputType))) },
                    singleLine = true,
                    enabled = !isSaving,
                    isError = errorRes != null,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = if (additionalFields == null) ImeAction.Done else ImeAction.Next,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { if (!isSaving && additionalFields == null) onConfirm() },
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("water_dialog_quantity"),
                )
                if (calculatedVolumeMl != null) {
                    Text(
                        text = stringResource(R.string.water_dialog_total, calculatedVolumeMl),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.testTag("water_dialog_total"),
                    )
                }
                additionalFields?.invoke()
                val displayedError = errorRes ?: operationError
                if (displayedError != null) {
                    Text(
                        text = stringResource(displayedError),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !isSaving) {
                Text(stringResource(confirmLabel))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text(stringResource(R.string.water_dialog_cancel))
            }
        },
    )
}

private fun waterInputTypeResource(inputType: WaterInputType): Int = when (inputType) {
    WaterInputType.ML -> R.string.water_input_type_ml
    WaterInputType.GLASS -> R.string.water_input_type_glass
    WaterInputType.SIP -> R.string.water_input_type_sip
}

private fun waterInputLabelResource(inputType: WaterInputType): Int = when (inputType) {
    WaterInputType.ML -> R.string.water_dialog_amount_label
    WaterInputType.GLASS -> R.string.water_dialog_glass_label
    WaterInputType.SIP -> R.string.water_dialog_sip_label
}

private fun waterErrorResource(
    error: WaterInputError?,
    saveFailed: Boolean,
    inputType: WaterInputType,
): Int? = when {
    saveFailed -> R.string.water_error_save
    error == null -> null
    error == WaterInputError.EMPTY -> R.string.water_error_empty
    error == WaterInputError.NOT_A_NUMBER -> R.string.water_error_not_a_number
    error == WaterInputError.NOT_INTEGER -> R.string.water_error_not_integer
    error == WaterInputError.NOT_POSITIVE -> R.string.water_error_not_positive
    error == WaterInputError.TOO_LARGE && inputType != WaterInputType.ML ->
        R.string.water_error_too_large_units
    error == WaterInputError.TOO_LARGE -> R.string.water_error_too_large
    else -> null
}
