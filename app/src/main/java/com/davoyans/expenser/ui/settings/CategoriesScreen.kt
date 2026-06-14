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
import com.davoyans.expenser.domain.model.Category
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

class CategoriesViewModel(private val repo: CategoryRepository) : ViewModel() {
    val categories: StateFlow<List<Category>> = repo.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun add(name: String, color: String?, icon: String?) = viewModelScope.launch { repo.add(name, color = color, icon = icon) }
    fun update(id: String, name: String, color: String?, icon: String?) = viewModelScope.launch { repo.update(id, name, color, icon) }
    fun toggleActive(cat: Category) = viewModelScope.launch {
        if (cat.isActive) repo.deactivate(cat.id) else repo.activate(cat.id)
    }
    fun delete(id: String) = viewModelScope.launch { repo.delete(id) }
    suspend fun canDelete(id: String) = repo.countUsages(id) == 0
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoriesScreen(vm: CategoriesViewModel, onBack: () -> Unit) {
    val categories by vm.categories.collectAsState()
    var showAdd by remember { mutableStateOf(false) }
    var editItem by remember { mutableStateOf<Category?>(null) }
    var deleteTarget by remember { mutableStateOf<Category?>(null) }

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
                HorizontalDivider()
            }
            items(categories, key = { it.id }) { cat ->
                ListItem(
                    headlineContent = { Text(cat.name, color = if (cat.isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant) },
                    supportingContent = { if (!cat.isActive) Text("Hidden from new expenses", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) },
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
                        Row {
                            IconButton(onClick = { editItem = cat }) { Icon(Icons.Default.Edit, null) }
                            IconButton(onClick = { vm.toggleActive(cat) }) {
                                Icon(
                                    if (cat.isActive) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = if (cat.isActive) "Hide" else "Show",
                                    tint = if (cat.isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { deleteTarget = cat }) { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) }
                        }
                    }
                )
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
    deleteTarget?.let { cat ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete \"${cat.name}\"?") },
            text = { Text("If used by expenses, the category will be deactivated instead.") },
            confirmButton = { TextButton(onClick = { vm.delete(cat.id); deleteTarget = null }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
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
