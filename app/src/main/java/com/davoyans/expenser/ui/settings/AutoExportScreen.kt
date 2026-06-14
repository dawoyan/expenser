package com.davoyans.expenser.ui.settings

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.repository.AutoPayRepository
import com.davoyans.expenser.data.repository.CategoryRepository
import com.davoyans.expenser.data.repository.CurrencyRepository
import com.davoyans.expenser.data.repository.ExchangeRateRepository
import com.davoyans.expenser.data.repository.ExpenseRepository
import com.davoyans.expenser.data.repository.MoneySourceRepository
import com.davoyans.expenser.data.repository.PlaceRepository
import com.davoyans.expenser.data.repository.SubcategoryRepository
import com.davoyans.expenser.data.repository.ToPayRepository
import com.davoyans.expenser.workers.AutoExportWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

// ─── Settings model (SharedPreferences-backed) ───────────────────────────────

private const val PREFS = "expenser_auto_export"
private const val KEY_ENABLED = "enabled"
private const val KEY_FREQUENCY = "frequency"
private const val KEY_FOLDER_URI = "folder_uri"
private const val KEY_LAST_STATUS = "last_status"
private const val KEY_LAST_PATH = "last_path"
private const val KEY_LAST_ERROR = "last_error"
private const val KEY_LAST_AT = "last_at"

data class AutoExportSettings(
    val enabled: Boolean = false,
    val frequency: String = "DAILY",
    val folderUri: String? = null,
    val lastStatus: String = "NEVER",
    val lastPath: String? = null,
    val lastError: String? = null,
    val lastAt: Long? = null,
    val exporting: Boolean = false
)

class AutoExportViewModel(
    private val expenseRepo: ExpenseRepository,
    private val categoryRepo: CategoryRepository,
    private val moneySourceRepo: MoneySourceRepository,
    private val placeRepo: PlaceRepository,
    private val subcategoryRepo: SubcategoryRepository,
    private val toPayRepo: ToPayRepository,
    private val autoPayRepo: AutoPayRepository,
    private val currencyRepo: CurrencyRepository,
    private val exchangeRateRepo: ExchangeRateRepository
) : ViewModel() {

    private val _state = MutableStateFlow(AutoExportSettings())
    val state: StateFlow<AutoExportSettings> = _state.asStateFlow()

    fun loadPrefs(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _state.value = AutoExportSettings(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            frequency = prefs.getString(KEY_FREQUENCY, "DAILY") ?: "DAILY",
            folderUri = prefs.getString(KEY_FOLDER_URI, null),
            lastStatus = prefs.getString(KEY_LAST_STATUS, "NEVER") ?: "NEVER",
            lastPath = prefs.getString(KEY_LAST_PATH, null),
            lastError = prefs.getString(KEY_LAST_ERROR, null),
            lastAt = prefs.getLong(KEY_LAST_AT, 0).takeIf { it > 0 }
        )
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        _state.update { it.copy(enabled = enabled) }
        savePrefs(context)
        if (enabled) AutoExportWorker.schedule(context, _state.value.frequency)
        else AutoExportWorker.cancel(context)
    }

    fun setFrequency(context: Context, freq: String) {
        _state.update { it.copy(frequency = freq) }
        savePrefs(context)
        if (_state.value.enabled) AutoExportWorker.schedule(context, freq)
    }

    fun setFolderUri(context: Context, uri: Uri) {
        context.contentResolver.takePersistableUriPermission(
            uri,
            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
        _state.update { it.copy(folderUri = uri.toString()) }
        savePrefs(context)
    }

    fun exportNow(context: Context) = viewModelScope.launch(Dispatchers.IO) {
        val folderUri = _state.value.folderUri ?: run {
            _state.update { it.copy(lastStatus = "FAILED", lastError = "No export folder selected") }
            savePrefs(context)
            return@launch
        }
        _state.update { it.copy(exporting = true) }
        try {
            val path = AutoExportWorker.doExportNow(context, Uri.parse(folderUri), expenseRepo, categoryRepo, moneySourceRepo, placeRepo, subcategoryRepo, toPayRepo, autoPayRepo, currencyRepo, exchangeRateRepo)
            val now = System.currentTimeMillis()
            _state.update { it.copy(exporting = false, lastStatus = "SUCCESS", lastPath = path, lastError = null, lastAt = now) }
        } catch (e: Exception) {
            _state.update { it.copy(exporting = false, lastStatus = "FAILED", lastError = e.message) }
        }
        savePrefs(context)
    }

    private fun savePrefs(context: Context) {
        val s = _state.value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, s.enabled)
            .putString(KEY_FREQUENCY, s.frequency)
            .putString(KEY_FOLDER_URI, s.folderUri)
            .putString(KEY_LAST_STATUS, s.lastStatus)
            .putString(KEY_LAST_PATH, s.lastPath)
            .putString(KEY_LAST_ERROR, s.lastError)
            .putLong(KEY_LAST_AT, s.lastAt ?: 0)
            .apply()
    }
}

// ─── Screen ───────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoExportScreen(vm: AutoExportViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(Unit) { vm.loadPrefs(context) }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { vm.setFolderUri(context, it) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Auto Export") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }
            )
        }
    ) { padding ->
        Column(
            Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Enable toggle
            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(16.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Enable Auto Export", fontWeight = FontWeight.SemiBold)
                        Text("Automatically export CSV zip to Documents", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = state.enabled, onCheckedChange = { vm.setEnabled(context, it) })
                }
            }

            // Export folder
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Export Folder", fontWeight = FontWeight.SemiBold)
                    if (state.folderUri != null) {
                        Text(state.folderUri!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text("No folder selected. Choose Documents or another folder.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    OutlinedButton(onClick = { folderPicker.launch(null) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.FolderOpen, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Choose Folder")
                    }
                }
            }

            // Frequency
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Export Frequency", fontWeight = FontWeight.SemiBold)
                    listOf("DAILY", "WEEKLY", "MONTHLY").forEach { freq ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            RadioButton(selected = state.frequency == freq, onClick = { vm.setFrequency(context, freq) })
                            Text(freq.lowercase().replaceFirstChar { it.uppercase() }, Modifier.padding(start = 4.dp))
                        }
                    }
                }
            }

            // Last export status
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Last Export", fontWeight = FontWeight.SemiBold)
                    Text("Status: ${state.lastStatus}", style = MaterialTheme.typography.bodySmall)
                    val lastAtMs = state.lastAt
                    if (lastAtMs != null) {
                        val dt = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(lastAtMs), java.time.ZoneId.systemDefault())
                        Text("Time: ${dt.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))}", style = MaterialTheme.typography.bodySmall)
                    }
                    state.lastPath?.let { Text("File: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    state.lastError?.let { Text("Error: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                }
            }

            // Export now button
            Button(
                onClick = { vm.exportNow(context) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !state.exporting && state.folderUri != null
            ) {
                if (state.exporting) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Exporting…")
                } else {
                    Icon(Icons.Default.CloudUpload, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Export Now")
                }
            }
        }
    }
}
