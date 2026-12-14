package com.example.daybalance

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.daybalance.domain.time.DeviceTimeChanges
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.example.daybalance.data.reminders.WeightReminderScheduler
import com.example.daybalance.ui.navigation.DayBalanceRoot
import com.example.daybalance.ui.theme.DayBalanceTheme
import com.example.daybalance.ui.theme.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var reminderOpensWeight by mutableStateOf<Boolean?>(null)

    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            DeviceTimeChanges.invalidate()
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(this, timeReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
    }

    override fun onResume() {
        super.onResume()
        DeviceTimeChanges.invalidate()
        lifecycleScope.launch {
            try {
                WeightReminderScheduler.getInstance(applicationContext).restore()
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                Log.w(WeightReminderScheduler.TAG, "Could not restore the weight reminder", failure)
            }
        }
    }

    override fun onStop() {
        unregisterReceiver(timeReceiver)
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val key = WeightReminderScheduler.EXTRA_OPEN_WEIGHT
        reminderOpensWeight = when {
            savedInstanceState?.containsKey(key) == true -> savedInstanceState.getBoolean(key)
            savedInstanceState == null && intent.hasExtra(key) -> intent.getBooleanExtra(key, false)
            else -> null
        }
        enableEdgeToEdge()
        setContent {
            var themeMode by rememberSaveable { mutableStateOf(ThemeMode.SYSTEM) }
            val darkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            SideEffect {
                val barStyle = SystemBarStyle.auto(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT,
                ) { darkTheme }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }
            DayBalanceTheme(darkTheme = darkTheme) {
                DayBalanceRoot(
                    themeMode = themeMode,
                    onThemeModeChange = { themeMode = it },
                    reminderOpensWeight = reminderOpensWeight,
                    onReminderNavigationHandled = { reminderOpensWeight = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val key = WeightReminderScheduler.EXTRA_OPEN_WEIGHT
        if (intent.hasExtra(key)) reminderOpensWeight = intent.getBooleanExtra(key, false)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        reminderOpensWeight?.let { outState.putBoolean(WeightReminderScheduler.EXTRA_OPEN_WEIGHT, it) }
    }
}
