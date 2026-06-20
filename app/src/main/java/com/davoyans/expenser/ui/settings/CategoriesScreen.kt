package com.davoyans.expenser.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.repository.CategoryRepository
import com.davoyans.expenser.data.repository.ExpenseRepository
import com.davoyans.expenser.data.repository.SubcategoryRepository
import com.davoyans.expenser.domain.model.Category
import com.davoyans.expenser.domain.model.Subcategory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

private val CATEGORY_COLORS = listOf(
    "#E53935", "#F4511E", "#F6BF26", "#33B679",
    "#0B8043", "#039BE5", "#3F51B5", "#7986CB",
    "#8E24AA", "#E67C73", "#0097A7", "#A79B8E"
)

private val CATEGORY_ICONS = listOf(
    "🍽️", "🥦", "🥩", "🍎", "🛒", "🍕", "🥗", "🍔",
    "🏠", "🏡", "🛠️", "🌿", "🛋️", "🔨", "🪴", "🧹",
    "💳", "💰", "📊", "🏦", "🧾", "📱", "💡", "🔌",
    "🎉", "🎬", "⚽", "🏊", "🎁", "🎭", "🎮", "🎵",
    "🚗", "⛽", "🔧", "🅿️", "🚕", "✈️", "🚌", "🚲",
    "🐾", "🐕", "🐈", "🌱", "🏥", "💊", "🩺", "🌸",
    "📚", "🎓", "🛍️", "👗", "⚙️", "🏋️", "🧴", "🪥"
)

data class CategoryMigrationNeeded(val categoryId: String, val categoryName: String, val expenseCount: Int)

@OptIn(ExperimentalCoroutinesApi::class)
class CategoriesViewModel(
    private val repo: CategoryRepository,
    private val expenseRepo: ExpenseRepository,
    private val subcatRepo: SubcategoryRepository
) : ViewModel() {
    val categories: StateFlow<List<Category>> = repo.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _subcatsByCategory = MutableStateFlow<Map<String, List<Subcategory>>>(emptyMap())
    val subcatsByCategory: StateFlow<Map<String, List<Subcategory>>> = _subcatsByCategory.asStateFlow()

    private val _subcatUsageCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val subcatUsageCounts: StateFlow<Map<String, Int>> = _subcatUsageCounts.asStateFlow()

    init {
        viewModelScope.launch { loadSubcats() }
    }

    private suspend fun loadSubcats() {
        val subcats = subcatRepo.getAllOnce()
        _subcatsByCategory.value = subcats.groupBy { it.categoryId }
        _subcatUsageCounts.value = expenseRepo.usageCountsBySubcat()
    }

    private val _deleteResult = MutableStateFlow<String?>(null)
    val deleteResult: StateFlow<String?> = _deleteResult.asStateFlow()

    private val _migrationNeeded = MutableStateFlow<CategoryMigrationNeeded?>(null)
    val migrationNeeded: StateFlow<CategoryMigrationNeeded?> = _migrationNeeded.asStateFlow()

    private val _migrationTargetCatId = MutableStateFlow<String?>(null)
    val migrationTargetCatId: StateFlow<String?> = _migrationTargetCatId.asStateFlow()

    val migrationTargetSubcats: StateFlow<List<Subcategory>> = _migrationTargetCatId.flatMapLatest { id ->
        if (id != null) subcatRepo.getByCategory(id) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun add(name: String, color: String?, icon: String?) = viewModelScope.launch { repo.add(name, color = color, icon = icon) }
    fun update(id: String, name: String, color: String?, icon: String?) = viewModelScope.launch { repo.update(id, name, color, icon) }
    fun reloadSubcats() = viewModelScope.launch { loadSubcats() }
    fun toggleActive(cat: Category) = viewModelScope.launch {
        if (cat.isActive) repo.deactivate(cat.id) else repo.activate(cat.id)
    }

    fun requestDelete(cat: Category) = viewModelScope.launch {
        val count = expenseRepo.countByCategory(cat.id)
        if (count > 0) {
            _migrationNeeded.value = CategoryMigrationNeeded(cat.id, cat.name, count)
        } else {
            repo.deleteForce(cat.id)
            _deleteResult.value = "Deleted."
        }
    }

    fun setMigrationTarget(categoryId: String) { _migrationTargetCatId.value = categoryId }

    fun confirmMigration(toSubcatId: String?) = viewModelScope.launch {
        val m = _migrationNeeded.value ?: return@launch
        val toCatId = _migrationTargetCatId.value ?: return@launch
        expenseRepo.reassignCategory(m.categoryId, toCatId, toSubcatId)
        subcatRepo.deleteByCategory(m.categoryId)
        repo.deleteForce(m.categoryId)
        _migrationNeeded.value = null
        _migrationTargetCatId.value = null
        _deleteResult.value = "Deleted. ${m.expenseCount} expense(s) moved."
        loadSubcats()
    }

    fun cancelMigration() {
        _migrationNeeded.value = null
        _migrationTargetCatId.value = null
    }

    fun clearDeleteResult() { _deleteResult.value = null }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesScreen(vm: CategoriesViewModel, onBack: () -> Unit) {
    val categories by vm.categories.collectAsState()
    val subcatsByCategory by vm.subcatsByCategory.collectAsState()
    val subcatUsageCounts by vm.subcatUsageCounts.collectAsState()
    val deleteResult by vm.deleteResult.collectAsState()
    val migrationNeeded by vm.migrationNeeded.collectAsState()
    val migrationTargetCatId by vm.migrationTargetCatId.collectAsState()
    val migrationTargetSubcats by vm.migrationTargetSubcats.collectAsState()
    var showAdd by remember { mutableStateOf(false) }
    var editItem by remember { mutableStateOf<Category?>(null) }
    var migrationSelectedSubcatId by remember { mutableStateOf<String?>(null) }
    var expandedCategoryIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    if (deleteResult != null) {
        LaunchedEffect(deleteResult) {
            kotlinx.coroutines.delay(3000)
            vm.clearDeleteResult()
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Categories") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }, actions = { IconButton(onClick = { showAdd = true }) { Icon(Icons.Default.Add, null) } }) },
        floatingActionButton = { FloatingActionButton(onClick = { showAdd = true }) { Icon(Icons.Default.Add, null) } }
    ) { padding ->
        LazyColumn(Modifier.padding(padding)) {
            item {
                Text(
                    "Hidden categories won't appear when adding expenses but stay visible in history.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = androidx.compose.ui.Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
                deleteResult?.let { msg ->
                    Card(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                    ) {
                        Text(msg, Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
                HorizontalDivider()
            }
            items(categories, key = { it.id }) { cat ->
                val isExpanded = cat.id in expandedCategoryIds
                val catSubcats = subcatsByCategory[cat.id] ?: emptyList()
                val totalSubcatUses = catSubcats.sumOf { subcatUsageCounts.getOrDefault(it.id, 0) }
                val sortedSubcats = catSubcats.sortedWith(
                    compareByDescending<Subcategory> { subcatUsageCounts.getOrDefault(it.id, 0) }
                        .thenBy { it.name }
                )
                ListItem(
                    modifier = Modifier.clickable {
                        expandedCategoryIds = if (isExpanded) expandedCategoryIds - cat.id else expandedCategoryIds + cat.id
                    },
                    headlineContent = { Text(cat.name, color = if (cat.isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant) },
                    supportingContent = {
                        val subcatHint = if (catSubcats.isNotEmpty()) "${catSubcats.size} subcategory${if (catSubcats.size > 1) "ies" else "y"}" else null
                        if (!cat.isActive) Text("Hidden from new expenses", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else if (subcatHint != null && !isExpanded) Text(subcatHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    },
                    leadingContent = {
                        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                            if (cat.icon != null) {
                                Text(cat.icon, style = MaterialTheme.typography.titleSmall)
                            } else {
                                val c = cat.color
                                Box(
                                    Modifier.size(14.dp).background(
                                        color = if (c != null) try { Color(android.graphics.Color.parseColor(c)) } catch (_: Exception) { MaterialTheme.colorScheme.outlineVariant }
                                                else MaterialTheme.colorScheme.outlineVariant,
                                        shape = CircleShape
                                    )
                                )
                            }
                        }
                    },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (catSubcats.isNotEmpty()) {
                                Icon(
                                    if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { editItem = cat }) { Icon(Icons.Default.Edit, null) }
                            IconButton(onClick = { vm.toggleActive(cat) }) {
                                Icon(
                                    if (cat.isActive) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = if (cat.isActive) "Hide" else "Show",
                                    tint = if (cat.isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { vm.requestDelete(cat) }) { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) }
                        }
                    }
                )
                if (isExpanded && sortedSubcats.isNotEmpty()) {
                    sortedSubcats.forEach { sub ->
                        val usageCount = subcatUsageCounts.getOrDefault(sub.id, 0)
                        val isBold = totalSubcatUses > 0 && usageCount * 100 / totalSubcatUses > 50
                        Row(
                            Modifier.fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                                .padding(start = 56.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (sub.icon != null) {
                                Text(sub.icon, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 8.dp))
                            } else {
                                Spacer(Modifier.width(28.dp))
                            }
                            Text(
                                sub.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isBold) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal,
                                modifier = Modifier.weight(1f),
                                color = if (sub.isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (usageCount > 0) {
                                Text(
                                    "$usageCount×",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        HorizontalDivider(Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    }
                }
                HorizontalDivider()
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }

    if (showAdd) {
        CategoryDialog(null, onConfirm = { name, color, icon -> vm.add(name, color, icon); showAdd = false }, onDismiss = { showAdd = false })
    }
    editItem?.let { cat ->
        CategoryDialog(cat, onConfirm = { name, color, icon -> vm.update(cat.id, name, color, icon); editItem = null }, onDismiss = { editItem = null })
    }
    migrationNeeded?.let { m ->
        val otherCats = categories.filter { it.id != m.categoryId }
        val selectedCat = otherCats.find { it.id == migrationTargetCatId }
        LaunchedEffect(m.categoryId) {
            migrationSelectedSubcatId = null
            if (otherCats.isNotEmpty()) vm.setMigrationTarget(otherCats.first().id)
        }
        AlertDialog(
            onDismissRequest = { vm.cancelMigration() },
            title = { Text("Delete \"${m.categoryName}\"?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("${m.expenseCount} expense(s) use this category. Choose where to move them before deleting.")
                    var catExpanded by remember { mutableStateOf(false) }
                    ExposedDropdownMenuBox(expanded = catExpanded, onExpandedChange = { catExpanded = it }) {
                        OutlinedTextField(
                            value = selectedCat?.let { "${it.icon?.let { i -> "$i " } ?: ""}${it.name}" } ?: "Select category",
                            onValueChange = {}, readOnly = true,
                            label = { Text("Move to category") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(catExpanded) },
                            modifier = Modifier.fillMaxWidth().menuAnchor()
                        )
                        ExposedDropdownMenu(expanded = catExpanded, onDismissRequest = { catExpanded = false }) {
                            otherCats.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text("${cat.icon?.let { "$it " } ?: ""}${cat.name}") },
                                    onClick = {
                                        vm.setMigrationTarget(cat.id)
                                        migrationSelectedSubcatId = null
                                        catExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    if (migrationTargetSubcats.isNotEmpty()) {
                        var subExpanded by remember { mutableStateOf(false) }
                        val selectedSub = migrationTargetSubcats.find { it.id == migrationSelectedSubcatId }
                        ExposedDropdownMenuBox(expanded = subExpanded, onExpandedChange = { subExpanded = it }) {
                            OutlinedTextField(
                                value = selectedSub?.let { "${it.icon?.let { i -> "$i " } ?: ""}${it.name}" } ?: "None (optional)",
                                onValueChange = {}, readOnly = true,
                                label = { Text("Subcategory (optional)") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(subExpanded) },
                                modifier = Modifier.fillMaxWidth().menuAnchor()
                            )
                            ExposedDropdownMenu(expanded = subExpanded, onDismissRequest = { subExpanded = false }) {
                                DropdownMenuItem(text = { Text("None") }, onClick = { migrationSelectedSubcatId = null; subExpanded = false })
                                migrationTargetSubcats.forEach { sub ->
                                    DropdownMenuItem(
                                        text = { Text("${sub.icon?.let { "$it " } ?: ""}${sub.name}") },
                                        onClick = { migrationSelectedSubcatId = sub.id; subExpanded = false }
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { vm.confirmMigration(migrationSelectedSubcatId) },
                    enabled = migrationTargetCatId != null
                ) { Text("Move & Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { vm.cancelMigration() }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun CategoryDialog(initial: Category?, onConfirm: (String, String?, String?) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var selectedColor by remember { mutableStateOf(initial?.color) }
    var selectedIcon by remember { mutableStateOf(initial?.icon) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Category" else "Edit Category") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text("Name *") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    leadingIcon = if (selectedIcon != null) ({
                        Text(selectedIcon!!, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 4.dp))
                    }) else null
                )

                Text("Icon", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    CATEGORY_ICONS.chunked(8).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            row.forEach { emoji ->
                                val isSelected = emoji == selectedIcon
                                Box(
                                    Modifier
                                        .size(34.dp)
                                        .then(if (isSelected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp)) else Modifier)
                                        .background(
                                            if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                            RoundedCornerShape(6.dp)
                                        )
                                        .clickable { selectedIcon = if (selectedIcon == emoji) null else emoji },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(emoji, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }

                Text("Color", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CATEGORY_COLORS.chunked(6).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { hex ->
                                val isSelected = hex == selectedColor
                                Box(
                                    Modifier.size(34.dp)
                                        .background(
                                            try { Color(android.graphics.Color.parseColor(hex)) } catch (_: Exception) { Color.Gray },
                                            CircleShape
                                        )
                                        .then(if (isSelected) Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                        .clickable { selectedColor = if (selectedColor == hex) null else hex },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) Icon(Icons.Default.Check, null, Modifier.size(16.dp), tint = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (name.isNotBlank()) onConfirm(name.trim(), selectedColor, selectedIcon) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
internal fun NameDialog(title: String, initial: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { if (text.isNotBlank()) onConfirm(text.trim()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
