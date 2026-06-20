package com.davoyans.expenser.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.repository.CategoryRepository
import com.davoyans.expenser.data.repository.ExpenseRepository
import com.davoyans.expenser.data.repository.PlaceRepository
import com.davoyans.expenser.domain.model.Category
import com.davoyans.expenser.domain.model.Place
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class PlaceWithCategories(val place: Place, val linkedCategoryIds: List<String>)

sealed class PlaceDeleteFlow {
    data class Confirm(val place: Place) : PlaceDeleteFlow()
    data class WithWarning(val place: Place, val expenseCount: Int, val otherPlaces: List<Place>) : PlaceDeleteFlow()
}

class PlacesViewModel(
    private val repo: PlaceRepository,
    private val catRepo: CategoryRepository,
    private val expenseRepo: ExpenseRepository
) : ViewModel() {
    val categories: StateFlow<List<Category>> = catRepo.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedCategoryId = MutableStateFlow<String?>(null)
    val selectedCategoryId: StateFlow<String?> = _selectedCategoryId.asStateFlow()

    // When a category is selected, show places linked to it; otherwise show all active places
    val places: StateFlow<List<Place>> = _selectedCategoryId.flatMapLatest { id ->
        if (id != null) repo.getAllByCategory(id) else repo.getAllActive()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _placeCategories = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val placeCategories: StateFlow<Map<String, List<String>>> = _placeCategories.asStateFlow()

    private val _deleteResult = MutableStateFlow<String?>(null)
    val deleteResult: StateFlow<String?> = _deleteResult.asStateFlow()

    fun selectCategory(id: String?) { _selectedCategoryId.value = id }

    fun loadCategoriesForPlace(placeId: String) = viewModelScope.launch {
        val catIds = repo.getCategoriesForPlace(placeId)
        _placeCategories.update { it + (placeId to catIds) }
    }

    fun add(name: String, lat: Double? = null, lon: Double? = null, radius: Int? = 150, aliases: String? = null) = viewModelScope.launch {
        val catId = _selectedCategoryId.value
        repo.add(name = name, latitude = lat, longitude = lon, radiusMeters = radius, aliases = aliases, categoryId = catId)
    }

    fun rename(id: String, name: String) = viewModelScope.launch { repo.update(id, name) }

    fun updateLocation(id: String, lat: Double?, lon: Double?, radius: Int?, aliases: String?, autoDetect: Boolean) = viewModelScope.launch {
        repo.updateLocation(id, lat, lon, radius, aliases, autoDetect)
    }

    fun toggleActive(place: Place) = viewModelScope.launch {
        if (place.isActive) repo.deactivate(place.id) else repo.activate(place.id)
    }

    fun linkCategory(placeId: String, categoryId: String) = viewModelScope.launch {
        repo.linkToCategory(placeId, categoryId)
        val updated = repo.getCategoriesForPlace(placeId)
        _placeCategories.update { it + (placeId to updated) }
    }

    fun unlinkCategory(placeId: String, categoryId: String) = viewModelScope.launch {
        repo.unlinkFromCategory(placeId, categoryId)
        val updated = repo.getCategoriesForPlace(placeId)
        _placeCategories.update { it + (placeId to updated) }
    }

    private val _deleteFlow = MutableStateFlow<PlaceDeleteFlow?>(null)
    val deleteFlow: StateFlow<PlaceDeleteFlow?> = _deleteFlow.asStateFlow()

    fun initiateDelete(place: Place) = viewModelScope.launch {
        val count = expenseRepo.countByPlace(place.id)
        _deleteFlow.value = if (count > 0) {
            val others = repo.getAllOnce().filter { it.id != place.id && it.isActive }
            PlaceDeleteFlow.WithWarning(place, count, others)
        } else {
            PlaceDeleteFlow.Confirm(place)
        }
    }

    fun confirmDelete(placeId: String, reassignTo: String?) = viewModelScope.launch {
        expenseRepo.reassignPlace(placeId, reassignTo)
        val ok = repo.delete(placeId)
        if (!ok) _deleteResult.value = "Delete failed. Try disabling the place instead."
        _deleteFlow.value = null
    }

    fun cancelDeleteFlow() { _deleteFlow.value = null }

    fun clearDeleteResult() { _deleteResult.value = null }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlacesScreen(vm: PlacesViewModel, onBack: () -> Unit, onCleanup: (() -> Unit)? = null) {
    val categories by vm.categories.collectAsState()
    val places by vm.places.collectAsState()
    val selectedCatId by vm.selectedCategoryId.collectAsState()
    val placeCategories by vm.placeCategories.collectAsState()
    val deleteResult by vm.deleteResult.collectAsState()
    val deleteFlow by vm.deleteFlow.collectAsState()
    var showAdd by remember { mutableStateOf(false) }
    var editItem by remember { mutableStateOf<Place?>(null) }
    var locationItem by remember { mutableStateOf<Place?>(null) }
    var manageCategoriesPlace by remember { mutableStateOf<Place?>(null) }

    if (deleteResult != null) {
        LaunchedEffect(deleteResult) {
            kotlinx.coroutines.delay(3000)
            vm.clearDeleteResult()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Places") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } },
                actions = {
                    if (onCleanup != null) {
                        IconButton(onClick = onCleanup) { Icon(Icons.Default.MergeType, "Clean up duplicates") }
                    }
                    IconButton(onClick = { showAdd = true }) { Icon(Icons.Default.Add, null) }
                }
            )
        },
        floatingActionButton = { FloatingActionButton(onClick = { showAdd = true }) { Icon(Icons.Default.Add, null) } }
    ) { padding ->
        Column(Modifier.padding(padding)) {
            // Category filter (optional)
            var expanded by remember { mutableStateOf(false) }
            val selectedCat = categories.find { it.id == selectedCatId }
            ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = Modifier.padding(12.dp)) {
                OutlinedTextField(
                    value = selectedCat?.name ?: "All Places",
                    onValueChange = {}, readOnly = true,
                    label = { Text("Filter by Category") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                    modifier = Modifier.fillMaxWidth().menuAnchor()
                )
                ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuItem(text = { Text("All Places") }, onClick = { vm.selectCategory(null); expanded = false })
                    categories.forEach { cat ->
                        DropdownMenuItem(text = { Text(cat.name) }, onClick = { vm.selectCategory(cat.id); expanded = false })
                    }
                }
            }

            deleteResult?.let { msg ->
                Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(msg, Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                }
            }

            if (places.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text("No places yet. Tap + to add one.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            LazyColumn {
                items(places, key = { it.id }) { place ->
                    val linkedCatIds = placeCategories[place.id]

                    LaunchedEffect(place.id) { vm.loadCategoriesForPlace(place.id) }

                    ListItem(
                        headlineContent = { Text(place.name, color = if (place.isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant) },
                        supportingContent = {
                            Column {
                                if (!place.isActive) Text("Inactive", style = MaterialTheme.typography.bodySmall)
                                if (place.latitude != null && place.longitude != null) {
                                    Text("%.5f, %.5f · ${place.radiusMeters ?: 150}m".format(place.latitude, place.longitude), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                if (linkedCatIds != null && linkedCatIds.isNotEmpty()) {
                                    val names = linkedCatIds.mapNotNull { id -> categories.find { it.id == id }?.name }.joinToString(", ")
                                    Text("Categories: $names", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                                }
                            }
                        },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { editItem = place }) { Icon(Icons.Default.Edit, null) }
                                IconButton(onClick = { locationItem = place }) { Icon(Icons.Default.LocationOn, null) }
                                IconButton(onClick = { manageCategoriesPlace = place }) { Icon(Icons.Default.Category, null) }
                                IconButton(onClick = { vm.toggleActive(place) }) {
                                    Icon(if (place.isActive) Icons.Default.Visibility else Icons.Default.VisibilityOff, null)
                                }
                                IconButton(onClick = { vm.initiateDelete(place) }) {
                                    Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error)
                                }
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
        NameDialog("Add Place", "", onConfirm = { vm.add(it); showAdd = false }, onDismiss = { showAdd = false })
    }
    editItem?.let { place ->
        NameDialog("Rename Place", place.name, onConfirm = { vm.rename(place.id, it); editItem = null }, onDismiss = { editItem = null })
    }
    locationItem?.let { place ->
        PlaceLocationDialog(
            place = place,
            onConfirm = { lat, lon, radius, aliases, autoDetect ->
                vm.updateLocation(place.id, lat, lon, radius, aliases, autoDetect)
                locationItem = null
            },
            onDismiss = { locationItem = null }
        )
    }
    manageCategoriesPlace?.let { place ->
        val linkedCatIds = placeCategories[place.id] ?: emptyList()
        val allCats by vm.categories.collectAsState()
        CategoryLinkDialog(
            place = place,
            allCategories = allCats,
            linkedCategoryIds = linkedCatIds,
            onLink = { catId -> vm.linkCategory(place.id, catId) },
            onUnlink = { catId -> vm.unlinkCategory(place.id, catId) },
            onDismiss = { manageCategoriesPlace = null }
        )
    }
    when (val flow = deleteFlow) {
        is PlaceDeleteFlow.Confirm -> AlertDialog(
            onDismissRequest = { vm.cancelDeleteFlow() },
            title = { Text("Delete \"${flow.place.name}\"?") },
            text = { Text("This place has no expenses. It will be permanently removed.") },
            confirmButton = { TextButton(onClick = { vm.confirmDelete(flow.place.id, null) }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { vm.cancelDeleteFlow() }) { Text("Cancel") } }
        )
        is PlaceDeleteFlow.WithWarning -> PlaceDeleteWarningDialog(
            place = flow.place,
            expenseCount = flow.expenseCount,
            otherPlaces = flow.otherPlaces,
            onDelete = { reassignTo -> vm.confirmDelete(flow.place.id, reassignTo) },
            onDismiss = { vm.cancelDeleteFlow() }
        )
        null -> {}
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaceDeleteWarningDialog(
    place: Place,
    expenseCount: Int,
    otherPlaces: List<Place>,
    onDelete: (reassignTo: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedId by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf(false) }
    val selectedName = otherPlaces.find { it.id == selectedId }?.name ?: "No place"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete \"${place.name}\"?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "$expenseCount expense${if (expenseCount != 1) "s" else ""} are assigned to this place.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                Text("Choose where to move these expenses, or leave them with no place.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (otherPlaces.isNotEmpty()) {
                    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                        OutlinedTextField(
                            value = selectedName, onValueChange = {}, readOnly = true,
                            label = { Text("Move to") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                            modifier = Modifier.fillMaxWidth().menuAnchor()
                        )
                        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            DropdownMenuItem(text = { Text("No place") }, onClick = { selectedId = null; expanded = false })
                            otherPlaces.forEach { p ->
                                DropdownMenuItem(text = { Text(p.name) }, onClick = { selectedId = p.id; expanded = false })
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onDelete(selectedId) }) {
                Text(
                    if (selectedId != null) "Move & Delete" else "Remove & Delete",
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun CategoryLinkDialog(
    place: Place,
    allCategories: List<Category>,
    linkedCategoryIds: List<String>,
    onLink: (String) -> Unit,
    onUnlink: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Categories for ${place.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Select which categories this place belongs to:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                allCategories.forEach { cat ->
                    val linked = linkedCategoryIds.contains(cat.id)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Checkbox(
                            checked = linked,
                            onCheckedChange = { checked ->
                                if (checked) onLink(cat.id) else onUnlink(cat.id)
                            }
                        )
                        Text(cat.name, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

@Composable
private fun PlaceLocationDialog(
    place: Place,
    onConfirm: (Double?, Double?, Int?, String?, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var latText by remember { mutableStateOf(place.latitude?.let { "%.7f".format(it) } ?: "") }
    var lonText by remember { mutableStateOf(place.longitude?.let { "%.7f".format(it) } ?: "") }
    var radiusText by remember { mutableStateOf((place.radiusMeters ?: 150).toString()) }
    var aliases by remember { mutableStateOf(place.aliases ?: "") }
    var autoDetect by remember { mutableStateOf(place.autoDetectEnabled) }
    var locationMsg by remember { mutableStateOf<String?>(null) }

    val locationPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val lm = context.getSystemService(android.location.LocationManager::class.java)
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            var captured = false
            for (provider in providers) {
                try {
                    @Suppress("MissingPermission")
                    val loc = lm?.getLastKnownLocation(provider)
                    if (loc != null) {
                        latText = "%.7f".format(loc.latitude)
                        lonText = "%.7f".format(loc.longitude)
                        locationMsg = "Captured: %.5f, %.5f".format(loc.latitude, loc.longitude)
                        captured = true
                        break
                    }
                } catch (_: Exception) {}
            }
            if (!captured) locationMsg = "No cached location. Open Maps briefly to refresh."
        } else locationMsg = "Location permission denied."
    }

    fun captureLocation() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            val lm = context.getSystemService(android.location.LocationManager::class.java)
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            var captured = false
            for (provider in providers) {
                try {
                    @Suppress("MissingPermission")
                    val loc = lm?.getLastKnownLocation(provider)
                    if (loc != null) {
                        latText = "%.7f".format(loc.latitude)
                        lonText = "%.7f".format(loc.longitude)
                        locationMsg = "Captured: %.5f, %.5f".format(loc.latitude, loc.longitude)
                        captured = true
                        break
                    }
                } catch (_: Exception) {}
            }
            if (!captured) locationMsg = "No cached location. Open Maps briefly to refresh GPS."
        } else {
            locationPermLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Location for ${place.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Used only to suggest this place when adding nearby expenses.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(value = latText, onValueChange = { latText = it }, label = { Text("Latitude") }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(value = lonText, onValueChange = { lonText = it }, label = { Text("Longitude") }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(value = radiusText, onValueChange = { radiusText = it }, label = { Text("Radius (meters)") }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(value = aliases, onValueChange = { aliases = it }, label = { Text("Aliases (comma-separated)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = autoDetect, onCheckedChange = { autoDetect = it })
                    Spacer(Modifier.width(8.dp))
                    Text("Enable auto-detection", style = MaterialTheme.typography.bodyMedium)
                }
                OutlinedButton(onClick = { captureLocation() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.MyLocation, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Use current location")
                }
                if (latText.isNotBlank() || lonText.isNotBlank()) {
                    OutlinedButton(onClick = { latText = ""; lonText = ""; locationMsg = null }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Clear, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear location")
                    }
                }
                locationMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val lat = latText.toDoubleOrNull()
                val lon = lonText.toDoubleOrNull()
                val radius = radiusText.toIntOrNull() ?: 150
                onConfirm(lat, lon, radius, aliases.trim().ifBlank { null }, autoDetect)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
