package com.davoyans.expenser.ui.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class ToPayDefaultsViewModel(private val prefs: SharedPreferences) : ViewModel() {
    companion object {
        const val PREF_DEFAULT_REMINDER = "topay_default_reminder_enabled"
        const val PREF_DEFAULT_HOUR = "topay_default_reminder_hour"
        const val PREF_DEFAULT_RECURRENCE = "topay_default_recurrence"
    }

    private val _reminderEnabled = MutableStateFlow(prefs.getBoolean(PREF_DEFAULT_REMINDER, true))
    val reminderEnabled = _reminderEnabled.asStateFlow()

    private val _reminderHour = MutableStateFlow(prefs.getInt(PREF_DEFAULT_HOUR, 9))
    val reminderHour = _reminderHour.asStateFlow()

    private val _recurrenceType = MutableStateFlow(prefs.getString(PREF_DEFAULT_RECURRENCE, "NONE") ?: "NONE")
    val recurrenceType = _recurrenceType.asStateFlow()

    fun setReminderEnabled(v: Boolean) {
        prefs.edit().putBoolean(PREF_DEFAULT_REMINDER, v).apply()
        _reminderEnabled.value = v
    }

    fun setReminderHour(h: Int) {
        prefs.edit().putInt(PREF_DEFAULT_HOUR, h).apply()
        _reminderHour.value = h
    }

    fun setRecurrenceType(r: String) {
        prefs.edit().putString(PREF_DEFAULT_RECURRENCE, r).apply()
        _recurrenceType.value = r
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToPayDefaultsScreen(vm: ToPayDefaultsViewModel, onBack: () -> Unit) {
    val reminderEnabled by vm.reminderEnabled.collectAsState()
    val reminderHour by vm.reminderHour.collectAsState()
    val recurrenceType by vm.recurrenceType.collectAsState()

    val recurrenceOptions = listOf("NONE" to "None", "MONTHLY" to "Monthly", "YEARLY" to "Yearly", "EXACT_DATE" to "Exact date")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("To Pay Defaults") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }
            )
        }
    ) { padding ->
        LazyColumn(Modifier.padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("Default settings applied when creating new To Pay items.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
            }

            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text("Reminder enabled", style = MaterialTheme.typography.bodyLarge)
                        Text("Show notification on due date", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = reminderEnabled, onCheckedChange = { vm.setReminderEnabled(it) })
                }
            }

            item {
                if (reminderEnabled) {
                    Text("Default reminder hour: ${"$reminderHour:00"}", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = reminderHour.toFloat(),
                        onValueChange = { vm.setReminderHour(it.toInt()) },
                        valueRange = 6f..22f,
                        steps = 15
                    )
                }
            }

            item {
                Text("Default recurrence", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            }

            recurrenceOptions.forEach { (code, label) ->
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        RadioButton(selected = recurrenceType == code, onClick = { vm.setRecurrenceType(code) })
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            item { Spacer(Modifier.height(40.dp)) }
        }
    }
}
