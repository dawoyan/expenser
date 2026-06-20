package com.davoyans.expenser.ui.expenses

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.davoyans.expenser.domain.model.Category
import com.davoyans.expenser.domain.model.Expense
import com.davoyans.expenser.domain.model.Subcategory
import com.davoyans.expenser.util.AppConstants
import com.davoyans.expenser.util.MoneyFormatter
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DayEvenBg  = Color(0x08000000) // ~3% black
private val DayOddBg   = Color(0x00000000) // transparent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpensesScreen(
    vm: ExpensesViewModel,
    onEditExpense: (String) -> Unit,
    onClearSubcatReview: (String) -> Unit = { vm.clearSubcatReview(it) }
) {
    val state by vm.state.collectAsState()
    var showDatePicker by remember { mutableStateOf(false) }
    var showFilter by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("expenser_settings", android.content.Context.MODE_PRIVATE) }
    var showDataBanner by remember { mutableStateOf(!prefs.getBoolean("data_stays_banner_dismissed", false)) }

    val hasFilter = state.filter.categoryId != null || state.filter.subcategoryId != null || state.filter.sourceType != null

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconButton(onClick = { vm.prevMonth() }) {
                            Icon(Icons.Default.ChevronLeft, contentDescription = "Previous month")
                        }
                        val isCurrentMonth = state.yearMonth == java.time.YearMonth.now()
                        val headerText = if (isCurrentMonth)
                            java.time.LocalDate.now().format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH))
                        else
                            state.selectedDate.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))
                        Text(
                            text = headerText,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isCurrentMonth) MaterialTheme.colorScheme.onSurface else Color(0xFFE65100),
                            modifier = Modifier.weight(1f).clickable { showDatePicker = true },
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        IconButton(onClick = { vm.nextMonth() }) {
                            Icon(Icons.Default.ChevronRight, contentDescription = "Next month")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showFilter = true }) {
                        Icon(
                            if (hasFilter) Icons.Default.FilterAlt else Icons.Default.FilterAltOff,
                            contentDescription = "Filter",
                            tint = if (hasFilter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding)) {
            if (showDataBanner) {
                DataStaysBanner(onClose = {
                    showDataBanner = false
                    prefs.edit().putBoolean("data_stays_banner_dismissed", true).apply()
                })
            }
            SummaryHeader(state)
            SourceFilterRow(state.filter.sourceType, onSelect = { vm.setFilterSourceType(it) })
            if (state.expenses.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        if (hasFilter) "No expenses match the current filters" else "No expenses this month",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn {
                    val days = state.groupedByDay.entries.toList()
                    days.forEachIndexed { groupIndex, (date, expenses) ->
                        val isEven = (date.dayOfMonth % 2 == 0)
                        val bg = if (isEven) DayEvenBg else DayOddBg
                        item(key = date.toString()) {
                            DayHeader(date, expenses.sumOf { it.amountMinor }, expenses.firstOrNull()?.currency?.code ?: "AMD", Modifier.background(bg))
                        }
                        items(expenses, key = { it.id }) { expense ->
                            ExpenseRow(expense, bg = bg, onEdit = { onEditExpense(expense.id) }, onClearSubcatReview = { onClearSubcatReview(expense.id) })
                        }
                    }
                    item { Spacer(Modifier.height(80.dp)) }
                }
            }
        }
    }

    // ── Material date picker ──────────────────────────────────────────────────
    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = state.selectedDate
                .atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        val date = java.time.Instant.ofEpochMilli(millis)
                            .atZone(java.time.ZoneOffset.UTC).toLocalDate()
                        vm.selectDate(date)
                    }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } }
        ) {
            DatePicker(state = pickerState)
        }
    }

    // ── Filter bottom sheet ───────────────────────────────────────────────────
    if (showFilter) {
        FilterSheet(
            state = state,
            onSetCategory = { vm.setFilterCategory(it) },
            onSetSubcategory = { vm.setFilterSubcategory(it) },
            onPreloadSubcats = { vm.preloadFilterSubcats(it) },
            onClear = { vm.setFilterCategory(null) },
            onDismiss = { showFilter = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterSheet(
    state: ExpensesState,
    onSetCategory: (String?) -> Unit,
    onSetSubcategory: (String?) -> Unit,
    onPreloadSubcats: (String?) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    var tempCatId by remember { mutableStateOf(state.filter.categoryId) }
    var tempSubId by remember { mutableStateOf(state.filter.subcategoryId) }

    // When the sheet opens, preload subcats for the already-selected category
    LaunchedEffect(Unit) { onPreloadSubcats(tempCatId) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Filters", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            HorizontalDivider()

            FilterDropdown(
                label = "Category",
                selected = state.categories.find { it.id == tempCatId }?.name ?: "All",
                options = listOf(null to "All") + state.categories.map { it.id to it.name },
                onSelect = { id ->
                    tempCatId = id
                    tempSubId = null
                    onPreloadSubcats(id)
                }
            )

            if (tempCatId != null) {
                FilterDropdown(
                    label = "Subcategory",
                    selected = state.filterSubcategories.find { it.id == tempSubId }?.name ?: "All",
                    options = listOf(null to "All") + state.filterSubcategories.map { it.id to it.name },
                    onSelect = { tempSubId = it }
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { tempCatId = null; tempSubId = null; onClear(); onDismiss() },
                    modifier = Modifier.weight(1f)
                ) { Text("Clear") }
                Button(
                    onClick = {
                        onSetCategory(tempCatId)
                        onSetSubcategory(tempSubId)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Apply") }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterDropdown(
    label: String,
    selected: String,
    options: List<Pair<String?, String>>,
    onSelect: (String?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(),
            singleLine = true
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (id, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { onSelect(id); expanded = false })
            }
        }
    }
}

@Composable
private fun SourceFilterRow(selected: String?, onSelect: (String?) -> Unit) {
    val options = listOf(null to "All", "MANUAL" to "Manual", "IMPORT" to "Imported", "TO_PAY" to "To Pay", "AUTO_PAY" to "Auto Pay")
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (src, label) ->
            FilterChip(
                selected = selected == src,
                onClick = { onSelect(if (selected == src) null else src) },
                label = { Text(label, style = MaterialTheme.typography.labelSmall) }
            )
        }
    }
}

@Composable
private fun DataStaysBanner(onClose: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Row(
            Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Lock,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.secondary
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "Your data stays on this device — back it up regularly so you don't lose your expenses.",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Dismiss",
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f)
                )
            }
        }
    }
}

@Composable
private fun SummaryHeader(state: ExpensesState) {
    val hasFilter = state.filter.categoryId != null
    Surface(color = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (hasFilter) {
                val catName = state.categories.find { it.id == state.filter.categoryId }?.name
                Text(
                    "Filtered: ${catName ?: ""}${state.filter.subcategoryId?.let { " > ${state.filterSubcategories.find { s -> s.id == it }?.name}" } ?: ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                )
            }
            if (state.selectedCurrency != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Total ${state.selectedCurrency}", style = MaterialTheme.typography.labelLarge)
                    Text(MoneyFormatter.format(state.summary.totalMinor, state.selectedCurrency), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                }
            } else {
                if (state.summary.perCurrency.isEmpty()) {
                    Text("No expenses", style = MaterialTheme.typography.labelMedium)
                } else {
                    state.summary.perCurrency.forEach { (code, total) ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(code, style = MaterialTheme.typography.labelMedium)
                            Text(MoneyFormatter.format(total, code), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayHeader(date: LocalDate, total: Long, currency: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            date.format(DateTimeFormatter.ofPattern("d MMMM, EEE", Locale.ENGLISH)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        Text(MoneyFormatter.format(total, currency), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ExpenseRow(expense: Expense, bg: Color, onEdit: () -> Unit, onClearSubcatReview: () -> Unit = {}) {
    val isUnknown = expense.category?.id == AppConstants.UNKNOWN_CATEGORY_ID
    val catColor = expense.category?.color?.let {
        try { Color(android.graphics.Color.parseColor(it)) } catch (_: Exception) { null }
    }
    val infiniteTransition = rememberInfiniteTransition(label = "unknown_blink")
    val blinkAlpha by infiniteTransition.animateFloat(
        initialValue = 1f, targetValue = 0.15f,
        animationSpec = infiniteRepeatable(tween(600, easing = LinearEasing), RepeatMode.Reverse),
        label = "blink"
    )
    ListItem(
        modifier = Modifier.background(bg).clickable { onEdit() },
        leadingContent = {
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                if (isUnknown) {
                    Text("❓", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.graphicsLayer(alpha = blinkAlpha))
                } else {
                    val icon = expense.subcategory?.icon ?: expense.category?.icon
                    if (icon != null) {
                        Text(icon, style = MaterialTheme.typography.bodyLarge)
                    } else {
                        Box(Modifier.size(14.dp).background(catColor ?: MaterialTheme.colorScheme.outlineVariant, CircleShape))
                    }
                }
            }
        },
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (expense.needsSubcatReview) {
                    Text(
                        "!",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.clickable { onClearSubcatReview() }
                    )
                }
                Text(
                    if (isUnknown) "Review needed" else (expense.category?.name ?: "—"),
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isUnknown) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
                expense.place?.let {
                    Text("· ${it.name}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        supportingContent = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                expense.subcategory?.let { Text(it.name, style = MaterialTheme.typography.bodySmall) }
                expense.moneySource?.let {
                    Text(it.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!expense.note.isNullOrBlank()) {
                    Icon(Icons.Default.StickyNote2, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    MoneyFormatter.format(expense.amountMinor, expense.currency),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        expense.currency.code,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (expense.sourceType == "IMPORT") {
                        Icon(
                            Icons.Default.CloudDownload, contentDescription = "Imported",
                            Modifier.size(12.dp),
                            tint = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.8f)
                        )
                    }
                }
            }
        }
    )
    HorizontalDivider(Modifier.padding(start = 44.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
}
