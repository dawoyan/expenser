package com.davoyans.expenser.ui.settings

import android.content.Context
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
import com.davoyans.expenser.data.entity.ExchangeRateEntity
import com.davoyans.expenser.data.repository.CurrencyRepository
import com.davoyans.expenser.data.repository.ExchangeRateRepository
import com.davoyans.expenser.workers.ExchangeRateRefreshWorker
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class ExchangeRatesViewModel(
    private val context: Context,
    private val rateRepo: ExchangeRateRepository,
    private val currencyRepo: CurrencyRepository
) : ViewModel() {

    val rates: StateFlow<List<ExchangeRateEntity>> = rateRepo.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _provider = MutableStateFlow(rateRepo.getProvider())
    val provider: StateFlow<String> = _provider.asStateFlow()

    private val _lastRefresh = MutableStateFlow(rateRepo.getLastRefreshAt())
    val lastRefresh: StateFlow<Long> = _lastRefresh.asStateFlow()

    private val _lastError = MutableStateFlow(rateRepo.getLastError())
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val activeCurrencies: StateFlow<List<String>> = currencyRepo.getActive()
        .map { it.map { c -> c.code } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setProvider(p: String) {
        rateRepo.setProvider(p)
        _provider.value = p
    }

    fun refreshNow() = viewModelScope.launch {
        _message.value = "Refresh started…"
        ExchangeRateRefreshWorker.scheduleNow(context)
        _lastError.value = rateRepo.getLastError()
        _lastRefresh.value = rateRepo.getLastRefreshAt()
    }

    fun addManualRate(base: String, quote: String, rateStr: String) = viewModelScope.launch {
        val rate = rateStr.toDoubleOrNull()
        if (rate == null || rate <= 0) { _message.value = "Invalid rate value"; return@launch }
        rateRepo.upsertManualRate(base, quote, rate)
        _message.value = "Rate saved: 1 $base = $rate $quote"
    }

    fun deleteRate(id: Long) = viewModelScope.launch {
        rateRepo.delete(id)
        _message.value = "Rate deleted"
    }

    fun clearMessage() { _message.value = null }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExchangeRatesScreen(vm: ExchangeRatesViewModel, onBack: () -> Unit) {
    val rates by vm.rates.collectAsState()
    val provider by vm.provider.collectAsState()
    val lastRefresh by vm.lastRefresh.collectAsState()
    val lastError by vm.lastError.collectAsState()
    val message by vm.message.collectAsState()
    val activeCurrencies by vm.activeCurrencies.collectAsState()
    var showAddRate by remember { mutableStateOf(false) }

    message?.let { msg ->
        LaunchedEffect(msg) {
            kotlinx.coroutines.delay(3000)
            vm.clearMessage()
        }
    }

    val dtf = remember { SimpleDateFormat("d MMM yyyy, HH:mm", Locale.ENGLISH) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Exchange Rates") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } },
                actions = {
                    if (provider != ExchangeRateRepository.PROVIDER_MANUAL) {
                        IconButton(onClick = { vm.refreshNow() }) { Icon(Icons.Default.Refresh, "Refresh now") }
                    }
                    if (provider == ExchangeRateRepository.PROVIDER_MANUAL || provider == ExchangeRateRepository.PROVIDER_NONE) {
                        FloatingActionButton(onClick = { showAddRate = true }, modifier = Modifier.padding(end = 4.dp)) { Icon(Icons.Default.Add, null) }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(Modifier.padding(padding).padding(horizontal = 12.dp)) {
            item {
                ProviderSelector(provider = provider, onSelect = { vm.setProvider(it) })
            }

            if (lastError != null) {
                item {
                    Card(Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Warning, null, Modifier.size(16.dp))
                            Text("Last refresh error: $lastError", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            if (lastRefresh > 0) {
                item {
                    Text("Last refreshed: ${dtf.format(Date(lastRefresh))}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp))
                }
            }

            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }

            if (rates.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text("No rates cached. Use Refresh or add manual rates.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            items(rates, key = { it.id }) { rate ->
                RateRow(rate, onDelete = { vm.deleteRate(rate.id) })
                HorizontalDivider()
            }

            message?.let { msg ->
                item {
                    Card(Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Text(msg, Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            item { Spacer(Modifier.height(80.dp)) }
        }
    }

    if (showAddRate) {
        ManualRateDialog(
            currencies = activeCurrencies,
            onConfirm = { base, quote, rateStr -> vm.addManualRate(base, quote, rateStr); showAddRate = false },
            onDismiss = { showAddRate = false }
        )
    }
}

@Composable
private fun ProviderSelector(provider: String, onSelect: (String) -> Unit) {
    val providers = listOf(
        ExchangeRateRepository.PROVIDER_ARM_CBA to "Central Bank of Armenia (recommended)",
        ExchangeRateRepository.PROVIDER_FRANKFURTER to "Frankfurter (global)",
        ExchangeRateRepository.PROVIDER_MANUAL to "Manual rates only",
        ExchangeRateRepository.PROVIDER_NONE to "None (no auto-refresh)"
    )
    Text("Rate Provider", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
    providers.forEach { (code, label) ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = provider == code, onClick = { onSelect(code) })
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        }
    }
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
}

@Composable
private fun RateRow(rate: ExchangeRateEntity, onDelete: () -> Unit) {
    var showDelete by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = {
            Text("1 ${rate.baseCurrencyCode} = ${"%.6f".format(rate.rate)} ${rate.quoteCurrencyCode}")
        },
        supportingContent = {
            Column {
                rate.previousRate?.let { Text("Prev: ${"%.6f".format(it)}", style = MaterialTheme.typography.labelSmall) }
                Text("${rate.provider}${if (rate.rateDate != null) " · ${rate.rateDate}" else ""}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (rate.isManual) Badge(containerColor = MaterialTheme.colorScheme.secondary) { Text("MANUAL") }
                IconButton(onClick = { showDelete = true }) { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) }
            }
        }
    )
    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("Delete rate?") },
            text = { Text("1 ${rate.baseCurrencyCode} = ${rate.rate} ${rate.quoteCurrencyCode}") },
            confirmButton = { TextButton(onClick = { onDelete(); showDelete = false }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { showDelete = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManualRateDialog(currencies: List<String>, onConfirm: (String, String, String) -> Unit, onDismiss: () -> Unit) {
    var base by remember { mutableStateOf(if (currencies.isNotEmpty()) currencies[0] else "") }
    var quote by remember { mutableStateOf(if (currencies.size > 1) currencies[1] else "") }
    var rateText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Manual Rate") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("1 [base] = rate [quote]", style = MaterialTheme.typography.bodySmall)
                var baseExp by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(expanded = baseExp, onExpandedChange = { baseExp = it }) {
                    OutlinedTextField(value = base, onValueChange = {}, readOnly = true, label = { Text("Base currency") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(baseExp) }, modifier = Modifier.fillMaxWidth().menuAnchor())
                    ExposedDropdownMenu(expanded = baseExp, onDismissRequest = { baseExp = false }) {
                        currencies.forEach { c -> DropdownMenuItem(text = { Text(c) }, onClick = { base = c; baseExp = false }) }
                    }
                }
                var quoteExp by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(expanded = quoteExp, onExpandedChange = { quoteExp = it }) {
                    OutlinedTextField(value = quote, onValueChange = {}, readOnly = true, label = { Text("Quote currency") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(quoteExp) }, modifier = Modifier.fillMaxWidth().menuAnchor())
                    ExposedDropdownMenu(expanded = quoteExp, onDismissRequest = { quoteExp = false }) {
                        currencies.forEach { c -> DropdownMenuItem(text = { Text(c) }, onClick = { quote = c; quoteExp = false }) }
                    }
                }
                OutlinedTextField(value = rateText, onValueChange = { rateText = it }, label = { Text("Rate") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (rateText.toDoubleOrNull() != null && rateText.toDouble() > 0) {
                    Text("1 $base = ${rateText.toDouble()} $quote · Inverse: 1 $quote = ${"%.6f".format(1.0 / rateText.toDouble())} $base", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (base.isNotBlank() && quote.isNotBlank() && rateText.isNotBlank()) onConfirm(base, quote, rateText) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
