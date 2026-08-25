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
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import com.davoyans.expenser.ShortcutLaunchRequest
import com.davoyans.expenser.PhotoImportLaunchRequest
import com.davoyans.expenser.ExpenserApplication
import com.davoyans.expenser.shortcuts.LauncherShortcutUpdater
import com.davoyans.expenser.ui.photoimport.PhotoImportScreen
import com.davoyans.expenser.ui.photoimport.PhotoImportViewModel
import com.davoyans.expenser.ui.addexpense.AddExpenseScreen
import com.davoyans.expenser.ui.addexpense.AddExpenseViewModel
import com.davoyans.expenser.ui.expenses.ExpensesScreen
import com.davoyans.expenser.ui.expenses.ExpensesViewModel
import com.davoyans.expenser.ui.reports.ReportsScreen
import com.davoyans.expenser.ui.reports.ReportsViewModel
import com.davoyans.expenser.ui.autopay.AutoPayScreen
import com.davoyans.expenser.ui.autopay.AutoPayViewModel
import com.davoyans.expenser.ui.bankimport.BankCsvImportScreen
import com.davoyans.expenser.ui.bankimport.BankCsvImportViewModel
import com.davoyans.expenser.ui.bankimport.ImportHistoryScreen
import com.davoyans.expenser.ui.bankimport.ImportHistoryViewModel
import com.davoyans.expenser.ui.csvimport.ImportCsvScreen
import com.davoyans.expenser.ui.csvimport.ImportCsvViewModel
import com.davoyans.expenser.ui.settings.*
import com.davoyans.expenser.ui.settings.DuplicateExpenseCleanupScreen
import com.davoyans.expenser.ui.settings.DuplicateExpenseCleanupViewModel
import com.davoyans.expenser.ui.settings.MaintenanceScreen
import com.davoyans.expenser.ui.settings.PlaceCleanupScreen
import com.davoyans.expenser.ui.settings.PlaceCleanupViewModel
import com.davoyans.expenser.ui.settings.ImportSettingsScreen
import com.davoyans.expenser.ui.settings.ImportSettingsViewModel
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
private const val ROUTE_EXPENSES = "expenses"
private const val ROUTE_ADD_EXPENSE_NEW = "add_expense_new"
private const val ROUTE_ADD_EXPENSE_SHORTCUT = "add_expense_shortcut"
private const val ROUTE_ADD_EXPENSE_SHORTCUT_PATTERN =
    "add_expense_shortcut?requestId={requestId}&categoryId={categoryId}"

private fun buildShortcutRoute(request: ShortcutLaunchRequest): String {
    val base = "$ROUTE_ADD_EXPENSE_SHORTCUT?requestId=${request.requestId}"
    return request.categoryId?.let { "$base&categoryId=$it" } ?: base
}

private const val ROUTE_PHOTO_IMPORT = "photo_import"
private const val ROUTE_PHOTO_IMPORT_PATTERN = "photo_import?uri={uri}"

private fun buildPhotoImportRoute(request: PhotoImportLaunchRequest): String {
    val encoded = java.net.URLEncoder.encode(request.imageUri.toString(), "UTF-8")
    return "$ROUTE_PHOTO_IMPORT?uri=$encoded"
}

@Composable
fun ExpenserNavHost(
    shortcutRequest: ShortcutLaunchRequest?,
    onShortcutConsumed: () -> Unit,
    photoImportRequest: PhotoImportLaunchRequest? = null,
    onPhotoImportConsumed: () -> Unit = {}
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val app = context.applicationContext as ExpenserApplication
    val c = app.container
    val initialShortcutRequest = remember { shortcutRequest }
    val initialPhotoImportRequest = remember { photoImportRequest }

    LaunchedEffect(shortcutRequest?.requestId) {
        val request = shortcutRequest ?: return@LaunchedEffect
        if (request.requestId == initialShortcutRequest?.requestId) {
            onShortcutConsumed()
            return@LaunchedEffect
        }
        navController.navigate(buildShortcutRoute(request)) {
            launchSingleTop = true
        }
        onShortcutConsumed()
    }

    LaunchedEffect(photoImportRequest?.requestId) {
        val request = photoImportRequest ?: return@LaunchedEffect
        if (request.requestId == initialPhotoImportRequest?.requestId) {
            onPhotoImportConsumed()
            return@LaunchedEffect
        }
        navController.navigate(buildPhotoImportRoute(request)) {
            launchSingleTop = true
        }
        onPhotoImportConsumed()
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEach { tab ->
                    val selected = when {
                        tab == Tab.Add -> currentRoute == ROUTE_ADD_EXPENSE_NEW || currentRoute?.startsWith(ROUTE_ADD_EXPENSE_SHORTCUT) == true || currentRoute?.startsWith("add_expense_edit") == true
                        else -> currentRoute == tab.route || currentRoute?.startsWith(tab.route + "/") == true
                    }
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            if (tab == Tab.Add) {
                                navController.navigate(ROUTE_ADD_EXPENSE_NEW)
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
        NavHost(
            navController,
            startDestination = initialShortcutRequest?.let(::buildShortcutRoute)
                ?: initialPhotoImportRequest?.let(::buildPhotoImportRoute)
                ?: ROUTE_EXPENSES,
            modifier = Modifier.padding(bottom = padding.calculateBottomPadding())
        ) {
            composable(ROUTE_EXPENSES) {
                val vm: ExpensesViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { ExpensesViewModel(c.expenseRepo, c.reportRepo, c.deleteExpenseUseCase, c.categoryRepo, c.subcategoryRepo) }
                })
                ExpensesScreen(vm, onEditExpense = { id -> navController.navigate("add_expense_edit/$id") })
            }

            composable(ROUTE_ADD_EXPENSE_NEW) {
                val vm: AddExpenseViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { AddExpenseViewModel(c.expenseRepo, c.categoryRepo, c.placeRepo, c.subcategoryRepo, c.moneySourceRepo, c.currencyRepo, c.exchangeRateRepo, c.addExpenseUseCase, c.updateExpenseUseCase, c.nearestPlaceDetector, c.addExpensePrefs, c.placeAliasRepo, c.placeUsageRepo, c.logRepo, createSavedStateHandle()) }
                })
                AddExpenseScreen(
                    vm,
                    editId = null,
                    prefillCategoryId = null,
                    shortcutRequestId = null,
                    onBack = { navController.popBackStack() },
                    onSaved = {
                        navController.navigate(ROUTE_EXPENSES) {
                            popUpTo(ROUTE_EXPENSES) { inclusive = false }
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(
                ROUTE_ADD_EXPENSE_SHORTCUT_PATTERN,
                arguments = listOf(
                    navArgument("requestId") { type = NavType.StringType; nullable = true },
                    navArgument("categoryId") { type = NavType.StringType; nullable = true; defaultValue = null }
                )
            ) { backStack ->
                val prefillCategoryId = backStack.arguments?.getString("categoryId")
                val shortcutRequestId = backStack.arguments?.getString("requestId")
                val vm: AddExpenseViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { AddExpenseViewModel(c.expenseRepo, c.categoryRepo, c.placeRepo, c.subcategoryRepo, c.moneySourceRepo, c.currencyRepo, c.exchangeRateRepo, c.addExpenseUseCase, c.updateExpenseUseCase, c.nearestPlaceDetector, c.addExpensePrefs, c.placeAliasRepo, c.placeUsageRepo, c.logRepo, createSavedStateHandle()) }
                })
                AddExpenseScreen(
                    vm,
                    editId = null,
                    prefillCategoryId = prefillCategoryId,
                    shortcutRequestId = shortcutRequestId,
                    onBack = { navController.popBackStack() },
                    onSaved = {
                        navController.navigate(ROUTE_EXPENSES) {
                            popUpTo(backStack.destination.id) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable("add_expense_edit/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) {
                backStack ->
                val id = backStack.arguments?.getString("id") ?: return@composable
                val vm: AddExpenseViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { AddExpenseViewModel(c.expenseRepo, c.categoryRepo, c.placeRepo, c.subcategoryRepo, c.moneySourceRepo, c.currencyRepo, c.exchangeRateRepo, c.addExpenseUseCase, c.updateExpenseUseCase, c.nearestPlaceDetector, c.addExpensePrefs, c.placeAliasRepo, c.placeUsageRepo, c.logRepo, createSavedStateHandle()) }
                })
                AddExpenseScreen(
                    vm,
                    editId = id,
                    prefillCategoryId = null,
                    shortcutRequestId = null,
                    onBack = { navController.popBackStack() },
                    onSaved = {
                        navController.navigate(ROUTE_EXPENSES) {
                            popUpTo(ROUTE_EXPENSES) { inclusive = false }
                            launchSingleTop = true
                        }
                    }
                )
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
                    initializer { ReportsViewModel(c.reportRepo, c.currencyRepo, c.expenseRepo, c.budgetRepo, c.categoryRepo) }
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
                    onImportExport = { navController.navigate("settings/export") },
                    onAbout = { navController.navigate("settings/about") },
                    onBudgets = { navController.navigate("settings/budgets") },
                    onNeedsReview = { navController.navigate("settings/needs_review") },
                    onMaintenance = { navController.navigate("settings/maintenance") }
                )
            }

            composable("settings/maintenance") {
                MaintenanceScreen(
                    onBack = { navController.popBackStack() },
                    onDuplicateExpenses = { navController.navigate("settings/maintenance/duplicate_expenses") }
                )
            }

            composable("settings/categories") {
                val vm: CategoriesViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { CategoriesViewModel(c.categoryRepo, c.expenseRepo, c.subcategoryRepo) }
                })
                CategoriesScreen(vm, onBack = { navController.popBackStack() })
            }

            composable("settings/places") {
                val vm: PlacesViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { PlacesViewModel(c.placeRepo, c.categoryRepo, c.expenseRepo) }
                })
                PlacesScreen(vm, onBack = { navController.popBackStack() }, onCleanup = { navController.navigate("settings/places_cleanup") })
            }

            composable("settings/places_cleanup") {
                val vm: PlaceCleanupViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { PlaceCleanupViewModel(c.placeRepo, c.placeAliasRepo, c.placeMergeHistoryRepo, c.expenseRepo) }
                })
                PlaceCleanupScreen(vm, onBack = { navController.popBackStack() })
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
                    initializer { ExportViewModel(context, c.db, c.expenseRepo, c.logRepo, c.currencyRepo, c.categoryRepo, c.subcategoryRepo, c.placeRepo, c.moneySourceRepo, c.importBatchRepo, c.reviewItemRepo) }
                })
                ExportScreen(
                    vm,
                    onBack = { navController.popBackStack() },
                    onImportMoneyManager = { navController.navigate("settings/import_csv") },
                    onImportBankStatement = { navController.navigate("settings/bank_csv_import") },
                    onImportFromPhoto = { navController.navigate(ROUTE_PHOTO_IMPORT) },
                    onImportHistory = { navController.navigate("settings/import_history") }
                )
            }

            composable("settings/import_settings") {
                val vm: ImportSettingsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { ImportSettingsViewModel(c.db) }
                })
                ImportSettingsScreen(vm, onBack = { navController.popBackStack() })
            }

            composable("settings/about") {
                val vm: AboutViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer {
                        val prefs = context.getSharedPreferences("expenser_settings", android.content.Context.MODE_PRIVATE)
                        AboutViewModel(c.logRepo, prefs)
                    }
                })
                AboutScreen(vm, onBack = { navController.popBackStack() }, onViewLogs = { navController.navigate("settings/diagnostics") })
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

            composable("settings/bank_csv_import") {
                val vm: BankCsvImportViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer {
                        BankCsvImportViewModel(
                            c.expenseRepo, c.categoryRepo, c.placeRepo,
                            c.moneySourceRepo, c.subcategoryRepo,
                            c.importBatchRepo, c.bankImportReminderRepo, c.logRepo,
                            c.placeAliasRepo, c.exchangeRateRepo, c.placeUsageRepo
                        )
                    }
                })
                BankCsvImportScreen(vm, onBack = { navController.popBackStack() })
            }

            composable(
                ROUTE_PHOTO_IMPORT_PATTERN,
                arguments = listOf(navArgument("uri") { type = NavType.StringType; nullable = true; defaultValue = null })
            ) { backStack ->
                val encodedUri = backStack.arguments?.getString("uri")
                val uri = encodedUri?.let { android.net.Uri.parse(java.net.URLDecoder.decode(it, "UTF-8")) }
                val vm: PhotoImportViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer {
                        PhotoImportViewModel(
                            c.expenseRepo, c.categoryRepo, c.placeRepo,
                            c.subcategoryRepo, c.moneySourceRepo,
                            c.placeAliasRepo, c.placeUsageRepo,
                            c.importBatchRepo, c.logRepo
                        )
                    }
                })
                PhotoImportScreen(vm, initialUri = uri, onBack = { navController.popBackStack() })
            }

            composable("settings/import_history") {
                val vm: ImportHistoryViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { ImportHistoryViewModel(c.importBatchRepo, c.expenseRepo, c.logRepo) }
                })
                ImportHistoryScreen(vm, onBack = { navController.popBackStack() })
            }

            composable("settings/budgets") {
                val vm: BudgetsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { BudgetsViewModel(c.budgetRepo, c.categoryRepo, c.currencyRepo) }
                })
                BudgetsScreen(vm, onBack = { navController.popBackStack() })
            }

            composable("settings/needs_review") {
                val vm: NeedsReviewViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer { NeedsReviewViewModel(c.reviewItemRepo) }
                })
                NeedsReviewScreen(vm, onBack = { navController.popBackStack() })
            }

            composable("settings/maintenance/duplicate_expenses") {
                val vm: DuplicateExpenseCleanupViewModel = androidx.lifecycle.viewmodel.compose.viewModel(factory = viewModelFactory {
                    initializer {
                        DuplicateExpenseCleanupViewModel(
                            c.expenseRepo,
                            c.categoryRepo,
                            c.subcategoryRepo,
                            c.placeRepo,
                            c.moneySourceRepo,
                            c.logRepo
                        )
                    }
                })
                DuplicateExpenseCleanupScreen(vm, onBack = { navController.popBackStack() })
            }
        }
    }
}
