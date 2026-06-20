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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.entity.BudgetEntity
import com.davoyans.expenser.data.repository.BudgetRepository
import com.davoyans.expenser.data.repository.CategoryRepository
import com.davoyans.expenser.data.repository.CurrencyRepository
import com.davoyans.expenser.data.entity.CurrencyEntity
import com.davoyans.expenser.domain.model.Category
import com.davoyans.expenser.util.MoneyFormatter
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

// ─── ViewModel ────────────────────────────────────────────────────────────────

class BudgetsViewModel(
    private val budgetRepo: BudgetRepository,
    private val categoryRepo: CategoryRepository,
    private val currencyRepo: CurrencyRepository
) : ViewModel() {

    val budgets: StateFlow<List<BudgetEntity>> = budgetRepo.getActive()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _categories = MutableStateFlow<List<Category>>(emptyList())
    val categories: StateFlow<List<Category>> = _categories.asStateFlow()

    private val _currencies = MutableStateFlow<List<CurrencyEntity>>(emptyList())
    val currencies: StateFlow<List<CurrencyEntity>> = _currencies.asStateFlow()

    init {
        viewModelScope.launch {
            _categories.value = categoryRepo.getAllOnce().filter { it.isActive }
            _currencies.value = currencyRepo.getActiveOnce()
        }
    }

    fun save(id: String?, categoryId: String, limitMinor: Long, currency: String, warnAt: Int) =
        viewModelScope.launch {
            budgetRepo.upsert(id, categoryId, limitMinor, currency, warnAt)
        }

    fun delete(id: String) = viewModelScope.launch { budgetRepo.delete(id) }
}

// ─── Screen ───────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetsScreen(vm: BudgetsViewModel, onBack: () -> Unit) {
    val budgets by vm.budgets.collectAsState()
    val categories by vm.categories.collectAsState()
    val currencies by vm.currencies.collectAsState()
    var showAdd by remember { mutableStateOf(false) }
    var editItem by remember { mutableStateOf<BudgetEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<BudgetEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Monthly Budgets") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } },
                actions = { IconButton(onClick = { showAdd = true }) { Icon(Icons.Default.Add, null) } }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAdd = true }) { Icon(Icons.Default.Add, null) }
        }
    ) { padding ->
        Column(Modifier.padding(padding)) {
            if (budgets.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Savings, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("No budgets set.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "Set monthly limits per category to track spending and see safe-to-spend in Reports.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn {
                    items(budgets, key = { it.id }) { budget ->
                        val catName = categories.find { it.id == budget.categoryId }?.name ?: budget.categoryId
                        val limitFormatted = MoneyFormatter.formatRaw(budget.monthlyLimitMinor, budget.currencyCode)
                        ListItem(
                            headlineContent = { Text(catName) },
                            supportingContent = { Text("Limit: $limitFormatted / month · warn at ${budget.warnAtPercent}%", style = MaterialTheme.typography.bodySmall) },
                            trailingContent = {
                                Row {
                                    IconButton(onClick = { editItem = budget }) { Icon(Icons.Default.Edit, null) }
                                    IconButton(onClick = { deleteTarget = budget }) {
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
    }

    if (showAdd) {
        BudgetDialog(
            initial = null, categories = categories, currencies = currencies,
            onConfirm = { catId, limitMinor, currency, warnAt ->
                vm.save(null, catId, limitMinor, currency, warnAt)
                showAdd = false
            },
            onDismiss = { showAdd = false }
        )
    }
    editItem?.let { b ->
        BudgetDialog(
            initial = b, categories = categories, currencies = currencies,
            onConfirm = { catId, limitMinor, currency, warnAt ->
                vm.save(b.id, catId, limitMinor, currency, warnAt)
                editItem = null
            },
            onDismiss = { editItem = null }
        )
    }
    deleteTarget?.let { b ->
        val catName = categories.find { it.id == b.categoryId }?.name ?: b.categoryId
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete budget for \"$catName\"?") },
            confirmButton = {
                TextButton(onClick = { vm.delete(b.id); deleteTarget = null }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BudgetDialog(
    initial: BudgetEntity?,
    categories: List<Category>,
    currencies: List<CurrencyEntity>,
    onConfirm: (catId: String, limitMinor: Long, currency: String, warnAt: Int) -> Unit,
    onDismiss: () -> Unit
) {
    var catId by remember { mutableStateOf(initial?.categoryId ?: categories.firstOrNull()?.id ?: "") }
    var limitText by remember { mutableStateOf(if (initial != null) (initial.monthlyLimitMinor.toDouble()).toString() else "") }
    var currency by remember { mutableStateOf(initial?.currencyCode ?: currencies.firstOrNull()?.code ?: "AMD") }
    var warnAt by remember { mutableStateOf(initial?.warnAtPercent?.toString() ?: "80") }
    var catExpanded by remember { mutableStateOf(false) }
    var curExpanded by remember { mutableStateOf(false) }

    val selectedCurrencyObj = currencies.find { it.code == currency }
    val minorFactor = selectedCurrencyObj?.minorFactor ?: 1L

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Budget" else "Edit Budget") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ExposedDropdownMenuBox(expanded = catExpanded, onExpandedChange = { catExpanded = it }) {
                    OutlinedTextField(
                        value = categories.find { it.id == catId }?.name ?: "—",
                        onValueChange = {}, readOnly = true,
                        label = { Text("Category *") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(catExpanded) },
                        modifier = Modifier.fillMaxWidth().menuAnchor()
                    )
                    ExposedDropdownMenu(expanded = catExpanded, onDismissRequest = { catExpanded = false }) {
                        categories.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text("${cat.icon ?: ""} ${cat.name}".trim()) },
                                onClick = { catId = cat.id; catExpanded = false }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = limitText,
                    onValueChange = { limitText = it },
                    label = { Text("Monthly limit *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                ExposedDropdownMenuBox(expanded = curExpanded, onExpandedChange = { curExpanded = it }) {
                    OutlinedTextField(
                        value = currency, onValueChange = {}, readOnly = true,
                        label = { Text("Currency") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(curExpanded) },
                        modifier = Modifier.fillMaxWidth().menuAnchor()
                    )
                    ExposedDropdownMenu(expanded = curExpanded, onDismissRequest = { curExpanded = false }) {
                        currencies.forEach { cur ->
                            DropdownMenuItem(text = { Text("${cur.code} ${cur.symbol}") }, onClick = { currency = cur.code; curExpanded = false })
                        }
                    }
                }
                OutlinedTextField(
                    value = warnAt,
                    onValueChange = { warnAt = it },
                    label = { Text("Warn at %  (e.g. 80)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val limit = limitText.toDoubleOrNull() ?: return@TextButton
                val limitMinor = (limit * minorFactor.toDouble()).toLong()
                val warn = warnAt.toIntOrNull()?.coerceIn(1, 100) ?: 80
                if (catId.isNotBlank() && limitMinor > 0) {
                    onConfirm(catId, limitMinor, currency, warn)
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
