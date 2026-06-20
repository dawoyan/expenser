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

data class ManualCsvMapping(
    val dateTimeCol: Int = -1,
    val amountCol: Int = -1,
    val currencyCol: Int = -1,
    val defaultEquivCol: Int = -1,
    val moneySourceCol: Int = -1,
    val categoryCol: Int = -1,
    val placeCol: Int = -1,
    val subcategoryCol: Int = -1,
    val noteCol: Int = -1
)

enum class ImportPhase { IDLE, PARSING, NEEDS_MAPPING, PREVIEW, IMPORTING, DONE, ERROR }

data class ImportCsvState(
    val phase: ImportPhase = ImportPhase.IDLE,
    val preview: ImportPreview? = null,
    val headers: List<String> = emptyList(),
    val rawRows: List<List<String>> = emptyList(),
    val mapping: ManualCsvMapping = ManualCsvMapping(),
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
            val lines = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readLines().orEmpty()
            if (lines.isEmpty()) {
                _state.update { it.copy(phase = ImportPhase.ERROR, error = "Empty file") }
                return@launch
            }
            val headers = splitCsvLine(lines.first())
            val rawRows = lines.drop(1).filter { it.isNotBlank() }.map(::splitCsvLine)
            if (rawRows.isEmpty()) {
                _state.update { it.copy(phase = ImportPhase.ERROR, error = "No data rows found in file") }
                return@launch
            }
            val autoMapping = detectMapping(headers)
            if (autoMapping.dateTimeCol >= 0 && autoMapping.amountCol >= 0 && autoMapping.categoryCol >= 0 && autoMapping.moneySourceCol >= 0) {
                applyMappingInternal(headers, rawRows, autoMapping)
            } else {
                _state.update {
                    it.copy(
                        phase = ImportPhase.NEEDS_MAPPING,
                        headers = headers,
                        rawRows = rawRows,
                        mapping = autoMapping,
                        error = null
                    )
                }
            }
        } catch (e: Exception) {
            _state.update { it.copy(phase = ImportPhase.ERROR, error = e.message ?: "Parse error") }
        }
    }

    fun applyMapping(mapping: ManualCsvMapping) = viewModelScope.launch(Dispatchers.IO) {
        val s = _state.value
        applyMappingInternal(s.headers, s.rawRows, mapping)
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
        runCatching {
            val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            LocalDateTime.parse(s.trim(), fmt).atZone(ZoneId.systemDefault()).toInstant()
        }.getOrElse {
            runCatching { Instant.parse(s.trim()) }.getOrNull()
        }
    } catch (_: Exception) { null }

    private fun stripEmojis(s: String): String =
        s.replace(Regex("[^\\p{L}\\p{N}\\s/.,!?()-]"), "").trim()

    private fun List<Category>.fuzzyFindCat(name: String): Category? =
        firstOrNull { it.name.equals(name, ignoreCase = true) }
            ?: firstOrNull { it.name.contains(name, ignoreCase = true) || name.contains(it.name, ignoreCase = true) }

    private fun List<MoneySource>.fuzzyFindSrc(name: String): MoneySource? =
        firstOrNull { it.name.equals(name, ignoreCase = true) }
            ?: firstOrNull { it.name.contains(name, ignoreCase = true) || name.contains(it.name, ignoreCase = true) }

    private suspend fun applyMappingInternal(headers: List<String>, rawRows: List<List<String>>, mapping: ManualCsvMapping) {
        val rows = parseRows(rawRows, mapping)
        if (rows.isEmpty()) {
            _state.update { it.copy(phase = ImportPhase.ERROR, error = "No valid rows found after mapping") }
            return
        }
        val dates = rows.mapNotNull { it.datetime.take(10).takeIf { d -> d.length == 10 } }.sorted()
        parsedRows = rows
        _state.update {
            it.copy(
                phase = ImportPhase.PREVIEW,
                headers = headers,
                rawRows = rawRows,
                mapping = mapping,
                preview = ImportPreview(
                    rowCount = rows.size,
                    uniqueCategories = rows.map { r -> stripEmojis(r.category) }.toSet(),
                    uniqueSources = rows.map { r -> r.moneySource }.toSet(),
                    dateFrom = dates.firstOrNull(),
                    dateTo = dates.lastOrNull()
                ),
                error = null
            )
        }
    }

    private fun parseRows(rawRows: List<List<String>>, mapping: ManualCsvMapping): List<CsvRow> {
        val rows = mutableListOf<CsvRow>()
        rawRows.forEach { p ->
            val dt = p.getOrElse(mapping.dateTimeCol) { "" }.trim()
            val amt = p.getOrElse(mapping.amountCol) { "" }.replace(",", "").toDoubleOrNull() ?: return@forEach
            val cur = p.getOrElse(mapping.currencyCol) { "AMD" }.trim().ifBlank { "AMD" }
            val def = p.getOrElse(mapping.defaultEquivCol) { "0" }.toLongOrNull() ?: 0L
            val src = p.getOrElse(mapping.moneySourceCol) { "" }.trim()
            val cat = p.getOrElse(mapping.categoryCol) { "" }.trim()
            val pl = p.getOrElse(mapping.placeCol) { "" }.trim()
            val sc = p.getOrElse(mapping.subcategoryCol) { "" }.trim().takeIf { it.isNotEmpty() }
            val nt = p.getOrElse(mapping.noteCol) { "" }.trim().takeIf { it.isNotEmpty() }
            if (dt.isBlank() || src.isBlank() || cat.isBlank()) return@forEach
            rows.add(CsvRow(dt, amt, cur, def, src, cat, pl, sc, nt))
        }
        return rows
    }

    private fun detectMapping(headers: List<String>): ManualCsvMapping {
        fun find(vararg names: String): Int =
            headers.indexOfFirst { header -> names.any { header.trim().equals(it, ignoreCase = true) } }
        return ManualCsvMapping(
            dateTimeCol = find("datetime", "date", "date time"),
            amountCol = find("amount", "sum"),
            currencyCol = find("currency"),
            defaultEquivCol = find("default_equivalent_amount_amd"),
            moneySourceCol = find("money_source", "account", "wallet"),
            categoryCol = find("category"),
            placeCol = find("place", "merchant"),
            subcategoryCol = find("subcategory"),
            noteCol = find("note", "comment", "description")
        )
    }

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
                ImportPhase.NEEDS_MAPPING -> MappingContent(state.headers, state.mapping, onApply = vm::applyMapping, onCancel = vm::reset)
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
            Text("Import Money Manager / Manual CSV", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "Money Manager CSV is imported directly. Unknown CSVs open a mapping step instead of failing immediately.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Required values are date/time, amount, category and money source after mapping. Missing categories, money sources and places can be created during import.",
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MappingContent(
    headers: List<String>,
    initial: ManualCsvMapping,
    onApply: (ManualCsvMapping) -> Unit,
    onCancel: () -> Unit
) {
    var dateTimeCol by remember { mutableIntStateOf(initial.dateTimeCol) }
    var amountCol by remember { mutableIntStateOf(initial.amountCol) }
    var currencyCol by remember { mutableIntStateOf(initial.currencyCol) }
    var moneySourceCol by remember { mutableIntStateOf(initial.moneySourceCol) }
    var categoryCol by remember { mutableIntStateOf(initial.categoryCol) }
    var placeCol by remember { mutableIntStateOf(initial.placeCol) }
    var subcategoryCol by remember { mutableIntStateOf(initial.subcategoryCol) }
    var noteCol by remember { mutableIntStateOf(initial.noteCol) }
    val options = listOf(-1 to "— None —") + headers.mapIndexed { index, header -> index to "$index: $header" }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("CSV format not recognized. Map columns below.", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        ColumnPicker("Datetime / Date *", options, dateTimeCol) { dateTimeCol = it }
        ColumnPicker("Amount *", options, amountCol) { amountCol = it }
        ColumnPicker("Currency", options, currencyCol) { currencyCol = it }
        ColumnPicker("Category *", options, categoryCol) { categoryCol = it }
        ColumnPicker("Money source *", options, moneySourceCol) { moneySourceCol = it }
        ColumnPicker("Place", options, placeCol) { placeCol = it }
        ColumnPicker("Subcategory", options, subcategoryCol) { subcategoryCol = it }
        ColumnPicker("Note", options, noteCol) { noteCol = it }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Cancel") }
            Button(
                onClick = {
                    onApply(
                        ManualCsvMapping(
                            dateTimeCol = dateTimeCol,
                            amountCol = amountCol,
                            currencyCol = currencyCol,
                            moneySourceCol = moneySourceCol,
                            categoryCol = categoryCol,
                            placeCol = placeCol,
                            subcategoryCol = subcategoryCol,
                            noteCol = noteCol
                        )
                    )
                },
                enabled = dateTimeCol >= 0 && amountCol >= 0 && categoryCol >= 0 && moneySourceCol >= 0,
                modifier = Modifier.weight(1f)
            ) { Text("Preview Import") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColumnPicker(label: String, options: List<Pair<Int, String>>, selected: Int, onSelect: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == selected }?.second ?: "— None —"
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(),
            singleLine = true
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (index, header) ->
                DropdownMenuItem(text = { Text(header) }, onClick = { onSelect(index); expanded = false })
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
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Warning, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
            Text(
                "After import, review your expenses carefully — duplicates may appear if you already entered some expenses manually.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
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
