package nl.haddem.financetracker.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Transaction::class, Category::class, Budget::class],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun transactionDao(): TransactionDao
    abstract fun categoryDao(): CategoryDao
    abstract fun budgetDao(): BudgetDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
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

        private val MIGRATION_2_3 = object : Migration(2, 3) {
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

        private val MIGRATION_3_4 = object : Migration(3, 4) {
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
                        arrayOf(color, name)
                    )
                }
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "finance_tracker_db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
