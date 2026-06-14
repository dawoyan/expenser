package com.davoyans.expenser.shortcuts

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.davoyans.expenser.MainActivity
import com.davoyans.expenser.R
import com.davoyans.expenser.data.dao.ExpenseDao
import com.davoyans.expenser.data.repository.CategoryRepository
import java.time.Instant
import java.time.temporal.ChronoUnit

class LauncherShortcutUpdater(
    private val context: Context,
    private val expenseDao: ExpenseDao,
    private val categoryRepo: CategoryRepository
) {
    companion object {
        private const val TAG = "ShortcutUpdater"
        const val ACTION_ADD_EXPENSE = "com.davoyans.expenser.ACTION_ADD_EXPENSE"
        const val EXTRA_CATEGORY_ID = "categoryId"
        const val EXTRA_SOURCE = "source"
        const val SOURCE_LAUNCHER = "launcherShortcut"
    }

    suspend fun update() {
        Log.d(TAG, "shortcut_update_started")
        try {
            if (ShortcutManagerCompat.getMaxShortcutCountPerActivity(context) == 0) {
                Log.d(TAG, "shortcuts_not_supported")
                return
            }

            val topCategories = getTopCategories()
            val activeCategories = categoryRepo.getAllOnce().filter { it.isActive }.associateBy { it.id }

            val shortcuts = if (topCategories.isEmpty()) {
                listOf(buildGenericShortcut())
            } else {
                topCategories.take(4).mapNotNull { (catId, _) ->
                    val cat = activeCategories[catId] ?: return@mapNotNull null
                    buildCategoryShortcut(catId, cat.name)
                }.ifEmpty { listOf(buildGenericShortcut()) }
            }

            ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
            Log.d(TAG, "shortcut_update_succeeded count=${shortcuts.size}")
        } catch (e: Exception) {
            Log.e(TAG, "shortcut_update_failed err=${e.message}")
        }
    }

    private suspend fun getTopCategories(): List<Pair<String, Int>> {
        val now = Instant.now().toEpochMilli()
        val cutoff90 = Instant.now().minus(90, ChronoUnit.DAYS).toEpochMilli()
        val recent = expenseDao.expenseByCategoryAllCurrencies(cutoff90, now)
            .filter { it.count > 0 }
        if (recent.size >= 2) return recent.map { it.categoryId to it.count }

        val allTime = expenseDao.expenseByCategoryAllTime()
            .filter { it.count > 0 }
        return allTime.map { it.categoryId to it.count }
    }

    private fun buildCategoryShortcut(catId: String, catName: String): ShortcutInfoCompat {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_ADD_EXPENSE
            putExtra(EXTRA_CATEGORY_ID, catId)
            putExtra(EXTRA_SOURCE, SOURCE_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return ShortcutInfoCompat.Builder(context, "cat_$catId")
            .setShortLabel(catName)
            .setLongLabel("Add $catName")
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(intent)
            .build()
    }

    private fun buildGenericShortcut(): ShortcutInfoCompat {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_ADD_EXPENSE
            putExtra(EXTRA_SOURCE, SOURCE_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return ShortcutInfoCompat.Builder(context, "add_expense_generic")
            .setShortLabel("Add Expense")
            .setLongLabel("Add a new expense")
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
            .setIntent(intent)
            .build()
    }
}
