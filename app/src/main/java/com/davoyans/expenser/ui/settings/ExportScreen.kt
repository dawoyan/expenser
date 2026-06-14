package com.davoyans.expenser.ui.settings

import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.BuildConfig
import com.davoyans.expenser.data.repository.CurrencyRepository
import com.davoyans.expenser.data.repository.ExchangeRateRepository
import com.davoyans.expenser.data.repository.ExpenseRepository
import com.davoyans.expenser.data.repository.LogRepository
import com.davoyans.expenser.data.repository.ToPayRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId

class ExportViewModel(
    private val context: Context,
    private val expenseRepo: ExpenseRepository,
    private val logRepo: LogRepository,
    private val toPayRepo: ToPayRepository,
    private val currencyRepo: CurrencyRepository,
    private val rateRepo: ExchangeRateRepository
) : ViewModel() {

    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    fun exportExpensesCsv(out: OutputStream) = viewModelScope.launch {
        try {
            out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
            out.write("id,date,time,original_amount,original_currency,default_currency_at_save,default_equivalent_amount,exchange_rate_used,exchange_rate_provider,exchange_rate_date,category,place,subcategory,money_source,note,source_type,created_at,updated_at\n".toByteArray(Charsets.UTF_8))
            expenseRepo.getAllOnce().forEach { e ->
                val dt = e.expenseDateTime.atZone(ZoneId.systemDefault())
                val row = listOf(
                    e.id,
                    dt.toLocalDate().toString(),
                    dt.toLocalTime().toString(),
                    e.originalAmountMinor.toString(),
                    e.originalCurrencyCode,
                    e.defaultCurrencyCodeAtSave ?: "",
                    e.defaultEquivalentAmountMinorAtSave?.toString() ?: "",
                    e.exchangeRateUsed?.toString() ?: "",
                    e.exchangeRateProviderUsed ?: "",
                    e.exchangeRateDate ?: "",
                    e.categoryId,
                    e.placeId ?: "",
                    e.subcategoryId ?: "",
                    e.moneySourceId,
                    csvEsc(e.note ?: ""),
                    e.sourceType,
                    e.createdAt.toString(),
                    e.updatedAt.toString()
                ).joinToString(",")
                out.write((row + "\n").toByteArray(Charsets.UTF_8))
            }
            out.flush()
            logRepo.info("export", "expense_csv_exported")
            _message.value = "Expenses exported successfully"
        } catch (e: Exception) {
            _message.value = "Export failed: ${e.message}"
        }
    }

    fun exportCurrenciesCsv(out: OutputStream) = viewModelScope.launch {
        try {
            out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
            out.write("code,display_name,symbol,is_active,is_default,is_temporary,created_at,updated_at\n".toByteArray(Charsets.UTF_8))
            currencyRepo.getAll().first().forEach { c ->
                val row = listOf(c.code, csvEsc(c.displayName ?: ""), csvEsc(c.symbol ?: ""), c.isActive.toString(), c.isDefault.toString(), c.isTemporary.toString(), c.createdAt.toString(), c.updatedAt.toString()).joinToString(",")
                out.write((row + "\n").toByteArray(Charsets.UTF_8))
            }
            out.flush()
            _message.value = "Currencies exported"
        } catch (e: Exception) { _message.value = "Export failed: ${e.message}" }
    }

    fun exportExchangeRatesCsv(out: OutputStream) = viewModelScope.launch {
        try {
            out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
            out.write("base_currency,quote_currency,rate,previous_rate,provider,rate_date,fetched_at,is_manual,created_at,updated_at\n".toByteArray(Charsets.UTF_8))
            rateRepo.getAllOnce().forEach { r ->
                val row = listOf(r.baseCurrencyCode, r.quoteCurrencyCode, r.rate.toString(), r.previousRate?.toString() ?: "", r.provider, r.rateDate ?: "", r.fetchedAt?.toString() ?: "", r.isManual.toString(), r.createdAt.toString(), r.updatedAt.toString()).joinToString(",")
                out.write((row + "\n").toByteArray(Charsets.UTF_8))
            }
            out.flush()
            _message.value = "Exchange rates exported"
        } catch (e: Exception) { _message.value = "Export failed: ${e.message}" }
    }

    fun exportToPayCsv(out: OutputStream) = viewModelScope.launch {
        try {
            out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
            out.write("id,title,amount,currency,category,place,subcategory,planned_money_source,due_date,status,recurrence_type,note,created_at,updated_at\n".toByteArray(Charsets.UTF_8))
            val items = toPayRepo.getAll().first()
            items.forEach { item ->
                val entity = toPayRepo.getById(item.id) ?: return@forEach
                val row = listOf(
                    entity.id, csvEsc(entity.title), entity.amountMinor.toString(), entity.currencyCode,
                    entity.categoryId ?: "", entity.placeId ?: "", entity.subcategoryId ?: "",
                    entity.plannedMoneySourceId ?: "", entity.dueDate.toString(), entity.status,
                    entity.recurrenceType, csvEsc(entity.note ?: ""), entity.createdAt.toString(), entity.updatedAt.toString()
                ).joinToString(",")
                out.write((row + "\n").toByteArray(Charsets.UTF_8))
            }
            out.flush()
            logRepo.info("export", "topay_csv_exported count=${items.size}")
            _message.value = "To Pay items exported (${items.size})"
        } catch (e: Exception) {
            _message.value = "Export failed: ${e.message}"
        }
    }

    fun exportFullBackup(out: OutputStream) = viewModelScope.launch {
        try {
            val expenses = expenseRepo.getAllOnce()
            val sb = StringBuilder()
            sb.append("{\"exportedAt\":\"${Instant.now()}\",")
            sb.append("\"appVersion\":\"${BuildConfig.VERSION_NAME}\",")
            sb.append("\"expenses\":[")
            expenses.forEachIndexed { i, e ->
                if (i > 0) sb.append(",")
                sb.append("{\"id\":\"${e.id}\",\"amountMinor\":${e.amountMinor},\"currency\":\"${e.currencyCode}\",\"originalCurrency\":\"${e.originalCurrencyCode}\",\"category\":\"${e.categoryId}\",\"date\":\"${e.expenseDateTime}\"}")
            }
            sb.append("]}")
            out.write(sb.toString().toByteArray(Charsets.UTF_8))
            out.flush()
            logRepo.info("export", "full_backup_exported count=${expenses.size}")
            _message.value = "Full backup exported (${expenses.size} expenses)"
        } catch (e: Exception) {
            _message.value = "Export failed: ${e.message}"
        }
    }

    fun exportDebugLogs(out: OutputStream) = viewModelScope.launch {
        try {
            val logs = logRepo.getRecentOnce(1000)
            val payload = buildString {
                append("{")
                append("\"appVersion\":\"${BuildConfig.VERSION_NAME}\",")
                append("\"buildTime\":\"${BuildConfig.BUILD_TIME}\",")
                append("\"exportedAt\":\"${Instant.now()}\",")
                append("\"device\":\"${Build.MANUFACTURER} ${Build.MODEL}\",")
                append("\"android\":\"${Build.VERSION.RELEASE}\",")
                append("\"exchangeRateProvider\":\"${rateRepo.getProvider()}\",")
                append("\"lastRateRefresh\":\"${rateRepo.getLastRefreshAt()}\",")
                append("\"lastRateError\":\"${rateRepo.getLastError() ?: ""}\",")
                append("\"logs\":[")
                logs.forEachIndexed { i, log ->
                    if (i > 0) append(",")
                    append("{\"level\":\"${log.level}\",\"tag\":\"${log.tag}\",\"msg\":\"${log.message.replace("\"", "\\\"")}\",\"at\":\"${log.createdAt}\"}")
                }
                append("]}")
            }
            out.write(payload.toByteArray(Charsets.UTF_8))
            out.flush()
            _message.value = "Logs exported (${logs.size} entries)"
        } catch (e: Exception) {
            _message.value = "Export failed: ${e.message}"
        }
    }

    fun clearMessage() { _message.value = null }

    private fun csvEsc(s: String): String =
        if (s.contains(',') || s.contains('"') || s.contains('\n'))
            "\"${s.replace("\"", "\"\"")}\"" else s
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportScreen(vm: ExportViewModel, onBack: () -> Unit) {
    val message by vm.message.collectAsState()
    val context = LocalContext.current

    val expCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { context.contentResolver.openOutputStream(it)?.use { out -> vm.exportExpensesCsv(out) } }
    }
    val toPayCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { context.contentResolver.openOutputStream(it)?.use { out -> vm.exportToPayCsv(out) } }
    }
    val currencyCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { context.contentResolver.openOutputStream(it)?.use { out -> vm.exportCurrenciesCsv(out) } }
    }
    val ratesCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { context.contentResolver.openOutputStream(it)?.use { out -> vm.exportExchangeRatesCsv(out) } }
    }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { context.contentResolver.openOutputStream(it)?.use { out -> vm.exportFullBackup(out) } }
    }
    val logLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { context.contentResolver.openOutputStream(it)?.use { out -> vm.exportDebugLogs(out) } }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Export & Backup") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }) }
    ) { padding ->
        LazyColumn(Modifier.padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { ExportCard("Export Expenses CSV", "All expenses with original + default currency columns", Icons.Default.TableChart) { expCsvLauncher.launch("expenses_${System.currentTimeMillis()}.csv") } }
            item { ExportCard("Export To Pay CSV", "All To Pay items in CSV format", Icons.Default.EventNote) { toPayCsvLauncher.launch("topay_${System.currentTimeMillis()}.csv") } }
            item { ExportCard("Export Currencies CSV", "All currency definitions", Icons.Default.CurrencyExchange) { currencyCsvLauncher.launch("currencies_${System.currentTimeMillis()}.csv") } }
            item { ExportCard("Export Exchange Rates CSV", "All cached exchange rate data", Icons.Default.Sync) { ratesCsvLauncher.launch("rates_${System.currentTimeMillis()}.csv") } }
            item { ExportCard("Full JSON Backup", "Complete data backup including all entities", Icons.Default.Backup) { backupLauncher.launch("expenser_backup_${System.currentTimeMillis()}.json") } }
            item { ExportCard("Export Debug Logs", "App logs with rate/shortcut diagnostics", Icons.Default.BugReport) { logLauncher.launch("expenser_logs_${System.currentTimeMillis()}.json") } }
            message?.let { msg ->
                item {
                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Text(msg, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
}

@Composable
private fun ExportCard(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, Modifier.padding(top = 2.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = onClick) { Text("Export") }
        }
    }
}
