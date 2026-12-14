package com.example.daybalance.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.example.daybalance.R

@Composable
internal fun InitialMaximumDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("initial_maximum_dialog"),
        text = { Text(stringResource(R.string.initial_maximum_message)) },
        confirmButton = {
            Column {
                Button(onClick = onConfirm, modifier = Modifier.fillMaxWidth().testTag("increase_initial_maximum")) {
                    Text(stringResource(R.string.initial_maximum_increase))
                }
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().testTag("edit_initial_goal")) {
                    Text(stringResource(R.string.initial_maximum_edit_goal))
                }
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().testTag("cancel_initial_maximum")) {
                    Text(stringResource(R.string.water_dialog_cancel))
                }
            }
        },
    )
}
