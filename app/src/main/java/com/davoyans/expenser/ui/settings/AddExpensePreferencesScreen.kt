package com.davoyans.expenser.ui.settings

import android.content.SharedPreferences
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class AddExpensePreferencesViewModel(private val prefs: SharedPreferences) : ViewModel() {
    companion object {
        const val PREF_NEAREST_PLACE = "nearest_place_enabled"
        const val PREF_NEAREST_RADIUS = "nearest_place_default_radius"
        const val PREF_ASK_BEFORE_APPLY = "nearest_place_ask_before_apply"
    }

    private val _nearestPlaceEnabled = MutableStateFlow(prefs.getBoolean(PREF_NEAREST_PLACE, false))
    val nearestPlaceEnabled = _nearestPlaceEnabled.asStateFlow()

    private val _defaultRadius = MutableStateFlow(prefs.getInt(PREF_NEAREST_RADIUS, 150))
    val defaultRadius = _defaultRadius.asStateFlow()

    private val _askBeforeApply = MutableStateFlow(prefs.getBoolean(PREF_ASK_BEFORE_APPLY, true))
    val askBeforeApply = _askBeforeApply.asStateFlow()

    fun setNearestPlaceEnabled(v: Boolean) { prefs.edit().putBoolean(PREF_NEAREST_PLACE, v).apply(); _nearestPlaceEnabled.value = v }
    fun setDefaultRadius(r: Int) { prefs.edit().putInt(PREF_NEAREST_RADIUS, r).apply(); _defaultRadius.value = r }
    fun setAskBeforeApply(v: Boolean) { prefs.edit().putBoolean(PREF_ASK_BEFORE_APPLY, v).apply(); _askBeforeApply.value = v }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddExpensePreferencesScreen(vm: AddExpensePreferencesViewModel, onBack: () -> Unit) {
    val nearestPlaceEnabled by vm.nearestPlaceEnabled.collectAsState()
    val defaultRadius by vm.defaultRadius.collectAsState()
    val askBeforeApply by vm.askBeforeApply.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Add Expense Preferences") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }
            )
        }
    ) { padding ->
        LazyColumn(Modifier.padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text("Nearest Place Detection", style = MaterialTheme.typography.titleSmall)
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text("Enable nearest-place prefill", style = MaterialTheme.typography.bodyLarge)
                                Text("Uses current GPS location to suggest nearby saved shops", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = nearestPlaceEnabled, onCheckedChange = { vm.setNearestPlaceEnabled(it) })
                        }

                        if (nearestPlaceEnabled) {
                            HorizontalDivider()
                            Text("Permission note: Expenser only requests foreground location while you are adding an expense. Background location is never requested.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            HorizontalDivider()
                            Text("Default detection radius: ${defaultRadius}m", style = MaterialTheme.typography.bodyMedium)
                            Slider(value = defaultRadius.toFloat(), onValueChange = { vm.setDefaultRadius(it.toInt()) }, valueRange = 50f..500f, steps = 8)
                            HorizontalDivider()
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text("Ask before applying detected place", style = MaterialTheme.typography.bodyMedium)
                                    Text("Show a confirmation chip instead of silently prefilling", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(checked = askBeforeApply, onCheckedChange = { vm.setAskBeforeApply(it) })
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
}
