package com.davoyans.expenser.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.davoyans.expenser.BuildConfig

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onCategories: () -> Unit,
    onPlaces: () -> Unit,
    onSubcategories: () -> Unit,
    onMoneySources: () -> Unit,
    onCurrencies: () -> Unit,
    onExchangeRates: () -> Unit,
    onToPayDefaults: () -> Unit,
    onAddExpensePrefs: () -> Unit,
    onImportExport: () -> Unit,
    onAbout: () -> Unit,
    onBudgets: () -> Unit,
    onNeedsReview: () -> Unit,
    onMaintenance: () -> Unit
) {
    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }) }) { padding ->
        LazyColumn(Modifier.padding(padding)) {
            item { SettingsGroup("Manage Data") }
            item { SettingsItem(Icons.Default.Category, "Categories", "Add, edit, reorder categories", onCategories) }
            item { SettingsItem(Icons.Default.Place, "Places", "Manage places per category", onPlaces) }
            item { SettingsItem(Icons.Default.Bookmark, "Subcategories", "Manage subcategories", onSubcategories) }
            item { SettingsItem(Icons.Default.AccountBalanceWallet, "Money Sources", "Cards, cash, bank accounts, e-wallets", onMoneySources) }

            item { SettingsGroup("Currency") }
            item { SettingsItem(Icons.Default.CurrencyExchange, "Currencies", "Add, set default and temporary currencies", onCurrencies) }
            item { SettingsItem(Icons.Default.Sync, "Exchange Rates", "Provider, manual rates, refresh", onExchangeRates) }

            item { SettingsGroup("Spend Less") }
            item { SettingsItem(Icons.Default.Savings, "Monthly Budgets", "Set limits per category, track safe-to-spend", onBudgets) }
            item { SettingsItem(Icons.Default.Inbox, "Needs Review", "Possible duplicates, unusual spending, import alerts", onNeedsReview) }

            item { SettingsGroup("Preferences") }
            item { SettingsItem(Icons.Default.Schedule, "To Pay Defaults", "Default reminder and recurrence", onToPayDefaults) }
            item { SettingsItem(Icons.Default.AddLocation, "Add Expense Preferences", "Nearest-place detection, location", onAddExpensePrefs) }

            item { SettingsGroup("Import & Export") }
            item { SettingsItem(Icons.Default.ImportExport, "Import / Export", "Backups, CSV import/export, and import history", onImportExport) }

            item { SettingsGroup("Maintenance") }
            item { SettingsItem(Icons.Default.Build, "Maintenance", "Find duplicate expenses and run cleanup helpers", onMaintenance) }

            item { SettingsGroup("About") }
            item { SettingsItem(Icons.Default.Info, "About Expenser", "Version ${BuildConfig.VERSION_NAME} · Logs & diagnostics", onAbout) }
        }
    }
}

@Composable
internal fun SettingsGroup(title: String) {
    Text(title, Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun SettingsItem(icon: ImageVector, title: String, subtitle: String = "", onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { Icon(icon, null) },
        headlineContent = { Text(title) },
        supportingContent = if (subtitle.isNotEmpty()) ({ Text(subtitle, style = MaterialTheme.typography.bodySmall) }) else null,
        trailingContent = { Icon(Icons.Default.ChevronRight, null) }
    )
    HorizontalDivider(Modifier.padding(start = 72.dp))
}
