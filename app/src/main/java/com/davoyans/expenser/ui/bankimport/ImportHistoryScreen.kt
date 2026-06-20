package com.davoyans.expenser.ui.bankimport

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.entity.ImportBatchEntity
import com.davoyans.expenser.data.repository.ExpenseRepository
import com.davoyans.expenser.data.repository.ImportBatchRepository
import com.davoyans.expenser.data.repository.LogRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ─── ViewModel ────────────────────────────────────────────────────────────────

class ImportHistoryViewModel(
    private val importBatchRepo: ImportBatchRepository,
    private val expenseRepo: ExpenseRepository,
    private val logRepo: LogRepository
) : ViewModel() {

    val batches: StateFlow<List<ImportBatchEntity>> = importBatchRepo.getAllBatches()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _message = androidx.lifecycle.MutableLiveData<String?>(null)

    fun rollback(batchId: Long) = viewModelScope.launch {
        try {
            logRepo.info("BankImport", "bank_import_rollback_started", "batchId=$batchId")
            val rows = importBatchRepo.getAppliedRows(batchId)

            // Delete expenses created by this batch
            rows.filter { it.createdExpenseId != null && it.status == "APPLIED" }.forEach { row ->
                row.createdExpenseId?.let { expId ->
                    expenseRepo.softDelete(expId)
                }
            }

            // Revert amount updates where previous amount was stored
            rows.filter { it.matchedExpenseId != null && it.action == "UPDATE_MANUAL_AMOUNT" && it.status == "APPLIED" }.forEach { row ->
                val expId = row.matchedExpenseId ?: return@forEach
                val prevAmt = row.previousExpenseAmountMinor ?: return@forEach
                val prevCur = row.previousExpenseCurrencyCode ?: return@forEach
                val existing = expenseRepo.getById(expId) ?: return@forEach
                expenseRepo.update(existing.copy(amountMinor = prevAmt, currencyCode = prevCur))
            }

            importBatchRepo.rollbackBatch(batchId)
            logRepo.info("BankImport", "bank_import_rollback_completed", "batchId=$batchId")
        } catch (e: Exception) {
            logRepo.error("BankImport", "bank_import_failed", "rollback error: ${e.message}")
        }
    }
}

// ─── Screen ───────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportHistoryScreen(vm: ImportHistoryViewModel, onBack: () -> Unit) {
    val batches by vm.batches.collectAsState()
    var rollbackTarget by remember { mutableStateOf<ImportBatchEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Import History") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }
            )
        }
    ) { padding ->
        if (batches.isEmpty()) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No imports yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(Modifier.padding(padding)) {
                items(batches, key = { it.id }) { batch ->
                    BatchCard(
                        batch = batch,
                        onRollback = { rollbackTarget = batch }
                    )
                }
                item { Spacer(Modifier.height(32.dp)) }
            }
        }
    }

    rollbackTarget?.let { batch ->
        AlertDialog(
            onDismissRequest = { rollbackTarget = null },
            title = { Text("Rollback import?") },
            text = {
                Text("This will delete ${batch.rowsInserted} inserted expenses and revert ${batch.rowsUpdated} amount updates.\n\nBatch: #${batch.id} · ${batch.targetYearMonth} · ${batch.fileName}")
            },
            confirmButton = {
                TextButton(
                    onClick = { vm.rollback(batch.id); rollbackTarget = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Rollback") }
            },
            dismissButton = {
                TextButton(onClick = { rollbackTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun BatchCard(batch: ImportBatchEntity, onRollback: () -> Unit) {
    val statusColor = when (batch.status) {
        "APPLIED" -> Color(0xFF43A047)
        "ROLLED_BACK" -> MaterialTheme.colorScheme.error
        "FAILED" -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val dateStr = batch.appliedAt?.let {
        SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.ENGLISH).format(Date(it))
    } ?: "—"

    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("#${batch.id} · ${batch.targetYearMonth}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(batch.fileName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(batch.status, style = MaterialTheme.typography.labelMedium, color = statusColor, fontWeight = FontWeight.SemiBold)
            }

            HorizontalDivider()

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                StatChip("Total", batch.rowsTotal)
                StatChip("Inserted", batch.rowsInserted, Color(0xFF43A047))
                StatChip("Updated", batch.rowsUpdated, MaterialTheme.colorScheme.tertiary)
                StatChip("Skipped", batch.rowsSkipped, MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Text(dateStr, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            if (batch.status == "APPLIED") {
                OutlinedButton(
                    onClick = onRollback,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    Icon(Icons.Default.Undo, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Rollback Import", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun StatChip(label: String, value: Int, color: Color = Color.Unspecified) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (color != Color.Unspecified) label else label,
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("$value", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
            color = if (color != Color.Unspecified) color else MaterialTheme.colorScheme.onSurface)
    }
}
