package com.davoyans.expenser.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.davoyans.expenser.data.repository.CategoryRepository
import com.davoyans.expenser.data.repository.ExpenseRepository
import com.davoyans.expenser.data.repository.SubcategoryRepository
import com.davoyans.expenser.domain.model.Category
import com.davoyans.expenser.domain.model.Subcategory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

private val SUBCAT_ICONS = listOf(
    "🍎", "🥩", "🛒", "🍕", "🥗", "🍔", "🥛", "🍞",
    "🛠️", "🔨", "🪴", "🧹", "🛋️", "🪟", "🔌", "🧰",
    "💡", "🔧", "🪣", "🏗️", "🌿", "🌱", "🏠", "🪵",
    "💳", "🧾", "📊", "🏦", "💰", "📱", "🎓", "📚",
    "🎬", "⚽", "🏊", "🎁", "🎭", "🎮", "🎵", "🎪",
    "⛽", "🔧", "🅿️", "🚕", "🚗", "✈️", "🚌", "🚲",
    "🐾", "🐕", "🐈", "💊", "🩺", "🌸", "🏥", "🪴",
    "👗", "🛍️", "⚙️", "🏋️", "🧴", "🪥", "💈", "🧸"
)

data class PendingMerge(
    val sub: Subcategory,
    val targetCategoryId: String,
    val existing: Subcategory,
    val newName: String,
    val newIcon: String?
)

@OptIn(ExperimentalCoroutinesApi::class)
class SubcategoriesViewModel(
    private val repo: SubcategoryRepository,
    private val catRepo: CategoryRepository,
    private val expenseRepo: ExpenseRepository
) : ViewModel() {
    val categories: StateFlow<List<Category>> = catRepo.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedCategoryId = MutableStateFlow<String?>(null)
    val selectedCategoryId: StateFlow<String?> = _selectedCategoryId.asStateFlow()

    val subcategories: StateFlow<List<Subcategory>> = _selectedCategoryId.flatMapLatest { id ->
        if (id != null) repo.getAllByCategory(id) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _deleteResult = MutableStateFlow<String?>(null)
    val deleteResult: StateFlow<String?> = _deleteResult.asStateFlow()

    private val _pendingMerge = MutableStateFlow<PendingMerge?>(null)
    val pendingMerge: StateFlow<PendingMerge?> = _pendingMerge.asStateFlow()

    fun selectCategory(id: String) { _selectedCategoryId.value = id }

    fun add(name: String, icon: String?) = viewModelScope.launch {
        val catId = _selectedCategoryId.value ?: return@launch
        repo.add(catId, name, icon = icon)
    }

    fun save(sub: Subcategory, newName: String, newIcon: String?, targetCategoryId: String) = viewModelScope.launch {
        if (sub.categoryId == targetCategoryId) {
            repo.update(sub.id, newName, icon = newIcon)
            return@launch
        }
        val conflict = repo.findByNameAndCategory(newName, targetCategoryId)
        if (conflict != null) {
            _pendingMerge.value = PendingMerge(sub, targetCategoryId, conflict, newName, newIcon)
        } else {
            repo.moveToCategory(sub.id, targetCategoryId, newName, newIcon)
        }
    }

    fun confirmMerge() = viewModelScope.launch {
        val m = _pendingMerge.value ?: return@launch
        expenseRepo.reassignSubcategory(m.sub.id, m.existing.id)
        repo.deleteForce(m.sub.id)
        _pendingMerge.value = null
    }

    fun cancelMerge() { _pendingMerge.value = null }

    fun toggleActive(s: Subcategory) = viewModelScope.launch {
        if (s.isActive) repo.deactivate(s.id) else repo.activate(s.id)
    }

    fun delete(id: String) = viewModelScope.launch {
        val ok = repo.delete(id)
        if (!ok) _deleteResult.value = "Cannot delete: subcategory is used by expenses."
    }

    fun clearDeleteResult() { _deleteResult.value = null }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubcategoriesScreen(vm: SubcategoriesViewModel, onBack: () -> Unit) {
    val categories by vm.categories.collectAsState()
    val subcategories by vm.subcategories.collectAsState()
    val selectedCatId by vm.selectedCategoryId.collectAsState()
    val deleteResult by vm.deleteResult.collectAsState()
    val pendingMerge by vm.pendingMerge.collectAsState()
    var showAdd by remember { mutableStateOf(false) }
    var editItem by remember { mutableStateOf<Subcategory?>(null) }
    var deleteTarget by remember { mutableStateOf<Subcategory?>(null) }

    if (deleteResult != null) {
        LaunchedEffect(deleteResult) {
            kotlinx.coroutines.delay(3000)
            vm.clearDeleteResult()
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Subcategories") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }, actions = { if (selectedCatId != null) IconButton(onClick = { showAdd = true }) { Icon(Icons.Default.Add, null) } }) },
        floatingActionButton = { if (selectedCatId != null) FloatingActionButton(onClick = { showAdd = true }) { Icon(Icons.Default.Add, null) } }
    ) { padding ->
        Column(Modifier.padding(padding)) {
            var expanded by remember { mutableStateOf(false) }
            val selectedCat = categories.find { it.id == selectedCatId }
            ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = Modifier.padding(12.dp)) {
                OutlinedTextField(value = selectedCat?.let { "${it.icon?.let { i -> "$i " } ?: ""}${it.name}" } ?: "Select category", onValueChange = {}, readOnly = true, label = { Text("Category") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) }, modifier = Modifier.fillMaxWidth().menuAnchor())
                ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    categories.forEach { cat -> DropdownMenuItem(text = { Text("${cat.icon?.let { "$it " } ?: ""}${cat.name}") }, onClick = { vm.selectCategory(cat.id); expanded = false }) }
                }
            }

            deleteResult?.let { msg ->
                Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(msg, Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                }
            }

            if (selectedCatId != null && subcategories.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text("No subcategories yet. Tap + to add one.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            LazyColumn {
                items(subcategories, key = { it.id }) { sub ->
                    ListItem(
                        headlineContent = { Text(sub.name, color = if (sub.isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant) },
                        supportingContent = { if (!sub.isActive) Text("Inactive", style = MaterialTheme.typography.bodySmall) },
                        leadingContent = if (sub.icon != null) ({
                            Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
                                Text(sub.icon, style = MaterialTheme.typography.titleSmall)
                            }
                        }) else null,
                        trailingContent = {
                            Row {
                                IconButton(onClick = { editItem = sub }) { Icon(Icons.Default.Edit, null) }
                                IconButton(onClick = { vm.toggleActive(sub) }) { Icon(if (sub.isActive) Icons.Default.Visibility else Icons.Default.VisibilityOff, null) }
                                IconButton(onClick = { deleteTarget = sub }) { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) }
                            }
                        }
                    )
                    HorizontalDivider()
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
        }
    }
    if (showAdd) {
        val catId = selectedCatId ?: return
        SubcategoryDialog(
            title = "Add Subcategory",
            initialName = "", initialIcon = null,
            initialCategoryId = catId, allCategories = categories, showCategoryPicker = false,
            onConfirm = { name, icon, _ -> vm.add(name, icon); showAdd = false },
            onDismiss = { showAdd = false }
        )
    }
    editItem?.let { s ->
        SubcategoryDialog(
            title = "Edit Subcategory",
            initialName = s.name, initialIcon = s.icon,
            initialCategoryId = s.categoryId, allCategories = categories, showCategoryPicker = true,
            onConfirm = { name, icon, catId -> vm.save(s, name, icon, catId); editItem = null },
            onDismiss = { editItem = null }
        )
    }
    deleteTarget?.let { sub ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete \"${sub.name}\"?") },
            text = { Text("If used by expenses, deletion will be blocked. You can disable it instead.") },
            confirmButton = { TextButton(onClick = { vm.delete(sub.id); deleteTarget = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }
    pendingMerge?.let { m ->
        val targetCatName = categories.find { it.id == m.targetCategoryId }?.name ?: "other category"
        AlertDialog(
            onDismissRequest = { vm.cancelMerge() },
            title = { Text("Merge subcategories?") },
            text = { Text("\"${m.existing.name}\" already exists in \"$targetCatName\". Merging will move all expenses from this subcategory into the existing one and delete the duplicate.") },
            confirmButton = { TextButton(onClick = { vm.confirmMerge() }) { Text("Merge") } },
            dismissButton = { TextButton(onClick = { vm.cancelMerge() }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubcategoryDialog(
    title: String,
    initialName: String,
    initialIcon: String?,
    initialCategoryId: String,
    allCategories: List<Category>,
    showCategoryPicker: Boolean,
    onConfirm: (name: String, icon: String?, targetCategoryId: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var selectedIcon by remember { mutableStateOf(initialIcon) }
    var selectedCategoryId by remember { mutableStateOf(initialCategoryId) }
    var categoryExpanded by remember { mutableStateOf(false) }
    val selectedCat = allCategories.find { it.id == selectedCategoryId }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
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
                if (showCategoryPicker) {
                    ExposedDropdownMenuBox(expanded = categoryExpanded, onExpandedChange = { categoryExpanded = it }) {
                        OutlinedTextField(
                            value = "${selectedCat?.icon?.let { "$it " } ?: ""}${selectedCat?.name ?: ""}",
                            onValueChange = {}, readOnly = true,
                            label = { Text("Category") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(categoryExpanded) },
                            modifier = Modifier.fillMaxWidth().menuAnchor()
                        )
                        ExposedDropdownMenu(expanded = categoryExpanded, onDismissRequest = { categoryExpanded = false }) {
                            allCategories.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text("${cat.icon?.let { "$it " } ?: ""}${cat.name}") },
                                    onClick = { selectedCategoryId = cat.id; categoryExpanded = false }
                                )
                            }
                        }
                    }
                }
                Text("Icon", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SUBCAT_ICONS.chunked(8).forEach { row ->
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
            }
        },
        confirmButton = { TextButton(onClick = { if (name.isNotBlank()) onConfirm(name.trim(), selectedIcon, selectedCategoryId) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
