package com.davoyans.expenser.ui.topay

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.davoyans.expenser.domain.model.*
import com.davoyans.expenser.domain.usecase.ExpenseInput
import com.davoyans.expenser.domain.usecase.ToPayInput
import com.davoyans.expenser.util.MoneyFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToPayScreen(
    vm: ToPayViewModel,
    categoryRepo: com.davoyans.expenser.data.repository.CategoryRepository,
    placeRepo: com.davoyans.expenser.data.repository.PlaceRepository,
    moneySourceRepo: com.davoyans.expenser.data.repository.MoneySourceRepository,
    onAutoPayTab: @Composable () -> Unit = {}
) {
    val state by vm.state.collectAsState()
    var showAdd by remember { mutableStateOf(false) }
    var editItem by remember { mutableStateOf<ToPay?>(null) }
    var markPaidItem by remember { mutableStateOf<ToPay?>(null) }

    var mainTabIndex by remember { mutableStateOf(0) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("To Pay") }) },
        floatingActionButton = {
            if (mainTabIndex == 0 && state.tab == ToPayTab.PENDING) {
                FloatingActionButton(onClick = { showAdd = true }) { Icon(Icons.Default.Add, null) }
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding)) {
            TabRow(selectedTabIndex = mainTabIndex) {
                Tab(selected = mainTabIndex == 0, onClick = { mainTabIndex = 0 }, text = { Text("To Pay") })
                Tab(selected = mainTabIndex == 1, onClick = { mainTabIndex = 1 }, text = { Text("Auto Pay") })
            }

            if (mainTabIndex == 1) {
                onAutoPayTab()
                return@Column
            }

            TabRow(selectedTabIndex = state.tab.ordinal) {
                ToPayTab.entries.forEach { tab ->
                    Tab(
                        selected = state.tab == tab,
                        onClick = { vm.setTab(tab) },
                        text = {
                            val count = when (tab) {
                                ToPayTab.PENDING -> state.overdue.size + state.dueToday.size + state.upcoming.size
                                ToPayTab.DONE -> state.done.size
                                ToPayTab.CANCELLED -> state.cancelled.size
                            }
                            Text(tab.name.lowercase().replaceFirstChar { it.uppercase() } + if (count > 0) " ($count)" else "")
                        }
                    )
                }
            }

            when (state.tab) {
                ToPayTab.PENDING -> PendingList(state, onMarkPaid = { markPaidItem = it }, onEdit = { editItem = it }, onCancel = { vm.cancel(it) }, onDelete = { vm.delete(it) })
                ToPayTab.DONE -> SimpleList(state.done, "No paid items yet")
                ToPayTab.CANCELLED -> SimpleList(state.cancelled, "No cancelled items")
            }
        }
    }

    if (showAdd) {
        ToPayEditDialog(
            initial = null,
            categories = state.categories,
            allPlaces = state.places,
            moneySources = state.moneySources,
            onConfirm = { vm.createToPay(it); showAdd = false },
            onDismiss = { showAdd = false }
        )
    }

    editItem?.let { item ->
        ToPayEditDialog(
            initial = item,
            categories = state.categories,
            allPlaces = state.places,
            moneySources = state.moneySources,
            onConfirm = { vm.updateToPay(item.id, it); editItem = null },
            onDismiss = { editItem = null }
        )
    }

    markPaidItem?.let { item ->
        MarkPaidDialog(
            item = item,
            moneySources = state.moneySources,
            onConfirm = { expInput -> vm.markPaid(item.id, expInput); markPaidItem = null },
            onDismiss = { markPaidItem = null }
        )
    }
}

@Composable
private fun PendingList(
    state: ToPayState,
    onMarkPaid: (ToPay) -> Unit,
    onEdit: (ToPay) -> Unit,
    onCancel: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    if (state.overdue.isEmpty() && state.dueToday.isEmpty() && state.upcoming.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.CheckCircle, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("No upcoming payments", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }
    LazyColumn {
        if (state.overdue.isNotEmpty()) {
            item { SectionLabel("Overdue (${state.overdue.size})", MaterialTheme.colorScheme.error) }
            items(state.overdue, key = { it.id }) { item ->
                ToPayRow(item, onMarkPaid, onEdit, onCancel, onDelete, isOverdue = true)
            }
        }
        if (state.dueToday.isNotEmpty()) {
            item { SectionLabel("Due Today (${state.dueToday.size})", MaterialTheme.colorScheme.tertiary) }
            items(state.dueToday, key = { it.id }) { item ->
                ToPayRow(item, onMarkPaid, onEdit, onCancel, onDelete, isOverdue = false, isDueToday = true)
            }
        }
        if (state.upcoming.isNotEmpty()) {
            item { SectionLabel("Upcoming") }
            items(state.upcoming, key = { it.id }) { item ->
                ToPayRow(item, onMarkPaid, onEdit, onCancel, onDelete, isOverdue = false)
            }
        }
        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
private fun SimpleList(items: List<ToPay>, emptyText: String) {
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(emptyText, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn {
        items(items, key = { it.id }) { item ->
            Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(item.title, fontWeight = FontWeight.SemiBold)
                        Text(MoneyFormatter.format(item.amountMinor, item.currency), fontWeight = FontWeight.Bold)
                    }
                    Text("Due: ${item.dueDate.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))}", style = MaterialTheme.typography.bodySmall)
                    item.category?.let { Text(it.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
private fun SectionLabel(text: String, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary) {
    Text(text, Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun ToPayRow(
    item: ToPay,
    onMarkPaid: (ToPay) -> Unit,
    onEdit: (ToPay) -> Unit,
    onCancel: (String) -> Unit,
    onDelete: (String) -> Unit,
    isOverdue: Boolean,
    isDueToday: Boolean = false
) {
    var showConfirmDelete by remember { mutableStateOf(false) }
    var showConfirmCancel by remember { mutableStateOf(false) }

    val containerColor = when {
        isOverdue -> MaterialTheme.colorScheme.errorContainer
        isDueToday -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(item.title, fontWeight = FontWeight.SemiBold)
                        if (item.recurrenceType != RecurrenceType.NONE) {
                            AssistChip(
                                onClick = {},
                                label = { Text(item.recurrenceType.name.lowercase().take(3), style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.height(20.dp)
                            )
                        }
                    }
                    item.category?.let { Text(it.name + (item.place?.let { p -> " · ${p.name}" } ?: ""), style = MaterialTheme.typography.bodySmall) }
                    Text("Due: ${item.dueDate.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))}", style = MaterialTheme.typography.bodySmall)
                }
                Text(MoneyFormatter.format(item.amountMinor, item.currency), fontWeight = FontWeight.Bold)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { onMarkPaid(item) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Icon(Icons.Default.CheckCircle, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Mark Paid")
                }
                IconButton(onClick = { onEdit(item) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Default.Edit, null, Modifier.size(18.dp)) }
                IconButton(onClick = { showConfirmCancel = true }, modifier = Modifier.size(36.dp)) { Icon(Icons.Default.Close, null, Modifier.size(18.dp)) }
                IconButton(onClick = { showConfirmDelete = true }, modifier = Modifier.size(36.dp)) { Icon(Icons.Default.Delete, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error) }
            }
        }
    }

    if (showConfirmDelete) {
        AlertDialog(onDismissRequest = { showConfirmDelete = false },
            title = { Text("Delete?") },
            text = { Text("This cannot be undone.") },
            confirmButton = { TextButton(onClick = { onDelete(item.id); showConfirmDelete = false }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { showConfirmDelete = false }) { Text("Cancel") } })
    }
    if (showConfirmCancel) {
        AlertDialog(onDismissRequest = { showConfirmCancel = false },
            title = { Text("Cancel payment?") },
            confirmButton = { TextButton(onClick = { onCancel(item.id); showConfirmCancel = false }) { Text("Cancel Payment") } },
            dismissButton = { TextButton(onClick = { showConfirmCancel = false }) { Text("Keep") } })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToPayEditDialog(
    initial: ToPay?,
    categories: List<Category>,
    allPlaces: List<Place>,
    moneySources: List<MoneySource>,
    onConfirm: (ToPayInput) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var amount by remember { mutableStateOf(if (initial != null) MoneyFormatter.toDisplayInput(initial.amountMinor, initial.currency) else "") }
    var currency by remember { mutableStateOf(initial?.currency ?: CurrencyCode.AMD) }
    var selectedCat by remember { mutableStateOf(initial?.category) }
    var selectedPlace by remember { mutableStateOf(initial?.place) }
    var selectedSource by remember { mutableStateOf(initial?.moneySource) }
    var dueDate by remember { mutableStateOf(initial?.dueDate ?: LocalDate.now().plusDays(7)) }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var reminderEnabled by remember { mutableStateOf(initial?.reminderEnabled ?: false) }
    var recurrenceType by remember { mutableStateOf(initial?.recurrenceType ?: RecurrenceType.NONE) }
    var recurrenceDayOfMonth by remember { mutableStateOf(initial?.recurrenceDayOfMonth?.toString() ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }

    val filteredPlaces = if (selectedCat != null) allPlaces.filter { it.isActive } else emptyList()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add To Pay" else "Edit To Pay") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                    SimpleDropdown("Currency", currency.code, CurrencyCode.all, { it.code }, modifier = Modifier.width(120.dp)) { currency = it }
                }

                // Due Date
                Box(Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = dueDate.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Due Date *") },
                        trailingIcon = { Icon(Icons.Default.CalendarToday, null) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Box(Modifier.matchParentSize().clickable { showDatePicker = true })
                }

                // Category
                SimpleDropdownNullable("Category", selectedCat?.name ?: "", categories.filter { it.isActive }, { it.name }) { selectedCat = it; selectedPlace = null }

                // Place (filtered by category)
                if (selectedCat != null && filteredPlaces.isNotEmpty()) {
                    SimpleDropdownNullable("Place (optional)", selectedPlace?.name ?: "", filteredPlaces, { it.name }) { selectedPlace = it }
                }

                // Money source
                SimpleDropdownNullable("Money Source", selectedSource?.name ?: "", moneySources, { it.name }) { selectedSource = it }

                // Recurrence
                SimpleDropdown("Recurrence", recurrenceType.name.lowercase().replaceFirstChar { it.uppercase() }, RecurrenceType.entries.toList(), {
                    it.name.lowercase().replaceFirstChar { c -> c.uppercase() }
                }) { recurrenceType = it }

                if (recurrenceType == RecurrenceType.MONTHLY || recurrenceType == RecurrenceType.EXACT_DAY_OF_MONTH) {
                    OutlinedTextField(value = recurrenceDayOfMonth, onValueChange = { recurrenceDayOfMonth = it }, label = { Text("Day of month (1-31)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                }

                // Reminder
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = reminderEnabled, onCheckedChange = { reminderEnabled = it })
                    Text("Remind me on due date")
                }

                // Note
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note (optional)") }, modifier = Modifier.fillMaxWidth(), maxLines = 2)

                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (title.isBlank()) { error = "Title is required"; return@TextButton }
                val amtMinor = if (amount.isBlank()) 0L else MoneyFormatter.parseInput(amount, currency) ?: run { error = "Invalid amount"; return@TextButton }
                val dayOfMonth = recurrenceDayOfMonth.toIntOrNull()
                onConfirm(ToPayInput(
                    title = title.trim(),
                    amountMinor = amtMinor,
                    currencyCode = currency.code,
                    categoryId = selectedCat?.id,
                    placeId = selectedPlace?.id,
                    subcategoryId = null,
                    plannedMoneySourceId = selectedSource?.id,
                    dueDate = dueDate,
                    note = note.takeIf { it.isNotBlank() },
                    reminderEnabled = reminderEnabled,
                    reminderHour = 9,
                    recurrenceType = recurrenceType.name,
                    recurrenceDayOfMonth = dayOfMonth
                ))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = dueDate.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { ms ->
                        dueDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
                    }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } }
        ) { DatePicker(datePickerState) }
    }
}

@Composable
private fun MarkPaidDialog(
    item: ToPay,
    moneySources: List<MoneySource>,
    onConfirm: (ExpenseInput) -> Unit,
    onDismiss: () -> Unit
) {
    var amount by remember { mutableStateOf(MoneyFormatter.toDisplayInput(item.amountMinor, item.currency)) }
    var selectedSource by remember { mutableStateOf(item.moneySource ?: moneySources.firstOrNull()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mark as Paid") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(item.title, fontWeight = FontWeight.SemiBold)
                if (item.recurrenceType != RecurrenceType.NONE) {
                    Text("Recurring: ${item.recurrenceType.name.lowercase()} — next occurrence will be created", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                SimpleDropdownNullable("Money source", selectedSource?.name ?: "", moneySources, { it.name }) { selectedSource = it }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val amtMinor = MoneyFormatter.parseInput(amount, item.currency) ?: return@TextButton
                val src = selectedSource ?: moneySources.firstOrNull() ?: return@TextButton
                onConfirm(ExpenseInput(amtMinor, item.currency.code, item.category?.id ?: "", item.place?.id, item.subcategory?.id, src.id, item.note, Instant.now()))
            }) { Text("Confirm & Pay") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> SimpleDropdown(label: String, value: String, options: List<T>, optionLabel: (T) -> String, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    var exp by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = exp, onExpandedChange = { exp = it }, modifier = modifier) {
        OutlinedTextField(value = value, onValueChange = {}, readOnly = true, label = { Text(label) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(exp) }, modifier = Modifier.fillMaxWidth().menuAnchor())
        ExposedDropdownMenu(expanded = exp, onDismissRequest = { exp = false }) {
            options.forEach { opt -> DropdownMenuItem(text = { Text(optionLabel(opt)) }, onClick = { onSelect(opt); exp = false }) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> SimpleDropdownNullable(label: String, value: String, options: List<T>, optionLabel: (T) -> String, onSelect: (T?) -> Unit) {
    var exp by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = exp, onExpandedChange = { exp = it }) {
        OutlinedTextField(value = value, onValueChange = {}, readOnly = true, label = { Text(label) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(exp) }, modifier = Modifier.fillMaxWidth().menuAnchor())
        ExposedDropdownMenu(expanded = exp, onDismissRequest = { exp = false }) {
            DropdownMenuItem(text = { Text("— None —", color = MaterialTheme.colorScheme.onSurfaceVariant) }, onClick = { onSelect(null); exp = false })
            options.forEach { opt -> DropdownMenuItem(text = { Text(optionLabel(opt)) }, onClick = { onSelect(opt); exp = false }) }
        }
    }
}
