package nl.haddem.financetracker.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import nl.haddem.financetracker.data.Budget
import nl.haddem.financetracker.data.Category
import nl.haddem.financetracker.data.SyncConflict
import nl.haddem.financetracker.data.Rule
import nl.haddem.financetracker.data.RoundUpSetting
import nl.haddem.financetracker.data.T212Csv
import nl.haddem.financetracker.sync.SyncHttpException
import nl.haddem.financetracker.sync.SyncReport
import java.io.IOException
import nl.haddem.financetracker.data.FinanceRepository
import nl.haddem.financetracker.data.Transaction
import nl.haddem.financetracker.ui.theme.ThemeMode

class TransactionViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = FinanceRepository(application)

    val transactions: StateFlow<List<Transaction>> = repository.transactions
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val categories: StateFlow<List<Category>> = repository.categories
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val budgets: StateFlow<List<Budget>> = repository.budgets
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _salaryDay = MutableStateFlow(repository.getSalaryDay())
    val salaryDay: StateFlow<Int> = _salaryDay.asStateFlow()

    private val _themeMode = MutableStateFlow(ThemeMode.fromPrefs(repository.getThemeMode()))
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _t212Active = MutableStateFlow(repository.isT212Active())
    val t212Active: StateFlow<Boolean> = _t212Active.asStateFlow()

    val conflicts: StateFlow<List<SyncConflict>> = repository.conflicts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Transacties zoals ze in totalen tellen (met T212-afrondingen naar Sparen). */
    val ledger: StateFlow<List<Transaction>> = repository.ledger
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val toCategorize: StateFlow<List<Transaction>> = repository.toCategorize
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Lokale wijzigingen die nog naar de Pi moeten (ook door de Pi afgewezen records). */
    val pendingSyncCount: StateFlow<Int> = repository.pendingSyncCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val rules: StateFlow<List<Rule>> = repository.rules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val roundUpSetting: StateFlow<RoundUpSetting?> = repository.roundUpSetting
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _csvResult = MutableStateFlow<CsvImportState?>(null)
    val csvResult: StateFlow<CsvImportState?> = _csvResult.asStateFlow()

    fun categorize(uids: List<String>, categoryUid: String, remember: Boolean) {
        viewModelScope.launch { repository.categorize(uids, categoryUid, remember) }
    }

    fun confirmAllSuggestions() {
        viewModelScope.launch { repository.confirmAllSuggestions(toCategorize.value) }
    }

    fun setRuleState(rule: Rule, state: String) {
        viewModelScope.launch { repository.setRuleState(rule, state) }
    }

    fun updateRuleCategory(rule: Rule, categoryUid: String) {
        viewModelScope.launch { repository.updateRuleCategory(rule, categoryUid) }
    }

    fun setRoundUp(enabled: Boolean) {
        viewModelScope.launch { repository.setRoundUp(enabled) }
    }

    /** CSV wordt alleen lokaal gelezen; er gaat niets naar buiten. */
    fun importT212Csv(uri: android.net.Uri) {
        viewModelScope.launch {
            _csvResult.value = try {
                val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use {
                        it.readBytes().toString(Charsets.UTF_8)
                    } ?: error("Bestand niet leesbaar")
                }
                CsvImportState(result = repository.matchT212Csv(text))
            } catch (e: Exception) {
                CsvImportState(error = e.message ?: "Kon CSV niet lezen")
            }
        }
    }

    fun applyCsvMatches() {
        val matches = _csvResult.value?.result?.matched ?: return
        viewModelScope.launch {
            repository.applyMerchants(matches)
            _csvResult.value = _csvResult.value?.copy(applied = true)
        }
    }

    fun clearCsvResult() { _csvResult.value = null }

    private val _syncState = MutableStateFlow(readSyncState(running = false))
    val syncState: StateFlow<SyncUiState> = _syncState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureDefaultCategories()
            val settings = repository.syncSettings
            if (settings.syncOnStart && settings.hasToken) syncNow()
        }
    }

    private fun readSyncState(running: Boolean): SyncUiState {
        val s = repository.syncSettings
        return SyncUiState(
            baseUrl = s.baseUrl,
            hasToken = s.hasToken,
            syncOnStart = s.syncOnStart,
            running = running,
            lastSyncAt = s.lastSyncAt,
            lastStatus = s.lastStatus
        )
    }

    fun saveSyncSettings(baseUrl: String, newToken: String?, syncOnStart: Boolean) {
        val s = repository.syncSettings
        s.baseUrl = baseUrl
        if (newToken != null) s.setToken(newToken)
        s.syncOnStart = syncOnStart
        _syncState.value = readSyncState(_syncState.value.running)
    }

    fun syncNow() {
        if (_syncState.value.running) return
        _syncState.value = readSyncState(running = true)
        viewModelScope.launch {
            val s = repository.syncSettings
            val status = try {
                val report = repository.syncNow()
                s.lastSyncAt = System.currentTimeMillis()
                syncStatusText(report)
            } catch (e: Exception) {
                syncErrorText(e)
            }
            s.lastStatus = status
            _syncState.value = readSyncState(running = false)
        }
    }

    fun testConnection() {
        if (_syncState.value.running) return
        _syncState.value = readSyncState(running = true)
        viewModelScope.launch {
            val status = try {
                val health = repository.checkHealth()
                if (health.ok) "Pi bereikbaar (schema ${health.schema})" else "Pi antwoordt, maar meldt een probleem"
            } catch (e: Exception) {
                syncErrorText(e)
            }
            repository.syncSettings.lastStatus = status
            _syncState.value = readSyncState(running = false)
        }
    }

    fun keepLocal(conflict: SyncConflict) {
        viewModelScope.launch { repository.keepLocal(conflict) }
    }

    fun useServer(conflict: SyncConflict) {
        viewModelScope.launch { repository.useServer(conflict) }
    }

    suspend fun describeLocal(conflict: SyncConflict): String? = when (conflict.type) {
        "transaction" -> repository.localTransaction(conflict.uid)?.let { describeTransaction(it) }
        "category" -> repository.localCategory(conflict.uid)?.let { if (it.deleted) "Verwijderd" else it.name }
        "setting" -> repository.localSetting(conflict.uid)?.let { if (it.enabled) "Afronden aan" else "Afronden uit" }
        "rule" -> repository.localRule(conflict.uid)?.let { "Regel ${it.merchant ?: ""} (${it.state})" }
        "budget" -> repository.localBudget(conflict.uid)?.let {
            if (it.deleted) "Verwijderd" else "${it.categoryName}: ${nl.haddem.financetracker.data.formatCents(it.amount)}"
        }
        else -> null
    }

    fun setSalaryDay(day: Int) {
        if (day in 1..28) {
            repository.setSalaryDay(day)
            _salaryDay.value = day
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        repository.setThemeMode(mode.name)
        _themeMode.value = mode
    }

    fun setT212Active(active: Boolean) {
        repository.setT212Active(active)
        _t212Active.value = active
    }

    fun addTransaction(transaction: Transaction, roundUp: Boolean = false) {
        viewModelScope.launch {
            repository.addTransaction(transaction, roundUp)
        }
    }

    fun deleteTransaction(transaction: Transaction) {
        viewModelScope.launch {
            repository.deleteTransaction(transaction)
        }
    }

    fun addCategory(name: String, isIncome: Boolean, colorArgb: Int? = null) {
        viewModelScope.launch {
            repository.addCategory(name, isIncome, colorArgb)
        }
    }

    fun updateCategoryColor(category: Category, colorArgb: Int) {
        viewModelScope.launch {
            repository.updateCategoryColor(category, colorArgb)
        }
    }

    fun deleteCategory(category: Category) {
        viewModelScope.launch {
            repository.deleteCategory(category)
        }
    }

    fun setBudget(categoryName: String, isIncome: Boolean, amountCents: Long) {
        viewModelScope.launch {
            repository.setBudget(categoryName, isIncome, amountCents)
        }
    }

    fun updateTransaction(transaction: Transaction) {
        viewModelScope.launch {
            repository.updateTransaction(transaction)
        }
    }
}

data class SyncUiState(
    val baseUrl: String,
    val hasToken: Boolean,
    val syncOnStart: Boolean,
    val running: Boolean,
    val lastSyncAt: Long,
    val lastStatus: String
)

internal fun syncStatusText(report: SyncReport): String = buildString {
    append("Gelukt: ${report.pulled} binnengehaald, ${report.pushed} verstuurd")
    if (report.conflicts > 0) append(", ${report.conflicts} conflict(en)")
    if (report.invalid.isNotEmpty()) append(", ${report.invalid.size} geweigerd door de Pi")
}

internal fun syncErrorText(e: Exception): String = when {
    e is SyncHttpException && e.code == 401 -> "Token ongeldig"
    e is SyncHttpException && e.code == 413 -> "Te veel gegevens in één keer (413)"
    e is SyncHttpException -> "Pi gaf een fout (HTTP ${e.code})"
    e is IllegalStateException -> e.message ?: "Sync niet ingesteld"
    e is IOException -> "Pi niet bereikbaar. Staat Tailscale aan?"
    else -> "Sync mislukt: ${e.javaClass.simpleName}"
}

internal fun describeTransaction(t: Transaction): String =
    if (t.deleted) "Verwijderd"
    else "${if (t.isIncome) "+" else "-"}${nl.haddem.financetracker.data.formatCents(t.amount)} · ${t.category}" +
        (if (t.note.isNotBlank()) " · ${t.note}" else "")

data class CsvImportState(
    val result: T212Csv.Result? = null,
    val error: String? = null,
    val applied: Boolean = false
)
