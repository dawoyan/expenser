package com.davoyans.expenser.ui.drafts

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.dao.PendingDraftDao
import com.davoyans.expenser.data.entity.PendingTransactionDraftEntity
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class PendingDraftsViewModel(private val dao: PendingDraftDao) : ViewModel() {
    val drafts: StateFlow<List<PendingTransactionDraftEntity>> = dao.getPending()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun ignore(id: String) = viewModelScope.launch {
        dao.updateStatus(id, "IGNORED", Instant.now().toEpochMilli())
    }
    fun delete(id: String) = viewModelScope.launch { dao.delete(id) }
    fun markDuplicate(id: String) = viewModelScope.launch {
        dao.updateStatus(id, "DUPLICATE", Instant.now().toEpochMilli())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PendingDraftsScreen(vm: PendingDraftsViewModel, onSaveDraft: (PendingTransactionDraftEntity) -> Unit, onBack: () -> Unit) {
    val drafts by vm.drafts.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Pending Drafts") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }
            )
        }
    ) { padding ->
        if (drafts.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Inbox, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("No pending drafts", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Enable notification import in Settings to auto-fill drafts from payment notifications", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            LazyColumn(Modifier.padding(padding)) {
                items(drafts, key = { it.id }) { draft ->
                    DraftCard(draft, onSave = { onSaveDraft(draft) }, onIgnore = { vm.ignore(draft.id) }, onDelete = { vm.delete(draft.id) })
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
        }
    }
}

@Composable
private fun DraftCard(
    draft: PendingTransactionDraftEntity,
    onSave: () -> Unit,
    onIgnore: () -> Unit,
    onDelete: () -> Unit
) {
    var showConfirmDelete by remember { mutableStateOf(false) }
    val dtf = remember { DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH).withZone(ZoneId.systemDefault()) }

    val confidenceColor = when {
        draft.parserConfidence >= 0.7f -> MaterialTheme.colorScheme.primary
        draft.parserConfidence >= 0.4f -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.error
    }

    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(draft.sourceAppName ?: draft.sourcePackageName ?: "Unknown app", fontWeight = FontWeight.SemiBold)
                    draft.eventTime?.let { Text(dtf.format(Instant.ofEpochMilli(it)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                Column(horizontalAlignment = Alignment.End) {
                    if (draft.amountMinor != null && draft.currencyCode != null && draft.currencyCode != "UNKNOWN") {
                        Text("${draft.amountMinor} ${draft.currencyCode}", fontWeight = FontWeight.Bold)
                    } else {
                        Text("Amount unknown", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Text("${(draft.parserConfidence * 100).toInt()}% confidence", style = MaterialTheme.typography.labelSmall, color = confidenceColor)
                }
            }

            if (!draft.rawMerchantText.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text("Merchant: ${draft.rawMerchantText}", style = MaterialTheme.typography.bodySmall)
            }

            if (draft.parserConfidence < 0.5f) {
                Spacer(Modifier.height(4.dp))
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.Warning, null, Modifier.size(16.dp))
                        Text("Needs Review — low parser confidence", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onIgnore) { Text("Ignore") }
                Spacer(Modifier.width(4.dp))
                OutlinedButton(onClick = { showConfirmDelete = true }) { Text("Delete") }
                Spacer(Modifier.width(4.dp))
                Button(onClick = onSave) {
                    Icon(Icons.Default.Save, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save as Expense")
                }
            }
        }
    }

    if (showConfirmDelete) {
        AlertDialog(
            onDismissRequest = { showConfirmDelete = false },
            title = { Text("Delete draft?") },
            confirmButton = { TextButton(onClick = { onDelete(); showConfirmDelete = false }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { showConfirmDelete = false }) { Text("Cancel") } }
        )
    }
}
