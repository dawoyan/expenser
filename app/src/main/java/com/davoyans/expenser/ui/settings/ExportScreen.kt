package com.davoyans.expenser.ui.settings

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.db.AppDatabase
import com.davoyans.expenser.data.importexport.*
import com.davoyans.expenser.data.repository.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.InputStream
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

data class ImportExportUiState(
    val message: String? = null,
    val pendingBackupPreview: BackupRestorePreview? = null,
    val pendingExpensesImportFileName: String? = null,
    val pendingExpensesImportSummary: ImportPreviewSummary? = null
)

class ExportViewModel(
    private val context: Context,
    private val db: AppDatabase,
    private val expenseRepo: ExpenseRepository,
    private val logRepo: LogRepository,
    private val currencyRepo: CurrencyRepository,
    private val categoryRepo: CategoryRepository,
    private val subcategoryRepo: SubcategoryRepository,
    private val placeRepo: PlaceRepository,
    private val moneySourceRepo: MoneySourceRepository,
    private val importBatchRepo: ImportBatchRepository,
    private val reviewItemRepo: ReviewItemRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ImportExportUiState())
    val state = _state.asStateFlow()

    private var pendingBackupBytes: ByteArray? = null
    private var pendingExpenseFileName: String? = null
    private var pendingExpenseFileHash: String? = null
    private var pendingExpenseRows: List<PreparedExpenserImportRow> = emptyList()

    fun exportExpensesCsv(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        try {
            val expenses = expenseRepo.getAllOnce().filter { !it.isDeleted }
            if (expenses.isEmpty()) {
                logRepo.info("export", "expense_csv_empty")
                _state.update { it.copy(message = "No expenses found to export") }
                return@launch
            }
            val categories = categoryRepo.getAllOnce().associateBy { it.id }
            val places = placeRepo.getAllOnce().associateBy { it.id }
            val subcategories = subcategoryRepo.getAllOnce().associateBy { it.id }
            val moneySources = moneySourceRepo.getAllOnce().associateBy { it.id }
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                out.write((ImportExportSupport.buildCsvRow(ImportExportSupport.expenserExpenseHeaders) + "\n").toByteArray(Charsets.UTF_8))
                expenses.forEach { expense ->
                    val amount = if (expense.originalCurrencyCode.uppercase() == "AMD") {
                        expense.originalAmountMinor.toString()
                    } else {
                        "%.2f".format(expense.originalAmountMinor.toDouble() / 100.0)
                    }
                    val row = ImportExportSupport.buildCsvRow(
                        listOf(
                            expense.id,
                            expense.clientSaveId,
                            expense.expenseDateTime.toString(),
                            amount,
                            expense.originalCurrencyCode,
                            expense.categoryId,
                            categories[expense.categoryId]?.name,
                            expense.subcategoryId,
                            expense.subcategoryId?.let { subcategories[it]?.name },
                            expense.placeId,
                            expense.placeId?.let { places[it]?.name },
                            expense.moneySourceId,
                            moneySources[expense.moneySourceId]?.name,
                            expense.note,
                            expense.sourceType,
                            "",
                            expense.sourceAutoPayId,
                            expense.createdAt.toString(),
                            expense.updatedAt.toString()
                        )
                    )
                    out.write((row + "\n").toByteArray(Charsets.UTF_8))
                }
                out.flush()
            }
            logRepo.info("export", "expense_csv_exported", "count=${expenses.size}")
            _state.update { it.copy(message = "Exported ${expenses.size} expenses") }
        } catch (e: Exception) {
            logRepo.alwaysLog("ERROR", "ImportExportVM", "expense_export_failed: ${e.message}")
            _state.update { it.copy(message = "Export failed: ${e.message}") }
        }
    }

    fun exportCategoriesCsv(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        exportLines(uri, "categories_csv_exported", categoryRepo.getAllOnce(), "No categories found to export") { categories ->
            buildString {
                appendLine("id,name,sortOrder,isActive,color,icon,nameRu,nameEn")
                categories.forEach { category ->
                    appendLine(
                        ImportExportSupport.buildCsvRow(
                            listOf(
                                category.id,
                                category.name,
                                category.sortOrder.toString(),
                                category.isActive.toString(),
                                category.color,
                                category.icon,
                                null,
                                null
                            )
                        )
                    )
                }
            }
        }?.let { count ->
            _state.update { it.copy(message = "Exported $count categories") }
        }
    }

    fun exportPlacesCsv(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        exportLines(uri, "places_csv_exported", placeRepo.getAllOnce(), "No places found to export") { places ->
            buildString {
                appendLine("id,name,sortOrder,isActive,latitude,longitude,radiusMeters,aliases,autoDetectEnabled,normalizedKey,mergedIntoPlaceId")
                places.forEach { place ->
                    appendLine(
                        ImportExportSupport.buildCsvRow(
                            listOf(
                                place.id,
                                place.name,
                                place.sortOrder.toString(),
                                place.isActive.toString(),
                                place.latitude?.toString(),
                                place.longitude?.toString(),
                                place.radiusMeters?.toString(),
                                place.aliases,
                                place.autoDetectEnabled.toString(),
                                place.normalizedKey,
                                place.mergedIntoPlaceId
                            )
                        )
                    )
                }
            }
        }?.let { count ->
            _state.update { it.copy(message = "Exported $count places") }
        }
    }

    fun exportMoneySourcesCsv(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        exportLines(uri, "money_sources_csv_exported", moneySourceRepo.getAllOnce(), "No money sources found to export") { sources ->
            buildString {
                appendLine("id,name,type,last4,isActive")
                sources.forEach { source ->
                    appendLine(
                        ImportExportSupport.buildCsvRow(
                            listOf(
                                source.id,
                                source.name,
                                source.type,
                                source.last4,
                                source.isActive.toString()
                            )
                        )
                    )
                }
            }
        }?.let { count ->
            _state.update { it.copy(message = "Exported $count money sources") }
        }
    }

    fun exportFullBackup(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        try {
            val bytes = ExpenserBackupZip.export(db)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
                out.flush()
            }
            _state.update { it.copy(message = "Full Expenser backup exported") }
        } catch (e: Exception) {
            logRepo.alwaysLog("ERROR", "ImportExportVM", "backup_export_failed: ${e.message}")
            _state.update { it.copy(message = "Backup export failed: ${e.message}") }
        }
    }

    fun previewFullBackupRestore(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use(InputStream::readBytes)
                ?: throw IllegalArgumentException("Could not read backup file")
            val preview = ExpenserBackupZip.preview(displayName(uri), bytes)
            pendingBackupBytes = bytes
            _state.update { it.copy(pendingBackupPreview = preview, message = null) }
        } catch (e: Exception) {
            _state.update { it.copy(message = "Backup preview failed: ${e.message}") }
        }
    }

    fun applyFullBackupRestore() = viewModelScope.launch(Dispatchers.IO) {
        val bytes = pendingBackupBytes ?: return@launch
        val preview = _state.value.pendingBackupPreview ?: return@launch
        try {
            val summary = ExpenserBackupZip.restore(db, bytes)
            val now = System.currentTimeMillis()
            importBatchRepo.saveBatch(
                com.davoyans.expenser.data.entity.ImportBatchEntity(
                    sourceType = ImportFileType.EXPENSER_BACKUP_ZIP.name,
                    bankTemplateId = null,
                    bankName = null,
                    fileName = preview.fileName,
                    fileHash = ImportExportSupport.sha256(bytes),
                    targetYearMonth = Instant.now().toString().take(7),
                    statementStartDate = null,
                    statementEndDate = null,
                    moneySourceId = null,
                    status = "APPLIED",
                    rowsTotal = summary.rowsTotal,
                    rowsMatched = 0,
                    rowsUpdated = 0,
                    rowsSuggested = summary.rowsNeedingReview,
                    rowsInserted = summary.rowsValid,
                    rowsSkipped = summary.rowsDuplicates + summary.rowsFailed,
                    createdAt = now,
                    appliedAt = now,
                    errorMessage = null
                )
            )
            pendingBackupBytes = null
            _state.update {
                it.copy(
                    pendingBackupPreview = null,
                    message = "Backup restored: ${summary.rowsValid} expenses available"
                )
            }
        } catch (e: Exception) {
            _state.update { it.copy(message = "Backup restore failed: ${e.message}") }
        }
    }

    fun cancelFullBackupRestore() {
        pendingBackupBytes = null
        _state.update { it.copy(pendingBackupPreview = null) }
    }

    fun previewExpenserExpensesImport(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use(InputStream::readBytes)
                ?: throw IllegalArgumentException("Could not read CSV file")
            val content = bytes.toString(Charsets.UTF_8)
            val (rows, summary) = ExpenserExpenseCsvImporter.preview(
                content = content,
                expenseRepo = expenseRepo,
                categoryRepo = categoryRepo,
                subcategoryRepo = subcategoryRepo,
                placeRepo = placeRepo,
                moneySourceRepo = moneySourceRepo,
                currencyRepo = currencyRepo
            )
            pendingExpenseRows = rows
            pendingExpenseFileName = displayName(uri)
            pendingExpenseFileHash = ImportExportSupport.sha256(bytes)
            _state.update {
                it.copy(
                    pendingExpensesImportFileName = pendingExpenseFileName,
                    pendingExpensesImportSummary = summary,
                    message = null
                )
            }
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    message = "CSV format not recognized. Choose import type: Expenser expenses CSV, Money Manager CSV, Bank statement CSV, or Manual CSV mapping."
                )
            }
        }
    }

    fun applyExpenserExpensesImport() = viewModelScope.launch(Dispatchers.IO) {
        if (pendingExpenseRows.isEmpty()) return@launch
        try {
            val summary = ExpenserExpenseCsvImporter.apply(
                fileName = pendingExpenseFileName ?: "expenses.csv",
                fileHash = pendingExpenseFileHash ?: UUID.randomUUID().toString(),
                preparedRows = pendingExpenseRows,
                expenseRepo = expenseRepo,
                categoryRepo = categoryRepo,
                subcategoryRepo = subcategoryRepo,
                placeRepo = placeRepo,
                moneySourceRepo = moneySourceRepo,
                currencyRepo = currencyRepo,
                importBatchRepo = importBatchRepo,
                reviewItemRepo = reviewItemRepo
            )
            pendingExpenseRows = emptyList()
            pendingExpenseFileName = null
            pendingExpenseFileHash = null
            _state.update {
                it.copy(
                    pendingExpensesImportFileName = null,
                    pendingExpensesImportSummary = null,
                    message = "Imported ${summary.rowsValid} expenses, ${summary.rowsNeedingReview} need review, ${summary.rowsDuplicates} duplicates skipped"
                )
            }
        } catch (e: Exception) {
            _state.update { it.copy(message = "Expenser CSV import failed: ${e.message}") }
        }
    }

    fun cancelExpenserExpensesImport() {
        pendingExpenseRows = emptyList()
        pendingExpenseFileName = null
        pendingExpenseFileHash = null
        _state.update { it.copy(pendingExpensesImportFileName = null, pendingExpensesImportSummary = null) }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }

    private suspend fun <T> exportLines(
        uri: Uri,
        logEvent: String,
        items: List<T>,
        emptyMessage: String,
        block: (List<T>) -> String
    ): Int? {
        return try {
            if (items.isEmpty()) {
                _state.update { it.copy(message = emptyMessage) }
                null
            } else {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                    out.write(block(items).toByteArray(Charsets.UTF_8))
                    out.flush()
                }
                logRepo.info("export", logEvent, "count=${items.size}")
                items.size
            }
        } catch (e: Exception) {
            _state.update { it.copy(message = "Export failed: ${e.message}") }
            null
        }
    }

    private fun displayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) return cursor.getString(index)
            }
        }
        return uri.lastPathSegment ?: "selected_file"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportScreen(
    vm: ExportViewModel,
    onBack: () -> Unit,
    onImportMoneyManager: () -> Unit,
    onImportBankStatement: () -> Unit,
    onImportHistory: () -> Unit
) {
    val state by vm.state.collectAsState()
    val backupExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let(vm::exportFullBackup)
    }
    val backupImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::previewFullBackupRestore)
    }
    val expenserImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::previewExpenserExpensesImport)
    }
    val expensesExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let(vm::exportExpensesCsv)
    }
    val placesExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let(vm::exportPlacesCsv)
    }
    val categoriesExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let(vm::exportCategoriesCsv)
    }
    val moneySourcesExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let(vm::exportMoneySourcesCsv)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Import / Export") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { SectionTitle("Backup & Restore") }
            item {
                ActionCard("Export full Expenser backup", "ZIP with manifest, expenses, categories, places, links, sources, imports and review items", Icons.Default.Archive) {
                    backupExportLauncher.launch("expenser_backup_${System.currentTimeMillis()}.zip")
                }
            }
            item {
                ActionCard("Import full Expenser backup", "Restore an Expenser backup ZIP exported by this app", Icons.Default.Restore) {
                    backupImportLauncher.launch(arrayOf("application/zip", "*/*"))
                }
            }

            item { SectionTitle("CSV Import") }
            item {
                ActionCard("Import Expenser expenses CSV", "Round-trip import for Expenser expenses export", Icons.Default.TableChart) {
                    expenserImportLauncher.launch(arrayOf("text/csv", "*/*"))
                }
            }
            item {
                ActionCard("Import Money Manager CSV", "Money Manager CSV import with preview and manual mapping fallback", Icons.Default.FileUpload, onImportMoneyManager)
            }
            item {
                ActionCard("Import bank statement CSV", "Ameria/MyAmeria and other bank CSV reconciliation flow", Icons.Default.AccountBalance, onImportBankStatement)
            }

            item { SectionTitle("CSV Export") }
            item {
                ActionCard("Export expenses CSV", "Stable Expenser expenses CSV contract", Icons.Default.ReceiptLong) {
                    expensesExportLauncher.launch("expenses_${System.currentTimeMillis()}.csv")
                }
            }
            item {
                ActionCard("Export places CSV", "All places with normalized keys and flags", Icons.Default.Place) {
                    placesExportLauncher.launch("places_${System.currentTimeMillis()}.csv")
                }
            }
            item {
                ActionCard("Export categories CSV", "All categories with names and status", Icons.Default.Category) {
                    categoriesExportLauncher.launch("categories_${System.currentTimeMillis()}.csv")
                }
            }
            item {
                ActionCard("Export money sources CSV", "All cards, cash and bank accounts", Icons.Default.AccountBalanceWallet) {
                    moneySourcesExportLauncher.launch("money_sources_${System.currentTimeMillis()}.csv")
                }
            }

            item { SectionTitle("Import History") }
            item { ActionCard("Bank imports", "View applied bank CSV imports and rollback", Icons.Default.History, onImportHistory) }
            item { ActionCard("Manual imports", "View Expenser CSV and Money Manager imports", Icons.Default.HistoryEdu, onImportHistory) }
            item { ActionCard("Backup restores", "View full backup restore history", Icons.Default.RestorePage, onImportHistory) }

            if (state.pendingExpensesImportSummary != null && state.pendingExpensesImportFileName != null) {
                val summary = state.pendingExpensesImportSummary!!
                item {
                    PreviewCard(
                        title = "Expenser CSV Import Preview",
                        body = listOf(
                            "File: ${state.pendingExpensesImportFileName}",
                            "Rows total: ${summary.rowsTotal}",
                            "Rows valid: ${summary.rowsValid}",
                            "Rows needing review: ${summary.rowsNeedingReview}",
                            "Rows duplicates: ${summary.rowsDuplicates}",
                            "Rows failed: ${summary.rowsFailed}"
                        ),
                        confirmLabel = "Apply Import",
                        onConfirm = vm::applyExpenserExpensesImport,
                        onCancel = vm::cancelExpenserExpensesImport
                    )
                }
            }

            state.message?.let { message ->
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(message, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            IconButton(onClick = vm::clearMessage) { Icon(Icons.Default.Close, null) }
                        }
                    }
                }
            }
        }
    }

    state.pendingBackupPreview?.let { preview ->
        PreviewDialog(
            title = "Backup Restore Preview",
            body = listOf(
                "File: ${preview.fileName}",
                "Files: ${preview.entryCount}",
                "Expenses: ${preview.importSummary.rowsTotal}",
                "Included: ${preview.files.joinToString(", ")}"
            ),
            confirmLabel = "Apply Restore",
            onConfirm = vm::applyFullBackupRestore,
            onCancel = vm::cancelFullBackupRestore
        )
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun ActionCard(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = onClick) { Text("Open") }
        }
    }
}

@Composable
private fun PreviewCard(
    title: String,
    body: List<String>,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            body.forEach { line ->
                Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Cancel") }
                Button(onClick = onConfirm, modifier = Modifier.weight(1f)) { Text(confirmLabel) }
            }
        }
    }
}

@Composable
private fun PreviewDialog(
    title: String,
    body: List<String>,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = {
            Text(title, fontWeight = FontWeight.SemiBold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                body.forEach { line ->
                    Text(line, style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            Button(onClick = onConfirm) { Text(confirmLabel) }
        },
        dismissButton = {
            OutlinedButton(onClick = onCancel) { Text("Cancel") }
        }
    )
}
