package com.davoyans.expenser.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.dao.*
import com.davoyans.expenser.data.db.AppDatabase
import com.davoyans.expenser.data.entity.*
import com.davoyans.expenser.data.entity.PlaceFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.Instant

data class ImportSettingsPreview(
    val categories: Int,
    val subcategories: Int,
    val places: Int,
    val moneySources: Int,
    val currencies: Int,
    val exchangeRates: Int,
    val exportedAt: String,
    val appVersion: String
)

sealed class ImportSettingsState {
    object Idle : ImportSettingsState()
    data class Preview(val summary: ImportSettingsPreview, val uri: Uri) : ImportSettingsState()
    object Importing : ImportSettingsState()
    data class Done(val message: String) : ImportSettingsState()
    data class Error(val message: String) : ImportSettingsState()
}

class ImportSettingsViewModel(private val db: AppDatabase) : ViewModel() {

    private val _state = MutableStateFlow<ImportSettingsState>(ImportSettingsState.Idle)
    val state = _state.asStateFlow()

    fun loadPreview(context: android.content.Context, uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        try {
            val json = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                ?: throw IllegalArgumentException("Could not read file")
            val root = JSONObject(json)
            val preview = ImportSettingsPreview(
                categories = root.optJSONArray("categories")?.length() ?: 0,
                subcategories = root.optJSONArray("subcategories")?.length() ?: 0,
                places = root.optJSONArray("places")?.length() ?: 0,
                moneySources = root.optJSONArray("moneySources")?.length() ?: 0,
                currencies = root.optJSONArray("currencies")?.length() ?: 0,
                exchangeRates = root.optJSONArray("exchangeRates")?.length() ?: 0,
                exportedAt = root.optString("exportedAt", "unknown"),
                appVersion = root.optString("appVersion", "unknown")
            )
            _state.value = ImportSettingsState.Preview(preview, uri)
        } catch (e: Exception) {
            _state.value = ImportSettingsState.Error("Invalid file: ${e.message}")
        }
    }

    fun runImport(context: android.content.Context, uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        _state.value = ImportSettingsState.Importing
        try {
            val json = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                ?: throw IllegalArgumentException("Could not read file")
            val root = JSONObject(json)
            val now = Instant.now()

            var cats = 0; var subcats = 0; var places = 0; var sources = 0; var curs = 0; var rates = 0

            root.optJSONArray("categories")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    db.categoryDao().insert(CategoryEntity(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        sortOrder = o.optInt("sortOrder", 99),
                        isActive = o.optBoolean("isActive", true),
                        createdAt = now,
                        updatedAt = now,
                        color = o.optString("color").takeIf { it.isNotBlank() },
                        icon = o.optString("icon").takeIf { it.isNotBlank() }
                    ))
                    cats++
                }
            }

            root.optJSONArray("subcategories")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    db.subcategoryDao().insert(SubcategoryEntity(
                        id = o.getString("id"),
                        categoryId = o.getString("categoryId"),
                        placeId = null,
                        name = o.getString("name"),
                        sortOrder = o.optInt("sortOrder", 99),
                        isActive = o.optBoolean("isActive", true),
                        createdAt = now,
                        updatedAt = now,
                        icon = o.optString("icon").takeIf { it.isNotBlank() }
                    ))
                    subcats++
                }
            }

            root.optJSONArray("places")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    db.placeDao().insert(PlaceFactory.create(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        sortOrder = o.optInt("sortOrder", 99),
                        isActive = o.optBoolean("isActive", true),
                        latitude = o.optDouble("latitude").takeIf { it != 0.0 },
                        longitude = o.optDouble("longitude").takeIf { it != 0.0 },
                        radiusMeters = o.optInt("radiusMeters", 150),
                        autoDetectEnabled = o.optBoolean("autoDetectEnabled", true),
                        createdAt = now,
                        updatedAt = now
                    ))
                    places++
                }
            }

            root.optJSONArray("moneySources")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    db.moneySourceDao().insert(MoneySourceEntity(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        type = o.optString("type", "CASH"),
                        last4 = o.optString("last4").takeIf { it.isNotBlank() },
                        note = o.optString("note").takeIf { it.isNotBlank() },
                        sortOrder = o.optInt("sortOrder", 99),
                        isActive = o.optBoolean("isActive", true),
                        createdAt = now,
                        updatedAt = now
                    ))
                    sources++
                }
            }

            root.optJSONArray("currencies")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    db.currencyDao().insert(CurrencyEntity(
                        code = o.getString("code"),
                        displayName = o.optString("displayName").takeIf { it.isNotBlank() },
                        symbol = o.optString("symbol").takeIf { it.isNotBlank() },
                        isActive = o.optBoolean("isActive", true),
                        isDefault = o.optBoolean("isDefault", false),
                        isTemporary = o.optBoolean("isTemporary", false),
                        sortOrder = o.optInt("sortOrder", 99),
                        minorFactor = o.optInt("minorFactor", 100),
                        decimalDigits = o.optInt("decimalDigits", 2),
                        createdAt = System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis()
                    ))
                    curs++
                }
            }

            root.optJSONArray("exchangeRates")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    db.exchangeRateDao().insert(ExchangeRateEntity(
                        id = 0,
                        baseCurrencyCode = o.getString("baseCurrencyCode"),
                        quoteCurrencyCode = o.getString("quoteCurrencyCode"),
                        rate = o.getDouble("rate"),
                        previousRate = null,
                        provider = o.optString("provider", "MANUAL"),
                        rateDate = o.optString("rateDate").takeIf { it.isNotBlank() },
                        fetchedAt = null,
                        isManual = o.optBoolean("isManual", false),
                        createdAt = System.currentTimeMillis(),
                        updatedAt = System.currentTimeMillis()
                    ))
                    rates++
                }
            }

            _state.value = ImportSettingsState.Done(
                "Import complete: $cats categories, $subcats subcategories, $places places, $sources money sources, $curs currencies, $rates exchange rates"
            )
        } catch (e: Exception) {
            _state.value = ImportSettingsState.Error("Import failed: ${e.message}")
        }
    }

    fun reset() { _state.value = ImportSettingsState.Idle }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportSettingsScreen(vm: ImportSettingsViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.loadPreview(context, it) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Import Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }
            )
        }
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (val s = state) {
                is ImportSettingsState.Idle -> {
                    item {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Restore Settings from Backup", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Select an Expenser settings JSON file exported from this app. " +
                                    "Existing records with matching IDs will be replaced.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(4.dp))
                                Button(onClick = { filePicker.launch(arrayOf("application/json", "*/*")) }, Modifier.fillMaxWidth()) {
                                    Icon(Icons.Default.FolderOpen, null, Modifier.padding(end = 8.dp))
                                    Text("Choose Settings File")
                                }
                            }
                        }
                    }
                }

                is ImportSettingsState.Preview -> {
                    item {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("File Summary", style = MaterialTheme.typography.titleSmall)
                                Text("Exported at: ${s.summary.exportedAt}", style = MaterialTheme.typography.bodySmall)
                                Text("App version: ${s.summary.appVersion}", style = MaterialTheme.typography.bodySmall)
                                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                                PreviewRow("Categories", s.summary.categories)
                                PreviewRow("Subcategories", s.summary.subcategories)
                                PreviewRow("Places", s.summary.places)
                                PreviewRow("Money sources", s.summary.moneySources)
                                PreviewRow("Currencies", s.summary.currencies)
                                PreviewRow("Exchange rates", s.summary.exchangeRates)
                            }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = vm::reset, Modifier.weight(1f)) { Text("Cancel") }
                            Button(onClick = { vm.runImport(context, s.uri) }, Modifier.weight(1f)) { Text("Import") }
                        }
                    }
                }

                is ImportSettingsState.Importing -> {
                    item {
                        Card(Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(Modifier.size(20.dp))
                                Text("Importing…", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }

                is ImportSettingsState.Done -> {
                    item {
                        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.CheckCircle, null)
                                    Text("Done", style = MaterialTheme.typography.titleSmall)
                                }
                                Text(s.message, style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.height(4.dp))
                                Button(onClick = onBack, Modifier.fillMaxWidth()) { Text("Back to Settings") }
                            }
                        }
                    }
                }

                is ImportSettingsState.Error -> {
                    item {
                        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Error, null)
                                    Text("Error", style = MaterialTheme.typography.titleSmall)
                                }
                                Text(s.message, style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.height(4.dp))
                                OutlinedButton(onClick = vm::reset, Modifier.fillMaxWidth()) { Text("Try Again") }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
}

@Composable
private fun PreviewRow(label: String, count: Int) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall)
        Text("$count", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }
}
