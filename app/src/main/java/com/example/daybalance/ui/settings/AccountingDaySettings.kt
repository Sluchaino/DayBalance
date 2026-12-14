package com.example.daybalance.ui.settings

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.daybalance.R
import com.example.daybalance.domain.time.entryTimeFormat
import java.time.LocalTime
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountingDaySettingsSection() {
    val context = LocalContext.current
    val model: AccountingDaySettingsViewModel = viewModel(factory = AccountingDaySettingsViewModel.factory(context))
    val state by model.state.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    val time = state.time

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.accounting_day_section), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.accounting_day_description), style = MaterialTheme.typography.bodyMedium)
        if (time != null) {
            OutlinedButton(onClick = { picking = true }, enabled = !state.saving) {
                Text(stringResource(R.string.accounting_day_start_value, entryTimeFormat.format(time)))
            }
            Text(
                stringResource(R.string.accounting_day_next_transition, state.nextTransition),
                style = MaterialTheme.typography.bodyMedium,
            )
            state.nextAccountingDate?.let { date ->
                Text(stringResource(R.string.accounting_day_next_date, date), style = MaterialTheme.typography.bodySmall)
            }
            if (time == LocalTime.of(4, 0)) {
                Text(stringResource(R.string.accounting_day_example), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (state.failed) {
            Text(
                stringResource(if (time == null) R.string.accounting_day_load_error else R.string.accounting_day_save_error),
                color = MaterialTheme.colorScheme.error,
            )
            if (time == null) TextButton(onClick = model::load) { Text(stringResource(R.string.accounting_day_retry)) }
        }
    }
    if (picking && time != null) {
        val picker = rememberTimePickerState(time.hour, time.minute, is24Hour = true)
        val config = LocalConfiguration.current
        val russianConfig = remember(config) {
            Configuration(config).apply { setLocale(Locale.forLanguageTag("ru-RU")) }
        }
        val russianContext = remember(context, russianConfig) { context.createConfigurationContext(russianConfig) }
        AlertDialog(
            onDismissRequest = { picking = false },
            modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth().padding(horizontal = 12.dp),
            properties = DialogProperties(usePlatformDefaultWidth = false),
            title = { Text(stringResource(R.string.accounting_day_start)) },
            text = {
                CompositionLocalProvider(LocalConfiguration provides russianConfig, LocalContext provides russianContext) {
                    if (config.screenWidthDp < 336 || config.screenHeightDp < 500) TimeInput(picker)
                    else TimePicker(picker)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    model.save(LocalTime.of(picker.hour, picker.minute))
                    picking = false
                }) { Text(stringResource(R.string.accounting_day_save)) }
            },
            dismissButton = {
                TextButton(onClick = { picking = false }) { Text(stringResource(R.string.accounting_day_cancel)) }
            },
        )
    }
}
