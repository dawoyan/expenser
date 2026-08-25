package com.davoyans.expenser.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.davoyans.expenser.data.dao.*
import com.davoyans.expenser.data.entity.*
import com.davoyans.expenser.data.entity.AutoPayEntity
import com.davoyans.expenser.data.entity.AutoPayOccurrenceEntity
import com.davoyans.expenser.data.entity.BankImportReminderEntity
import com.davoyans.expenser.data.entity.BankCsvTemplateEntity
import com.davoyans.expenser.data.entity.BudgetEntity
import com.davoyans.expenser.data.entity.ImportBatchEntity
import com.davoyans.expenser.data.entity.ImportRowEntity
import com.davoyans.expenser.data.entity.MerchantRuleEntity
import com.davoyans.expenser.data.entity.PlaceFactory
import com.davoyans.expenser.data.entity.PlaceAliasEntity
import com.davoyans.expenser.data.entity.PlaceMergeHistoryEntity
import com.davoyans.expenser.data.entity.PlaceUsageEntity
import com.davoyans.expenser.data.entity.ReviewItemEntity
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@Database(
    entities = [
        ExpenseEntity::class,
        CategoryEntity::class,
        PlaceEntity::class,
        CategoryPlaceCrossRefEntity::class,
        SubcategoryEntity::class,
        MoneySourceEntity::class,
        ToPayEntity::class,
        AppLogEntity::class,
        CurrencyEntity::class,
        ExchangeRateEntity::class,
        AutoPayEntity::class,
        AutoPayOccurrenceEntity::class,
        BankImportReminderEntity::class,
        BankCsvTemplateEntity::class,
        ImportBatchEntity::class,
        ImportRowEntity::class,
        BudgetEntity::class,
        ReviewItemEntity::class,
        MerchantRuleEntity::class,
        PlaceAliasEntity::class,
        PlaceMergeHistoryEntity::class,
        PlaceUsageEntity::class
    ],
    version = 22,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun expenseDao(): ExpenseDao
    abstract fun categoryDao(): CategoryDao
    abstract fun placeDao(): PlaceDao
    abstract fun categoryPlaceCrossRefDao(): CategoryPlaceCrossRefDao
    abstract fun subcategoryDao(): SubcategoryDao
    abstract fun moneySourceDao(): MoneySourceDao
    abstract fun toPayDao(): ToPayDao
    abstract fun appLogDao(): AppLogDao
    abstract fun currencyDao(): CurrencyDao
    abstract fun exchangeRateDao(): ExchangeRateDao
    abstract fun autoPayDao(): AutoPayDao
    abstract fun bankImportReminderDao(): BankImportReminderDao
    abstract fun bankCsvTemplateDao(): BankCsvTemplateDao
    abstract fun importBatchDao(): ImportBatchDao
    abstract fun importRowDao(): ImportRowDao
    abstract fun budgetDao(): BudgetDao
    abstract fun reviewItemDao(): ReviewItemDao
    abstract fun merchantRuleDao(): MerchantRuleDao
    abstract fun placeAliasDao(): PlaceAliasDao
    abstract fun placeMergeHistoryDao(): PlaceMergeHistoryDao
    abstract fun placeUsageDao(): PlaceUsageDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE categories ADD COLUMN color TEXT DEFAULT NULL")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS auto_pay (
                        id TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        amountMinor INTEGER NOT NULL,
                        currencyCode TEXT NOT NULL,
                        categoryId TEXT NOT NULL,
                        placeId TEXT,
                        subcategoryId TEXT,
                        moneySourceId TEXT NOT NULL,
                        recurrenceType TEXT NOT NULL,
                        dueDayOfMonth INTEGER,
                        dueMonth INTEGER,
                        note TEXT,
                        isActive INTEGER NOT NULL DEFAULT 1,
                        isPaused INTEGER NOT NULL DEFAULT 0,
                        nextDueDate TEXT NOT NULL,
                        lastGeneratedAt INTEGER,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS auto_pay_occurrence (
                        id TEXT NOT NULL PRIMARY KEY,
                        autoPayId TEXT NOT NULL,
                        dueDate TEXT NOT NULL,
                        expenseId TEXT,
                        status TEXT NOT NULL,
                        generatedAt INTEGER,
                        errorMessage TEXT,
                        createdAt INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_auto_pay_occ ON auto_pay_occurrence(autoPayId, dueDate)")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE expenses ADD COLUMN sourceAutoPayId TEXT")
                try {
                    val now = System.currentTimeMillis()
                    val autoId = UUID.randomUUID().toString()
                    val subId = UUID.randomUUID().toString()
                    db.execSQL("INSERT INTO categories (id, name, sortOrder, isActive, color, createdAt, updatedAt) SELECT '$autoId', 'Auto', 90, 1, '#607D8B', $now, $now WHERE NOT EXISTS (SELECT 1 FROM categories WHERE name = 'Auto')")
                    db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, sortOrder, isActive, createdAt, updatedAt) SELECT '$subId', (SELECT id FROM categories WHERE name = 'Auto' LIMIT 1), NULL, 'Subscription', 1, 1, $now, $now WHERE NOT EXISTS (SELECT 1 FROM subcategories WHERE name = 'Subscription')")
                } catch (_: Exception) {}
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE expenses RENAME TO expenses_old")
                db.execSQL("CREATE TABLE `expenses` (`id` TEXT NOT NULL, `amountMinor` INTEGER NOT NULL, `currencyCode` TEXT NOT NULL, `categoryId` TEXT NOT NULL, `placeId` TEXT, `subcategoryId` TEXT, `moneySourceId` TEXT NOT NULL, `note` TEXT, `expenseDateTime` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `sourceType` TEXT NOT NULL, `linkedToPayId` TEXT, `isDeleted` INTEGER NOT NULL, `originalAmountMinor` INTEGER NOT NULL, `originalCurrencyCode` TEXT NOT NULL, `defaultCurrencyCodeAtSave` TEXT, `defaultEquivalentAmountMinorAtSave` INTEGER, `exchangeRateUsed` REAL, `exchangeRateProviderUsed` TEXT, `exchangeRateDate` TEXT, `sourceAutoPayId` TEXT, PRIMARY KEY(`id`))")
                db.execSQL("INSERT INTO expenses SELECT * FROM expenses_old")
                db.execSQL("DROP TABLE expenses_old")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_categoryId` ON `expenses` (`categoryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_placeId` ON `expenses` (`placeId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_moneySourceId` ON `expenses` (`moneySourceId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_expenseDateTime` ON `expenses` (`expenseDateTime`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_isDeleted` ON `expenses` (`isDeleted`)")
                try {
                    db.execSQL("DROP INDEX IF EXISTS idx_auto_pay_occ")
                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_auto_pay_occurrence_autoPayId_dueDate` ON `auto_pay_occurrence` (`autoPayId`, `dueDate`)")
                } catch (_: Exception) {}
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS category_place_cross_ref (
                        categoryId TEXT NOT NULL,
                        placeId TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        PRIMARY KEY(categoryId, placeId)
                    )
                """.trimIndent())
                db.execSQL("""
                    INSERT OR IGNORE INTO category_place_cross_ref (categoryId, placeId, createdAt)
                    SELECT categoryId, id, createdAt FROM places
                    WHERE categoryId IS NOT NULL AND categoryId != ''
                """.trimIndent())
                db.execSQL("ALTER TABLE places RENAME TO places_old")
                db.execSQL("""
                    CREATE TABLE places (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        sortOrder INTEGER NOT NULL,
                        isActive INTEGER NOT NULL,
                        latitude REAL,
                        longitude REAL,
                        radiusMeters INTEGER DEFAULT 150,
                        aliases TEXT,
                        autoDetectEnabled INTEGER NOT NULL DEFAULT 1,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("""
                    INSERT INTO places (id, name, sortOrder, isActive, latitude, longitude, radiusMeters, aliases, autoDetectEnabled, createdAt, updatedAt)
                    SELECT id, name, sortOrder, isActive, latitude, longitude, radiusMeters, aliases, autoDetectEnabled, createdAt, updatedAt FROM places_old
                """.trimIndent())
                db.execSQL("DROP TABLE places_old")
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val now = System.currentTimeMillis()
                db.execSQL("ALTER TABLE categories ADD COLUMN icon TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE subcategories ADD COLUMN icon TEXT DEFAULT NULL")

                db.execSQL("UPDATE categories SET name = 'Սնունդ', icon = '🍽️', updatedAt = $now WHERE name = 'Food'")
                db.execSQL("UPDATE categories SET name = 'Տուն', icon = '🏠', updatedAt = $now WHERE name = 'Household'")
                db.execSQL("UPDATE categories SET name = 'Վճարներ', icon = '💳', updatedAt = $now WHERE name = 'Utility'")
                db.execSQL("UPDATE categories SET name = 'Տրանսպորտ', icon = '🚗', updatedAt = $now WHERE name = 'Transport'")
                db.execSQL("UPDATE categories SET icon = '⚙️', updatedAt = $now WHERE name = 'Auto'")

                db.execSQL("INSERT OR IGNORE INTO categories (id, name, sortOrder, isActive, icon, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), 'Ժամանց', 4, 1, '🎉', $now, $now WHERE NOT EXISTS (SELECT 1 FROM categories WHERE name = 'Ժամանց')")
                db.execSQL("INSERT OR IGNORE INTO categories (id, name, sortOrder, isActive, icon, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), 'Կենդանիներ', 6, 1, '🐾', $now, $now WHERE NOT EXISTS (SELECT 1 FROM categories WHERE name = 'Կենդանիներ')")

                listOf("Մթերք" to 1, "Սուպերմարկետ" to 2, "Միս" to 3, "Միրգ" to 4, "Դրսում" to 5).forEach { (name, order) ->
                    db.execSQL("INSERT OR IGNORE INTO subcategories (id, categoryId, placeId, name, sortOrder, isActive, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), (SELECT id FROM categories WHERE name = 'Սնունդ' LIMIT 1), NULL, '$name', $order, 1, $now, $now WHERE EXISTS (SELECT 1 FROM categories WHERE name = 'Սնունդ') AND NOT EXISTS (SELECT 1 FROM subcategories s WHERE s.categoryId = (SELECT id FROM categories WHERE name = 'Սնունդ' LIMIT 1) AND s.name = '$name')")
                }
                listOf("Շինանյութ" to 1, "Տնտեսական" to 2, "Գործիք" to 3, "Այգի" to 4, "Օնլայն" to 5, "Կահույք" to 6).forEach { (name, order) ->
                    db.execSQL("INSERT OR IGNORE INTO subcategories (id, categoryId, placeId, name, sortOrder, isActive, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), (SELECT id FROM categories WHERE name = 'Տուն' LIMIT 1), NULL, '$name', $order, 1, $now, $now WHERE EXISTS (SELECT 1 FROM categories WHERE name = 'Տուն') AND NOT EXISTS (SELECT 1 FROM subcategories s WHERE s.categoryId = (SELECT id FROM categories WHERE name = 'Տուն' LIMIT 1) AND s.name = '$name')")
                }
                listOf("Կոմունալ" to 1, "Հարկեր" to 2, "Կրթություն" to 3, "Վարկ" to 4, "Ապառիկ" to 5).forEach { (name, order) ->
                    db.execSQL("INSERT OR IGNORE INTO subcategories (id, categoryId, placeId, name, sortOrder, isActive, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), (SELECT id FROM categories WHERE name = 'Վճարներ' LIMIT 1), NULL, '$name', $order, 1, $now, $now WHERE EXISTS (SELECT 1 FROM categories WHERE name = 'Վճարներ') AND NOT EXISTS (SELECT 1 FROM subcategories s WHERE s.categoryId = (SELECT id FROM categories WHERE name = 'Վճարներ' LIMIT 1) AND s.name = '$name')")
                }
                listOf("Կինո" to 1, "Սպորտ" to 2, "Այցելություն" to 3, "Լող" to 4, "Նվերներ" to 5).forEach { (name, order) ->
                    db.execSQL("INSERT OR IGNORE INTO subcategories (id, categoryId, placeId, name, sortOrder, isActive, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), (SELECT id FROM categories WHERE name = 'Ժամանց' LIMIT 1), NULL, '$name', $order, 1, $now, $now WHERE EXISTS (SELECT 1 FROM categories WHERE name = 'Ժամանց') AND NOT EXISTS (SELECT 1 FROM subcategories s WHERE s.categoryId = (SELECT id FROM categories WHERE name = 'Ժամանց' LIMIT 1) AND s.name = '$name')")
                }
                listOf("Վառելիք" to 1, "Սպասարկում" to 2, "Կայանավորում" to 3).forEach { (name, order) ->
                    db.execSQL("INSERT OR IGNORE INTO subcategories (id, categoryId, placeId, name, sortOrder, isActive, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), (SELECT id FROM categories WHERE name = 'Տրանսպորտ' LIMIT 1), NULL, '$name', $order, 1, $now, $now WHERE EXISTS (SELECT 1 FROM categories WHERE name = 'Տրանսպորտ') AND NOT EXISTS (SELECT 1 FROM subcategories s WHERE s.categoryId = (SELECT id FROM categories WHERE name = 'Տրանսպորտ' LIMIT 1) AND s.name = '$name')")
                }
                listOf("Կեր" to 1, "Բուժում" to 2, "Պարագաներ" to 3, "Խնամք" to 4).forEach { (name, order) ->
                    db.execSQL("INSERT OR IGNORE INTO subcategories (id, categoryId, placeId, name, sortOrder, isActive, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), (SELECT id FROM categories WHERE name = 'Կենդանիներ' LIMIT 1), NULL, '$name', $order, 1, $now, $now WHERE EXISTS (SELECT 1 FROM categories WHERE name = 'Կենդանիներ') AND NOT EXISTS (SELECT 1 FROM subcategories s WHERE s.categoryId = (SELECT id FROM categories WHERE name = 'Կենդանիներ' LIMIT 1) AND s.name = '$name')")
                }
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val now = System.currentTimeMillis()

                // Drop removed feature tables
                db.execSQL("DROP TABLE IF EXISTS calendar_sync_rules")
                db.execSQL("DROP TABLE IF EXISTS notification_import_rules")
                db.execSQL("DROP TABLE IF EXISTS merchant_mappings")
                db.execSQL("DROP TABLE IF EXISTS pending_transaction_drafts")

                // Add multi-language name columns
                db.execSQL("ALTER TABLE categories ADD COLUMN nameRu TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE categories ADD COLUMN nameEn TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE subcategories ADD COLUMN nameRu TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE subcategories ADD COLUMN nameEn TEXT DEFAULT NULL")

                // Populate translations for existing categories
                db.execSQL("UPDATE categories SET nameRu = 'Еда', nameEn = 'Food' WHERE name = 'Սնունդ'")
                db.execSQL("UPDATE categories SET nameRu = 'Дом', nameEn = 'Home' WHERE name = 'Տուն'")
                db.execSQL("UPDATE categories SET nameRu = 'Платежи', nameEn = 'Payments' WHERE name = 'Վճարներ'")
                db.execSQL("UPDATE categories SET nameRu = 'Транспорт', nameEn = 'Transport' WHERE name = 'Տրանսպորտ'")
                db.execSQL("UPDATE categories SET nameRu = 'Животные', nameEn = 'Pets' WHERE name = 'Կենդանիներ'")
                db.execSQL("UPDATE categories SET nameRu = 'Досуг', nameEn = 'Leisure' WHERE name = 'Ժամանց'")
                db.execSQL("UPDATE categories SET nameRu = 'Авто', nameEn = 'Auto' WHERE name = 'Auto'")

                // Add new categories from v2
                db.execSQL("INSERT OR IGNORE INTO categories (id, name, nameRu, nameEn, sortOrder, isActive, icon, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), 'Գնումներ', 'Покупки', 'Shopping', 4, 1, '🛍️', $now, $now WHERE NOT EXISTS (SELECT 1 FROM categories WHERE name = 'Գնումներ')")
                db.execSQL("INSERT OR IGNORE INTO categories (id, name, nameRu, nameEn, sortOrder, isActive, icon, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), 'Առողջություն', 'Здоровье', 'Health', 7, 1, '💊', $now, $now WHERE NOT EXISTS (SELECT 1 FROM categories WHERE name = 'Առողջություն')")
                db.execSQL("INSERT OR IGNORE INTO categories (id, name, nameRu, nameEn, sortOrder, isActive, icon, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), 'Ընտանիք', 'Семья', 'Family', 8, 1, '👨‍👩‍👧', $now, $now WHERE NOT EXISTS (SELECT 1 FROM categories WHERE name = 'Ընտանիք')")

                // Subcategories for Գնումներ
                listOf(Triple("Օնլայն","Онлайн","Online"), Triple("Հագուստ","Одежда","Clothes"), Triple("Տեխնիկա","Техника","Electronics"), Triple("Նվերներ","Подарки","Gifts")).forEachIndexed { i, (hy, ru, en) ->
                    db.execSQL("INSERT OR IGNORE INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), (SELECT id FROM categories WHERE name = 'Գնումներ' LIMIT 1), NULL, '$hy', '$ru', '$en', ${i+1}, 1, $now, $now WHERE EXISTS (SELECT 1 FROM categories WHERE name = 'Գնումներ') AND NOT EXISTS (SELECT 1 FROM subcategories s WHERE s.categoryId = (SELECT id FROM categories WHERE name = 'Գնումներ' LIMIT 1) AND s.name = '$hy')")
                }
                // Subcategories for Առողջություն
                listOf(Triple("Դեղեր","Лекарства","Medicine"), Triple("Բժիշկ","Врач","Doctor"), Triple("Ատամնաբույժ","Стоматолог","Dentist"), Triple("Հետազոտություն","Анализы","Tests")).forEachIndexed { i, (hy, ru, en) ->
                    db.execSQL("INSERT OR IGNORE INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), (SELECT id FROM categories WHERE name = 'Առողջություն' LIMIT 1), NULL, '$hy', '$ru', '$en', ${i+1}, 1, $now, $now WHERE EXISTS (SELECT 1 FROM categories WHERE name = 'Առողջություն') AND NOT EXISTS (SELECT 1 FROM subcategories s WHERE s.categoryId = (SELECT id FROM categories WHERE name = 'Առողջություն' LIMIT 1) AND s.name = '$hy')")
                }
                // Subcategories for Ընտանիք
                listOf(Triple("Երեխաներ","Дети","Children"), Triple("Կրթություն","Образование","Education"), Triple("Ծնողներ","Родители","Parents"), Triple("Հագուստ","Одежда","Clothes")).forEachIndexed { i, (hy, ru, en) ->
                    db.execSQL("INSERT OR IGNORE INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), (SELECT id FROM categories WHERE name = 'Ընտանիք' LIMIT 1), NULL, '$hy', '$ru', '$en', ${i+1}, 1, $now, $now WHERE EXISTS (SELECT 1 FROM categories WHERE name = 'Ընտանիք') AND NOT EXISTS (SELECT 1 FROM subcategories s WHERE s.categoryId = (SELECT id FROM categories WHERE name = 'Ընտանիք' LIMIT 1) AND s.name = '$hy')")
                }

                // Subscription subcategory for Վճարներ and Ժամանց, Culture for Ժամանց
                db.execSQL("INSERT OR IGNORE INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), (SELECT id FROM categories WHERE name = 'Վճարներ' LIMIT 1), NULL, 'Բաժանորդագրություն', 'Подписка', 'Subscription', 6, 1, $now, $now WHERE EXISTS (SELECT 1 FROM categories WHERE name = 'Վճարներ') AND NOT EXISTS (SELECT 1 FROM subcategories s WHERE s.categoryId = (SELECT id FROM categories WHERE name = 'Վճարներ' LIMIT 1) AND s.name = 'Բաժանորդագրություն')")
                db.execSQL("INSERT OR IGNORE INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), (SELECT id FROM categories WHERE name = 'Ժամանց' LIMIT 1), NULL, 'Բաժանորդագրություն', 'Подписка', 'Subscription', 6, 1, $now, $now WHERE EXISTS (SELECT 1 FROM categories WHERE name = 'Ժամանց') AND NOT EXISTS (SELECT 1 FROM subcategories s WHERE s.categoryId = (SELECT id FROM categories WHERE name = 'Ժամանց' LIMIT 1) AND s.name = 'Բաժանորդագրություն')")
                db.execSQL("INSERT OR IGNORE INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), (SELECT id FROM categories WHERE name = 'Ժամանց' LIMIT 1), NULL, 'Մшакույթ', 'Культура', 'Culture', 7, 1, $now, $now WHERE EXISTS (SELECT 1 FROM categories WHERE name = 'Ժամանց') AND NOT EXISTS (SELECT 1 FROM subcategories s WHERE s.categoryId = (SELECT id FROM categories WHERE name = 'Ժամանց' LIMIT 1) AND s.name = 'Մшакույթ')")

                // Add RUB currency if not exists
                db.execSQL("INSERT OR IGNORE INTO currencies (code, displayName, symbol, isActive, isDefault, isTemporary, sortOrder, createdAt, updatedAt) VALUES ('RUB', 'Russian Ruble', '₽', 1, 0, 0, 5, $now, $now)")

                // Populate translations for existing subcategories
                db.execSQL("UPDATE subcategories SET nameRu = 'Продукты', nameEn = 'Groceries' WHERE name = 'Մթերք'")
                db.execSQL("UPDATE subcategories SET nameRu = 'Супермаркет', nameEn = 'Supermarket' WHERE name = 'Սուպերմարկետ'")
                db.execSQL("UPDATE subcategories SET nameRu = 'Мясо', nameEn = 'Meat' WHERE name = 'Միս'")
                db.execSQL("UPDATE subcategories SET nameRu = 'Фрукты', nameEn = 'Fruit' WHERE name = 'Միրգ'")
                db.execSQL("UPDATE subcategories SET nameRu = 'Кафе', nameEn = 'Eating out' WHERE name = 'Դրսում'")
                db.execSQL("UPDATE subcategories SET nameRu = 'Стройматериалы', nameEn = 'Building materials' WHERE name = 'Շинաnyuth'")
                db.execSQL("UPDATE subcategories SET nameRu = 'Хозяйство', nameEn = 'Household' WHERE name = 'Տntesakan'")
                db.execSQL("UPDATE subcategories SET nameRu = 'Инструменты', nameEn = 'Tools' WHERE name = 'Gordzik'")
                db.execSQL("UPDATE subcategories SET nameRu = 'Сад', nameEn = 'Garden' WHERE name = 'Aygi'")
                db.execSQL("UPDATE subcategories SET nameRu = 'Мебель', nameEn = 'Furniture' WHERE name = 'Kahuyq'")
                db.execSQL("UPDATE subcategories SET nameRu = 'Коммунальные', nameEn = 'Utilities' WHERE name = 'Կоmunal'")
                db.execSQL("UPDATE subcategories SET nameRu = 'Налоги', nameEn = 'Taxes' WHERE name = 'Harkner'")
                db.execSQL("UPDATE subcategories SET nameRu = 'Образование', nameEn = 'Education' WHERE name = 'Krtutyan'")
                db.execSQL("UPDATE subcategories SET nameRu = 'Кредит', nameEn = 'Loan' WHERE name = 'Vark'")
                db.execSQL("UPDATE subcategories SET nameRu = 'Рассрочка', nameEn = 'Installment' WHERE name = 'Aparik'")
                db.execSQL("UPDATE subcategories SET nameRu = 'Топливо', nameEn = 'Fuel' WHERE name = 'Վarrelik'")
                db.execSQL("UPDATE subcategories SET nameRu = 'Обслуживание', nameEn = 'Service' WHERE name = 'Spaserkoum'")
                db.execSQL("UPDATE subcategories SET nameRu = 'Парковка', nameEn = 'Parking' WHERE name = 'Kayanavoroum'")
                db.execSQL("UPDATE subcategories SET nameRu = 'Корм', nameEn = 'Food' WHERE name = 'Ker'")
                db.execSQL("UPDATE subcategories SET nameRu = 'Лечение', nameEn = 'Treatment' WHERE name = 'Bujum'")
                db.execSQL("UPDATE subcategories SET nameRu = 'Уход', nameEn = 'Care' WHERE name = 'Khnamk'")
            }
        }

        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE currencies ADD COLUMN minorFactor INTEGER NOT NULL DEFAULT 100")
                db.execSQL("ALTER TABLE currencies ADD COLUMN decimalDigits INTEGER NOT NULL DEFAULT 2")
                db.execSQL("UPDATE currencies SET minorFactor = 1, decimalDigits = 0 WHERE code = 'AMD'")
            }
        }

        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Money sources: add new fields
                db.execSQL("ALTER TABLE money_sources ADD COLUMN linkedMoneySourceId TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE money_sources ADD COLUMN requiresMonthlyBankImport INTEGER NOT NULL DEFAULT 0")

                // Bank import reminders
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS bank_import_reminders (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        targetYearMonth TEXT NOT NULL,
                        moneySourceId TEXT NOT NULL,
                        status TEXT NOT NULL,
                        doneBy TEXT NOT NULL,
                        doneAt INTEGER,
                        importBatchId INTEGER,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_bank_import_reminders_targetYearMonth_moneySourceId` ON bank_import_reminders(targetYearMonth, moneySourceId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bank_import_reminders_moneySourceId` ON bank_import_reminders(moneySourceId)")

                // Bank CSV templates
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS bank_csv_templates (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        bankName TEXT,
                        delimiter TEXT,
                        dateColumnName TEXT,
                        postingDateColumnName TEXT,
                        amountColumnName TEXT,
                        accountCurrencyAmountColumnName TEXT,
                        currencyColumnName TEXT,
                        descriptionColumnName TEXT,
                        merchantColumnName TEXT,
                        counterpartyColumnName TEXT,
                        transactionTypeColumnName TEXT,
                        debitCreditColumnName TEXT,
                        accountColumnName TEXT,
                        isSystemTemplate INTEGER NOT NULL DEFAULT 0,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                """.trimIndent())

                // Import batches
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS import_batches (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        sourceType TEXT NOT NULL,
                        bankTemplateId INTEGER,
                        bankName TEXT,
                        fileName TEXT NOT NULL,
                        fileHash TEXT NOT NULL,
                        targetYearMonth TEXT NOT NULL,
                        statementStartDate TEXT,
                        statementEndDate TEXT,
                        moneySourceId TEXT,
                        status TEXT NOT NULL,
                        rowsTotal INTEGER NOT NULL,
                        rowsMatched INTEGER NOT NULL,
                        rowsUpdated INTEGER NOT NULL,
                        rowsSuggested INTEGER NOT NULL,
                        rowsInserted INTEGER NOT NULL,
                        rowsSkipped INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        appliedAt INTEGER,
                        errorMessage TEXT
                    )
                """.trimIndent())

                // Import rows
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS import_rows (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        importBatchId INTEGER NOT NULL,
                        rowNumber INTEGER NOT NULL,
                        transactionDate TEXT NOT NULL,
                        postingDate TEXT,
                        amountMinor INTEGER NOT NULL,
                        currencyCode TEXT NOT NULL,
                        originalTransactionAmountText TEXT,
                        accountCurrencyAmountText TEXT,
                        description TEXT,
                        merchantText TEXT,
                        counterpartyText TEXT,
                        placeText TEXT,
                        transactionType TEXT,
                        rowHash TEXT NOT NULL,
                        matchedExpenseId TEXT,
                        createdExpenseId TEXT,
                        previousExpenseAmountMinor INTEGER,
                        previousExpenseCurrencyCode TEXT,
                        action TEXT NOT NULL,
                        status TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_import_rows_importBatchId` ON import_rows(importBatchId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_import_rows_matchedExpenseId` ON import_rows(matchedExpenseId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_import_rows_createdExpenseId` ON import_rows(createdExpenseId)")
            }
        }

        private val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Drop any wrongly-named indexes that may exist from a broken 13→14 migration
                db.execSQL("DROP INDEX IF EXISTS idx_reminder_ym_src")
                db.execSQL("DROP INDEX IF EXISTS idx_reminder_src")
                db.execSQL("DROP INDEX IF EXISTS idx_import_rows_batch")
                db.execSQL("DROP INDEX IF EXISTS idx_import_rows_matched")
                db.execSQL("DROP INDEX IF EXISTS idx_import_rows_created")
                // Ensure correct Room-canonical names exist
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_bank_import_reminders_targetYearMonth_moneySourceId` ON bank_import_reminders(targetYearMonth, moneySourceId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bank_import_reminders_moneySourceId` ON bank_import_reminders(moneySourceId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_import_rows_importBatchId` ON import_rows(importBatchId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_import_rows_matchedExpenseId` ON import_rows(matchedExpenseId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_import_rows_createdExpenseId` ON import_rows(createdExpenseId)")
            }
        }

        private val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE expenses ADD COLUMN needsSubcatReview INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS budgets (
                        id TEXT NOT NULL PRIMARY KEY,
                        categoryId TEXT NOT NULL,
                        monthlyLimitMinor INTEGER NOT NULL,
                        currencyCode TEXT NOT NULL,
                        warnAtPercent INTEGER NOT NULL DEFAULT 80,
                        isActive INTEGER NOT NULL DEFAULT 1,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_categoryId` ON budgets(categoryId)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS review_items (
                        id TEXT NOT NULL PRIMARY KEY,
                        type TEXT NOT NULL,
                        status TEXT NOT NULL DEFAULT 'OPEN',
                        relatedExpenseId TEXT,
                        relatedImportBatchId INTEGER,
                        title TEXT NOT NULL,
                        message TEXT NOT NULL,
                        severity TEXT NOT NULL DEFAULT 'WARNING',
                        createdAt INTEGER NOT NULL,
                        resolvedAt INTEGER
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_review_items_status` ON review_items(status)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS merchant_rules (
                        id TEXT NOT NULL PRIMARY KEY,
                        normalizedMerchantKey TEXT NOT NULL,
                        displayName TEXT NOT NULL,
                        placeId TEXT,
                        categoryId TEXT,
                        subcategoryId TEXT,
                        moneySourceId TEXT,
                        confidence INTEGER NOT NULL DEFAULT 50,
                        useCount INTEGER NOT NULL DEFAULT 0,
                        lastUsedAt INTEGER,
                        createdFrom TEXT NOT NULL DEFAULT 'IMPORT',
                        isActive INTEGER NOT NULL DEFAULT 1,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_merchant_rules_normalizedMerchantKey` ON merchant_rules(normalizedMerchantKey)")
            }
        }

        private val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Add new columns to places
                db.execSQL("ALTER TABLE places ADD COLUMN normalizedKey TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE places ADD COLUMN mergedIntoPlaceId TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_places_normalizedKey` ON places(normalizedKey)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_places_mergedIntoPlaceId` ON places(mergedIntoPlaceId)")
                db.execSQL("""
                    UPDATE places
                    SET normalizedKey = CASE
                        WHEN TRIM(COALESCE(name, '')) != '' THEN UPPER(TRIM(name))
                        ELSE 'PLACE_' || UPPER(SUBSTR(id, 1, 8))
                    END
                    WHERE normalizedKey IS NULL OR TRIM(normalizedKey) = ''
                """.trimIndent())

                // place_aliases table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS place_aliases (
                        id TEXT NOT NULL PRIMARY KEY,
                        placeId TEXT NOT NULL,
                        aliasText TEXT NOT NULL,
                        normalizedAliasKey TEXT NOT NULL,
                        source TEXT NOT NULL,
                        useCount INTEGER NOT NULL DEFAULT 0,
                        lastUsedAt INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_place_aliases_normalizedAliasKey` ON place_aliases(normalizedAliasKey)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_place_aliases_placeId` ON place_aliases(placeId)")

                // place_merge_history table
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS place_merge_history (
                        id TEXT NOT NULL PRIMARY KEY,
                        fromPlaceId TEXT NOT NULL,
                        toPlaceId TEXT NOT NULL,
                        fromName TEXT NOT NULL,
                        toName TEXT NOT NULL,
                        reason TEXT NOT NULL,
                        affectedExpenseCount INTEGER NOT NULL,
                        affectedAliasCount INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                """.trimIndent())
            }
        }

        private val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS place_usage (
                        id TEXT NOT NULL PRIMARY KEY,
                        placeId TEXT NOT NULL,
                        categoryId TEXT NOT NULL,
                        subcategoryId TEXT,
                        useCount INTEGER NOT NULL DEFAULT 0,
                        lastUsedAt INTEGER NOT NULL DEFAULT 0,
                        createdAt INTEGER NOT NULL DEFAULT 0,
                        updatedAt INTEGER NOT NULL DEFAULT 0
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_place_usage_placeId` ON place_usage(placeId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_place_usage_categoryId` ON place_usage(categoryId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_place_usage_subcategoryId` ON place_usage(subcategoryId)")
            }
        }

        private val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE expenses ADD COLUMN clientSaveId TEXT")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_expenses_clientSaveId` ON `expenses` (`clientSaveId`)")
            }
        }

        private val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_places_normalizedKey` ON places(normalizedKey)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_places_mergedIntoPlaceId` ON places(mergedIntoPlaceId)")
                db.execSQL("""
                    UPDATE places
                    SET normalizedKey = CASE
                        WHEN TRIM(COALESCE(normalizedKey, '')) != '' THEN TRIM(normalizedKey)
                        WHEN TRIM(COALESCE(name, '')) != '' THEN UPPER(TRIM(name))
                        ELSE 'PLACE_' || UPPER(SUBSTR(id, 1, 8))
                    END
                    WHERE normalizedKey IS NULL OR TRIM(normalizedKey) = ''
                """.trimIndent())
            }
        }

        private val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("UPDATE categories SET color = '#F44336' WHERE id = 'cat_unknown_system' AND color IS NULL")
            }
        }

        private const val TARGET_VERSION = 22

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: run {
                    backupBeforeMigration(context)
                    Room.databaseBuilder(context, AppDatabase::class.java, "expenser.db")
                        .fallbackToDestructiveMigration(true)
                        .addMigrations(MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22)
                        .addCallback(SeedCallback)
                        .build().also { INSTANCE = it }
                }
            }

        private fun backupBeforeMigration(context: Context) {
            try {
                val dbFile = context.getDatabasePath("expenser.db")
                if (!dbFile.exists()) return

                val currentVersion = runCatching {
                    android.database.sqlite.SQLiteDatabase.openDatabase(
                        dbFile.absolutePath, null,
                        android.database.sqlite.SQLiteDatabase.OPEN_READONLY
                    ).use { it.version }
                }.getOrNull() ?: return

                if (currentVersion <= 0 || currentVersion >= TARGET_VERSION) return

                val externalDir = context.getExternalFilesDir(null) ?: context.filesDir
                val backupsDir = File(externalDir, "backups")
                backupsDir.mkdirs()

                val ts = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                val zipFile = File(backupsDir, "expenser_v${currentVersion}_$ts.zip")

                ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
                    for (suffix in listOf("", "-wal", "-shm")) {
                        val f = File(dbFile.absolutePath + suffix)
                        if (f.exists()) {
                            zos.putNextEntry(ZipEntry(f.name))
                            f.inputStream().use { it.copyTo(zos) }
                            zos.closeEntry()
                        }
                    }
                }
            } catch (_: Exception) {}
        }
    }

    private object SeedCallback : Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            val now = Instant.now().toEpochMilli()

            val catFood = UUID.randomUUID().toString()
            val catHousehold = UUID.randomUUID().toString()
            val catBills = UUID.randomUUID().toString()
            val catShopping = UUID.randomUUID().toString()
            val catTransport = UUID.randomUUID().toString()
            val catPets = UUID.randomUUID().toString()
            val catHealth = UUID.randomUUID().toString()
            val catFamily = UUID.randomUUID().toString()
            val catLeisure = UUID.randomUUID().toString()

            // Insert categories
            db.execSQL("INSERT INTO categories (id, name, nameRu, nameEn, sortOrder, isActive, icon, createdAt, updatedAt) VALUES ('${catFood}', 'Սնունդ', 'Еда', 'Food', 1, 1, '🍽️', $now, $now)")
            db.execSQL("INSERT INTO categories (id, name, nameRu, nameEn, sortOrder, isActive, icon, createdAt, updatedAt) VALUES ('${catHousehold}', 'Տուն', 'Дом', 'Home', 2, 1, '🏠', $now, $now)")
            db.execSQL("INSERT INTO categories (id, name, nameRu, nameEn, sortOrder, isActive, icon, createdAt, updatedAt) VALUES ('${catBills}', 'Վճարներ', 'Платежи', 'Payments', 3, 1, '💳', $now, $now)")
            db.execSQL("INSERT INTO categories (id, name, nameRu, nameEn, sortOrder, isActive, icon, createdAt, updatedAt) VALUES ('${catShopping}', 'Գնումներ', 'Покупки', 'Shopping', 4, 1, '🛍️', $now, $now)")
            db.execSQL("INSERT INTO categories (id, name, nameRu, nameEn, sortOrder, isActive, icon, createdAt, updatedAt) VALUES ('${catTransport}', 'Տրանսպորտ', 'Транспорт', 'Transport', 5, 1, '🚗', $now, $now)")
            db.execSQL("INSERT INTO categories (id, name, nameRu, nameEn, sortOrder, isActive, icon, createdAt, updatedAt) VALUES ('${catPets}', 'Կենդանիներ', 'Животные', 'Pets', 6, 1, '🐾', $now, $now)")
            db.execSQL("INSERT INTO categories (id, name, nameRu, nameEn, sortOrder, isActive, icon, createdAt, updatedAt) VALUES ('${catHealth}', 'Առողջություն', 'Здоровье', 'Health', 7, 1, '💊', $now, $now)")
            db.execSQL("INSERT INTO categories (id, name, nameRu, nameEn, sortOrder, isActive, icon, createdAt, updatedAt) VALUES ('${catFamily}', 'Ընտանիք', 'Семья', 'Family', 8, 1, '👨‍👩‍👧', $now, $now)")
            db.execSQL("INSERT INTO categories (id, name, nameRu, nameEn, sortOrder, isActive, icon, createdAt, updatedAt) VALUES ('${catLeisure}', 'Ժամանց', 'Досуг', 'Leisure', 9, 1, '🎉', $now, $now)")

            // Insert subcategories
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catFood}', NULL, 'Մթերք', 'Продукты', 'Groceries', 1, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catFood}', NULL, 'Սուպերմարկետ', 'Супермаркет', 'Supermarket', 2, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catFood}', NULL, 'Դրսում', 'Кафе', 'Eating out', 3, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catFood}', NULL, 'Միս', 'Мясо', 'Meat', 4, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catFood}', NULL, 'Միրգ', 'Фрукты', 'Fruit', 5, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catHousehold}', NULL, 'Տնտեսական', 'Хозяйство', 'Household', 1, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catHousehold}', NULL, 'Շինանյութ', 'Стройматериалы', 'Building materials', 2, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catHousehold}', NULL, 'Գործիք', 'Инструменты', 'Tools', 3, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catHousehold}', NULL, 'Այգի', 'Сад', 'Garden', 4, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catHousehold}', NULL, 'Կահույք', 'Мебель', 'Furniture', 5, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catBills}', NULL, 'Կոմունալ', 'Коммунальные', 'Utilities', 1, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catBills}', NULL, 'Վարկ', 'Кредит', 'Loan', 2, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catBills}', NULL, 'Հարկեր', 'Налоги', 'Taxes', 3, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catBills}', NULL, 'Ապառիկ', 'Рассрочка', 'Installment', 4, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catBills}', NULL, 'Բաժանորդագրություն', 'Подписка', 'Subscription', 5, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catShopping}', NULL, 'Օնլայն', 'Онлайн', 'Online', 1, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catShopping}', NULL, 'Հագուստ', 'Одежда', 'Clothes', 2, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catShopping}', NULL, 'Տեխնիկա', 'Техника', 'Electronics', 3, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catShopping}', NULL, 'Նվերներ', 'Подарки', 'Gifts', 4, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catTransport}', NULL, 'Վառելիք', 'Топливо', 'Fuel', 1, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catTransport}', NULL, 'Տաքսի', 'Такси', 'Taxi', 2, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catTransport}', NULL, 'Սպասարկում', 'Обслуживание', 'Service', 3, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catTransport}', NULL, 'Կայանավորում', 'Парковка', 'Parking', 4, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catPets}', NULL, 'Կեր', 'Корм', 'Food', 1, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catPets}', NULL, 'Բուժում', 'Лечение', 'Treatment', 2, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catPets}', NULL, 'Պարագաներ', 'Принадлежности', 'Supplies', 3, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catPets}', NULL, 'Խնամք', 'Уход', 'Care', 4, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catHealth}', NULL, 'Դեղեր', 'Лекарства', 'Medicine', 1, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catHealth}', NULL, 'Բժիշկ', 'Врач', 'Doctor', 2, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catHealth}', NULL, 'Ատամնաբույժ', 'Стоматолог', 'Dentist', 3, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catHealth}', NULL, 'Հետազոտություն', 'Анализы', 'Tests', 4, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catFamily}', NULL, 'Երեխաներ', 'Дети', 'Children', 1, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catFamily}', NULL, 'Կրթություն', 'Образование', 'Education', 2, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catFamily}', NULL, 'Ծնողներ', 'Родители', 'Parents', 3, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catFamily}', NULL, 'Հագուստ', 'Одежда', 'Clothes', 4, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catLeisure}', NULL, 'Կինո', 'Кино', 'Cinema', 1, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catLeisure}', NULL, 'Սպորտ', 'Спорт', 'Sport', 2, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catLeisure}', NULL, 'Այցելություն', 'В гости', 'Visits', 3, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catLeisure}', NULL, 'Բաժանորդագրություն', 'Подписка', 'Subscription', 4, 1, $now, $now)")
            db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, nameRu, nameEn, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${catLeisure}', NULL, 'Մշակույթ', 'Культура', 'Culture', 5, 1, $now, $now)")

            // Places
            data class PlaceSeed(val id: String, val name: String, val order: Int)
            val placeYerevanCity = PlaceSeed(UUID.randomUUID().toString(), "Yerevan City", 1)
            val placeSAS         = PlaceSeed(UUID.randomUUID().toString(), "SAS", 2)
            val placeMG          = PlaceSeed(UUID.randomUUID().toString(), "MG", 3)
            val placeUrartu      = PlaceSeed(UUID.randomUUID().toString(), "Urartu", 4)
            val placePetak       = PlaceSeed(UUID.randomUUID().toString(), "Petak", 1)
            val placeTaxi        = PlaceSeed(UUID.randomUUID().toString(), "Taxi", 1)
            val placeFuel        = PlaceSeed(UUID.randomUUID().toString(), "Fuel station", 2)
            val placeOther       = PlaceSeed(UUID.randomUUID().toString(), "Other", 1)
            listOf(placeYerevanCity, placeSAS, placeMG, placeUrartu, placePetak, placeTaxi, placeFuel, placeOther).forEach { p ->
                val normalizedKey = PlaceFactory.normalizedKey(p.name, p.id)
                db.execSQL("INSERT INTO places (id, name, sortOrder, isActive, latitude, longitude, radiusMeters, aliases, autoDetectEnabled, createdAt, updatedAt, normalizedKey, mergedIntoPlaceId) VALUES ('${p.id}', '${p.name}', ${p.order}, 1, NULL, NULL, 150, NULL, 1, $now, $now, '$normalizedKey', NULL)")
            }

            // Category-place cross refs
            data class Ref(val catId: String, val placeId: String)
            listOf(
                Ref(catFood, placeYerevanCity.id), Ref(catFood, placeSAS.id),
                Ref(catFood, placeMG.id), Ref(catFood, placeUrartu.id),
                Ref(catHousehold, placeUrartu.id), Ref(catHousehold, placePetak.id),
                Ref(catTransport, placeTaxi.id), Ref(catTransport, placeFuel.id),
                Ref(catPets, placeOther.id), Ref(catLeisure, placeOther.id),
                Ref(catShopping, placeYerevanCity.id), Ref(catShopping, placeUrartu.id)
            ).forEach { (catId, placeId) ->
                db.execSQL("INSERT INTO category_place_cross_ref (categoryId, placeId, createdAt) VALUES ('$catId', '$placeId', $now)")
            }

            // Money sources
            listOf(
                Triple(UUID.randomUUID().toString(), "Kankhik", "CASH"),
                Triple(UUID.randomUUID().toString(), "Master", "CARD"),
                Triple(UUID.randomUUID().toString(), "Mamayi qart", "CARD")
            ).forEachIndexed { i, (id, name, type) ->
                db.execSQL("INSERT INTO money_sources (id, name, type, last4, note, sortOrder, isActive, createdAt, updatedAt) VALUES ('$id', '$name', '$type', NULL, NULL, ${i + 1}, 1, $now, $now)")
            }

            // Currencies (minorFactor=1,decimalDigits=0 for AMD; minorFactor=100,decimalDigits=2 for others)
            db.execSQL("INSERT INTO currencies (code, displayName, symbol, isActive, isDefault, isTemporary, sortOrder, minorFactor, decimalDigits, createdAt, updatedAt) VALUES ('AMD', 'Armenian Dram', '\u058A', 1, 1, 0, 1, 1, 0, $now, $now)")
            db.execSQL("INSERT INTO currencies (code, displayName, symbol, isActive, isDefault, isTemporary, sortOrder, minorFactor, decimalDigits, createdAt, updatedAt) VALUES ('USD', 'US Dollar', '$', 1, 0, 0, 2, 100, 2, $now, $now)")
            db.execSQL("INSERT INTO currencies (code, displayName, symbol, isActive, isDefault, isTemporary, sortOrder, minorFactor, decimalDigits, createdAt, updatedAt) VALUES ('EUR', 'Euro', '€', 1, 0, 0, 3, 100, 2, $now, $now)")
            db.execSQL("INSERT INTO currencies (code, displayName, symbol, isActive, isDefault, isTemporary, sortOrder, minorFactor, decimalDigits, createdAt, updatedAt) VALUES ('GEL', 'Georgian Lari', '₾', 1, 0, 0, 4, 100, 2, $now, $now)")
            db.execSQL("INSERT INTO currencies (code, displayName, symbol, isActive, isDefault, isTemporary, sortOrder, minorFactor, decimalDigits, createdAt, updatedAt) VALUES ('RUB', 'Russian Ruble', '₽', 1, 0, 0, 5, 100, 2, $now, $now)")
        }
    }
}
