package com.davoyans.expenser.di

import android.content.Context
import com.davoyans.expenser.data.db.AppDatabase
import com.davoyans.expenser.data.repository.*
import com.davoyans.expenser.data.repository.AutoPayRepository
import com.davoyans.expenser.data.repository.CalendarSyncRuleRepository
import com.davoyans.expenser.data.repository.NotificationImportRuleRepository
import com.davoyans.expenser.domain.usecase.*
import com.davoyans.expenser.location.SavedCoordinatesNearestPlaceDetector
import com.davoyans.expenser.shortcuts.LauncherShortcutUpdater

class AppContainer(val context: Context) {
    val db = AppDatabase.getInstance(context)

    private val prefs = context.getSharedPreferences("expenser_settings", Context.MODE_PRIVATE)

    val logRepo = LogRepository(db.appLogDao())
    val categoryRepo = CategoryRepository(db.categoryDao())
    val placeRepo = PlaceRepository(db.placeDao(), db.categoryPlaceCrossRefDao())
    val subcategoryRepo = SubcategoryRepository(db.subcategoryDao())
    val moneySourceRepo = MoneySourceRepository(db.moneySourceDao())
    val currencyRepo = CurrencyRepository(db.currencyDao())
    val exchangeRateRepo = ExchangeRateRepository(db.exchangeRateDao(), prefs)
    val calSyncRuleRepo = CalendarSyncRuleRepository(db.calendarSyncRuleDao())
    val notifImportRuleRepo = NotificationImportRuleRepository(db.notificationImportRuleDao())

    val expenseRepo = ExpenseRepository(db.expenseDao(), categoryRepo, placeRepo, subcategoryRepo, moneySourceRepo)
    val toPayRepo = ToPayRepository(db.toPayDao(), categoryRepo, placeRepo, subcategoryRepo, moneySourceRepo)
    val autoPayRepo = AutoPayRepository(db.autoPayDao())
    val reportRepo = ReportRepository(db.expenseDao(), categoryRepo, placeRepo, moneySourceRepo)

    val addExpenseUseCase = AddExpenseUseCase(expenseRepo, logRepo)
    val updateExpenseUseCase = UpdateExpenseUseCase(expenseRepo, logRepo)
    val deleteExpenseUseCase = DeleteExpenseUseCase(expenseRepo, logRepo)
    val createToPayUseCase = CreateToPayUseCase(toPayRepo, logRepo)
    val updateToPayUseCase = UpdateToPayUseCase(toPayRepo, logRepo)
    val markToPayAsPaidUseCase = MarkToPayAsPaidUseCase(toPayRepo, expenseRepo, logRepo)

    val launcherShortcutUpdater = LauncherShortcutUpdater(context, db.expenseDao(), categoryRepo)

    val nearestPlaceDetector = SavedCoordinatesNearestPlaceDetector(
        getPlaces = { db.placeDao().getAllOnce() },
        getCrossRefs = { db.categoryPlaceCrossRefDao().getAllOnce() }
    )

    val toPayDefaultsPrefs get() = prefs
    val addExpensePrefs get() = prefs
}
