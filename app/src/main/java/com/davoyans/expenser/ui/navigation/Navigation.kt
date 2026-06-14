package com.davoyans.expenser.ui.navigation

import android.content.Intent
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import com.davoyans.expenser.ExpenserApplication
import com.davoyans.expenser.shortcuts.LauncherShortcutUpdater
import com.davoyans.expenser.ui.addexpense.AddExpenseScreen
import com.davoyans.expenser.ui.addexpense.AddExpenseViewModel
import com.davoyans.expenser.ui.expenses.ExpensesScreen
import com.davoyans.expenser.ui.expenses.ExpensesViewModel
import com.davoyans.expenser.ui.reports.ReportsScreen
import com.davoyans.expenser.ui.reports.ReportsViewModel
import com.davoyans.expenser.ui.autopay.AutoPayScreen
import com.davoyans.expenser.ui.autopay.AutoPayViewModel
import com.davoyans.expenser.ui.csvimport.ImportCsvScreen
import com.davoyans.expenser.ui.csvimport.ImportCsvViewModel
import com.davoyans.expenser.ui.settings.*
import com.davoyans.expenser.ui.topay.ToPayScreen
import com.davoyans.expenser.ui.topay.ToPayViewModel
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.activity.ComponentActivity

private sealed class Tab(val route: String, val label: String, val icon: ImageVector) {
    object Expenses : Tab("expenses", "Expenses", Icons.Default.Receipt)
    object Add : Tab("add", "Add", Icons.Default.AddCircle)
    object ToPay : Tab("topay", "To Pay", Icons.Default.Schedule)
    object Reports : Tab("reports", "Reports", Icons.Default.BarChart)
    object Settings : Tab("settings", "Settings", Icons.Default.Settings)
}

private val tabs = listOf(Tab.Expenses, Tab.Add, Tab.ToPay, Tab.Reports, Tab.Settings)

@Composable
fun ExpenserNavHost() {
    val navController = rememberNavController()
    val context = LocalContext.current
    val app = context.applicationContext as ExpenserApplication
    val c = app.container

    // Handle launcher shortcut deep link
    val prefillCategoryId = remember {
        val activity = context as? ComponentActivity
        activity?.intent?.let { intent ->
            if (intent.action == LauncherShortcutUpdater.ACTION_ADD_EXPENSE) {
                intent.getStringExtra(LauncherShortcutUpdater.EXTRA_CATEGORY_ID)
            } else null
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEach { tab ->
                    val selected = when {
                        tab == Tab.Add -> currentRoute == "add_expense_new" || currentRoute == "add_expense_shortcut" || currentRoute?.startsWith("add_expense_edit") == true
                        else -> currentRoute == tab.route || currentRoute?.startsWith(tab.route + "/") == true
                    }
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            if (tab == Tab.Add) {
                                navController.navigate("add_expense_new")
                            } else {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        },
                        icon = { Icon(tab.icon, null) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { padding ->
        NavHost(navController, startDestination = if (prefillCategoryId != null) "add_expense_shortcut" else "expenses", modifier = Modifier.padding(bottom = padding.calculateBottomPadding())) {
            composable("expenses") {
                val vm: ExpensesViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { ExpensesViewModel(c.expenseRepo, c.reportRepo, c.deleteExpenseUseCase, c.categoryRepo, c.subcategoryRepo) }
                })
                ExpensesScreen(vm, onEditExpense = { id -> navController.navigate("add_expense_edit/$id") })
            }

            composable("add_expense_new") {
                val vm: AddExpenseViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { AddExpenseViewModel(c.expenseRepo, c.categoryRepo, c.placeRepo, c.subcategoryRepo, c.moneySourceRepo, c.currencyRepo, c.exchangeRateRepo, c.addExpenseUseCase, c.updateExpenseUseCase, c.nearestPlaceDetector, c.addExpensePrefs) }
                })
                AddExpenseScreen(vm, editId = null, prefillCategoryId = null, onBack = { navController.popBackStack() })
            }

            composable("add_expense_shortcut") {
                val vm: AddExpenseViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { AddExpenseViewModel(c.expenseRepo, c.categoryRepo, c.placeRepo, c.subcategoryRepo, c.moneySourceRepo, c.currencyRepo, c.exchangeRateRepo, c.addExpenseUseCase, c.updateExpenseUseCase, c.nearestPlaceDetector, c.addExpensePrefs) }
                })
                AddExpenseScreen(vm, editId = null, prefillCategoryId = prefillCategoryId, onBack = { navController.popBackStack() })
            }

            composable("add_expense_edit/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { backStack ->
                val id = backStack.arguments?.getString("id") ?: return@composable
                val vm: AddExpenseViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { AddExpenseViewModel(c.expenseRepo, c.categoryRepo, c.placeRepo, c.subcategoryRepo, c.moneySourceRepo, c.currencyRepo, c.exchangeRateRepo, c.addExpenseUseCase, c.updateExpenseUseCase, c.nearestPlaceDetector, c.addExpensePrefs) }
                })
                AddExpenseScreen(vm, editId = id, prefillCategoryId = null, onBack = { navController.popBackStack() })
            }

            composable("topay") {
                val vm: ToPayViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { ToPayViewModel(c.toPayRepo, c.categoryRepo, c.placeRepo, c.moneySourceRepo, c.createToPayUseCase, c.updateToPayUseCase, c.markToPayAsPaidUseCase) }
                })
                val autoPayVm: AutoPayViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { AutoPayViewModel(c.autoPayRepo, c.categoryRepo, c.moneySourceRepo, c.placeRepo, c.subcategoryRepo) }
                })
                ToPayScreen(vm, c.categoryRepo, c.placeRepo, c.moneySourceRepo, onAutoPayTab = {
                    AutoPayScreen(autoPayVm, onBack = { navController.popBackStack() })
                })
            }

            composable("reports") {
                val vm: ReportsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { ReportsViewModel(c.reportRepo, c.currencyRepo, c.expenseRepo) }
                })
                ReportsScreen(vm)
            }

            composable("settings") {
                SettingsScreen(
                    onCategories = { navController.navigate("settings/categories") },
                    onPlaces = { navController.navigate("settings/places") },
                    onSubcategories = { navController.navigate("settings/subcategories") },
                    onMoneySources = { navController.navigate("settings/money_sources") },
                    onCurrencies = { navController.navigate("settings/currencies") },
                    onExchangeRates = { navController.navigate("settings/exchange_rates") },
                    onToPayDefaults = { navController.navigate("settings/topay_defaults") },
                    onAddExpensePrefs = { navController.navigate("settings/add_expense_prefs") },
                    onExport = { navController.navigate("settings/export") },
                    onDiagnostics = { navController.navigate("settings/diagnostics") },
                    onImportCsv = { navController.navigate("settings/import_csv") },
                    onAutoExport = { navController.navigate("settings/auto_export") }
                )
            }

            composable("settings/categories") {
                val vm: CategoriesViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { CategoriesViewModel(c.categoryRepo) }
                })
                CategoriesScreen(vm, onBack = { navController.popBackStack() })
            }

            composable("settings/places") {
                val vm: PlacesViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { PlacesViewModel(c.placeRepo, c.categoryRepo, c.expenseRepo) }
                })
                PlacesScreen(vm, onBack = { navController.popBackStack() })
            }

            composable("settings/subcategories") {
                val vm: SubcategoriesViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { SubcategoriesViewModel(c.subcategoryRepo, c.categoryRepo, c.expenseRepo) }
                })
                SubcategoriesScreen(vm, onBack = { navController.popBackStack() })
            }

            composable("settings/money_sources") {
                val vm: MoneySourcesViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { MoneySourcesViewModel(c.moneySourceRepo) }
                })
                MoneySourcesScreen(vm, onBack = { navController.popBackStack() })
            }

            composable("settings/currencies") {
                val vm: CurrenciesViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { CurrenciesViewModel(c.currencyRepo, c.exchangeRateRepo) }
                })
                CurrenciesScreen(vm, onBack = { navController.popBackStack() })
            }

            composable("settings/exchange_rates") {
                val vm: ExchangeRatesViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { ExchangeRatesViewModel(context, c.exchangeRateRepo, c.currencyRepo) }
                })
                ExchangeRatesScreen(vm, onBack = { navController.popBackStack() })
            }

            composable("settings/topay_defaults") {
                val vm: ToPayDefaultsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { ToPayDefaultsViewModel(c.toPayDefaultsPrefs) }
                })
                ToPayDefaultsScreen(vm, onBack = { navController.popBackStack() })
            }

            composable("settings/add_expense_prefs") {
                val vm: AddExpensePreferencesViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { AddExpensePreferencesViewModel(c.addExpensePrefs) }
                })
                AddExpensePreferencesScreen(vm, onBack = { navController.popBackStack() })
            }

            composable("settings/export") {
                val vm: ExportViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { ExportViewModel(context, c.expenseRepo, c.logRepo, c.toPayRepo, c.currencyRepo, c.exchangeRateRepo) }
                })
                ExportScreen(vm, onBack = { navController.popBackStack() })
            }

            composable("settings/diagnostics") {
                val vm: DiagnosticsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { DiagnosticsViewModel(c.logRepo) }
                })
                DiagnosticsScreen(vm, onBack = { navController.popBackStack() })
            }

            composable("settings/import_csv") {
                val vm: ImportCsvViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer {
                        ImportCsvViewModel(
                            c.expenseRepo,
                            c.categoryRepo,
                            c.placeRepo,
                            c.moneySourceRepo,
                            c.subcategoryRepo
                        )
                    }
                })
                ImportCsvScreen(vm, onBack = { navController.popBackStack() })
            }

            composable("settings/auto_export") {
                val vm: AutoExportViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { AutoExportViewModel(c.expenseRepo, c.categoryRepo, c.moneySourceRepo, c.placeRepo, c.subcategoryRepo, c.toPayRepo, c.autoPayRepo, c.currencyRepo, c.exchangeRateRepo) }
                })
                AutoExportScreen(vm, onBack = { navController.popBackStack() })
            }
        }
    }
}
