package com.davoyans.expenser.ui.csvimport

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.entity.ExpenseEntity
import com.davoyans.expenser.data.repository.*
import com.davoyans.expenser.domain.model.Category
import com.davoyans.expenser.domain.model.MoneySource
import com.davoyans.expenser.domain.model.Place
import com.davoyans.expenser.domain.model.Subcategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

// ─── Data models ──────────────────────────────────────────────────────────────

private data class CsvRow(
    val datetime: String,
    val amount: Double,
    val currency: String,
    val defaultEquivAmd: Long,
    val moneySource: String,
    val category: String,
    val place: String,
    val subcategory: String?,
    val note: String?
)

data class ImportPreview(
    val rowCount: Int,
    val uniqueCategories: Set<String>,
    val uniqueSources: Set<String>,
    val dateFrom: String?,
    val dateTo: String?
)

data class ImportResult(
    val imported: Int,
    val skipped: Int,
    val createdCategories: Int,
    val createdSources: Int,
    val createdPlaces: Int
)

enum class ImportPhase { IDLE, PARSING, PREVIEW, IMPORTING, DONE, ERROR }

data class ImportCsvState(
    val phase: ImportPhase = ImportPhase.IDLE,
    val preview: ImportPreview? = null,
    val progress: Int = 0,
    val total: Int = 0,
    val result: ImportResult? = null,
    val error: String? = null
)

// ─── ViewModel ────────────────────────────────────────────────────────────────

class ImportCsvViewModel(
    private val expenseRepo: ExpenseRepository,
    private val categoryRepo: CategoryRepository,
    private val placeRepo: PlaceRepository,
    private val moneySourceRepo: MoneySourceRepository,
    private val subcategoryRepo: SubcategoryRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ImportCsvState())
    val state: StateFlow<ImportCsvState> = _state.asStateFlow()

    private var parsedRows: List<CsvRow> = emptyList()

    fun parseFile(uri: Uri, context: Context) = viewModelScope.launch(Dispatchers.IO) {
        _state.update { it.copy(phase = ImportPhase.PARSING) }
        try {
            val rows = mutableListOf<CsvRow>()
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                val headerLine = reader.readLine() ?: run {
                    _state.update { it.copy(phase = ImportPhase.ERROR, error = "Empty file") }
                    return@launch
                }
                val cols = splitCsvLine(headerLine)
                val dtIdx = cols.indexOf("datetime")
                val amtIdx = cols.indexOf("amount")
                val curIdx = cols.indexOf("currency")
                val defIdx = cols.indexOf("default_equivalent_amount_amd")
                val srcIdx = cols.indexOf("money_source")
                val catIdx = cols.indexOf("category")
                val plIdx  = cols.indexOf("place")
                val scIdx  = cols.indexOf("subcategory")
                val ntIdx  = cols.indexOf("note")

                if (dtIdx < 0 || amtIdx < 0 || catIdx < 0 || srcIdx < 0) {
                    _state.update { it.copy(phase = ImportPhase.ERROR, error = "Missing required columns: datetime, amount, category, money_source") }
                    return@launch
                }

                var lineNo = 0
                reader.forEachLine { line ->
                    lineNo++
                    val p = splitCsvLine(line)
                    val dt  = p.getOrElse(dtIdx) { "" }.trim()
                    val amt = p.getOrElse(amtIdx) { "" }.toDoubleOrNull() ?: return@forEachLine
                    val cur = p.getOrElse(curIdx) { "AMD" }.trim().ifBlank { "AMD" }
                    val def = p.getOrElse(defIdx) { "0" }.toLongOrNull() ?: 0L
                    val src = p.getOrElse(srcIdx) { "" }.trim()
                    val cat = p.getOrElse(catIdx) { "" }.trim()
                    val pl  = p.getOrElse(plIdx)  { "" }.trim()
                    val sc  = p.getOrElse(scIdx)  { "" }.trim().takeIf { it.isNotEmpty() }
                    val nt  = p.getOrElse(ntIdx)  { "" }.trim().takeIf { it.isNotEmpty() }
                    if (dt.isBlank() || cat.isBlank() || src.isBlank()) return@forEachLine
                    rows.add(CsvRow(dt, amt, cur, def, src, cat, pl, sc, nt))
                }
            }

            if (rows.isEmpty()) {
                _state.update { it.copy(phase = ImportPhase.ERROR, error = "No valid rows found in file") }
                return@launch
            }

            val dates = rows.mapNotNull { it.datetime.take(10).takeIf { d -> d.length == 10 } }.sorted()
            parsedRows = rows
            _state.update {
                it.copy(
                    phase = ImportPhase.PREVIEW,
                    preview = ImportPreview(
                        rowCount = rows.size,
                        uniqueCategories = rows.map { r -> stripEmojis(r.category) }.toSet(),
                        uniqueSources = rows.map { r -> r.moneySource }.toSet(),
                        dateFrom = dates.firstOrNull(),
                        dateTo = dates.lastOrNull()
                    )
                )
            }
        } catch (e: Exception) {
            _state.update { it.copy(phase = ImportPhase.ERROR, error = e.message ?: "Parse error") }
        }
    }

    fun startImport() = viewModelScope.launch(Dispatchers.IO) {
        val rows = parsedRows
        _state.update { it.copy(phase = ImportPhase.IMPORTING, total = rows.size, progress = 0) }

        // Load existing entities into mutable caches
        val cats    = categoryRepo.getAllOnce().toMutableList()
        val sources = moneySourceRepo.getAllOnce().toMutableList()
        val places  = placeRepo.getAllOnce().toMutableList()
        val subcats = subcategoryRepo.getAllOnce().toMutableList()

        // Build duplicate key set: datetime_ms + amountMinor + categoryId
        val existingKeys = expenseRepo.getAllOnce()
            .mapTo(HashSet()) { "${it.expenseDateTime.toEpochMilli()}_${it.amountMinor}_${it.categoryId}" }

        var imported = 0; var skipped = 0
        var newCats = 0;  var newSrcs = 0; var newPlaces = 0

        rows.forEachIndexed { i, row ->
            _state.update { it.copy(progress = i + 1) }

            val instant = parseDateTime(row.datetime) ?: run { skipped++; return@forEachIndexed }
            val multiplier = if (row.currency.uppercase() == "AMD") 1L else 100L
            val amountMinor = (row.amount * multiplier).toLong()
            if (amountMinor <= 0) { skipped++; return@forEachIndexed }

            // Category: strip emojis, fuzzy match
            val catName = stripEmojis(row.category)
            if (catName.isBlank()) { skipped++; return@forEachIndexed }
            var cat = cats.fuzzyFindCat(catName)
            if (cat == null) {
                cat = categoryRepo.add(catName)
                cats.add(cat)
                newCats++
            }

            // Money source: fuzzy match
            val srcName = row.moneySource
            var src = sources.fuzzyFindSrc(srcName)
            if (src == null) {
                src = moneySourceRepo.add(srcName, "CASH")
                sources.add(src)
                newSrcs++
            }

            // Place: find or create under the matched category
            val placeName = row.place.takeIf { it.isNotBlank() && it != "Imported" } ?: "Imported"
            var place = places.firstOrNull { it.name.equals(placeName, ignoreCase = true) }
            if (place == null) {
                place = placeRepo.add(cat.id, placeName)
                places.add(place)
                newPlaces++
            }

            // Subcategory (optional)
            val scName = row.subcategory
            val subcat: Subcategory? = if (!scName.isNullOrBlank()) {
                var sc = subcats.firstOrNull { it.categoryId == cat.id && it.name.equals(scName, ignoreCase = true) }
                if (sc == null) { sc = subcategoryRepo.add(cat.id, scName); subcats.add(sc) }
                sc
            } else null

            // Duplicate check
            val key = "${instant.toEpochMilli()}_${amountMinor}_${cat.id}"
            if (key in existingKeys) { skipped++; return@forEachIndexed }
            existingKeys.add(key)

            // Insert
            val entity = ExpenseEntity(
                id = UUID.randomUUID().toString(),
                amountMinor = amountMinor,
                currencyCode = row.currency.uppercase(),
                categoryId = cat.id,
                placeId = place.id,
                subcategoryId = subcat?.id,
                moneySourceId = src.id,
                note = row.note,
                expenseDateTime = instant,
                createdAt = Instant.now(),
                updatedAt = Instant.now(),
                sourceType = "CSV_IMPORT",
                linkedToPayId = null,
                originalAmountMinor = amountMinor,
                originalCurrencyCode = row.currency.uppercase(),
                defaultCurrencyCodeAtSave = "AMD",
                defaultEquivalentAmountMinorAtSave = row.defaultEquivAmd.takeIf { it > 0 }
            )
            expenseRepo.insert(entity)
            imported++
        }

        _state.update {
            it.copy(
                phase = ImportPhase.DONE,
                result = ImportResult(imported, skipped, newCats, newSrcs, newPlaces)
            )
        }
    }

    fun reset() {
        parsedRows = emptyList()
        _state.value = ImportCsvState()
    }

    // ── Helpers ────────────────────────────────────────────────────────────────

    private fun parseDateTime(s: String): Instant? = try {
        val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        LocalDateTime.parse(s.trim(), fmt).atZone(ZoneId.systemDefault()).toInstant()
    } catch (_: Exception) { null }

    private fun stripEmojis(s: String): String =
        s.replace(Regex("[^\\p{L}\\p{N}\\s/.,!?()-]"), "").trim()

    private fun List<Category>.fuzzyFindCat(name: String): Category? =
        firstOrNull { it.name.equals(name, ignoreCase = true) }
            ?: firstOrNull { it.name.contains(name, ignoreCase = true) || name.contains(it.name, ignoreCase = true) }

    private fun List<MoneySource>.fuzzyFindSrc(name: String): MoneySource? =
        firstOrNull { it.name.equals(name, ignoreCase = true) }
            ?: firstOrNull { it.name.contains(name, ignoreCase = true) || name.contains(it.name, ignoreCase = true) }

    private fun splitCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> { result.add(cur.toString()); cur.clear() }
                else -> cur.append(ch)
            }
        }
        result.add(cur.toString())
        return result
    }
}

// ─── Screen ───────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportCsvScreen(vm: ImportCsvViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { vm.parseFile(it, context) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Import from CSV") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }
            )
        }
    ) { padding ->
        Column(
            Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when (state.phase) {
                ImportPhase.IDLE -> IdleContent(onPickFile = { filePicker.launch("*/*") })
                ImportPhase.PARSING -> ParsingContent()
                ImportPhase.PREVIEW -> PreviewContent(state.preview!!, onImport = { vm.startImport() }, onCancel = { vm.reset() })
                ImportPhase.IMPORTING -> ImportingContent(state.progress, state.total)
                ImportPhase.DONE -> DoneContent(state.result!!, onDone = { vm.reset(); onBack() })
                ImportPhase.ERROR -> ErrorContent(state.error ?: "Unknown error", onRetry = { vm.reset() })
            }
        }
    }
}

@Composable
private fun IdleContent(onPickFile: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Default.UploadFile, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Text("Import Expenses from CSV", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Supported format: CSV with columns — datetime, amount, currency, default_equivalent_amount_amd, money_source, category, place, subcategory, note.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Missing categories, money sources and places are created automatically. Duplicates (same time + amount + category) are skipped.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onPickFile, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.FolderOpen, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Select CSV File")
            }
        }
    }
}

@Composable
private fun ParsingContent() {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator()
            Text("Reading file…", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PreviewContent(preview: ImportPreview, onImport: () -> Unit, onCancel: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("File Preview", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            HorizontalDivider()
            PreviewRow("Rows to import", "${preview.rowCount}")
            if (preview.dateFrom != null) PreviewRow("Date range", "${preview.dateFrom} → ${preview.dateTo ?: preview.dateFrom}")
            PreviewRow("Unique categories", preview.uniqueCategories.joinToString(", ").take(120).let { if (it.length == 120) "$it…" else it })
            PreviewRow("Unique money sources", preview.uniqueSources.joinToString(", "))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Cancel") }
        Button(onClick = onImport, modifier = Modifier.weight(1f)) {
            Icon(Icons.Default.CloudUpload, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Import ${preview.rowCount} rows")
        }
    }
}

@Composable
private fun PreviewRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(0.4f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(0.6f), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ImportingContent(progress: Int, total: Int) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Importing…", style = MaterialTheme.typography.titleSmall)
            if (total > 0) {
                LinearProgressIndicator(progress = { progress.toFloat() / total.toFloat() }, modifier = Modifier.fillMaxWidth())
                Text("$progress / $total", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun DoneContent(result: ImportResult, onDone: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1B5E20).copy(alpha = 0.15f))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF43A047))
                Text("Import Complete", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            HorizontalDivider()
            ResultRow("Imported", "${result.imported}", Color(0xFF43A047))
            if (result.skipped > 0) ResultRow("Skipped (duplicates/invalid)", "${result.skipped}", MaterialTheme.colorScheme.onSurfaceVariant)
            if (result.createdCategories > 0) ResultRow("New categories created", "${result.createdCategories}", MaterialTheme.colorScheme.primary)
            if (result.createdSources > 0) ResultRow("New money sources created", "${result.createdSources}", MaterialTheme.colorScheme.primary)
            if (result.createdPlaces > 0) ResultRow("New places created", "${result.createdPlaces}", MaterialTheme.colorScheme.primary)
        }
    }
    Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Done — View Expenses") }
}

@Composable
private fun ResultRow(label: String, value: String, valueColor: Color) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = valueColor)
    }
}

@Composable
private fun ErrorContent(error: String, onRetry: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
                Text("Import Failed", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            Text(error, style = MaterialTheme.typography.bodySmall)
        }
    }
    OutlinedButton(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Try Again") }
}
