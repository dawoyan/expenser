package com.davoyans.expenser.ui.photoimport

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.davoyans.expenser.util.AppConstants
import java.time.format.DateTimeFormatter

private val dateFmt = DateTimeFormatter.ofPattern("MMM d, yyyy")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoImportScreen(vm: PhotoImportViewModel, initialUri: Uri?, onBack: () -> Unit) {
    val state by vm.state.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { vm.start(it, context) }
    }

    LaunchedEffect(initialUri) {
        initialUri?.let { vm.start(it, context) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Import from Photo") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }
            )
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (state.phase) {
                PhotoImportPhase.IDLE -> IdlePhotoScreen(onPickImage = { imagePicker.launch("image/*") })
                PhotoImportPhase.RECOGNIZING -> LoadingPhotoScreen("Reading photo…")
                PhotoImportPhase.CONFIRM_YEAR -> ConfirmYearScreen(state, vm)
                PhotoImportPhase.MATCHING -> LoadingPhotoScreen("Matching with your expenses…")
                PhotoImportPhase.REVIEW -> PhotoReviewScreen(state, vm)
                PhotoImportPhase.APPLYING -> LoadingPhotoScreen("Applying import…")
                PhotoImportPhase.DONE -> PhotoDoneScreen(state, onDone = { vm.reset(); onBack() })
                PhotoImportPhase.ERROR -> ErrorPhotoScreen(state.error ?: "Unknown error", onRetry = { vm.reset() })
            }
        }
    }
}

@Composable
private fun IdlePhotoScreen(onPickImage: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(32.dp))
        Icon(Icons.Default.PhotoCamera, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
        Text("Import from Photo", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Share a screenshot of your transaction list (e.g. from your bank or payment app) to Expenser, or pick one below. Expenser will read the merchant, date, and amount for each row and match them against your expenses.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(onClick = onPickImage, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Image, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Select Photo")
        }
    }
}

@Composable
private fun LoadingPhotoScreen(message: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CircularProgressIndicator()
            Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ErrorPhotoScreen(message: String, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.ErrorOutline, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(12.dp))
        Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRetry) { Text("Try Again") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfirmYearScreen(state: PhotoImportState, vm: PhotoImportViewModel) {
    var yearText by remember(state.year) { mutableStateOf(state.year.toString()) }

    Column(Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Confirm details", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "Screenshots usually don't show the year — confirm it below.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = yearText,
            onValueChange = { txt ->
                yearText = txt
                txt.toIntOrNull()?.let { vm.setYear(it) }
            },
            label = { Text("Year") },
            modifier = Modifier.fillMaxWidth()
        )

        if (state.moneySources.isNotEmpty()) {
            Text("Money source for new expenses", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            var expanded by remember { mutableStateOf(false) }
            val selected = state.moneySources.firstOrNull { it.id == state.selectedMoneySourceId }
            ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                OutlinedTextField(
                    value = selected?.name ?: "Select",
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier.fillMaxWidth().menuAnchor(),
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) }
                )
                ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    state.moneySources.forEach { ms ->
                        DropdownMenuItem(text = { Text(ms.name) }, onClick = { vm.setMoneySource(ms.id); expanded = false })
                    }
                }
            }
        }

        Button(onClick = { vm.confirmYearAndMatch() }, modifier = Modifier.fillMaxWidth()) {
            Text("Continue")
        }
    }
}

@Composable
private fun PhotoReviewScreen(state: PhotoImportState, vm: PhotoImportViewModel) {
    Column(Modifier.fillMaxSize()) {
        val matched = state.matchedRows.count { it.action == PhotoMatchAction.MATCHED_NO_CHANGE }
        val inserted = state.matchedRows.count { it.action == PhotoMatchAction.SUGGEST_INSERT && !it.userSkip }
        val dup = state.matchedRows.count { it.action == PhotoMatchAction.DUPLICATE }
        Surface(tonalElevation = 2.dp) {
            Text(
                "$matched already recorded · $inserted new · $dup duplicate" + if (dup == 1) "" else "s",
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Spacer(Modifier.height(4.dp)) }
            items(state.matchedRows.size) { idx ->
                PhotoRowCard(state, vm, idx)
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
        Surface(tonalElevation = 4.dp) {
            Button(
                onClick = { vm.applyImport() },
                modifier = Modifier.fillMaxWidth().padding(12.dp)
            ) {
                Text("Apply Import")
            }
        }
    }
}

@Composable
private fun PhotoRowCard(state: PhotoImportState, vm: PhotoImportViewModel, index: Int) {
    val mr = state.matchedRows[index]
    val row = mr.row
    val isUnknown = mr.action == PhotoMatchAction.SUGGEST_INSERT &&
        (mr.overrideCategoryId ?: mr.previewCategoryId ?: AppConstants.UNKNOWN_CATEGORY_ID) == AppConstants.UNKNOWN_CATEGORY_ID

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(row.merchantExtracted, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("${row.amountMinor.let { if (row.currencyCode == "AMD") it else it / 100 }} ${row.currencyCode}", style = MaterialTheme.typography.titleSmall)
            }
            Text(
                row.transactionDate?.format(dateFmt) ?: "Date not recognized",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                val (label, color) = when (mr.action) {
                    PhotoMatchAction.MATCHED_NO_CHANGE -> "Already recorded" to MaterialTheme.colorScheme.tertiary
                    PhotoMatchAction.DUPLICATE -> "Duplicate — already imported" to MaterialTheme.colorScheme.outline
                    PhotoMatchAction.SUGGEST_INSERT -> "New expense" to MaterialTheme.colorScheme.primary
                }
                AssistChip(onClick = {}, enabled = false, label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                    colors = AssistChipDefaults.assistChipColors(disabledLabelColor = color))

                if (mr.action == PhotoMatchAction.SUGGEST_INSERT) {
                    if (isUnknown) {
                        var pickerOpen by remember { mutableStateOf(false) }
                        Box(
                            Modifier
                                .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(6.dp))
                                .clickable { pickerOpen = true }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Unknown — tap to set", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                        if (pickerOpen) {
                            CategoryPickerDialog(
                                state = state,
                                onDismiss = { pickerOpen = false },
                                onPick = { catId, subcatId ->
                                    vm.setRowCategory(index, catId, subcatId)
                                    pickerOpen = false
                                }
                            )
                        }
                    } else {
                        var pickerOpen by remember { mutableStateOf(false) }
                        val catId = mr.overrideCategoryId ?: mr.previewCategoryId
                        val catName = state.categories.firstOrNull { it.id == catId }?.name ?: "Category"
                        AssistChip(onClick = { pickerOpen = true }, label = { Text(catName, style = MaterialTheme.typography.labelSmall) })
                        if (pickerOpen) {
                            CategoryPickerDialog(
                                state = state,
                                onDismiss = { pickerOpen = false },
                                onPick = { newCatId, subcatId ->
                                    vm.setRowCategory(index, newCatId, subcatId)
                                    pickerOpen = false
                                }
                            )
                        }
                    }
                }
            }

            if (mr.action != PhotoMatchAction.DUPLICATE) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = mr.userSkip, onCheckedChange = { vm.toggleUserSkip(index) })
                    Text("Skip this row", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun CategoryPickerDialog(state: PhotoImportState, onDismiss: () -> Unit, onPick: (String, String?) -> Unit) {
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose category") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                state.categories.forEach { cat ->
                    val expanded = selectedCategoryId == cat.id
                    Column {
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                selectedCategoryId = cat.id
                                val subcats = state.subcategoriesByCategory[cat.id].orEmpty()
                                if (subcats.isEmpty()) onPick(cat.id, null)
                            }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(cat.icon ?: "", modifier = Modifier.padding(end = 8.dp))
                            Text(cat.name)
                        }
                        if (expanded) {
                            state.subcategoriesByCategory[cat.id].orEmpty().forEach { subcat ->
                                Row(
                                    Modifier.fillMaxWidth().clickable { onPick(cat.id, subcat.id) }.padding(start = 24.dp, top = 4.dp, bottom = 4.dp)
                                ) {
                                    Text(subcat.name, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun PhotoDoneScreen(state: PhotoImportState, onDone: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.CheckCircle, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text("Import complete", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Done") }
    }
}
