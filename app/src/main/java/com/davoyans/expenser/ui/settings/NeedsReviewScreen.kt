package com.davoyans.expenser.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.davoyans.expenser.data.entity.ReviewItemEntity
import com.davoyans.expenser.data.repository.ReviewItemRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ─── ViewModel ────────────────────────────────────────────────────────────────

class NeedsReviewViewModel(private val repo: ReviewItemRepository) : ViewModel() {

    val items: StateFlow<List<ReviewItemEntity>> = repo.getOpen()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun resolve(id: String) = viewModelScope.launch { repo.resolve(id) }
    fun dismiss(id: String) = viewModelScope.launch { repo.dismiss(id) }
    fun delete(id: String) = viewModelScope.launch { repo.delete(id) }
}

// ─── Screen ───────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NeedsReviewScreen(vm: NeedsReviewViewModel, onBack: () -> Unit) {
    val items by vm.items.collectAsState()
    val dateFmt = remember { SimpleDateFormat("d MMM yyyy", Locale.ENGLISH) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Needs Review")
                        if (items.isNotEmpty()) {
                            Badge { Text("${items.size}") }
                        }
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }
            )
        }
    ) { padding ->
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.CheckCircle, null, Modifier.size(48.dp), tint = Color(0xFF4CAF50))
                    Text("All clear — nothing needs review.", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Import suggestions, possible duplicates, and unusual spending will appear here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }
            }
        } else {
            LazyColumn(Modifier.padding(padding)) {
                items(items, key = { it.id }) { item ->
                    ReviewItemCard(
                        item = item,
                        dateText = dateFmt.format(Date(item.createdAt)),
                        onResolve = { vm.resolve(item.id) },
                        onDismiss = { vm.dismiss(item.id) }
                    )
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
        }
    }
}

@Composable
private fun ReviewItemCard(
    item: ReviewItemEntity,
    dateText: String,
    onResolve: () -> Unit,
    onDismiss: () -> Unit
) {
    val (bg, icon, iconTint) = when (item.severity) {
        "IMPORTANT" -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            Icons.Default.ErrorOutline,
            MaterialTheme.colorScheme.error
        )
        "WARNING" -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer,
            Icons.Default.Warning,
            MaterialTheme.colorScheme.tertiary
        )
        else -> Triple(
            MaterialTheme.colorScheme.surfaceVariant,
            Icons.Default.Info,
            MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    val typeLabel = when (item.type) {
        "IMPORT_MISSING" -> "Missing expense"
        "AMOUNT_MISMATCH" -> "Amount mismatch"
        "POSSIBLE_DUPLICATE" -> "Possible duplicate"
        "UNKNOWN_MERCHANT" -> "Unknown merchant"
        "SUBSCRIPTION_DETECTED" -> "Subscription detected"
        "UNUSUAL_SPENDING" -> "Unusual spending"
        else -> item.type
    }

    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = bg)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, null, Modifier.size(18.dp), tint = iconTint)
                Text(typeLabel, style = MaterialTheme.typography.labelSmall, color = iconTint, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text(dateText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(item.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(item.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onResolve, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Check, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Resolve", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Close, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Dismiss", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
