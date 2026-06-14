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
import com.davoyans.expenser.data.entity.CalendarSyncRuleEntity
import com.davoyans.expenser.data.entity.NotificationImportRuleEntity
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
        PendingTransactionDraftEntity::class,
        MerchantMappingEntity::class,
        AppLogEntity::class,
        CurrencyEntity::class,
        ExchangeRateEntity::class,
        CalendarSyncRuleEntity::class,
        NotificationImportRuleEntity::class,
        AutoPayEntity::class,
        AutoPayOccurrenceEntity::class
    ],
    version = 11,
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
    abstract fun pendingDraftDao(): PendingDraftDao
    abstract fun merchantMappingDao(): MerchantMappingDao
    abstract fun appLogDao(): AppLogDao
    abstract fun currencyDao(): CurrencyDao
    abstract fun exchangeRateDao(): ExchangeRateDao
    abstract fun calendarSyncRuleDao(): CalendarSyncRuleDao
    abstract fun notificationImportRuleDao(): NotificationImportRuleDao
    abstract fun autoPayDao(): AutoPayDao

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
                } catch (_: Exception) { /* seed failures are non-fatal */ }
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
                // Create cross-ref table first (uses existing places.categoryId)
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS category_place_cross_ref (
                        categoryId TEXT NOT NULL,
                        placeId TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        PRIMARY KEY(categoryId, placeId)
                    )
                """.trimIndent())
                // Migrate existing category ownership to cross refs
                db.execSQL("""
                    INSERT OR IGNORE INTO category_place_cross_ref (categoryId, placeId, createdAt)
                    SELECT categoryId, id, createdAt FROM places
                    WHERE categoryId IS NOT NULL AND categoryId != ''
                """.trimIndent())
                // Recreate places table without categoryId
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

                // Rename English seed categories to Armenian with icons
                db.execSQL("UPDATE categories SET name = 'Սնունդ', icon = '🍽️', updatedAt = $now WHERE name = 'Food'")
                db.execSQL("UPDATE categories SET name = 'Տուն', icon = '🏠', updatedAt = $now WHERE name = 'Household'")
                db.execSQL("UPDATE categories SET name = 'Վճարներ', icon = '💳', updatedAt = $now WHERE name = 'Utility'")
                db.execSQL("UPDATE categories SET name = 'Տրանսպորտ', icon = '🚗', updatedAt = $now WHERE name = 'Transport'")
                db.execSQL("UPDATE categories SET icon = '⚙️', updatedAt = $now WHERE name = 'Auto'")

                // Add new Armenian categories
                db.execSQL("INSERT OR IGNORE INTO categories (id, name, sortOrder, isActive, icon, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), 'Ժամանց', 4, 1, '🎉', $now, $now WHERE NOT EXISTS (SELECT 1 FROM categories WHERE name = 'Ժամանց')")
                db.execSQL("INSERT OR IGNORE INTO categories (id, name, sortOrder, isActive, icon, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), 'Կենդանիներ', 6, 1, '🐾', $now, $now WHERE NOT EXISTS (SELECT 1 FROM categories WHERE name = 'Կենդանիներ')")

                // Armenian subcategories for Սնունդ
                listOf("Մթերք" to 1, "Սուպերմարկետ" to 2, "Միս" to 3, "Միրգ" to 4, "Դրսում" to 5).forEach { (name, order) ->
                    db.execSQL("INSERT OR IGNORE INTO subcategories (id, categoryId, placeId, name, sortOrder, isActive, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), (SELECT id FROM categories WHERE name = 'Սնունդ' LIMIT 1), NULL, '$name', $order, 1, $now, $now WHERE EXISTS (SELECT 1 FROM categories WHERE name = 'Սնունդ') AND NOT EXISTS (SELECT 1 FROM subcategories s WHERE s.categoryId = (SELECT id FROM categories WHERE name = 'Սնունդ' LIMIT 1) AND s.name = '$name')")
                }
                // Տուն subcategories
                listOf("Շինանյութ" to 1, "Տնտեսական" to 2, "Գործիք" to 3, "Այգի" to 4, "Օնլայն" to 5, "Կահույք" to 6).forEach { (name, order) ->
                    db.execSQL("INSERT OR IGNORE INTO subcategories (id, categoryId, placeId, name, sortOrder, isActive, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), (SELECT id FROM categories WHERE name = 'Տուն' LIMIT 1), NULL, '$name', $order, 1, $now, $now WHERE EXISTS (SELECT 1 FROM categories WHERE name = 'Տուն') AND NOT EXISTS (SELECT 1 FROM subcategories s WHERE s.categoryId = (SELECT id FROM categories WHERE name = 'Տուն' LIMIT 1) AND s.name = '$name')")
                }
                // Վճարներ subcategories
                listOf("Կոմունալ" to 1, "Հարկեր" to 2, "Կրթություն" to 3, "Վարկ" to 4, "Ապառիկ" to 5).forEach { (name, order) ->
                    db.execSQL("INSERT OR IGNORE INTO subcategories (id, categoryId, placeId, name, sortOrder, isActive, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), (SELECT id FROM categories WHERE name = 'Վճարներ' LIMIT 1), NULL, '$name', $order, 1, $now, $now WHERE EXISTS (SELECT 1 FROM categories WHERE name = 'Վճարներ') AND NOT EXISTS (SELECT 1 FROM subcategories s WHERE s.categoryId = (SELECT id FROM categories WHERE name = 'Վճարներ' LIMIT 1) AND s.name = '$name')")
                }
                // Ժամանց subcategories
                listOf("Կինո" to 1, "Սպորտ" to 2, "Այցելություն" to 3, "Լող" to 4, "Նվերներ" to 5).forEach { (name, order) ->
                    db.execSQL("INSERT OR IGNORE INTO subcategories (id, categoryId, placeId, name, sortOrder, isActive, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), (SELECT id FROM categories WHERE name = 'Ժամանց' LIMIT 1), NULL, '$name', $order, 1, $now, $now WHERE EXISTS (SELECT 1 FROM categories WHERE name = 'Ժամանց') AND NOT EXISTS (SELECT 1 FROM subcategories s WHERE s.categoryId = (SELECT id FROM categories WHERE name = 'Ժամանց' LIMIT 1) AND s.name = '$name')")
                }
                // Տրանսպորտ subcategories
                listOf("Վառելիք" to 1, "Սպասարկում" to 2, "Կայանավորում" to 3).forEach { (name, order) ->
                    db.execSQL("INSERT OR IGNORE INTO subcategories (id, categoryId, placeId, name, sortOrder, isActive, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), (SELECT id FROM categories WHERE name = 'Տրանսպորտ' LIMIT 1), NULL, '$name', $order, 1, $now, $now WHERE EXISTS (SELECT 1 FROM categories WHERE name = 'Տրանսպորտ') AND NOT EXISTS (SELECT 1 FROM subcategories s WHERE s.categoryId = (SELECT id FROM categories WHERE name = 'Տրանսպորտ' LIMIT 1) AND s.name = '$name')")
                }
                // Կենդանիներ subcategories
                listOf("Կեր" to 1, "Բուժում" to 2, "Պարագաներ" to 3, "Խնամք" to 4).forEach { (name, order) ->
                    db.execSQL("INSERT OR IGNORE INTO subcategories (id, categoryId, placeId, name, sortOrder, isActive, createdAt, updatedAt) SELECT lower(hex(randomblob(16))), (SELECT id FROM categories WHERE name = 'Կենդանիներ' LIMIT 1), NULL, '$name', $order, 1, $now, $now WHERE EXISTS (SELECT 1 FROM categories WHERE name = 'Կենդանիներ') AND NOT EXISTS (SELECT 1 FROM subcategories s WHERE s.categoryId = (SELECT id FROM categories WHERE name = 'Կենդանիներ' LIMIT 1) AND s.name = '$name')")
                }
            }
        }

        private const val TARGET_VERSION = 11

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: run {
                    backupBeforeMigration(context)
                    Room.databaseBuilder(context, AppDatabase::class.java, "expenser.db")
                        .fallbackToDestructiveMigration(true)
                        .addMigrations(MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11)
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

            val catFood      = UUID.randomUUID().toString()
            val catHousehold = UUID.randomUUID().toString()
            val catBills     = UUID.randomUUID().toString()
            val catLeisure   = UUID.randomUUID().toString()
            val catTransport = UUID.randomUUID().toString()
            val catPets      = UUID.randomUUID().toString()
            val catAuto      = UUID.randomUUID().toString()

            data class CatSeed(val id: String, val name: String, val order: Int, val icon: String)
            listOf(
                CatSeed(catFood,      "Սնունդ",      1, "🍽️"),
                CatSeed(catHousehold, "Տուն",         2, "🏠"),
                CatSeed(catBills,     "Վճարներ",     3, "💳"),
                CatSeed(catLeisure,   "Ժամանց",       4, "🎉"),
                CatSeed(catTransport, "Տրանսպորտ",   5, "🚗"),
                CatSeed(catPets,      "Կենդանիներ",  6, "🐾"),
                CatSeed(catAuto,      "Auto",          7, "⚙️")
            ).forEach { c ->
                db.execSQL("INSERT INTO categories (id, name, sortOrder, isActive, icon, createdAt, updatedAt) VALUES ('${c.id}', '${c.name}', ${c.order}, 1, '${c.icon}', $now, $now)")
            }

            // Subcategories for all Armenian categories
            data class SubSeed(val catId: String, val name: String, val order: Int)
            val subcats = listOf(
                SubSeed(catFood,      "Մթերք",         1),
                SubSeed(catFood,      "Սուպերմարկետ",  2),
                SubSeed(catFood,      "Միս",            3),
                SubSeed(catFood,      "Միրգ",           4),
                SubSeed(catFood,      "Դրսում",         5),
                SubSeed(catHousehold, "Շինանյութ",     1),
                SubSeed(catHousehold, "Տնտեսական",     2),
                SubSeed(catHousehold, "Գործիք",        3),
                SubSeed(catHousehold, "Այգի",           4),
                SubSeed(catHousehold, "Օնլայն",        5),
                SubSeed(catHousehold, "Կահույք",       6),
                SubSeed(catBills,     "Կոմունալ",      1),
                SubSeed(catBills,     "Հարկեր",        2),
                SubSeed(catBills,     "Կրթություն",    3),
                SubSeed(catBills,     "Վարկ",          4),
                SubSeed(catBills,     "Ապառիկ",        5),
                SubSeed(catLeisure,   "Կինո",          1),
                SubSeed(catLeisure,   "Սպորտ",        2),
                SubSeed(catLeisure,   "Այցելություն", 3),
                SubSeed(catLeisure,   "Լող",           4),
                SubSeed(catLeisure,   "Նվերներ",      5),
                SubSeed(catTransport, "Վառելիք",      1),
                SubSeed(catTransport, "Սպասարկում",   2),
                SubSeed(catTransport, "Կայանավորում", 3),
                SubSeed(catPets,      "Կեր",           1),
                SubSeed(catPets,      "Բուժում",       2),
                SubSeed(catPets,      "Պարագաներ",    3),
                SubSeed(catPets,      "Խնամք",        4),
                SubSeed(catAuto,      "Subscription",  1)
            )
            subcats.forEach { s ->
                db.execSQL("INSERT INTO subcategories (id, categoryId, placeId, name, sortOrder, isActive, createdAt, updatedAt) VALUES ('${UUID.randomUUID()}', '${s.catId}', NULL, '${s.name}', ${s.order}, 1, $now, $now)")
            }

            // Places — global, linked via cross refs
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
                db.execSQL("INSERT INTO places (id, name, sortOrder, isActive, latitude, longitude, radiusMeters, aliases, autoDetectEnabled, createdAt, updatedAt) VALUES ('${p.id}', '${p.name}', ${p.order}, 1, NULL, NULL, 150, NULL, 1, $now, $now)")
            }

            data class Ref(val catId: String, val placeId: String)
            listOf(
                Ref(catFood, placeYerevanCity.id), Ref(catFood, placeSAS.id),
                Ref(catFood, placeMG.id), Ref(catFood, placeUrartu.id),
                Ref(catHousehold, placeUrartu.id), Ref(catHousehold, placePetak.id),
                Ref(catTransport, placeTaxi.id), Ref(catTransport, placeFuel.id),
                Ref(catPets, placeOther.id), Ref(catLeisure, placeOther.id)
            ).forEach { (catId, placeId) ->
                db.execSQL("INSERT INTO category_place_cross_ref (categoryId, placeId, createdAt) VALUES ('$catId', '$placeId', $now)")
            }

            val sources = listOf(
                Triple(UUID.randomUUID().toString(), "կankhik", "CASH"),
                Triple(UUID.randomUUID().toString(), "Master", "CARD"),
                Triple(UUID.randomUUID().toString(), "մamayIcard", "CARD")
            )
            sources.forEachIndexed { i, (id, name, type) ->
                db.execSQL("INSERT INTO money_sources (id, name, type, last4, note, sortOrder, isActive, createdAt, updatedAt) VALUES ('$id', '$name', '$type', NULL, NULL, ${i + 1}, 1, $now, $now)")
            }

            db.execSQL("INSERT INTO currencies (code, displayName, symbol, isActive, isDefault, isTemporary, sortOrder, createdAt, updatedAt) VALUES ('AMD', 'Armenian Dram', '֏', 1, 1, 0, 1, $now, $now)")
            db.execSQL("INSERT INTO currencies (code, displayName, symbol, isActive, isDefault, isTemporary, sortOrder, createdAt, updatedAt) VALUES ('USD', 'US Dollar', '$', 1, 0, 0, 2, $now, $now)")
            db.execSQL("INSERT INTO currencies (code, displayName, symbol, isActive, isDefault, isTemporary, sortOrder, createdAt, updatedAt) VALUES ('GEL', 'Georgian Lari', '₾', 1, 0, 0, 3, $now, $now)")
            db.execSQL("INSERT INTO currencies (code, displayName, symbol, isActive, isDefault, isTemporary, sortOrder, createdAt, updatedAt) VALUES ('EUR', 'Euro', '€', 1, 0, 0, 4, $now, $now)")
        }
    }
}
