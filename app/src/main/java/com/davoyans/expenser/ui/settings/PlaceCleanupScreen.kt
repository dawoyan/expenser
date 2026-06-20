package com.davoyans.expenser.ui.settings

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.repository.ExpenseRepository
import com.davoyans.expenser.data.repository.PlaceAliasRepository
import com.davoyans.expenser.data.repository.PlaceMergeHistoryRepository
import com.davoyans.expenser.data.repository.PlaceRepository
import com.davoyans.expenser.domain.model.Place
import com.davoyans.expenser.domain.model.PlaceAlias
import com.davoyans.expenser.util.PlaceMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ─── ViewModel ────────────────────────────────────────────────────────────────

data class DuplicateGroupUi(
    val canonical: Place,
    val members: List<Place>,
    val highConfidence: Boolean,
    val expenseCounts: Map<String, Int>,
    val selectedIds: Set<String> = members.map { it.id }.toSet()
)

data class PlaceCleanupState(
    val groups: List<DuplicateGroupUi> = emptyList(),
    val isScanning: Boolean = false,
    val isMerging: Boolean = false,
    val message: String? = null,
    val exportedUri: Uri? = null
)

class PlaceCleanupViewModel(
    private val placeRepo: PlaceRepository,
    private val placeAliasRepo: PlaceAliasRepository,
    private val placeMergeHistoryRepo: PlaceMergeHistoryRepository,
    private val expenseRepo: ExpenseRepository
) : ViewModel() {

    private val _state = MutableStateFlow(PlaceCleanupState())
    val state: StateFlow<PlaceCleanupState> = _state.asStateFlow()

    init { scan() }

    fun scan() = viewModelScope.launch {
        _state.update { it.copy(isScanning = true, groups = emptyList()) }
        val places = placeRepo.getActiveCanonicalOnce()
        val aliases = placeAliasRepo.getAll()
        val expenseCounts = places.associate { p -> p.id to expenseRepo.countByPlace(p.id) }

        val groups = PlaceMatcher.suggestDuplicateGroups(places, aliases, expenseCounts)
        val uiGroups = groups.map { g ->
            val counts = g.members.associate { m -> m.id to (expenseCounts[m.id] ?: 0) }
            DuplicateGroupUi(g.suggestedCanonical, g.members, g.highConfidence, counts)
        }
        _state.update { it.copy(isScanning = false, groups = uiGroups) }
    }

    fun toggleMember(groupIndex: Int, placeId: String) {
        val groups = _state.value.groups.toMutableList()
        val g = groups[groupIndex]
        val newSelected = if (placeId in g.selectedIds) g.selectedIds - placeId else g.selectedIds + placeId
        groups[groupIndex] = g.copy(selectedIds = newSelected)
        _state.update { it.copy(groups = groups) }
    }

    fun setCanonical(groupIndex: Int, place: Place) {
        val groups = _state.value.groups.toMutableList()
        groups[groupIndex] = groups[groupIndex].copy(canonical = place)
        _state.update { it.copy(groups = groups) }
    }

    fun mergeGroup(groupIndex: Int) = viewModelScope.launch {
        val g = _state.value.groups.getOrNull(groupIndex) ?: return@launch
        _state.update { it.copy(isMerging = true) }
        val canonical = g.canonical
        val toMerge = g.members.filter { it.id != canonical.id && it.id in g.selectedIds }
        var totalExpenses = 0
        toMerge.forEach { dup ->
            val affected = placeRepo.mergeInto(dup.id, canonical.id, expenseRepo)
            totalExpenses += affected
            placeMergeHistoryRepo.record(
                fromPlaceId = dup.id,
                toPlaceId = canonical.id,
                fromName = dup.name,
                toName = canonical.name,
                reason = "USER_MERGE",
                affectedExpenses = affected,
                affectedAliases = placeAliasRepo.countForPlace(dup.id)
            )
        }
        // Remove merged group
        val newGroups = _state.value.groups.toMutableList().also { it.removeAt(groupIndex) }
        _state.update {
            it.copy(
                isMerging = false,
                groups = newGroups,
                message = "Merged ${toMerge.size} places into \"${canonical.name}\" · $totalExpenses expenses updated"
            )
        }
    }

    fun skipGroup(groupIndex: Int) {
        val newGroups = _state.value.groups.toMutableList().also { it.removeAt(groupIndex) }
        _state.update { it.copy(groups = newGroups) }
    }

    fun exportPlacesCsv(context: Context) = viewModelScope.launch(Dispatchers.IO) {
        try {
            val places = placeRepo.getAllOnce()
            val aliases = placeAliasRepo.getAll()
            val history = placeMergeHistoryRepo.getAll()
            val expenseCounts = places.associate { p -> p.id to expenseRepo.countByPlace(p.id) }

            val dateStr = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val dir = context.getExternalFilesDir("exports") ?: context.filesDir

            // places.csv
            val placesCsv = dir.resolve("places_$dateStr.csv")
            placesCsv.bufferedWriter().use { w ->
                w.write("id,name,normalizedKey,isActive,mergedIntoPlaceId,latitude,longitude,radiusMeters,createdAt,updatedAt,expenseCount\n")
                places.forEach { p ->
                    w.write("${p.id},\"${p.name.replace("\"","\"\"")}\",${p.normalizedKey},${if (p.isActive) 1 else 0},${p.mergedIntoPlaceId ?: ""},${p.latitude ?: ""},${p.longitude ?: ""},${p.radiusMeters ?: ""},,${expenseCounts[p.id] ?: 0}\n")
                }
            }

            // place_aliases.csv
            val aliasesCsv = dir.resolve("place_aliases_$dateStr.csv")
            aliasesCsv.bufferedWriter().use { w ->
                w.write("id,placeId,canonicalPlaceName,aliasText,normalizedAliasKey,source,useCount\n")
                val placeById = places.associateBy { it.id }
                aliases.forEach { a ->
                    val pName = placeById[a.placeId]?.name ?: ""
                    w.write("${a.id},${a.placeId},\"${pName.replace("\"","\"\"")}\",\"${a.aliasText.replace("\"","\"\"")}\",${a.normalizedAliasKey},${a.source},${a.useCount}\n")
                }
            }

            // place_merge_history.csv
            val historyCsv = dir.resolve("place_merge_history_$dateStr.csv")
            historyCsv.bufferedWriter().use { w ->
                w.write("id,fromPlaceId,fromName,toPlaceId,toName,reason,affectedExpenseCount,affectedAliasCount,createdAt\n")
                history.forEach { h ->
                    w.write("${h.id},${h.fromPlaceId},\"${h.fromName.replace("\"","\"\"")}\",${h.toPlaceId},\"${h.toName.replace("\"","\"\"")}\",${h.reason},${h.affectedExpenseCount},${h.affectedAliasCount},${h.createdAt}\n")
                }
            }

            withContext(Dispatchers.Main) {
                _state.update { it.copy(message = "Exported to ${dir.absolutePath}") }
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                _state.update { it.copy(message = "Export failed: ${e.message}") }
            }
        }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }
}

// ─── Screen ───────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaceCleanupScreen(vm: PlaceCleanupViewModel, onBack: () -> Unit) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    var mergeConfirmIndex by remember { mutableStateOf<Int?>(null) }

    state.message?.let { msg ->
        LaunchedEffect(msg) {
            kotlinx.coroutines.delay(4000)
            vm.clearMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Clean Up Duplicate Places") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } },
                actions = {
                    IconButton(onClick = { vm.scan() }) { Icon(Icons.Default.Refresh, "Rescan") }
                    IconButton(onClick = { vm.exportPlacesCsv(context) }) { Icon(Icons.Default.FileDownload, "Export CSV") }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding)) {
            state.message?.let { msg ->
                Card(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
                ) {
                    Text(msg, Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                }
            }

            if (state.isScanning) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator()
                        Text("Scanning for duplicates…", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            } else if (state.groups.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(32.dp)) {
                        Icon(Icons.Default.CheckCircle, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                        Text("No duplicate groups found.", style = MaterialTheme.typography.titleSmall)
                        Text("All your places look unique.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                LazyColumn {
                    itemsIndexed(state.groups) { idx, group ->
                        DuplicateGroupCard(
                            group = group,
                            groupIndex = idx,
                            onToggleMember = { placeId -> vm.toggleMember(idx, placeId) },
                            onSetCanonical = { place -> vm.setCanonical(idx, place) },
                            onMerge = { mergeConfirmIndex = idx },
                            onSkip = { vm.skipGroup(idx) }
                        )
                    }
                    item { Spacer(Modifier.height(80.dp)) }
                }
            }
        }
    }

    mergeConfirmIndex?.let { idx ->
        val g = state.groups.getOrNull(idx) ?: run { mergeConfirmIndex = null; return@let }
        val toMerge = g.members.filter { it.id != g.canonical.id && it.id in g.selectedIds }
        val totalExpenses = toMerge.sumOf { g.expenseCounts[it.id] ?: 0 }
        AlertDialog(
            onDismissRequest = { mergeConfirmIndex = null },
            title = { Text("Merge ${toMerge.size} place${if (toMerge.size != 1) "s" else ""} into \"${g.canonical.name}\"?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Places to be merged:")
                    toMerge.forEach { p ->
                        Text("• ${p.name} (${g.expenseCounts[p.id] ?: 0} expenses)", style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "$totalExpenses expense${if (totalExpenses != 1) "s" else ""} will be reassigned to \"${g.canonical.name}\". Old names become aliases.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.mergeGroup(idx)
                    mergeConfirmIndex = null
                }) { Text("Merge", color = MaterialTheme.colorScheme.primary) }
            },
            dismissButton = { TextButton(onClick = { mergeConfirmIndex = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun DuplicateGroupCard(
    group: DuplicateGroupUi,
    groupIndex: Int,
    onToggleMember: (String) -> Unit,
    onSetCanonical: (Place) -> Unit,
    onMerge: () -> Unit,
    onSkip: () -> Unit
) {
    val confidence = if (group.highConfidence) "High confidence" else "Medium confidence"
    val confColor = if (group.highConfidence) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary

    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Possible duplicates", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(confidence, style = MaterialTheme.typography.labelSmall, color = confColor)
            }
            Text("Canonical: ${group.canonical.name}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)

            group.members.forEach { place ->
                val isCanonical = place.id == group.canonical.id
                val isSelected = place.id in group.selectedIds
                val count = group.expenseCounts[place.id] ?: 0
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!isCanonical) {
                        Checkbox(checked = isSelected, onCheckedChange = { onToggleMember(place.id) }, modifier = Modifier.size(32.dp))
                    } else {
                        Icon(Icons.Default.Star, null, Modifier.size(32.dp).padding(6.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(place.name, style = MaterialTheme.typography.bodyMedium, fontWeight = if (isCanonical) FontWeight.Bold else FontWeight.Normal)
                        Text("$count expenses", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!isCanonical) {
                        TextButton(onClick = { onSetCanonical(place) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text("Set canonical", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onSkip, modifier = Modifier.weight(1f)) {
                    Text("Keep separate")
                }
                Button(
                    onClick = onMerge,
                    modifier = Modifier.weight(1f),
                    enabled = group.members.count { it.id != group.canonical.id && it.id in group.selectedIds } > 0
                ) {
                    Icon(Icons.Default.MergeType, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Merge selected")
                }
            }
        }
    }
}

