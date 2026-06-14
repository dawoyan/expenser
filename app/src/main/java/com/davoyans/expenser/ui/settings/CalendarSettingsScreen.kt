package com.davoyans.expenser.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.entity.CalendarSyncRuleEntity
import com.davoyans.expenser.data.repository.CalendarSyncRuleRepository
import com.davoyans.expenser.data.repository.CategoryRepository
import com.davoyans.expenser.domain.model.Category
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class CalendarSettingsViewModel(
    private val context: Context,
    private val categoryRepo: CategoryRepository,
    private val syncRuleRepo: CalendarSyncRuleRepository
) : ViewModel() {

    private val prefs get() = context.getSharedPreferences("expenser_calendar", Context.MODE_PRIVATE)

    val categories: StateFlow<List<Category>> = categoryRepo.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val syncRules: StateFlow<List<CalendarSyncRuleEntity>> = syncRuleRepo.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    var calendarEnabled by mutableStateOf(false)
    var writeExpenses by mutableStateOf(true)
    var writeToPay by mutableStateOf(true)

    init { loadPrefs() }

    private fun loadPrefs() {
        calendarEnabled = prefs.getBoolean("enabled", false)
        writeExpenses = prefs.getBoolean("write_expenses", true)
        writeToPay = prefs.getBoolean("write_to_pay", true)
    }

    fun savePrefs() = viewModelScope.launch {
        prefs.edit()
            .putBoolean("enabled", calendarEnabled)
            .putBoolean("write_expenses", writeExpenses)
            .putBoolean("write_to_pay", writeToPay)
            .apply()
    }

    fun addRule(name: String, categoryId: String?, minAmountAmd: Long?, targetCalendar: String?, titleFormat: String) = viewModelScope.launch {
        syncRuleRepo.add(name, categoryId, minAmountAmd, targetCalendar?.takeIf { it.isNotBlank() }, titleFormat.ifBlank { "{category}: {amount} {currency}" })
    }

    fun updateRule(entity: CalendarSyncRuleEntity) = viewModelScope.launch { syncRuleRepo.update(entity) }
    fun toggleRule(entity: CalendarSyncRuleEntity) = viewModelScope.launch { syncRuleRepo.toggleEnabled(entity) }
    fun deleteRule(id: String) = viewModelScope.launch { syncRuleRepo.delete(id) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarSettingsScreen(vm: CalendarSettingsViewModel, onBack: () -> Unit) {
    val categories by vm.categories.collectAsState()
    val syncRules by vm.syncRules.collectAsState()
    var showAddRule by remember { mutableStateOf(false) }
    var editRule by remember { mutableStateOf<CalendarSyncRuleEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<CalendarSyncRuleEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Calendar Integration") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } },
                actions = { IconButton(onClick = { showAddRule = true }) { Icon(Icons.Default.Add, null) }; TextButton(onClick = { vm.savePrefs() }) { Text("Save") } }
            )
        },
        floatingActionButton = { FloatingActionButton(onClick = { showAddRule = true }) { Icon(Icons.Default.Add, null) } }
    ) { padding ->
        LazyColumn(Modifier.padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Enable Calendar Integration", style = MaterialTheme.typography.bodyLarge)
                        Text("Requires Google account permission", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = vm.calendarEnabled, onCheckedChange = { vm.calendarEnabled = it })
                }
                HorizontalDivider(Modifier.padding(top = 8.dp))
            }
            if (vm.calendarEnabled) {
                item {
                    Text("What to write", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Expenses")
                        Switch(checked = vm.writeExpenses, onCheckedChange = { vm.writeExpenses = it })
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("To Pay items")
                        Switch(checked = vm.writeToPay, onCheckedChange = { vm.writeToPay = it })
                    }
                }
                item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Sync Rules", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("Define when and how expenses are written to Google Calendar.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("${syncRules.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
            if (syncRules.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                        Text("No sync rules yet. Tap + to add one.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            items(syncRules, key = { it.id }) { rule ->
                SyncRuleRow(rule = rule, categoryName = categories.find { it.id == rule.categoryId }?.name,
                    onEdit = { editRule = rule }, onToggle = { vm.toggleRule(rule) }, onDelete = { deleteTarget = rule })
                HorizontalDivider()
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }

    if (showAddRule) {
        CalendarSyncRuleDialog(rule = null, categories = categories,
            onConfirm = { n, c, m, t, f -> vm.addRule(n, c, m, t, f); showAddRule = false },
            onDismiss = { showAddRule = false })
    }
    editRule?.let { rule ->
        CalendarSyncRuleDialog(rule = rule, categories = categories,
            onConfirm = { n, c, m, t, f ->
                vm.updateRule(rule.copy(name = n, categoryId = c, minAmountAmd = m,
                    targetCalendarName = t?.takeIf { it.isNotBlank() },
                    titleFormat = f.ifBlank { "{category}: {amount} {currency}" }))
                editRule = null
            }, onDismiss = { editRule = null })
    }
    deleteTarget?.let { rule ->
        AlertDialog(onDismissRequest = { deleteTarget = null },
            title = { Text("Delete \"${rule.name}\"?") },
            text = { Text("This sync rule will be permanently removed.") },
            confirmButton = { TextButton(onClick = { vm.deleteRule(rule.id); deleteTarget = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } })
    }
}

@Composable
private fun SyncRuleRow(rule: CalendarSyncRuleEntity, categoryName: String?, onEdit: () -> Unit, onToggle: () -> Unit, onDelete: () -> Unit) {
    ListItem(
        headlineContent = { Text(rule.name, color = if (rule.isEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant) },
        supportingContent = {
            Column {
                val catText = categoryName ?: if (rule.categoryId == null) "All categories" else "Unknown category"
                val amtText = rule.minAmountAmd?.let { " - min $it AMD" } ?: ""
                Text("$catText$amtText", style = MaterialTheme.typography.bodySmall)
                Text(rule.titleFormat, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!rule.isEnabled) Text("Disabled", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, null) }
                IconButton(onClick = onToggle) {
                    Icon(if (rule.isEnabled) Icons.Default.ToggleOn else Icons.Default.ToggleOff, null,
                        tint = if (rule.isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalendarSyncRuleDialog(
    rule: CalendarSyncRuleEntity?,
    categories: List<Category>,
    onConfirm: (name: String, categoryId: String?, minAmountAmd: Long?, targetCalendar: String?, titleFormat: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(rule?.name ?: "") }
    var selectedCatId by remember { mutableStateOf(rule?.categoryId) }
    var minAmountText by remember { mutableStateOf(rule?.minAmountAmd?.toString() ?: "") }
    var targetCalendar by remember { mutableStateOf(rule?.targetCalendarName ?: "") }
    var titleFormat by remember { mutableStateOf(rule?.titleFormat ?: "{category}: {amount} {currency}") }
    var catExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (rule == null) "Add Sync Rule" else "Edit Sync Rule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Rule name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                ExposedDropdownMenuBox(expanded = catExpanded, onExpandedChange = { catExpanded = it }) {
                    val catLabel = categories.find { it.id == selectedCatId }?.name ?: "All categories"
                    OutlinedTextField(value = catLabel, onValueChange = {}, readOnly = true, label = { Text("Category") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(catExpanded) }, modifier = Modifier.fillMaxWidth().menuAnchor())
                    ExposedDropdownMenu(expanded = catExpanded, onDismissRequest = { catExpanded = false }) {
                        DropdownMenuItem(text = { Text("All categories") }, onClick = { selectedCatId = null; catExpanded = false })
                        categories.forEach { cat -> DropdownMenuItem(text = { Text(cat.name) }, onClick = { selectedCatId = cat.id; catExpanded = false }) }
                    }
                }
                OutlinedTextField(value = minAmountText, onValueChange = { minAmountText = it }, label = { Text("Min amount AMD (optional)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(value = targetCalendar, onValueChange = { targetCalendar = it }, label = { Text("Target calendar (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = titleFormat, onValueChange = { titleFormat = it }, label = { Text("Title format") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Variables: {category} {place} {amount} {currency}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name.isBlank()) return@TextButton
                onConfirm(name.trim(), selectedCatId, minAmountText.toLongOrNull(), targetCalendar.trim().ifBlank { null }, titleFormat.trim())
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
