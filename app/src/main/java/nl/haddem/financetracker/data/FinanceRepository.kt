package nl.haddem.financetracker.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * Enige toegangspoort tot Room + prefs.
 * ViewModels praten hiertegen, niet rechtstreeks met DAOs.
 */
class FinanceRepository(context: Context) {

    private val appContext = context.applicationContext
    private val db = AppDatabase.getDatabase(appContext)
    private val transactionDao = db.transactionDao()
    private val categoryDao = db.categoryDao()
    private val budgetDao = db.budgetDao()
    private val prefs = appContext.getSharedPreferences("finance_prefs", Context.MODE_PRIVATE)

    val transactions: Flow<List<Transaction>> = transactionDao.getAll()
    val categories: Flow<List<Category>> = categoryDao.getAll()
    val budgets: Flow<List<Budget>> = budgetDao.getAll()

    fun getSalaryDay(default: Int = 25): Int = prefs.getInt("salary_day", default)

    fun setSalaryDay(day: Int) {
        if (day in 1..28) {
            prefs.edit().putInt("salary_day", day).apply()
        }
    }

    fun getThemeMode(): String = prefs.getString("theme_mode", "SYSTEM") ?: "SYSTEM"

    fun setThemeMode(mode: String) {
        prefs.edit().putString("theme_mode", mode).apply()
    }

    suspend fun ensureDefaultCategories() {
        val existing = categoryDao.getAll().first()
        if (existing.isNotEmpty()) return
        fun cat(name: String, isIncome: Boolean) =
            Category(name = name, isIncome = isIncome, colorArgb = CategoryColors.defaultForName(name))
        categoryDao.insertAll(
            listOf(
                cat("Boodschappen", false),
                cat("Huur / Hypotheek", false),
                cat("Vervoer", false),
                cat("Abonnementen", false),
                cat("Eten & Drinken", false),
                cat("Gezondheid", false),
                cat("Entertainment", false),
                cat("Kleding", false),
                cat("Cadeaus", false),
                cat("Sparen & Beleggen", false),
                cat("Overig", false),
                cat("Salaris", true),
                cat("Freelance", true),
                cat("Terugbetaling", true),
                cat("Cadeau", true),
                cat("Rente / Dividend", true),
                cat("Overig", true)
            )
        )
    }

    suspend fun addTransaction(transaction: Transaction, roundUp: Boolean = false) {
        transactionDao.insert(transaction)
        if (roundUp && !transaction.isIncome) {
            val remainder = roundUpRemainderCents(transaction.amount)
            if (remainder > 0L) {
                transactionDao.insert(
                    Transaction(
                        amount = remainder,
                        isIncome = false,
                        category = "Sparen & Beleggen",
                        note = "Round-up van ${transaction.category}",
                        date = transaction.date
                    )
                )
            }
        }
    }

    suspend fun updateTransaction(transaction: Transaction) {
        transactionDao.insert(transaction)
    }

    suspend fun deleteTransaction(transaction: Transaction) {
        transactionDao.delete(transaction)
    }

    suspend fun addCategory(name: String, isIncome: Boolean, colorArgb: Int? = null) {
        if (name.isBlank()) return
        val existing = categoryDao.getAll().first()
        val color = colorArgb
            ?: CategoryColors.nextUnused(existing.map { it.colorArgb })
        categoryDao.insert(
            Category(name = name.trim(), isIncome = isIncome, colorArgb = color)
        )
    }

    suspend fun updateCategoryColor(category: Category, colorArgb: Int) {
        categoryDao.update(category.copy(colorArgb = colorArgb))
    }

    suspend fun deleteCategory(category: Category) {
        if (category.name == "Overig") return
        val fallbackName = "Overig"
        val existing = categoryDao.getAll().first()
        val hasFallback = existing.any { it.name == fallbackName && it.isIncome == category.isIncome }
        if (!hasFallback) {
            categoryDao.insert(Category(name = fallbackName, isIncome = category.isIncome, colorArgb = CategoryColors.defaultForName(fallbackName)))
        }
        transactionDao.reassignCategory(category.name, category.isIncome, fallbackName)
        budgetDao.delete(category.name, category.isIncome)
        categoryDao.delete(category)
    }

    suspend fun setBudget(categoryName: String, isIncome: Boolean, amountCents: Long) {
        if (amountCents > 0L) {
            budgetDao.upsert(Budget(categoryName, isIncome, amountCents))
        } else {
            budgetDao.delete(categoryName, isIncome)
        }
    }
}
