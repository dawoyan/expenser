package com.davoyans.expenser.ui.addexpense

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.davoyans.expenser.data.entity.CurrencyEntity
import com.davoyans.expenser.domain.model.*
import com.davoyans.expenser.location.NearestPlaceResult
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val FinancialGreen = Color(0xFF2E7D32)
private val FinancialGreenLight = Color(0xFF66BB6A)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddExpenseScreen(
    vm: AddExpenseViewModel,
    editId: String? = null,
    prefillCategoryId: String? = null,
    onBack: () -> Unit
) {
    val state by vm.state.collectAsState()
    val focusRequester = remember { FocusRequester() }
    val context = LocalContext.current

    // Auto-advance triggers (counter: each increment opens the next picker)
    var catOpenTrigger by remember { mutableStateOf(0) }
    var autoOpenSubcatAfterLoad by remember { mutableStateOf(false) }
    var subcatOpenTrigger by remember { mutableStateOf(0) }
    var autoOpenPlaceAfterLoad by remember { mutableStateOf(false) }
    var placeOpenTrigger by remember { mutableStateOf(0) }
    var showAddPlace by remember { mutableStateOf(false) }

    // When subcategories finish loading after category pick, open subcat picker (or fall through to place)
    LaunchedEffect(state.subcategories) {
        if (autoOpenSubcatAfterLoad) {
            when {
                state.subcategories.isNotEmpty() -> { subcatOpenTrigger++; autoOpenSubcatAfterLoad = false }
                state.places.isNotEmpty() -> { placeOpenTrigger++; autoOpenSubcatAfterLoad = false }
            }
        }
    }
    // When places finish loading, open place picker if requested
    LaunchedEffect(state.places) {
        if (autoOpenPlaceAfterLoad && state.places.isNotEmpty()) {
            placeOpenTrigger++
            autoOpenPlaceAfterLoad = false
        }
    }

    val locationPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { perms ->
        if (perms[Manifest.permission.ACCESS_FINE_LOCATION] == true || perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            vm.tryNearestPlace(context)
        }
    }

    LaunchedEffect(editId) { if (editId != null) vm.loadForEdit(editId) }
    LaunchedEffect(prefillCategoryId) { if (prefillCategoryId != null) vm.loadForShortcut(prefillCategoryId) }
    LaunchedEffect(state.saved) { if (state.saved) onBack() }
    LaunchedEffect(Unit) {
        if (editId == null) {
            focusRequester.requestFocus()
            locationPermLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    val canSave = state.amountText.isNotBlank() && state.selectedCategory != null &&
            state.selectedMoneySource != null
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (state.isEditing) "Edit Expense" else "Add Expense") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } },
                actions = {
                    if (state.isEditing) {
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    CurrencySelector(
                        selected = state.currency,
                        options = state.activeCurrencies,
                        onSelect = { vm.setCurrency(it) }
                    )
                    IconButton(onClick = { vm.save() }, enabled = canSave) {
                        Icon(
                            Icons.Default.Check, contentDescription = "Save",
                            tint = if (canSave) FinancialGreen else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Nearest place suggestions
            if (state.nearestSuggestions.isNotEmpty()) {
                NearestPlaceSuggestions(
                    suggestions = state.nearestSuggestions,
                    categories = state.categories,
                    places = state.places + state.nearestSuggestions.map { s -> state.places.find { it.id == s.placeId } }.filterNotNull(),
                    onApply = { vm.applyNearestSuggestion(it) },
                    onDismiss = { vm.dismissNearestSuggestions() }
                )
            }

            // === Amount — prominent financial field ===
            val amountFilled = state.amountText.isNotBlank()
            val amountError = state.error?.contains("amount", ignoreCase = true) == true
            val amountBorderColor = when {
                amountError -> MaterialTheme.colorScheme.error
                amountFilled -> FinancialGreen
                else -> MaterialTheme.colorScheme.outline
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(2.dp, amountBorderColor),
                color = if (amountFilled) FinancialGreen.copy(alpha = 0.06f) else MaterialTheme.colorScheme.surface
            ) {
                OutlinedTextField(
                    value = state.amountText,
                    onValueChange = { vm.setAmount(it) },
                    label = { Text("Amount *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    textStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    trailingIcon = {
                        Text(
                            state.currency?.symbol ?: state.currency?.code ?: "֏",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.padding(end = 14.dp),
                            color = if (amountFilled) FinancialGreen else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    isError = amountError,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color.Transparent,
                        unfocusedBorderColor = Color.Transparent,
                        errorBorderColor = Color.Transparent
                    )
                )
            }

            // Exchange rate info
            val defaultCur = state.defaultCurrency
            val curCur = state.currency
            if (defaultCur != null && curCur != null && curCur.code != defaultCur.code) {
                val rate = state.currentRate
                val equiv = state.defaultEquivalent
                if (rate != null && equiv != null && equiv > 0) {
                    val rateColor = when {
                        rate.previousRate != null && rate.rate > rate.previousRate -> Color(0xFFE53935)
                        rate.previousRate != null && rate.rate < rate.previousRate -> FinancialGreenLight
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(
                        Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("≈ $equiv ${defaultCur.code}", style = MaterialTheme.typography.bodyMedium, color = rateColor, fontWeight = FontWeight.SemiBold)
                            Text("1 ${curCur.code} = ${"%.4f".format(rate.rate)} ${defaultCur.code}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else if (rate == null) {
                    Text(
                        "No rate available. Set manual rate in Settings → Exchange Rates.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // === Pickers card — compact financial rows ===
            Card(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.25f))
            ) {
                CompactPicker(
                    label = "Money source *",
                    value = state.selectedMoneySource?.let { "${it.name}${if (it.last4 != null) " ···${it.last4}" else ""}" } ?: "",
                    options = state.moneySources,
                    optionLabel = { "${it.name}${if (it.last4 != null) " ···${it.last4}" else ""}" },
                    onSelect = { vm.selectMoneySource(it); catOpenTrigger++ },
                    isError = state.error?.contains("money", ignoreCase = true) == true
                )
                HorizontalDivider(Modifier.padding(start = 16.dp))
                CategoryTagPicker(
                    label = "Category *",
                    selected = state.selectedCategory,
                    options = state.categories,
                    onSelect = { vm.selectCategory(it); autoOpenSubcatAfterLoad = true },
                    isError = state.error?.contains("category", ignoreCase = true) == true,
                    openTrigger = catOpenTrigger
                )
                if (state.subcategories.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    CompactPicker(
                        label = "Subcategory",
                        value = state.selectedSubcategory?.let { "${it.icon?.let { i -> "$i " } ?: ""}${it.name}" } ?: "",
                        options = state.subcategories,
                        optionLabel = { "${it.icon?.let { i -> "$i " } ?: ""}${it.name}" },
                        onSelect = { vm.selectSubcategory(it); if (state.places.isNotEmpty()) placeOpenTrigger++ else autoOpenPlaceAfterLoad = true },
                        allowClear = state.selectedSubcategory != null,
                        onClear = { vm.selectSubcategory(null) },
                        openTrigger = subcatOpenTrigger
                    )
                }
                if (state.selectedCategory != null) {
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    CompactPickerWithAdd(
                        label = "Place (optional)",
                        value = state.selectedPlace?.name ?: "",
                        options = state.places,
                        optionLabel = { it.name },
                        onSelect = { vm.selectPlace(it) },
                        onAdd = { showAddPlace = true },
                        isError = false,
                        openTrigger = placeOpenTrigger
                    )
                }
            }

            // === Note (above date/time) ===
            OutlinedTextField(
                value = state.note,
                onValueChange = { vm.setNote(it) },
                label = { Text("Note (optional)") },
                modifier = Modifier.fillMaxWidth(),
                maxLines = 3,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { vm.save() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.25f),
                    unfocusedContainerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.15f)
                )
            )

            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            // === Date + Time + Save (inline, secondary) ===
            DateTimeField(
                dateTime = state.expenseDateTime,
                onChanged = { vm.setDateTime(it) },
                trailing = {
                    Button(
                        onClick = { vm.save() },
                        modifier = Modifier.height(56.dp),
                        enabled = canSave,
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Text(if (state.isEditing) "Upd" else "Save", style = MaterialTheme.typography.labelLarge)
                    }
                }
            )

            Spacer(Modifier.height(40.dp))
        }
    }

    if (showAddPlace) {
        AddItemDialog(
            title = "Add Place",
            hint = "Place name",
            onConfirm = { name ->
                vm.quickAddPlace(state.selectedCategory!!.id, name)
                showAddPlace = false
            },
            onDismiss = { showAddPlace = false }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete expense?") },
            text = { Text("This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    vm.deleteExpense { onBack() }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun CategoryTagPicker(
    label: String,
    selected: Category?,
    options: List<Category>,
    onSelect: (Category) -> Unit,
    isError: Boolean = false,
    openTrigger: Int = 0
) {
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(openTrigger) { if (openTrigger > 0) expanded = true }

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clickable { expanded = !expanded }
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (selected != null) {
                    val prefix = selected.icon?.let { "$it " } ?: ""
                    Text("$prefix${selected.name}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
            }
            Icon(
                if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (expanded) {
            FlowRow(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                options.forEach { cat ->
                    val isSelected = cat.id == selected?.id
                    val catColor = cat.color?.let {
                        runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull()
                    }
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSelect(cat); expanded = false },
                        label = { Text(cat.name, style = MaterialTheme.typography.bodySmall) },
                        leadingIcon = when {
                            cat.icon != null -> ({ Text(cat.icon, style = MaterialTheme.typography.labelSmall) })
                            catColor != null -> ({ Box(Modifier.size(8.dp).background(catColor, RoundedCornerShape(50))) })
                            else -> null
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = catColor?.copy(alpha = 0.25f)
                                ?: MaterialTheme.colorScheme.primaryContainer
                        )
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> CompactPicker(
    label: String,
    value: String,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    isError: Boolean = false,
    allowClear: Boolean = false,
    onClear: (() -> Unit)? = null,
    openTrigger: Int = 0
) {
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(openTrigger) { if (openTrigger > 0) expanded = true }

    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        Row(
            Modifier.fillMaxWidth().menuAnchor().padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (value.isNotBlank()) {
                    Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
            }
            if (allowClear && value.isNotBlank() && onClear != null) {
                IconButton(onClick = onClear, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Clear, null, Modifier.size(16.dp))
                }
            } else {
                Icon(Icons.Default.ExpandMore, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { opt ->
                DropdownMenuItem(text = { Text(optionLabel(opt)) }, onClick = { onSelect(opt); expanded = false })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> CompactPickerWithAdd(
    label: String,
    value: String,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    onAdd: () -> Unit,
    isError: Boolean = false,
    openTrigger: Int = 0
) {
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(openTrigger) { if (openTrigger > 0) expanded = true }

    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        Row(
            Modifier.fillMaxWidth().menuAnchor().padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (value.isNotBlank()) {
                    Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
            }
            Icon(Icons.Default.ExpandMore, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { opt ->
                DropdownMenuItem(text = { Text(optionLabel(opt)) }, onClick = { onSelect(opt); expanded = false })
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("+ Add new place") },
                onClick = { expanded = false; onAdd() },
                leadingIcon = { Icon(Icons.Default.Add, null) }
            )
        }
    }
}

@Composable
private fun NearestPlaceSuggestions(
    suggestions: List<NearestPlaceResult>,
    categories: List<Category>,
    places: List<Place>,
    onApply: (NearestPlaceResult) -> Unit,
    onDismiss: () -> Unit
) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Default.LocationOn, null, Modifier.size(16.dp))
                    Text("Nearby places detected", style = MaterialTheme.typography.titleSmall)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) { Icon(Icons.Default.Close, null, Modifier.size(16.dp)) }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(suggestions) { s ->
                    val placeName = places.find { it.id == s.placeId }?.name ?: "Place"
                    SuggestionChip(
                        onClick = { onApply(s) },
                        label = {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(placeName, style = MaterialTheme.typography.labelMedium)
                                Text("${s.distanceMeters.toInt()}m · ${s.confidence.name.lowercase()}", style = MaterialTheme.typography.labelSmall)
                            }
                        },
                        icon = { Icon(Icons.Default.LocationOn, null, Modifier.size(14.dp)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CurrencySelector(selected: CurrencyEntity?, options: List<CurrencyEntity>, onSelect: (CurrencyEntity) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) {
            Text(selected?.code ?: "AMD", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            Icon(Icons.Default.ArrowDropDown, null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { cur ->
                DropdownMenuItem(
                    text = { Text("${cur.code}${if (cur.symbol != null) " ${cur.symbol}" else ""}${if (cur.displayName != null) " – ${cur.displayName}" else ""}") },
                    onClick = { onSelect(cur); expanded = false },
                    leadingIcon = if (cur.code == selected?.code) ({ Icon(Icons.Default.Check, null) }) else null
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> PickerField(
    label: String, value: String, options: List<T>, optionLabel: (T) -> String,
    onSelect: (T) -> Unit, allowClear: Boolean = false, onClear: (() -> Unit)? = null,
    isError: Boolean = false
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            isError = isError,
            trailingIcon = {
                if (allowClear && value.isNotEmpty())
                    IconButton(onClick = { onClear?.invoke() }) { Icon(Icons.Default.Clear, null, Modifier.size(18.dp)) }
                else
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded)
            },
            modifier = Modifier.fillMaxWidth().menuAnchor()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { opt ->
                DropdownMenuItem(text = { Text(optionLabel(opt)) }, onClick = { onSelect(opt); expanded = false })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateTimeField(dateTime: Instant, onChanged: (Instant) -> Unit, trailing: (@Composable () -> Unit)? = null) {
    val zone = ZoneId.systemDefault()
    val zdt = dateTime.atZone(zone)
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            OutlinedTextField(
                value = zdt.toLocalDate().format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)),
                onValueChange = {},
                readOnly = true,
                label = { Text("Date") },
                trailingIcon = { Icon(Icons.Default.CalendarToday, null) },
                modifier = Modifier.fillMaxWidth()
            )
            Box(Modifier.matchParentSize().clickable { showDatePicker = true })
        }
        Box(Modifier.width(88.dp)) {
            OutlinedTextField(
                value = "%02d:%02d".format(zdt.hour, zdt.minute),
                onValueChange = {},
                readOnly = true,
                label = { Text("Time") },
                modifier = Modifier.fillMaxWidth()
            )
            Box(Modifier.matchParentSize().clickable { showTimePicker = true })
        }
        trailing?.invoke()
    }

    if (showDatePicker) {
        val dpState = rememberDatePickerState(initialSelectedDateMillis = zdt.toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    dpState.selectedDateMillis?.let { ms ->
                        val newDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
                        onChanged(newDate.atTime(zdt.toLocalTime()).atZone(zone).toInstant())
                    }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } }
        ) { DatePicker(dpState) }
    }

    if (showTimePicker) {
        val tpState = rememberTimePickerState(initialHour = zdt.hour, initialMinute = zdt.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Select time") },
            text = { TimeInput(state = tpState) },
            confirmButton = {
                TextButton(onClick = {
                    onChanged(zdt.toLocalDate().atTime(tpState.hour, tpState.minute).atZone(zone).toInstant())
                    showTimePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun AddItemDialog(title: String, hint: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text(hint) }, singleLine = true) },
        confirmButton = { TextButton(onClick = { if (text.isNotBlank()) onConfirm(text.trim()) }) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
