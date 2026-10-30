package nl.haddem.financetracker.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Transaction::class, Category::class, Budget::class, SyncConflict::class, RoundUpSetting::class, Rule::class],
    version = 6,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
    abstract fun categoryDao(): CategoryDao
    abstract fun budgetDao(): BudgetDao
    abstract fun syncConflictDao(): SyncConflictDao
    abstract fun roundUpSettingDao(): RoundUpSettingDao
    abstract fun ruleDao(): RuleDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS budgets (
                        categoryName TEXT NOT NULL,
                        isIncome INTEGER NOT NULL,
                        amount REAL NOT NULL,
                        PRIMARY KEY(categoryName, isIncome)
                    )
                    """.trimIndent()
                )
            }
        }

        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    DELETE FROM `categories`
                    WHERE `id` NOT IN (
                        SELECT MIN(`id`) FROM `categories` GROUP BY `name`, `isIncome`
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_categories_name_isIncome` ON `categories` (`name`, `isIncome`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `transactions_new` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `amount` INTEGER NOT NULL,
                        `isIncome` INTEGER NOT NULL,
                        `category` TEXT NOT NULL,
                        `note` TEXT NOT NULL,
                        `date` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `transactions_new` (`id`, `amount`, `isIncome`, `category`, `note`, `date`)
                    SELECT `id`, CAST(ROUND(`amount` * 100.0) AS INTEGER), `isIncome`, `category`, `note`, `date`
                    FROM `transactions`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `transactions`")
                db.execSQL("ALTER TABLE `transactions_new` RENAME TO `transactions`")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `budgets_new` (
                        `categoryName` TEXT NOT NULL,
                        `isIncome` INTEGER NOT NULL,
                        `amount` INTEGER NOT NULL,
                        PRIMARY KEY(`categoryName`, `isIncome`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `budgets_new` (`categoryName`, `isIncome`, `amount`)
                    SELECT `categoryName`, `isIncome`, CAST(ROUND(`amount` * 100.0) AS INTEGER)
                    FROM `budgets`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `budgets`")
                db.execSQL("ALTER TABLE `budgets_new` RENAME TO `budgets`")
            }
        }

        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val fallback = 0xFF78909C.toInt()
                db.execSQL(
                    "ALTER TABLE `categories` ADD COLUMN `colorArgb` INTEGER NOT NULL DEFAULT $fallback"
                )
                val defaults = mapOf(
                    "Boodschappen" to 0xFF66BB6A.toInt(),
                    "Huur / Hypotheek" to 0xFF5C6BC0.toInt(),
                    "Vervoer" to 0xFF42A5F5.toInt(),
                    "Abonnementen" to 0xFFAB47BC.toInt(),
                    "Eten & Drinken" to 0xFFFFA726.toInt(),
                    "Gezondheid" to 0xFFEC407A.toInt(),
                    "Entertainment" to 0xFF7E57C2.toInt(),
                    "Kleding" to 0xFF26C6DA.toInt(),
                    "Cadeaus" to 0xFFEF5350.toInt(),
                    "Sparen & Beleggen" to 0xFF26A69A.toInt(),
                    "Overig" to 0xFF78909C.toInt(),
                    "Salaris" to 0xFF66BB6A.toInt(),
                    "Freelance" to 0xFF42A5F5.toInt(),
                    "Terugbetaling" to 0xFF26C6DA.toInt(),
                    "Cadeau" to 0xFFEC407A.toInt(),
                    "Rente / Dividend" to 0xFFFFCA28.toInt()
                )
                defaults.forEach { (name, color) ->
                    db.execSQL(
                        "UPDATE `categories` SET `colorArgb` = ? WHERE `name` = ?",
                        arrayOf<Any>(color, name)
                    )
                }
            }
        }

        /**
         * v5: sync met de Pi. Elk record krijgt een uid (kleine-letter-UUID), version,
         * deleted (tombstone) en dirty. Transacties en budgetten verwijzen via categoryUid.
         * Bestaande rijen zijn dirty, zodat ze bij de eerste sync naar de Pi gaan.
         */
        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val syncColumns = listOf(
                    "`uid` TEXT NOT NULL DEFAULT ''",
                    "`version` INTEGER NOT NULL DEFAULT 0",
                    "`deleted` INTEGER NOT NULL DEFAULT 0",
                    "`dirty` INTEGER NOT NULL DEFAULT 1",
                    "`updatedAt` INTEGER NOT NULL DEFAULT 0",
                    "`updatedBy` TEXT NOT NULL DEFAULT ''"
                )

                // Categorieën: categorienamen die alleen in transacties/budgetten voorkomen
                // krijgen een eigen categorie, zodat elke verwijzing een uid heeft.
                syncColumns.forEach { db.execSQL("ALTER TABLE `categories` ADD COLUMN $it") }
                val fallback = 0xFF78909C.toInt()
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `categories` (`name`, `isIncome`, `colorArgb`)
                    SELECT DISTINCT `category`, `isIncome`, $fallback FROM `transactions`
                    UNION
                    SELECT DISTINCT `categoryName`, `isIncome`, $fallback FROM `budgets`
                    """.trimIndent()
                )
                backfillUids(db, "categories")
                db.execSQL("DROP INDEX IF EXISTS `index_categories_name_isIncome`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_categories_uid` ON `categories` (`uid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_name_isIncome` ON `categories` (`name`, `isIncome`)")

                // Transacties
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `categoryUid` TEXT NOT NULL DEFAULT ''")
                syncColumns.forEach { db.execSQL("ALTER TABLE `transactions` ADD COLUMN $it") }
                backfillUids(db, "transactions")
                db.execSQL(
                    """
                    UPDATE `transactions` SET `categoryUid` = COALESCE((
                        SELECT c.`uid` FROM `categories` c
                        WHERE c.`name` = `transactions`.`category` AND c.`isIncome` = `transactions`.`isIncome`
                    ), '')
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_transactions_uid` ON `transactions` (`uid`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transactions_categoryUid` ON `transactions` (`categoryUid`)")

                // Budgetten: nieuwe primaire sleutel (uid), dus tabel opnieuw opbouwen.
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `budgets_new` (
                        `uid` TEXT NOT NULL, `categoryUid` TEXT NOT NULL, `categoryName` TEXT NOT NULL,
                        `isIncome` INTEGER NOT NULL, `amount` INTEGER NOT NULL, `version` INTEGER NOT NULL,
                        `deleted` INTEGER NOT NULL, `dirty` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL,
                        `updatedBy` TEXT NOT NULL, PRIMARY KEY(`uid`)
                    )
                    """.trimIndent()
                )
                val oldBudgets = mutableListOf<Triple<String, Int, Long>>()
                db.query("SELECT `categoryName`, `isIncome`, `amount` FROM `budgets`").use { c ->
                    while (c.moveToNext()) oldBudgets += Triple(c.getString(0), c.getInt(1), c.getLong(2))
                }
                oldBudgets.forEach { (name, isIncome, amount) ->
                    db.execSQL(
                        """
                        INSERT INTO `budgets_new` VALUES (?, COALESCE((
                            SELECT `uid` FROM `categories` WHERE `name` = ? AND `isIncome` = ?
                        ), ''), ?, ?, ?, 0, 0, 1, 0, '')
                        """.trimIndent(),
                        arrayOf<Any>(newUid(), name, isIncome, name, isIncome, amount)
                    )
                }
                db.execSQL("DROP TABLE `budgets`")
                db.execSQL("ALTER TABLE `budgets_new` RENAME TO `budgets`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_categoryUid_isIncome` ON `budgets` (`categoryUid`, `isIncome`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sync_conflicts` (
                        `uid` TEXT NOT NULL, `type` TEXT NOT NULL, `kind` TEXT NOT NULL,
                        `serverJson` TEXT, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`uid`)
                    )
                    """.trimIndent()
                )
            }

            private fun backfillUids(db: SupportSQLiteDatabase, table: String) {
                val ids = mutableListOf<Long>()
                db.query("SELECT `id` FROM `$table` WHERE `uid` = ''").use { c ->
                    while (c.moveToNext()) ids += c.getLong(0)
                }
                ids.forEach { id ->
                    db.execSQL("UPDATE `$table` SET `uid` = ? WHERE `id` = ?", arrayOf<Any>(newUid(), id))
                }
            }
        }

        /** v6: sync schema 2 (T212-velden, afrondingsinstelling, regels). Bestaande rijen = handmatig, ok. */
        internal val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf(
                    "`source` TEXT NOT NULL DEFAULT 'manual'",
                    "`externalId` TEXT",
                    "`status` TEXT NOT NULL DEFAULT 'ok'",
                    "`suggestedCategoryUid` TEXT",
                    "`merchant` TEXT",
                    "`roundUpAmount` INTEGER NOT NULL DEFAULT 0"
                ).forEach { db.execSQL("ALTER TABLE `transactions` ADD COLUMN $it") }
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `round_up_setting` (
                        `uid` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `step` INTEGER NOT NULL,
                        `savingsCategoryUid` TEXT, `version` INTEGER NOT NULL, `deleted` INTEGER NOT NULL,
                        `dirty` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `updatedBy` TEXT NOT NULL,
                        PRIMARY KEY(`uid`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `rules` (
                        `uid` TEXT NOT NULL, `categoryUid` TEXT NOT NULL, `isIncome` INTEGER NOT NULL,
                        `minAmount` INTEGER, `maxAmount` INTEGER, `timeFrom` TEXT, `timeTo` TEXT,
                        `weekdays` TEXT NOT NULL, `merchant` TEXT, `priority` INTEGER NOT NULL,
                        `state` TEXT NOT NULL, `version` INTEGER NOT NULL, `deleted` INTEGER NOT NULL,
                        `dirty` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `updatedBy` TEXT NOT NULL,
                        PRIMARY KEY(`uid`)
                    )
                    """.trimIndent()
                )
            }
        }

        internal val ALL_MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "finance_tracker_db"
                )
                    .addMigrations(*ALL_MIGRATIONS)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
