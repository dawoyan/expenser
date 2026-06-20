package com.davoyans.expenser.ui.settings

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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.repository.MoneySourceRepository
import com.davoyans.expenser.domain.model.MoneySource
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class MoneySourcesViewModel(private val repo: MoneySourceRepository) : ViewModel() {
    val sources: StateFlow<List<MoneySource>> = repo.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _deleteResult = MutableStateFlow<String?>(null)
    val deleteResult: StateFlow<String?> = _deleteResult.asStateFlow()

    fun add(name: String, type: String, last4: String?, linkedId: String?, requiresImport: Boolean) = viewModelScope.launch {
        repo.add(name, type, last4?.takeIf { it.isNotBlank() }, linkedMoneySourceId = linkedId, requiresMonthlyBankImport = requiresImport)
    }
    fun update(id: String, name: String, type: String, last4: String?, linkedId: String?, requiresImport: Boolean) = viewModelScope.launch {
        repo.update(id, name, type, last4?.takeIf { it.isNotBlank() }, linkedMoneySourceId = linkedId, requiresMonthlyBankImport = requiresImport)
    }
    fun toggleActive(s: MoneySource) = viewModelScope.launch {
        if (s.isActive) repo.deactivate(s.id) else repo.activate(s.id)
    }
    fun delete(id: String) = viewModelScope.launch {
        val ok = repo.delete(id)
        if (!ok) _deleteResult.value = "Cannot delete: money source is used by expenses."
    }
    fun clearDeleteResult() { _deleteResult.value = null }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoneySourcesScreen(vm: MoneySourcesViewModel, onBack: () -> Unit) {
    val sources by vm.sources.collectAsState()
    val deleteResult by vm.deleteResult.collectAsState()
    var showAdd by remember { mutableStateOf(false) }
    var editItem by remember { mutableStateOf<MoneySource?>(null) }
    var deleteTarget by remember { mutableStateOf<MoneySource?>(null) }

    if (deleteResult != null) {
        LaunchedEffect(deleteResult) {
            kotlinx.coroutines.delay(3000)
            vm.clearDeleteResult()
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Money Sources") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }, actions = { IconButton(onClick = { showAdd = true }) { Icon(Icons.Default.Add, null) } }) },
        floatingActionButton = { FloatingActionButton(onClick = { showAdd = true }) { Icon(Icons.Default.Add, null) } }
    ) { padding ->
        Column(Modifier.padding(padding)) {
            deleteResult?.let { msg ->
                Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(msg, Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                }
            }

            if (sources.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text("No money sources yet. Tap + to add one.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            LazyColumn {
                items(sources, key = { it.id }) { src ->
                    ListItem(
                        headlineContent = { Text(src.name, color = if (src.isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant) },
                        supportingContent = { Text(src.type + if (src.last4 != null) " ···${src.last4}" else "") },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { editItem = src }) { Icon(Icons.Default.Edit, null) }
                                IconButton(onClick = { vm.toggleActive(src) }) {
                                    Icon(if (src.isActive) Icons.Default.Visibility else Icons.Default.VisibilityOff, null)
                                }
                                IconButton(onClick = { deleteTarget = src }) {
                                    Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    )
                    HorizontalDivider()
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
        }
    }

    if (showAdd) {
        MoneySourceDialog(null, allSources = sources, onConfirm = { name, type, last4, linkedId, reqImport ->
            vm.add(name, type, last4, linkedId, reqImport); showAdd = false
        }, onDismiss = { showAdd = false })
    }
    editItem?.let { src ->
        MoneySourceDialog(src, allSources = sources, onConfirm = { name, type, last4, linkedId, reqImport ->
            vm.update(src.id, name, type, last4, linkedId, reqImport); editItem = null
        }, onDismiss = { editItem = null })
    }
    deleteTarget?.let { src ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete \"${src.name}\"?") },
            text = { Text("If used by expenses, deletion will be blocked. You can disable it instead.") },
            confirmButton = { TextButton(onClick = { vm.delete(src.id); deleteTarget = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoneySourceDialog(
    initial: MoneySource?,
    allSources: List<MoneySource>,
    onConfirm: (String, String, String?, String?, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val types = listOf("CASH", "CARD", "BANK_ACCOUNT", "E_PAY", "OTHER")
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var type by remember { mutableStateOf(initial?.type ?: "CASH") }
    var last4 by remember { mutableStateOf(initial?.last4 ?: "") }
    var linkedId by remember { mutableStateOf(initial?.linkedMoneySourceId) }
    var requiresImport by remember { mutableStateOf(initial?.requiresMonthlyBankImport ?: false) }
    var typeExpanded by remember { mutableStateOf(false) }
    var linkedExpanded by remember { mutableStateOf(false) }

    val linkableTypes = listOf("CARD", "BANK_ACCOUNT")
    val ePayTypes = listOf("E_PAY")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Money Source" else "Edit Money Source") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                ExposedDropdownMenuBox(expanded = typeExpanded, onExpandedChange = { typeExpanded = it }) {
                    OutlinedTextField(
                        value = type, onValueChange = {}, readOnly = true,
                        label = { Text("Type") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(typeExpanded) },
                        modifier = Modifier.fillMaxWidth().menuAnchor()
                    )
                    ExposedDropdownMenu(expanded = typeExpanded, onDismissRequest = { typeExpanded = false }) {
                        types.forEach { t ->
                            DropdownMenuItem(text = { Text(t) }, onClick = {
                                type = t
                                if (t !in linkableTypes && t !in ePayTypes) { requiresImport = false }
                                typeExpanded = false
                            })
                        }
                    }
                }
                if (type == "CARD") {
                    OutlinedTextField(
                        value = last4, onValueChange = { if (it.length <= 4) last4 = it },
                        label = { Text("Last 4 digits (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                }
                if (type == "E_PAY") {
                    val linkLabel = allSources.firstOrNull { it.id == linkedId }?.name ?: "— None —"
                    ExposedDropdownMenuBox(expanded = linkedExpanded, onExpandedChange = { linkedExpanded = it }) {
                        OutlinedTextField(
                            value = linkLabel, onValueChange = {}, readOnly = true,
                            label = { Text("Linked to card/account (optional)") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(linkedExpanded) },
                            modifier = Modifier.fillMaxWidth().menuAnchor()
                        )
                        ExposedDropdownMenu(expanded = linkedExpanded, onDismissRequest = { linkedExpanded = false }) {
                            DropdownMenuItem(text = { Text("— None —") }, onClick = { linkedId = null; linkedExpanded = false })
                            allSources.filter { it.id != initial?.id && it.type in linkableTypes }.forEach { src ->
                                DropdownMenuItem(text = { Text("${src.name} (${src.type})") }, onClick = { linkedId = src.id; linkedExpanded = false })
                            }
                        }
                    }
                }
                if (type in listOf("CARD", "BANK_ACCOUNT")) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Requires monthly bank CSV import", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = requiresImport, onCheckedChange = { requiresImport = it })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isNotBlank()) onConfirm(name.trim(), type, last4.takeIf { it.isNotBlank() }, linkedId, requiresImport)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
