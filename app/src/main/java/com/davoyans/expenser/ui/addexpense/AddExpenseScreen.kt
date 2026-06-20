package com.davoyans.expenser.ui.addexpense

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.text.font.FontStyle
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
    shortcutRequestId: String? = null,
    onBack: () -> Unit,
    onSaved: () -> Unit
) {
    val state by vm.state.collectAsState()
    val focusRequester = remember { FocusRequester() }
    val context = LocalContext.current

    var catOpenTrigger by remember { mutableStateOf(0) }
    var autoOpenSubcatAfterLoad by remember { mutableStateOf(false) }
    var subcatOpenTrigger by remember { mutableStateOf(0) }

    LaunchedEffect(state.subcategories) {
        if (autoOpenSubcatAfterLoad && state.subcategories.isNotEmpty()) {
            subcatOpenTrigger++
            autoOpenSubcatAfterLoad = false
        } else if (autoOpenSubcatAfterLoad && state.subcategories.isEmpty()) {
            autoOpenSubcatAfterLoad = false
        }
    }

    val locationPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { perms ->
        if (perms[Manifest.permission.ACCESS_FINE_LOCATION] == true || perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            vm.tryNearestPlace(context)
        }
    }

    LaunchedEffect(editId) { if (editId != null) vm.loadForEdit(editId) }
    LaunchedEffect(shortcutRequestId, prefillCategoryId) {
        if (shortcutRequestId != null || prefillCategoryId != null) {
            vm.loadForShortcut(prefillCategoryId, shortcutRequestId)
        }
    }
    LaunchedEffect(state.saveSuccessToken) { if (state.saveSuccessToken != null) onSaved() }
    LaunchedEffect(Unit) {
        if (editId == null) {
            focusRequester.requestFocus()
            locationPermLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    val canSave = state.amountText.isNotBlank() &&
        state.selectedCategory != null &&
        state.selectedMoneySource != null &&
        !state.isSaving &&
        !state.hasCompletedSave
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
                        if (state.isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = FinancialGreen
                            )
                        } else {
                            Icon(
                                Icons.Default.Check, contentDescription = "Save",
                                tint = if (canSave) FinancialGreen else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.isNeedsReview) {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f))
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                        Text(
                            "Imported expense — select a category to complete review.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            if (state.nearestSuggestions.isNotEmpty()) {
                NearestPlaceSuggestions(
                    suggestions = state.nearestSuggestions,
                    categories = state.categories,
                    places = state.places + state.nearestSuggestions.map { s -> state.places.find { it.id == s.placeId } }.filterNotNull(),
                    onApply = { vm.applyNearestSuggestion(it) },
                    onDismiss = { vm.dismissNearestSuggestions() }
                )
            }

            if (!state.isEditing && state.fastPatterns.isNotEmpty()) {
                FastAddChips(patterns = state.fastPatterns, onSelect = { vm.applyFastPattern(it) })
            }

            // Amount field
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
                    val equivStr = if (defaultCur.minorFactor > 1)
                        "%.${defaultCur.decimalDigits}f ${defaultCur.code}".format(equiv.toDouble() / defaultCur.minorFactor)
                    else
                        "%,d ${defaultCur.code}".format(equiv)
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
                            Text("≈ $equivStr", style = MaterialTheme.typography.bodyMedium, color = rateColor, fontWeight = FontWeight.SemiBold)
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

            // Pickers card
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
                    isError = state.error?.contains("money", ignoreCase = true) == true,
                    boldIds = state.boldSourceIds,
                    idOf = { it.id }
                )
                HorizontalDivider(Modifier.padding(start = 16.dp))
                CategoryTagPicker(
                    label = "Category *",
                    selected = state.selectedCategory,
                    options = state.categories,
                    onSelect = { vm.selectCategory(it); autoOpenSubcatAfterLoad = true },
                    isError = state.error?.contains("category", ignoreCase = true) == true,
                    openTrigger = catOpenTrigger,
                    boldIds = state.boldCategoryIds
                )
                if (state.subcategories.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    CompactPicker(
                        label = "Subcategory",
                        value = state.selectedSubcategory?.let { "${it.icon?.let { i -> "$i " } ?: ""}${it.name}" } ?: "",
                        options = state.subcategories,
                        optionLabel = { "${it.icon?.let { i -> "$i " } ?: ""}${it.name}" },
                        onSelect = { vm.selectSubcategory(it) },
                        allowClear = state.selectedSubcategory != null,
                        onClear = { vm.selectSubcategory(null) },
                        openTrigger = subcatOpenTrigger,
                        boldIds = state.boldSubcatIds,
                        idOf = { it.id }
                    )
                }
                if (state.selectedCategory != null) {
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                    PlacePickerRow(
                        selectedPlace = state.selectedPlace,
                        pendingText = state.placeSearchQuery,
                        boldIds = state.boldPlaceIds,
                        onTap = { vm.openPlaceSelector() },
                        onClear = { vm.clearPlace() }
                    )
                }
            }

            OutlinedTextField(
                value = state.note,
                onValueChange = { vm.setNote(it) },
                label = { Text("Note (optional)") },
                modifier = Modifier.fillMaxWidth(),
                maxLines = 3,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (!state.isSaving && !state.hasCompletedSave) vm.save() }),
                enabled = !state.isSaving && !state.hasCompletedSave,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.25f),
                    unfocusedContainerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.15f)
                )
            )

            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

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
                        if (state.isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Text(if (state.isEditing) "Upd" else "Save", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            )

            Spacer(Modifier.height(40.dp))
        }
    }

    // Place selector bottom sheet
    if (state.placeBottomSheetOpen) {
        PlaceSelectorSheet(
            searchQuery = state.placeSearchQuery,
            contextualSuggestions = state.placeContextualSuggestions,
            searchResults = state.placeSearchResults,
            boldPlaceIds = state.boldPlaceIds,
            onQueryChange = { vm.setPlaceQuery(it) },
            onSelectExisting = { place, query -> vm.selectPlaceFromSearch(place, query) },
            onSetPendingNew = { text -> vm.setPendingPlaceText(text) },
            onDismiss = { vm.closePlaceSelector() }
        )
    }

    // Place conflict dialog (shown at save time)
    if (state.showPlaceConflictDialog && state.conflictCandidate != null) {
        PlaceConflictDialog(
            typedName = state.placeSearchQuery,
            existingPlace = state.conflictCandidate!!,
            onUseExisting = { vm.useExistingPlace() },
            onCreateBranch = { vm.createBranchPlace() },
            onCancel = { vm.dismissPlaceConflict() }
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

// ---- Place field row (inside pickers card) ----

@Composable
private fun PlacePickerRow(
    selectedPlace: Place?,
    pendingText: String,
    boldIds: Set<String>,
    onTap: () -> Unit,
    onClear: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onTap).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Place", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when {
                selectedPlace != null -> {
                    val isBold = selectedPlace.id in boldIds
                    Text(
                        selectedPlace.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isBold) FontWeight.Bold else FontWeight.Medium
                    )
                }
                pendingText.isNotBlank() -> {
                    Text(
                        pendingText,
                        style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }
            }
        }
        if (selectedPlace != null || pendingText.isNotBlank()) {
            IconButton(onClick = onClear, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Clear, null, Modifier.size(16.dp))
            }
        } else {
            Icon(Icons.Default.ExpandMore, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---- Place selector bottom sheet ----

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaceSelectorSheet(
    searchQuery: String,
    contextualSuggestions: List<PlaceOption>,
    searchResults: List<PlaceOption>,
    boldPlaceIds: Set<String>,
    onQueryChange: (String) -> Unit,
    onSelectExisting: (Place, String) -> Unit,
    onSetPendingNew: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = {
            // Preserve typed text as pending when dismissing
            if (searchQuery.isNotBlank()) onSetPendingNew(searchQuery)
            else onDismiss()
        },
        sheetState = sheetState
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Select Place", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onQueryChange,
                placeholder = { Text("Search or add place…", style = MaterialTheme.typography.bodyMedium) },
                leadingIcon = { Icon(Icons.Default.Search, null, Modifier.size(18.dp)) },
                trailingIcon = if (searchQuery.isNotBlank()) ({
                    IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Clear, null, Modifier.size(16.dp))
                    }
                }) else null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            val showSearch = searchQuery.length >= 3
            val displayItems = if (showSearch) searchResults else contextualSuggestions

            if (searchQuery.length in 1..2) {
                Text(
                    "Type at least 3 characters to search",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (displayItems.isNotEmpty()) {
                Text(
                    if (showSearch) "Search results" else "Suggested places",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                items(displayItems) { opt ->
                    PlaceOptionRow(
                        option = opt,
                        isBold = opt.place.id in boldPlaceIds,
                        onClick = { onSelectExisting(opt.place, searchQuery) }
                    )
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                }

                // "Create new" row — shown when query >= 3
                if (showSearch && searchQuery.isNotBlank()) {
                    val trimmed = searchQuery.trim()
                    val alreadyExact = displayItems.any { it.place.name.equals(trimmed, ignoreCase = true) }
                    if (!alreadyExact) {
                        item {
                            Row(
                                Modifier.fillMaxWidth().clickable { onSetPendingNew(trimmed) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.AddCircleOutline, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                Column {
                                    Text(
                                        "Create: $trimmed",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        "New place (checked for duplicates on save)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else if (displayItems.isNotEmpty()) {
                        // Branch option even when exact match exists
                        item {
                            Row(
                                Modifier.fillMaxWidth().clickable { onSetPendingNew(trimmed) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.ForkRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.secondary)
                                Column {
                                    Text(
                                        "Create as branch: $trimmed",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                    Text(
                                        "Keep as a separate place",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                if (displayItems.isEmpty() && searchQuery.length < 3) {
                    item {
                        Text(
                            "No suggestions yet. Type to search all places.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaceOptionRow(option: PlaceOption, isBold: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(Icons.Default.Place, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(
                option.place.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal
            )
            val hint = option.matchedAlias?.let { "alias: $it" } ?: option.usageHint
            if (hint != null) {
                Text(hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ---- Place conflict dialog ----

@Composable
private fun PlaceConflictDialog(
    typedName: String,
    existingPlace: Place,
    onUseExisting: () -> Unit,
    onCreateBranch: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Similar place found") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("You typed:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(typedName.trim(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text("Existing place:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(existingPlace.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary)
                Text(
                    "What would you like to do?",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(onClick = onUseExisting, modifier = Modifier.fillMaxWidth()) {
                    Text("Use existing / unify")
                }
                OutlinedButton(onClick = onCreateBranch, modifier = Modifier.fillMaxWidth()) {
                    Text("Create new branch/place anyway")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    )
}

// ---- Category chip picker ----

@Composable
private fun CategoryTagPicker(
    label: String,
    selected: Category?,
    options: List<Category>,
    onSelect: (Category) -> Unit,
    isError: Boolean = false,
    openTrigger: Int = 0,
    boldIds: Set<String> = emptySet()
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
                    val isBold = cat.id in boldIds
                    val catColor = cat.color?.let {
                        runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull()
                    }
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSelect(cat); expanded = false },
                        label = { Text(cat.name, style = MaterialTheme.typography.bodySmall, fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal) },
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
    openTrigger: Int = 0,
    boldIds: Set<String> = emptySet(),
    idOf: ((T) -> String)? = null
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
                val isBold = idOf != null && idOf(opt) in boldIds
                DropdownMenuItem(
                    text = { Text(optionLabel(opt), fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal) },
                    onClick = { onSelect(opt); expanded = false }
                )
            }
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
private fun FastAddChips(patterns: List<FastAddPattern>, onSelect: (FastAddPattern) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            "Quick add",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp)
        ) {
            items(patterns) { pattern ->
                val chipLabel = buildString {
                    pattern.categoryIcon?.let { append("$it ") }
                    append(pattern.label)
                    append(" · ${pattern.moneySourceName}")
                }
                SuggestionChip(
                    onClick = { onSelect(pattern) },
                    label = { Text(chipLabel, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                )
            }
        }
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
