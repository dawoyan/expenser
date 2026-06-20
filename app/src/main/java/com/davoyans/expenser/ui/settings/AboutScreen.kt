package com.davoyans.expenser.ui.settings

import android.content.SharedPreferences
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.BuildConfig
import com.davoyans.expenser.data.entity.AppLogEntity
import com.davoyans.expenser.data.repository.LogRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class AboutViewModel(
    private val logRepo: LogRepository,
    private val prefs: SharedPreferences
) : ViewModel() {

    val logs: StateFlow<List<AppLogEntity>> = logRepo.getRecent(200)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    var currentLevel by mutableStateOf(
        prefs.getString("log_level", "ERROR") ?: "ERROR"
    )
        private set

    fun setLogLevel(level: String) {
        currentLevel = level
        prefs.edit().putString("log_level", level).apply()
        LogRepository.currentMinLevel = level
    }

    fun clearAll() = viewModelScope.launch { logRepo.clearAll() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    vm: AboutViewModel,
    onBack: () -> Unit,
    onViewLogs: () -> Unit
) {
    val logs by vm.logs.collectAsState()
    var showConfirmClear by remember { mutableStateOf(false) }
    var levelMenuExpanded by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("About Expenser") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxWidth()
        ) {
            item { SettingsGroup("App") }
            item {
                ListItem(
                    headlineContent = { Text("Version") },
                    supportingContent = { Text("${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})  ·  ${BuildConfig.BUILD_TIME}") },
                    leadingContent = { Icon(Icons.Default.Info, null) }
                )
                HorizontalDivider(Modifier.padding(start = 72.dp))
            }
            item {
                ListItem(
                    headlineContent = { Text("Database version") },
                    supportingContent = { Text("12") },
                    leadingContent = { Icon(Icons.Default.Storage, null) }
                )
                HorizontalDivider(Modifier.padding(start = 72.dp))
            }

            item { SettingsGroup("Logging") }
            item {
                ExposedDropdownMenuBox(
                    expanded = levelMenuExpanded,
                    onExpandedChange = { levelMenuExpanded = it }
                ) {
                    ListItem(
                        modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                        headlineContent = { Text("Log level") },
                        supportingContent = { Text("Only entries at or above this level are stored") },
                        leadingContent = { Icon(Icons.Default.BugReport, null) },
                        trailingContent = {
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Text(vm.currentLevel, style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.Default.ArrowDropDown, null)
                            }
                        }
                    )
                    ExposedDropdownMenu(
                        expanded = levelMenuExpanded,
                        onDismissRequest = { levelMenuExpanded = false }
                    ) {
                        LogRepository.LEVELS.forEach { level ->
                            DropdownMenuItem(
                                text = { Text(level) },
                                onClick = { vm.setLogLevel(level); levelMenuExpanded = false },
                                trailingIcon = if (level == vm.currentLevel) {
                                    { Icon(Icons.Default.Check, null) }
                                } else null
                            )
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(start = 72.dp))
            }
            item {
                SettingsItem(
                    Icons.AutoMirrored.Filled.List,
                    "View debug logs",
                    "${logs.size} recent entries  ·  current level: ${vm.currentLevel}",
                    onViewLogs
                )
            }
            item {
                SettingsItem(
                    Icons.Default.DeleteSweep,
                    "Clear all logs",
                    "Remove all stored log entries"
                ) { showConfirmClear = true }
            }
        }
    }

    if (showConfirmClear) {
        AlertDialog(
            onDismissRequest = { showConfirmClear = false },
            title = { Text("Clear all logs?") },
            confirmButton = {
                TextButton(onClick = { vm.clearAll(); showConfirmClear = false }) {
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { showConfirmClear = false }) { Text("Cancel") } }
        )
    }
}
