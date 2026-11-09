package nl.haddem.financetracker.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import nl.haddem.financetracker.sync.HttpSyncApi
import nl.haddem.financetracker.sync.RoomSyncStore
import nl.haddem.financetracker.sync.SyncEngine
import nl.haddem.financetracker.sync.SyncReport
import nl.haddem.financetracker.sync.SyncSettings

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
    private val conflictDao = db.syncConflictDao()
    val syncSettings = SyncSettings(appContext)
    private val syncStore = RoomSyncStore(db, { syncSettings.lastSeq }, { syncSettings.lastSeq = it })
    private val syncMutex = Mutex()
    private val prefs = appContext.getSharedPreferences("finance_prefs", Context.MODE_PRIVATE)

    val transactions: Flow<List<Transaction>> = transactionDao.getAll()
    val categories: Flow<List<Category>> = categoryDao.getAll()
    val budgets: Flow<List<Budget>> = budgetDao.getAll()
    val conflicts: Flow<List<SyncConflict>> = conflictDao.getAll()
    val roundUpSetting: Flow<RoundUpSetting?> = db.roundUpSettingDao().observe()
    val rules: Flow<List<Rule>> = db.ruleDao().getAll()
    val toCategorize: Flow<List<Transaction>> = transactionDao.getToCategorize()
    val pendingSyncCount: Flow<Int> = transactionDao.observePendingCount()
    private val categorizer = Categorizer(db)

    /**
     * Alle transacties zoals ze in totalen tellen (saldo, categorieën, boog, taart, Sparen):
     * T212-afrondingen uitgeklapt naar de spaarcategorie. Zie [expandForTotals].
     */
    val ledger: Flow<List<Transaction>> =
        combine(transactions, categories, roundUpSetting) { tx, cats, setting ->
            val savings = cats.firstOrNull { it.uid == setting?.savingsCategoryUid && !it.deleted }
                ?: cats.firstOrNull { !it.deleted && !it.isIncome && it.name == SAVINGS_CATEGORY_NAME }
            val internal = cats.firstOrNull { !it.deleted && !it.isIncome && isInternalTransferName(it.name) }
            expandForTotals(tx, savings, internal)
        }

    fun getSalaryDay(default: Int = 25): Int = prefs.getInt("salary_day", default)

    fun setSalaryDay(day: Int) {
        if (day in 1..28) {
            prefs.edit().putInt("salary_day", day).apply()
        }
    }

    fun getThemeMode(): String = prefs.getString("theme_mode", "DARK") ?: "DARK"

    fun setThemeMode(mode: String) {
        prefs.edit().putString("theme_mode", mode).apply()
    }

    /** Lokale UI-schakelaar: T212-CSV-import en -hints tonen. Default aan. Sync blijft altijd T212-data ontvangen. */
    fun isT212Active(): Boolean = prefs.getBoolean("t212_active", true)

    fun setT212Active(active: Boolean) {
        prefs.edit().putBoolean("t212_active", active).apply()
    }

    suspend fun ensureDefaultCategories() {
        seedDefaultCategories()
        ensureInternalTransferCategory(categoryDao)
    }

    private suspend fun seedDefaultCategories() {
        if (categoryDao.countAll() > 0) return
        fun cat(name: String, isIncome: Boolean) =
            Category(name = name, isIncome = isIncome, colorArgb = CategoryColors.defaultForName(name))
        categoryDao.upsertAll(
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

    private suspend fun categoryUidFor(name: String, isIncome: Boolean): String =
        (categoryDao.findActive(name, isIncome)
            ?: if (isInternalTransferName(name)) categoryDao.findActive(INTERNAL_TRANSFER_CATEGORY_NAME, false) else null)
            ?.uid ?: ""

    suspend fun addTransaction(transaction: Transaction, roundUp: Boolean = false) {
        transactionDao.insert(
            transaction.copy(categoryUid = categoryUidFor(transaction.category, transaction.isIncome), dirty = true)
        )
        if (roundUp && !transaction.isIncome && !isInternalTransferName(transaction.category)) {
            val remainder = roundUpRemainderCents(transaction.amount)
            if (remainder > 0L) {
                transactionDao.insert(
                    Transaction(
                        amount = remainder,
                        isIncome = false,
                        category = "Sparen & Beleggen",
                        categoryUid = categoryUidFor("Sparen & Beleggen", false),
                        note = "Round-up van ${transaction.category}",
                        date = transaction.date
                    )
                )
            }
        }
    }

    /** Bewerken houdt uid en version van het bestaande record vast. */
    suspend fun updateTransaction(transaction: Transaction) {
        val existing = transactionDao.getById(transaction.id)
        val categoryUid = categoryUidFor(transaction.category, transaction.isIncome)
        transactionDao.insert(
            if (existing == null) transaction.copy(categoryUid = categoryUid, dirty = true)
            else existing.copy(
                amount = transaction.amount,
                isIncome = transaction.isIncome,
                category = transaction.category,
                categoryUid = categoryUid,
                note = transaction.note,
                date = transaction.date,
                // Gekozen categorie = gecategoriseerd.
                status = if (categoryUid.isNotEmpty()) STATUS_OK else existing.status,
                // Bedrag van een T212-uitgave aangepast: afronding opnieuw berekenen zoals de Pi.
                roundUpAmount = if (existing.source == SOURCE_T212 && existing.amount != transaction.amount)
                    roundUpAmountFor(transaction.amount, db.roundUpSettingDao().getByUid(ROUND_UP_SETTING_UID))
                else existing.roundUpAmount,
                dirty = true
            )
        )
    }

    // ---- Te categoriseren / regels / T212 ----

    suspend fun categorize(uids: List<String>, categoryUid: String, remember: Boolean) =
        categorizer.categorize(uids, categoryUid, remember)

    suspend fun confirmAllSuggestions(list: List<Transaction>) = categorizer.confirmAllSuggestions(list)

    suspend fun setRuleState(rule: Rule, state: String) = categorizer.setRuleState(rule, state)

    suspend fun updateRuleCategory(rule: Rule, categoryUid: String) = categorizer.updateRuleCategory(rule, categoryUid)

    suspend fun setRoundUp(enabled: Boolean) = categorizer.setRoundUp(enabled)

    suspend fun matchT212Csv(text: String): T212Csv.Result =
        T212Csv.match(T212Csv.parse(text), transactionDao.getT212())

    suspend fun applyMerchants(matches: List<T212Csv.Match>) = categorizer.applyMerchants(matches)

    /** Zacht verwijderen (tombstone), zodat de Pi het verwijderen ook krijgt. */
    suspend fun deleteTransaction(transaction: Transaction) {
        val existing = transactionDao.getById(transaction.id) ?: return
        transactionDao.insert(existing.copy(deleted = true, dirty = true))
    }

    suspend fun addCategory(name: String, isIncome: Boolean, colorArgb: Int? = null) {
        val clean = name.trim()
        if (clean.isBlank()) return
        if (categoryDao.findActive(clean, isIncome) != null) return
        val existing = categoryDao.getActive()
        val color = colorArgb
            ?: CategoryColors.nextUnused(existing.map { it.colorArgb })
        categoryDao.upsert(
            Category(name = clean, isIncome = isIncome, colorArgb = color)
        )
    }

    suspend fun updateCategoryColor(category: Category, colorArgb: Int) {
        val current = categoryDao.getByUid(category.uid) ?: return
        categoryDao.upsert(current.copy(colorArgb = colorArgb, dirty = true))
    }

    suspend fun deleteCategory(category: Category) {
        val fallbackName = "Overig"
        if (category.name == fallbackName || isInternalTransferName(category.name)) return
        val fallback = categoryDao.findActive(fallbackName, category.isIncome)
            ?: Category(
                name = fallbackName,
                isIncome = category.isIncome,
                colorArgb = CategoryColors.defaultForName(fallbackName)
            ).also { categoryDao.upsert(it) }
        transactionDao.reassignCategory(category.uid, fallback.uid, fallback.name)
        budgetDao.getActiveForCategory(category.uid).forEach {
            budgetDao.upsert(it.copy(deleted = true, dirty = true))
        }
        val current = categoryDao.getByUid(category.uid) ?: return
        categoryDao.upsert(current.copy(deleted = true, dirty = true))
    }

    suspend fun setBudget(categoryName: String, isIncome: Boolean, amountCents: Long) {
        val category = categoryDao.findActive(categoryName, isIncome) ?: return
        val existing = budgetDao.getActiveFor(category.uid, isIncome)
        when {
            amountCents > 0L && existing != null ->
                budgetDao.upsert(existing.copy(amount = amountCents, categoryName = category.name, dirty = true))
            amountCents > 0L ->
                budgetDao.upsert(
                    Budget(categoryUid = category.uid, categoryName = category.name, isIncome = isIncome, amount = amountCents)
                )
            existing != null -> budgetDao.upsert(existing.copy(deleted = true, dirty = true))
        }
    }

    // ---- Sync met de Pi ----

    /** Eén sync-ronde. Gooit een IOException/SyncHttpException als de Pi niet bereikbaar is. */
    suspend fun syncNow(): SyncReport = syncMutex.withLock {
        val token = syncSettings.token() ?: throw IllegalStateException("Geen token ingesteld")
        SyncEngine(HttpSyncApi(syncSettings.baseUrl, token), syncStore).sync()
    }

    suspend fun checkHealth() = HttpSyncApi(syncSettings.baseUrl, token = "").health()

    suspend fun keepLocal(conflict: SyncConflict) = syncMutex.withLock { syncStore.keepLocal(conflict) }

    suspend fun useServer(conflict: SyncConflict) = syncMutex.withLock { syncStore.useServer(conflict) }

    suspend fun localTransaction(uid: String) = transactionDao.getByUid(uid)
    suspend fun localCategory(uid: String) = categoryDao.getByUid(uid)
    suspend fun localBudget(uid: String) = budgetDao.getByUid(uid)
    suspend fun localSetting(uid: String) = db.roundUpSettingDao().getByUid(uid)
    suspend fun localRule(uid: String) = db.ruleDao().getByUid(uid)
}

/**
 * Zorgt dat de vaste categorie "Eigen rekening" (uitgave) bestaat. Idempotent: draait bij
 * elke start, ook op bestaande installaties. Bestaat er al een actieve met die naam
 * (bijv. van de Pi), dan wordt die hergebruikt. Nieuw record is dirty en gaat mee met de sync.
 */
suspend fun ensureInternalTransferCategory(dao: CategoryDao) {
    if (dao.findActive(INTERNAL_TRANSFER_CATEGORY_NAME, isIncome = false) != null) return
    dao.upsert(
        Category(
            name = INTERNAL_TRANSFER_CATEGORY_NAME,
            isIncome = false,
            colorArgb = CategoryColors.defaultForName(INTERNAL_TRANSFER_CATEGORY_NAME)
        )
    )
}
