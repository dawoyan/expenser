package com.davoyans.expenser.ui.autopay

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import com.davoyans.expenser.data.entity.AutoPayEntity
import com.davoyans.expenser.data.entity.AutoPayOccurrenceEntity
import com.davoyans.expenser.data.repository.AutoPayRepository
import com.davoyans.expenser.data.repository.CategoryRepository
import com.davoyans.expenser.data.repository.MoneySourceRepository
import com.davoyans.expenser.data.repository.PlaceRepository
import com.davoyans.expenser.data.repository.SubcategoryRepository
import com.davoyans.expenser.domain.model.Category
import com.davoyans.expenser.domain.model.MoneySource
import com.davoyans.expenser.domain.model.Place
import com.davoyans.expenser.domain.model.Subcategory
import com.davoyans.expenser.util.MoneyFormatter
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID

// ─── ViewModel ────────────────────────────────────────────────────────────────

data class AutoPayUiState(
    val items: List<AutoPayEntity> = emptyList(),
    val categories: List<Category> = emptyList(),
    val moneySources: List<MoneySource> = emptyList(),
    val places: List<Place> = emptyList(),
    val subcategories: List<Subcategory> = emptyList()
)

class AutoPayViewModel(
    private val autoPayRepo: AutoPayRepository,
    private val categoryRepo: CategoryRepository,
    private val moneySourceRepo: MoneySourceRepository,
    private val placeRepo: PlaceRepository,
    private val subcategoryRepo: SubcategoryRepository
) : ViewModel() {

    private val _cats = MutableStateFlow<List<Category>>(emptyList())
    private val _sources = MutableStateFlow<List<MoneySource>>(emptyList())
    private val _places = MutableStateFlow<List<Place>>(emptyList())
    private val _subcats = MutableStateFlow<List<Subcategory>>(emptyList())

    val state: StateFlow<AutoPayUiState> = combine(
        autoPayRepo.getAll(), _cats, _sources
    ) { items, cats, sources -> Triple(items, cats, sources) }.map { (items, cats, sources) ->
        AutoPayUiState(items = items, categories = cats, moneySources = sources, places = _places.value, subcategories = _subcats.value)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AutoPayUiState())

    init {
        viewModelScope.launch {
            _cats.value = categoryRepo.getAllOnce().filter { it.isActive }
            _sources.value = moneySourceRepo.getAllOnce()
        }
    }

    fun loadPlacesForCategory(catId: String) = viewModelScope.launch {
        _places.value = placeRepo.getActiveByCategoryOnce(catId)
        _subcats.value = subcategoryRepo.getAllByCategoryOnce(catId).filter { it.isActive }
    }

    fun save(
        existingId: String?,
        title: String,
        amountMinor: Long,
        currencyCode: String,
        categoryId: String,
        placeId: String?,
        subcategoryId: String?,
        moneySourceId: String,
        recurrenceType: String,
        dueDayOfMonth: Int?,
        dueMonth: Int?,
        note: String?
    ) = viewModelScope.launch {
        val nextDue = computeNextDue(recurrenceType, dueDayOfMonth, dueMonth) ?: LocalDate.now().toString()
        val now = Instant.now().toEpochMilli()
        if (existingId != null) {
            val existing = autoPayRepo.getById(existingId) ?: return@launch
            autoPayRepo.update(existing.copy(
                title = title, amountMinor = amountMinor, currencyCode = currencyCode,
                categoryId = categoryId, placeId = placeId, subcategoryId = subcategoryId,
                moneySourceId = moneySourceId, recurrenceType = recurrenceType,
                dueDayOfMonth = dueDayOfMonth, dueMonth = dueMonth, note = note,
                nextDueDate = nextDue, updatedAt = now
            ))
        } else {
            autoPayRepo.insert(AutoPayEntity(
                id = UUID.randomUUID().toString(),
                title = title, amountMinor = amountMinor, currencyCode = currencyCode,
                categoryId = categoryId, placeId = placeId, subcategoryId = subcategoryId,
                moneySourceId = moneySourceId, recurrenceType = recurrenceType,
                dueDayOfMonth = dueDayOfMonth, dueMonth = dueMonth, note = note,
                isActive = true, isPaused = false, nextDueDate = nextDue,
                lastGeneratedAt = null, createdAt = now, updatedAt = now
            ))
        }
    }

    fun togglePause(id: String, currentlyPaused: Boolean) = viewModelScope.launch {
        autoPayRepo.setPaused(id, !currentlyPaused)
    }

    fun deactivate(id: String) = viewModelScope.launch { autoPayRepo.deactivate(id) }

    private fun computeNextDue(recurrence: String, dayOfMonth: Int?, month: Int?): String? {
        val today = LocalDate.now()
        return when (recurrence) {
            "MONTHLY" -> {
                val day = dayOfMonth ?: today.dayOfMonth
                val candidate = today.withDayOfMonth(minOf(day, today.lengthOfMonth()))
                if (!candidate.isAfter(today)) candidate.plusMonths(1)
                    .let { it.withDayOfMonth(minOf(day, it.lengthOfMonth())) }.toString()
                else candidate.toString()
            }
            "YEARLY" -> {
                val m = month ?: today.monthValue
                val d = dayOfMonth ?: today.dayOfMonth
                var candidate = try { LocalDate.of(today.year, m, d) } catch (_: Exception) { LocalDate.of(today.year, m, 1) }
                if (!candidate.isAfter(today)) candidate = try { LocalDate.of(today.year + 1, m, d) } catch (_: Exception) { LocalDate.of(today.year + 1, m, 1) }
                candidate.toString()
            }
            else -> today.plusMonths(1).toString()
        }
    }
}

// ─── Screen (list) ────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoPayScreen(vm: AutoPayViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsState()
    var showAdd by remember { mutableStateOf(false) }
    var editItem by remember { mutableStateOf<AutoPayEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Auto Pay") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAdd = true }) { Icon(Icons.Default.Add, null) }
        }
    ) { padding ->
        if (state.items.isEmpty()) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Autorenew, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("No Auto Pay entries", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Tap + to add subscriptions and recurring payments", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            LazyColumn(Modifier.padding(padding)) {
                items(state.items, key = { it.id }) { item ->
                    AutoPayItem(
                        item = item,
                        catName = state.categories.find { it.id == item.categoryId }?.name ?: "—",
                        onEdit = { editItem = item },
                        onTogglePause = { vm.togglePause(item.id, item.isPaused) },
                        onDeactivate = { vm.deactivate(item.id) }
                    )
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
        }
    }

    if (showAdd || editItem != null) {
        AutoPayFormSheet(
            initial = editItem,
            state = state,
            vm = vm,
            onDismiss = { showAdd = false; editItem = null }
        )
    }
}

@Composable
private fun AutoPayItem(
    item: AutoPayEntity,
    catName: String,
    onEdit: () -> Unit,
    onTogglePause: () -> Unit,
    onDeactivate: () -> Unit
) {
    var showDeactivateConfirm by remember { mutableStateOf(false) }
    val statusColor = when {
        !item.isActive -> MaterialTheme.colorScheme.error
        item.isPaused -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.primary
    }
    ListItem(
        modifier = Modifier.clickable { onEdit() },
        headlineContent = { Text(item.title, fontWeight = FontWeight.SemiBold) },
        supportingContent = {
            Column {
                Text("${MoneyFormatter.format(item.amountMinor, item.currencyCode)} · ${item.currencyCode} · ${item.recurrenceType.lowercase()}", style = MaterialTheme.typography.bodySmall)
                Text("Next: ${item.nextDueDate} · $catName", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        trailingContent = {
            Row {
                Text(
                    when { !item.isActive -> "Off"; item.isPaused -> "Paused"; else -> "Active" },
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor
                )
                IconButton(onClick = onTogglePause, enabled = item.isActive) {
                    Icon(if (item.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause, null, Modifier.size(18.dp))
                }
                IconButton(onClick = { showDeactivateConfirm = true }, enabled = item.isActive) {
                    Icon(Icons.Default.Cancel, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    )
    HorizontalDivider(Modifier.padding(start = 16.dp))

    if (showDeactivateConfirm) {
        AlertDialog(
            onDismissRequest = { showDeactivateConfirm = false },
            title = { Text("Disable Auto Pay?") },
            text = { Text("\"${item.title}\" will stop generating expenses. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = { onDeactivate(); showDeactivateConfirm = false }) {
                    Text("Disable", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { showDeactivateConfirm = false }) { Text("Cancel") } }
        )
    }
}

// ─── Add/Edit Form ────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AutoPayFormSheet(
    initial: AutoPayEntity?,
    state: AutoPayUiState,
    vm: AutoPayViewModel,
    onDismiss: () -> Unit
) {
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var amountText by remember { mutableStateOf(if (initial != null) {
        val mul = if (initial.currencyCode == "AMD") 1 else 100
        if (mul > 1) "%.2f".format(initial.amountMinor.toDouble() / mul) else initial.amountMinor.toString()
    } else "") }
    var currency by remember { mutableStateOf(initial?.currencyCode ?: "AMD") }
    var recurrence by remember { mutableStateOf(initial?.recurrenceType ?: "MONTHLY") }
    var dayOfMonth by remember { mutableStateOf(initial?.dueDayOfMonth?.toString() ?: "") }
    var month by remember { mutableStateOf(initial?.dueMonth?.toString() ?: "") }
    var selectedCatId by remember { mutableStateOf(initial?.categoryId) }
    var selectedPlaceId by remember { mutableStateOf(initial?.placeId) }
    var selectedSubcatId by remember { mutableStateOf(initial?.subcategoryId) }
    var selectedSourceId by remember { mutableStateOf(initial?.moneySourceId) }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(selectedCatId) {
        if (selectedCatId != null) vm.loadPlacesForCategory(selectedCatId!!)
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.padding(16.dp).navigationBarsPadding().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(if (initial != null) "Edit Auto Pay" else "New Auto Pay", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

            OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title *") }, modifier = Modifier.fillMaxWidth(), singleLine = true)

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = amountText, onValueChange = { amountText = it },
                    label = { Text("Amount *") }, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true
                )
                Box(Modifier.width(110.dp)) {
                    SimpleDropdown("Currency", currency, listOf("AMD", "USD", "EUR", "GEL")) { currency = it }
                }
            }

            SimpleDropdown("Recurrence", recurrence, listOf("MONTHLY", "YEARLY")) { recurrence = it }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = dayOfMonth, onValueChange = { dayOfMonth = it },
                    label = { Text("Day") }, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true
                )
                if (recurrence == "YEARLY") {
                    OutlinedTextField(
                        value = month, onValueChange = { month = it },
                        label = { Text("Month (1-12)") }, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true
                    )
                }
            }

            SimpleDropdown(
                "Category *",
                state.categories.find { it.id == selectedCatId }?.name ?: "Select…",
                state.categories.map { it.name }
            ) { name -> selectedCatId = state.categories.find { it.name == name }?.id; selectedPlaceId = null; selectedSubcatId = null }

            if (state.places.isNotEmpty()) {
                SimpleDropdown(
                    "Place",
                    state.places.find { it.id == selectedPlaceId }?.name ?: "None",
                    listOf("None") + state.places.map { it.name }
                ) { name -> selectedPlaceId = state.places.find { it.name == name }?.id }
            }

            if (state.subcategories.isNotEmpty()) {
                SimpleDropdown(
                    "Subcategory",
                    state.subcategories.find { it.id == selectedSubcatId }?.name ?: "None",
                    listOf("None") + state.subcategories.map { it.name }
                ) { name -> selectedSubcatId = state.subcategories.find { it.name == name }?.id }
            }

            SimpleDropdown(
                "Money Source *",
                state.moneySources.find { it.id == selectedSourceId }?.name ?: "Select…",
                state.moneySources.map { it.name }
            ) { name -> selectedSourceId = state.moneySources.find { it.name == name }?.id }

            OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note (optional)") }, modifier = Modifier.fillMaxWidth(), maxLines = 2)

            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel") }
                Button(onClick = {
                    val mul = if (currency == "AMD") 1L else 100L
                    val amt = amountText.toDoubleOrNull()?.let { (it * mul).toLong() } ?: 0L
                    if (title.isBlank()) { error = "Enter title"; return@Button }
                    if (amt <= 0) { error = "Enter valid amount"; return@Button }
                    if (selectedCatId == null) { error = "Select category"; return@Button }
                    if (selectedSourceId == null) { error = "Select money source"; return@Button }
                    vm.save(
                        existingId = initial?.id,
                        title = title, amountMinor = amt, currencyCode = currency,
                        categoryId = selectedCatId!!, placeId = selectedPlaceId,
                        subcategoryId = selectedSubcatId, moneySourceId = selectedSourceId!!,
                        recurrenceType = recurrence,
                        dueDayOfMonth = dayOfMonth.toIntOrNull(),
                        dueMonth = if (recurrence == "YEARLY") month.toIntOrNull() else null,
                        note = note.takeIf { it.isNotBlank() }
                    )
                    onDismiss()
                }, modifier = Modifier.weight(1f)) { Text("Save") }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SimpleDropdown(label: String, selected: String, options: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selected, onValueChange = {}, readOnly = true,
            label = { Text(label) }, modifier = Modifier.fillMaxWidth().menuAnchor(),
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) }, singleLine = true
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { opt ->
                DropdownMenuItem(text = { Text(opt) }, onClick = { onSelect(opt); expanded = false })
            }
        }
    }
}
