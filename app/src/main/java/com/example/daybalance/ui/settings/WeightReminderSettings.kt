package com.example.daybalance.ui.settings

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.daybalance.R
import com.example.daybalance.data.reminders.ReminderAccess
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val reminderLocale = Locale.forLanguageTag("ru-RU")
private val reminderTimeFormat = DateTimeFormatter.ofPattern("HH:mm", reminderLocale)
private fun DayOfWeek.reminderLabel(): String =
    getDisplayName(TextStyle.FULL_STANDALONE, reminderLocale).replaceFirstChar { it.titlecase(reminderLocale) }

@Composable
internal fun WeightReminderSettingsSection(
    model: WeightReminderViewModel = viewModel(),
    duringOnboarding: Boolean = false,
    canEdit: Boolean = true,
) {
    val context = LocalContext.current
    val state by model.state.collectAsStateWithLifecycle()
    val enabled = canEdit && state.loaded && !state.busy && !state.requestingPermission
    val settings = state.settings
    val checked = settings.enabled && (!duringOnboarding || state.access == ReminderAccess.ALLOWED)
    var showDays by rememberSaveable { mutableStateOf(false) }
    var showTime by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(), model::onPermissionResult,
    )
    LifecycleResumeEffect(model) {
        model.refresh()
        onPauseOrDispose {}
    }

    if (!duringOnboarding) HorizontalDivider()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!duringOnboarding) {
            Text(stringResource(R.string.weight_reminder_title), style = MaterialTheme.typography.titleMedium)
        }
        Row(
            modifier = Modifier.fillMaxWidth().toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = { model.setEnabled(it) { permission.launch(Manifest.permission.POST_NOTIFICATIONS) } },
            ).testTag("weight_reminder_switch"),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.weight_reminder_switch), modifier = Modifier.weight(1f))
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
        when (state.access) {
            ReminderAccess.PERMISSION_REQUIRED, ReminderAccess.BLOCKED -> {
                Text(
                    stringResource(
                        if (state.access == ReminderAccess.PERMISSION_REQUIRED) R.string.weight_reminder_permission
                        else R.string.weight_reminder_blocked,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("weight_reminder_warning"),
                )
                TextButton(onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                    )
                }) {
                    Text(stringResource(R.string.weight_reminder_system_settings))
                }
            }
            ReminderAccess.ALLOWED, null -> Unit
        }
        if (state.failed) {
            Text(
                stringResource(R.string.weight_reminder_error),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!state.loaded) {
                TextButton(onClick = model::refresh) { Text(stringResource(R.string.weight_reminder_retry)) }
            }
        }
        Text(stringResource(R.string.weight_reminder_day))
        Box {
            OutlinedButton(onClick = { showDays = true }, enabled = enabled, modifier = Modifier.testTag("weight_reminder_day")) {
                Text(settings.day.reminderLabel())
            }
            DropdownMenu(expanded = showDays, onDismissRequest = { showDays = false }) {
                DayOfWeek.entries.forEach { day ->
                    DropdownMenuItem(text = { Text(day.reminderLabel()) }, onClick = {
                        showDays = false
                        model.update(settings.copy(day = day))
                    })
                }
            }
        }
        Text(stringResource(R.string.weight_reminder_time))
        OutlinedButton(onClick = { showTime = true }, enabled = enabled, modifier = Modifier.testTag("weight_reminder_time")) {
            Text(settings.time.format(reminderTimeFormat))
        }
    }

    if (showTime) {
        var hours by rememberSaveable { mutableStateOf(settings.time.hour.toString().padStart(2, '0')) }
        var minutes by rememberSaveable { mutableStateOf(settings.time.minute.toString().padStart(2, '0')) }
        val hour = hours.toIntOrNull()?.takeIf { it in 0..23 }
        val minute = minutes.toIntOrNull()?.takeIf { it in 0..59 }
        AlertDialog(
            onDismissRequest = { showTime = false },
            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(0.98f),
            properties = DialogProperties(usePlatformDefaultWidth = false),
            title = { Text(stringResource(R.string.weight_reminder_time)) },
            text = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = hours,
                        onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) hours = it },
                        label = { Text(stringResource(R.string.weight_reminder_hours)) },
                        isError = hours.isNotEmpty() && hour == null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f).testTag("weight_reminder_hours_input"),
                    )
                    OutlinedTextField(
                        value = minutes,
                        onValueChange = { if (it.length <= 2 && it.all(Char::isDigit)) minutes = it },
                        label = { Text(stringResource(R.string.weight_reminder_minutes)) },
                        isError = minutes.isNotEmpty() && minute == null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f).testTag("weight_reminder_minutes_input"),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = enabled && hour != null && minute != null,
                    onClick = {
                        showTime = false
                        model.update(settings.copy(time = LocalTime.of(checkNotNull(hour), checkNotNull(minute))))
                    },
                ) { Text(stringResource(R.string.onboarding_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showTime = false }) { Text(stringResource(R.string.water_dialog_cancel)) }
            },
        )
    }
}
