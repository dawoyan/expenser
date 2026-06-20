package com.davoyans.expenser.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.entity.ExpenseEntity
import com.davoyans.expenser.data.repository.CategoryRepository
import com.davoyans.expenser.data.repository.ExpenseRepository
import com.davoyans.expenser.data.repository.LogRepository
import com.davoyans.expenser.data.repository.MoneySourceRepository
import com.davoyans.expenser.data.repository.PlaceRepository
import com.davoyans.expenser.data.repository.SubcategoryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val DUPLICATE_WINDOW_MS = 10 * 60 * 1000L
private val duplicateTimeFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH)

data class DuplicateExpenseItemUi(
    val id: String,
    val createdAt: Instant,
    val expenseDateTime: Instant,
    val note: String?,
    val isKept: Boolean
)

data class DuplicateExpenseGroupUi(
    val groupId: String,
    val title: String,
    val amountText: String,
    val moneySourceName: String,
    val categoryLabel: String,
    val noteLabel: String?,
    val duplicatesCount: Int,
    val keepExpenseId: String,
    val deleteExpenseIds: List<String>,
    val items: List<DuplicateExpenseItemUi>,
    val reviewExpanded: Boolean = false
)

data class DuplicateExpenseCleanupState(
    val groups: List<DuplicateExpenseGroupUi> = emptyList(),
    val isScanning: Boolean = false,
    val isApplying: Boolean = false,
    val message: String? = null
)

class DuplicateExpenseCleanupViewModel(
    private val expenseRepo: ExpenseRepository,
    private val categoryRepo: CategoryRepository,
    private val subcategoryRepo: SubcategoryRepository,
    private val placeRepo: PlaceRepository,
    private val moneySourceRepo: MoneySourceRepository,
    private val logRepo: LogRepository
) : ViewModel() {

    private val _state = MutableStateFlow(DuplicateExpenseCleanupState())
    val state: StateFlow<DuplicateExpenseCleanupState> = _state.asStateFlow()

    init {
        scan()
    }

    fun scan() = viewModelScope.launch {
        _state.update { it.copy(isScanning = true, message = null) }
        val groups = buildDuplicateGroups()
        groups.forEach { group ->
            logRepo.info(
                "expense_cleanup",
                "duplicate_cleanup_group_found groupId=${group.groupId} duplicates=${group.duplicatesCount}"
            )
        }
        _state.update { it.copy(groups = groups, isScanning = false) }
    }

    fun toggleReview(groupIndex: Int) {
        val groups = _state.value.groups.toMutableList()
        val group = groups.getOrNull(groupIndex) ?: return
        groups[groupIndex] = group.copy(reviewExpanded = !group.reviewExpanded)
        _state.update { it.copy(groups = groups) }
    }

    fun ignoreGroup(groupIndex: Int) {
        val groups = _state.value.groups.toMutableList()
        if (groupIndex !in groups.indices) return
        groups.removeAt(groupIndex)
        _state.update { it.copy(groups = groups) }
    }

    fun applyCleanup(groupIndex: Int) = viewModelScope.launch {
        val group = _state.value.groups.getOrNull(groupIndex) ?: return@launch
        _state.update { it.copy(isApplying = true) }
        group.deleteExpenseIds.forEach { expenseRepo.softDelete(it) }
        logRepo.info(
            "expense_cleanup",
            "duplicate_cleanup_applied keepId=${group.keepExpenseId} deleted=${group.deleteExpenseIds.size}"
        )
        val groups = _state.value.groups.toMutableList().also { it.removeAt(groupIndex) }
        _state.update {
            it.copy(
                groups = groups,
                isApplying = false,
                message = "Kept 1 expense and removed ${group.deleteExpenseIds.size} duplicates."
            )
        }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }

    private suspend fun buildDuplicateGroups(): List<DuplicateExpenseGroupUi> {
        val expenses = expenseRepo.getAllOnce().filter { !it.isDeleted }
        val categories = categoryRepo.getAllOnce().associateBy { it.id }
        val subcategories = subcategoryRepo.getAllOnce().associateBy { it.id }
        val places = placeRepo.getAllOnce().associateBy { it.id }
        val moneySources = moneySourceRepo.getAllOnce().associateBy { it.id }

        data class DuplicateKey(
            val amountMinor: Long,
            val currencyCode: String,
            val moneySourceId: String,
            val categoryId: String,
            val subcategoryId: String?,
            val placeId: String?,
            val note: String
        )

        return expenses
            .groupBy {
                DuplicateKey(
                    amountMinor = it.amountMinor,
                    currencyCode = it.currencyCode,
                    moneySourceId = it.moneySourceId,
                    categoryId = it.categoryId,
                    subcategoryId = it.subcategoryId,
                    placeId = it.placeId,
                    note = normalizeNote(it.note)
                )
            }
            .values
            .flatMap { clusterNearby(it) }
            .filter { it.size > 1 }
            .sortedByDescending { it.size }
            .map { cluster ->
                val kept = cluster.minByOrNull { it.createdAt } ?: cluster.first()
                val first = cluster.first()
                val categoryName = categories[first.categoryId]?.name ?: "Unknown category"
                val subcategoryName = first.subcategoryId?.let { subcategories[it]?.name }
                val placeName = first.placeId?.let { places[it]?.name } ?: "No place"
                val moneySourceName = moneySources[first.moneySourceId]?.name ?: "Unknown source"
                val noteLabel = first.note?.trim()?.takeIf { it.isNotEmpty() }
                val items = cluster.sortedBy { it.createdAt }.map { expense ->
                    DuplicateExpenseItemUi(
                        id = expense.id,
                        createdAt = expense.createdAt,
                        expenseDateTime = expense.expenseDateTime,
                        note = expense.note,
                        isKept = expense.id == kept.id
                    )
                }
                DuplicateExpenseGroupUi(
                    groupId = kept.id,
                    title = placeName,
                    amountText = formatAmount(first.amountMinor, first.currencyCode),
                    moneySourceName = moneySourceName,
                    categoryLabel = listOfNotNull(categoryName, subcategoryName).joinToString(" / "),
                    noteLabel = noteLabel,
                    duplicatesCount = cluster.size,
                    keepExpenseId = kept.id,
                    deleteExpenseIds = cluster.filter { it.id != kept.id }.map { it.id },
                    items = items
                )
            }
    }

    private fun clusterNearby(expenses: List<ExpenseEntity>): List<List<ExpenseEntity>> {
        if (expenses.size < 2) return emptyList()
        val sorted = expenses.sortedBy { it.createdAt }
        val clusters = mutableListOf<List<ExpenseEntity>>()
        var current = mutableListOf(sorted.first())
        for (next in sorted.drop(1)) {
            val previous = current.last()
            val delta = next.createdAt.toEpochMilli() - previous.createdAt.toEpochMilli()
            if (delta <= DUPLICATE_WINDOW_MS) {
                current.add(next)
            } else {
                if (current.size > 1) clusters.add(current.toList())
                current = mutableListOf(next)
            }
        }
        if (current.size > 1) clusters.add(current.toList())
        return clusters
    }

    private fun normalizeNote(note: String?): String =
        note?.trim()?.lowercase(Locale.ROOT).orEmpty()

    private fun formatAmount(amountMinor: Long, currencyCode: String): String {
        val factor = if (currencyCode.uppercase(Locale.ROOT) == "AMD") 1 else 100
        return if (factor == 1) {
            "$amountMinor $currencyCode"
        } else {
            val major = amountMinor.toDouble() / factor
            String.format(Locale.ENGLISH, "%.2f %s", major, currencyCode)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicateExpenseCleanupScreen(
    vm: DuplicateExpenseCleanupViewModel,
    onBack: () -> Unit
) {
    val state by vm.state.collectAsState()
    var confirmIndex by remember { mutableStateOf<Int?>(null) }

    state.message?.let { message ->
        LaunchedEffect(message) {
            kotlinx.coroutines.delay(4000)
            vm.clearMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Find Duplicate Expenses") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = vm::scan, enabled = !state.isScanning && !state.isApplying) {
                        Icon(Icons.Default.Refresh, contentDescription = "Rescan")
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding)) {
            state.message?.let { message ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
                ) {
                    Text(message, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                }
            }

            when {
                state.isScanning -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator()
                            Text("Scanning for duplicate expenses…")
                        }
                    }
                }

                state.groups.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            modifier = Modifier.padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text("No duplicate groups found.", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Nothing matched the launcher-save duplicate pattern.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                else -> {
                    LazyColumn {
                        itemsIndexed(state.groups) { index, group ->
                            DuplicateExpenseGroupCard(
                                group = group,
                                isApplying = state.isApplying,
                                onReview = { vm.toggleReview(index) },
                                onIgnore = { vm.ignoreGroup(index) },
                                onApply = { confirmIndex = index }
                            )
                        }
                        item { Spacer(Modifier.height(80.dp)) }
                    }
                }
            }
        }
    }

    confirmIndex?.let { index ->
        val group = state.groups.getOrNull(index) ?: run {
            confirmIndex = null
            return@let
        }
        AlertDialog(
            onDismissRequest = { confirmIndex = null },
            title = { Text("Delete ${group.deleteExpenseIds.size} duplicates?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("This keeps the earliest expense and soft-deletes the rest.")
                    Text(group.title, fontWeight = FontWeight.SemiBold)
                    Text(group.amountText, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Source: ${group.moneySourceName}", style = MaterialTheme.typography.bodySmall)
                    Text("Category: ${group.categoryLabel}", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.applyCleanup(index)
                    confirmIndex = null
                }) { Text("Delete duplicates", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmIndex = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DuplicateExpenseGroupCard(
    group: DuplicateExpenseGroupUi,
    isApplying: Boolean,
    onReview: () -> Unit,
    onIgnore: () -> Unit,
    onApply: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(group.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(group.amountText, style = MaterialTheme.typography.bodyMedium)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(
                        Icons.Default.DeleteSweep,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.error
                    )
                    Text("Duplicates: ${group.duplicatesCount}", style = MaterialTheme.typography.labelMedium)
                }
            }

            Text("Source: ${group.moneySourceName}", style = MaterialTheme.typography.bodySmall)
            Text("Category: ${group.categoryLabel}", style = MaterialTheme.typography.bodySmall)
            group.noteLabel?.let {
                Text("Note: $it", style = MaterialTheme.typography.bodySmall)
            }

            if (group.reviewExpanded) {
                group.items.forEach { item ->
                    DuplicateExpenseRow(item)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onApply,
                    modifier = Modifier.weight(1f),
                    enabled = !isApplying
                ) {
                    Text("Keep one and delete duplicates")
                }
                OutlinedButton(
                    onClick = onReview,
                    modifier = Modifier.weight(1f),
                    enabled = !isApplying
                ) {
                    Icon(
                        if (group.reviewExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.size(4.dp))
                    Text(if (group.reviewExpanded) "Hide review" else "Review")
                }
            }

            TextButton(onClick = onIgnore, enabled = !isApplying, modifier = Modifier.align(Alignment.End)) {
                Text("Ignore")
            }
        }
    }
}

@Composable
private fun DuplicateExpenseRow(item: DuplicateExpenseItemUi) {
    val zoneId = remember { ZoneId.systemDefault() }
    val createdAt = remember(item.createdAt, zoneId) { duplicateTimeFormatter.format(item.createdAt.atZone(zoneId)) }
    val expenseTime = remember(item.expenseDateTime, zoneId) { duplicateTimeFormatter.format(item.expenseDateTime.atZone(zoneId)) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (item.isKept) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (item.isKept) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text("Keep", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                } else {
                    Icon(
                        Icons.Default.Schedule,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("Delete", fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text("Created: $createdAt", style = MaterialTheme.typography.bodySmall)
            Text("Expense time: $expenseTime", style = MaterialTheme.typography.bodySmall)
            item.note?.takeIf { it.isNotBlank() }?.let {
                Text("Note: $it", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
