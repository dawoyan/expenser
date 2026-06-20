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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.entity.CurrencyEntity
import com.davoyans.expenser.data.entity.ExchangeRateEntity
import com.davoyans.expenser.data.repository.CurrencyRepository
import com.davoyans.expenser.data.repository.ExchangeRateRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class CurrenciesViewModel(
    private val currencyRepo: CurrencyRepository,
    private val rateRepo: ExchangeRateRepository
) : ViewModel() {

    val currencies: StateFlow<List<CurrencyEntity>> = currencyRepo.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rates: StateFlow<List<ExchangeRateEntity>> = rateRepo.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun add(code: String, displayName: String, symbol: String) = viewModelScope.launch {
        if (code.isBlank()) { _message.value = "Code is required"; return@launch }
        currencyRepo.add(code.trim().uppercase(), displayName.trim().ifBlank { null }, symbol.trim().ifBlank { null })
        _message.value = "${code.uppercase()} added"
    }

    fun edit(code: String, displayName: String, symbol: String) = viewModelScope.launch {
        currencyRepo.update(code, displayName.trim().ifBlank { null }, symbol.trim().ifBlank { null })
    }

    fun setDefault(code: String) = viewModelScope.launch {
        currencyRepo.setDefault(code)
        _message.value = "$code set as default currency"
    }

    fun setTemporary(code: String) = viewModelScope.launch {
        currencyRepo.setTemporary(code)
        _message.value = "$code set as temporary currency"
    }

    fun clearTemporary() = viewModelScope.launch {
        currencyRepo.setTemporary(null)
        _message.value = "Temporary currency cleared"
    }

    fun toggleActive(currency: CurrencyEntity) = viewModelScope.launch {
        if (currency.isDefault) { _message.value = "Cannot deactivate the default currency"; return@launch }
        if (currency.isActive) currencyRepo.deactivate(currency.code) else currencyRepo.activate(currency.code)
    }

    fun delete(code: String) = viewModelScope.launch {
        val ok = currencyRepo.delete(code)
        if (!ok) _message.value = "Cannot delete: currency used in expenses. Deactivate instead."
        else _message.value = "$code deleted"
    }

    fun clearMessage() { _message.value = null }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CurrenciesScreen(vm: CurrenciesViewModel, onBack: () -> Unit) {
    val currencies by vm.currencies.collectAsState()
    val rates by vm.rates.collectAsState()
    val message by vm.message.collectAsState()
    var showAdd by remember { mutableStateOf(false) }
    var editItem by remember { mutableStateOf<CurrencyEntity?>(null) }

    val rateMap = rates.associateBy { "${it.baseCurrencyCode}->${it.quoteCurrencyCode}" }
    val defaultCode = currencies.firstOrNull { it.isDefault }?.code

    message?.let { msg ->
        LaunchedEffect(msg) {
            kotlinx.coroutines.delay(3000)
            vm.clearMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Currencies") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } },
                actions = { IconButton(onClick = { showAdd = true }) { Icon(Icons.Default.Add, null) } }
            )
        },
        floatingActionButton = { FloatingActionButton(onClick = { showAdd = true }) { Icon(Icons.Default.Add, null) } }
    ) { padding ->
        LazyColumn(Modifier.padding(padding)) {
            if (currencies.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text("No currencies. Tap + to add.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            items(currencies, key = { it.code }) { currency ->
                val rate = if (defaultCode != null && currency.code != defaultCode)
                    rateMap["${currency.code}->$defaultCode"] else null

                CurrencyRow(
                    currency = currency,
                    rate = rate,
                    defaultCode = defaultCode,
                    onEdit = { editItem = currency },
                    onSetDefault = { vm.setDefault(currency.code) },
                    onSetTemporary = { vm.setTemporary(currency.code) },
                    onClearTemporary = { vm.clearTemporary() },
                    onToggleActive = { vm.toggleActive(currency) },
                    onDelete = { vm.delete(currency.code) }
                )
                HorizontalDivider()
            }

            message?.let { msg ->
                item {
                    Card(Modifier.fillMaxWidth().padding(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Text(msg, Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }

    if (showAdd) {
        CurrencyDialog(
            title = "Add Currency",
            initial = CurrencyEntity(code = "", displayName = null, symbol = null, isActive = true, isDefault = false, isTemporary = false, sortOrder = 99, createdAt = 0, updatedAt = 0),
            onConfirm = { code, dn, sym -> vm.add(code, dn, sym); showAdd = false },
            onDismiss = { showAdd = false }
        )
    }
    editItem?.let { currency ->
        CurrencyDialog(
            title = "Edit ${currency.code}",
            initial = currency,
            onConfirm = { _, dn, sym -> vm.edit(currency.code, dn, sym); editItem = null },
            onDismiss = { editItem = null },
            codeEditable = false
        )
    }
}

@Composable
private fun CurrencyRow(
    currency: CurrencyEntity,
    rate: ExchangeRateEntity?,
    defaultCode: String?,
    onEdit: () -> Unit,
    onSetDefault: () -> Unit,
    onSetTemporary: () -> Unit,
    onClearTemporary: () -> Unit,
    onToggleActive: () -> Unit,
    onDelete: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }

    ListItem(
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(currency.code, fontWeight = FontWeight.SemiBold,
                    color = if (currency.isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                currency.symbol?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (currency.isDefault) Badge { Text("DEFAULT") }
                if (currency.isTemporary) Badge(containerColor = MaterialTheme.colorScheme.tertiary) { Text("TEMP") }
                if (!currency.isActive) Badge(containerColor = MaterialTheme.colorScheme.surfaceVariant) { Text("OFF") }
            }
        },
        supportingContent = {
            Column {
                currency.displayName?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                if (rate != null) {
                    val rateColor = when {
                        rate.previousRate != null && rate.rate > rate.previousRate -> Color(0xFFE53935)
                        rate.previousRate != null && rate.rate < rate.previousRate -> Color(0xFF43A047)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Text(
                        "1 ${currency.code} = %.4f $defaultCode".format(rate.rate),
                        style = MaterialTheme.typography.bodySmall,
                        color = rateColor
                    )
                    rate.rateDate?.let { Text("Rate date: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Text(rate.provider, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        trailingContent = {
            Box {
                IconButton(onClick = { showMenu = true }) { Icon(Icons.Default.MoreVert, null) }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    DropdownMenuItem(text = { Text("Edit") }, onClick = { showMenu = false; onEdit() }, leadingIcon = { Icon(Icons.Default.Edit, null) })
                    if (!currency.isDefault) {
                        DropdownMenuItem(text = { Text("Set as Default") }, onClick = { showMenu = false; onSetDefault() }, leadingIcon = { Icon(Icons.Default.Star, null) })
                    }
                    if (currency.isTemporary) {
                        DropdownMenuItem(text = { Text("Clear Temporary") }, onClick = { showMenu = false; onClearTemporary() }, leadingIcon = { Icon(Icons.Default.Clear, null) })
                    } else if (!currency.isDefault) {
                        DropdownMenuItem(text = { Text("Set as Temporary") }, onClick = { showMenu = false; onSetTemporary() }, leadingIcon = { Icon(Icons.Default.TravelExplore, null) })
                    }
                    DropdownMenuItem(
                        text = { Text(if (currency.isActive) "Deactivate" else "Activate") },
                        onClick = { showMenu = false; onToggleActive() },
                        leadingIcon = { Icon(if (currency.isActive) Icons.Default.VisibilityOff else Icons.Default.Visibility, null) }
                    )
                    if (!currency.isDefault) {
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            onClick = { showMenu = false; onDelete() },
                            leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) }
                        )
                    }
                }
            }
        }
    )
}

@Composable
private fun CurrencyDialog(
    title: String,
    initial: CurrencyEntity,
    onConfirm: (code: String, displayName: String, symbol: String) -> Unit,
    onDismiss: () -> Unit,
    codeEditable: Boolean = true
) {
    var code by remember { mutableStateOf(initial.code) }
    var displayName by remember { mutableStateOf(initial.displayName ?: "") }
    var symbol by remember { mutableStateOf(initial.symbol ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (codeEditable) {
                    OutlinedTextField(value = code, onValueChange = { code = it.uppercase().take(10) }, label = { Text("Code (e.g. AMD, USD, GEL)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                OutlinedTextField(value = displayName, onValueChange = { displayName = it }, label = { Text("Display name (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = symbol, onValueChange = { symbol = it.take(5) }, label = { Text("Symbol (optional, e.g. ֏, \$)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (codeEditable && code.isBlank()) return@TextButton
                onConfirm(code.trim(), displayName.trim(), symbol.trim())
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
