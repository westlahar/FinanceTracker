package nl.haddem.financetracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import nl.haddem.financetracker.data.TO_CATEGORIZE_LABEL
import nl.haddem.financetracker.data.Transaction
import nl.haddem.financetracker.ui.AddTransactionScreen
import nl.haddem.financetracker.ui.BudgetScreen
import nl.haddem.financetracker.ui.BudgetsOverviewScreen
import nl.haddem.financetracker.ui.CategoryDetailScreen
import nl.haddem.financetracker.ui.CategoryManagementScreen
import nl.haddem.financetracker.ui.ConflictScreen
import nl.haddem.financetracker.ui.CsvImportScreen
import nl.haddem.financetracker.ui.DashboardScreen
import nl.haddem.financetracker.ui.SavingsScreen
import nl.haddem.financetracker.ui.SettingsScreen
import nl.haddem.financetracker.ui.SyncScreen
import nl.haddem.financetracker.ui.ToCategorizeScreen
import nl.haddem.financetracker.ui.TransactionListScreen
import nl.haddem.financetracker.ui.TransactionViewModel
import nl.haddem.financetracker.ui.theme.FinanceTrackerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: TransactionViewModel = viewModel()
            val themeMode by viewModel.themeMode.collectAsState()
            FinanceTrackerTheme(themeMode = themeMode) {
                FinanceTrackerApp(viewModel = viewModel)
            }
        }
    }
}

private sealed class Screen {
    /** De tabs (pager); welke tab actief is staat in de pager. */
    data object Tabs : Screen()

    // Sub-schermen (bovenop de tabs)
    data object Add : Screen()
    data object Categories : Screen()
    data object Budget : Screen()
    data object Sync : Screen()
    data object Conflicts : Screen()
    data object ToCategorize : Screen()
    data object CsvImport : Screen()
    data class CategoryDetail(val name: String, val isIncome: Boolean) : Screen()
}

private enum class Tab(val label: String, val icon: ImageVector) {
    OVERVIEW("Overzicht", Icons.Default.Home),
    TRANSACTIONS("Transacties", Icons.AutoMirrored.Filled.ReceiptLong),
    BUDGETS("Budgetten", Icons.Default.PieChart),
    SAVINGS("Sparen", Icons.Default.Savings),
    SETTINGS("Instellingen", Icons.Default.Settings)
}

@Composable
fun FinanceTrackerApp(viewModel: TransactionViewModel) {
    // Eenvoudige terug-stapel: open() legt een scherm erbovenop, back() haalt het eraf.
    var stack by remember { mutableStateOf(listOf<Screen>(Screen.Tabs)) }
    val currentScreen = stack.last()
    fun open(screen: Screen) { stack = stack + screen }
    fun back() { if (stack.size > 1) stack = stack.dropLast(1) }

    var transactionToEdit by remember { mutableStateOf<Transaction?>(null) }
    var periodOffset by remember { mutableIntStateOf(0) }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { Tab.entries.size })
    val scope = rememberCoroutineScope()
    fun goToTab(tab: Tab) {
        stack = listOf(Screen.Tabs)
        scope.launch { pagerState.animateScrollToPage(tab.ordinal) }
    }
    fun openAdd(existing: Transaction?) {
        transactionToEdit = existing
        open(Screen.Add)
    }

    val transactions by viewModel.transactions.collectAsState()
    val categories by viewModel.categories.collectAsState()
    val salaryDay by viewModel.salaryDay.collectAsState()
    val themeMode by viewModel.themeMode.collectAsState()
    val budgets by viewModel.budgets.collectAsState()
    val syncState by viewModel.syncState.collectAsState()
    val conflicts by viewModel.conflicts.collectAsState()
    val pendingSyncCount by viewModel.pendingSyncCount.collectAsState()
    val ledger by viewModel.ledger.collectAsState()
    val toCategorize by viewModel.toCategorize.collectAsState()
    val rules by viewModel.rules.collectAsState()
    val roundUpSetting by viewModel.roundUpSetting.collectAsState()
    val t212Active by viewModel.t212Active.collectAsState()
    val csvResult by viewModel.csvResult.collectAsState()
    val csvPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && viewModel.t212Active.value) viewModel.importT212Csv(uri)
    }
    fun pickCsv() = csvPicker.launch(arrayOf("text/*", "application/csv", "text/comma-separated-values"))
    val openSyncSettings = { goToTab(Tab.SETTINGS) }
    val onTabs = currentScreen is Screen.Tabs
    val showFab = onTabs && pagerState.currentPage in setOf(Tab.OVERVIEW.ordinal, Tab.TRANSACTIONS.ordinal, Tab.SAVINGS.ordinal)

    Scaffold(
        bottomBar = {
            if (onTabs) {
                NavigationBar {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = pagerState.currentPage == tab.ordinal,
                            onClick = { goToTab(tab) },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (showFab) {
                FloatingActionButton(onClick = { openAdd(null) }) {
                    Icon(Icons.Default.Add, contentDescription = "Transactie toevoegen")
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (val screen = currentScreen) {
                is Screen.Tabs -> HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    beyondViewportPageCount = 0
                ) { page ->
                    when (Tab.entries[page]) {
                        Tab.OVERVIEW -> DashboardScreen(
                            transactions = ledger,
                            categories = categories,
                            budgets = budgets,
                            salaryDay = salaryDay,
                            periodOffset = periodOffset,
                            onPeriodOffsetChange = { periodOffset = it },
                            syncState = syncState,
                            onSyncChipClick = openSyncSettings,
                            toCategorize = toCategorize,
                            onOpenToCategorize = { open(Screen.ToCategorize) },
                            onCategorize = { uid, cat -> viewModel.categorize(listOf(uid), cat, false) },
                            onOpenCategory = { name ->
                                open(if (name == TO_CATEGORIZE_LABEL) Screen.ToCategorize else Screen.CategoryDetail(name, false))
                            },
                            onOpenBudgets = { goToTab(Tab.BUDGETS) }
                        )
                        Tab.TRANSACTIONS -> TransactionListScreen(
                            transactions = transactions,
                            categories = categories,
                            salaryDay = salaryDay,
                            periodOffset = periodOffset,
                            onPeriodOffsetChange = { periodOffset = it },
                            syncState = syncState,
                            onSyncChipClick = openSyncSettings,
                            onEdit = { openAdd(it) },
                            onDelete = { viewModel.deleteTransaction(it) },
                            onAddTransaction = { openAdd(null) }
                        )
                        Tab.BUDGETS -> BudgetsOverviewScreen(
                            transactions = ledger,
                            categories = categories,
                            budgets = budgets,
                            salaryDay = salaryDay,
                            periodOffset = periodOffset,
                            onPeriodOffsetChange = { periodOffset = it },
                            syncState = syncState,
                            onSyncChipClick = openSyncSettings,
                            onOpenCategory = { name, isIncome -> open(Screen.CategoryDetail(name, isIncome)) },
                            onOpenToCategorize = { open(Screen.ToCategorize) },
                            onEditBudgets = { open(Screen.Budget) }
                        )
                        Tab.SAVINGS -> SavingsScreen(
                            transactions = ledger,
                            salaryDay = salaryDay,
                            periodOffset = periodOffset,
                            onAddTransaction = { openAdd(null) }
                        )
                        Tab.SETTINGS -> SettingsScreen(
                            salaryDay = salaryDay,
                            onSalaryDayChange = { viewModel.setSalaryDay(it) },
                            themeMode = themeMode,
                            onThemeModeChange = { viewModel.setThemeMode(it) },
                            onOpenBudget = { open(Screen.Budget) },
                            onOpenCategories = { open(Screen.Categories) },
                            syncState = syncState,
                            conflictCount = conflicts.size,
                            pendingCount = pendingSyncCount,
                            onOpenSync = { open(Screen.Sync) },
                            onOpenConflicts = { open(Screen.Conflicts) },
                            onSyncNow = { viewModel.syncNow() },
                            roundUpEnabled = roundUpSetting?.let { it.enabled && !it.deleted } ?: false,
                            onRoundUpChange = { viewModel.setRoundUp(it) },
                            toCategorizeCount = toCategorize.size,
                            onOpenToCategorize = { open(Screen.ToCategorize) },
                            t212Active = t212Active,
                            onT212ActiveChange = { viewModel.setT212Active(it) },
                            onPickT212Csv = {
                                if (t212Active) {
                                    open(Screen.CsvImport)
                                    pickCsv()
                                }
                            }
                        )
                    }
                }

                is Screen.Add -> AddTransactionScreen(
                    categories = categories,
                    existingTransaction = transactionToEdit,
                    onSave = { transaction, roundUp ->
                        if (transactionToEdit != null) {
                            viewModel.updateTransaction(transaction)
                        } else {
                            viewModel.addTransaction(transaction, roundUp = roundUp)
                        }
                        transactionToEdit = null
                        back()
                    },
                    onCancel = {
                        transactionToEdit = null
                        back()
                    }
                )

                is Screen.CategoryDetail -> CategoryDetailScreen(
                    name = screen.name,
                    isIncome = screen.isIncome,
                    ledger = ledger,
                    transactions = transactions,
                    categories = categories,
                    budgets = budgets,
                    salaryDay = salaryDay,
                    periodOffset = periodOffset,
                    onPeriodOffsetChange = { periodOffset = it },
                    syncState = syncState,
                    onSyncChipClick = openSyncSettings,
                    onSetBudget = { viewModel.setBudget(screen.name, screen.isIncome, it) },
                    onEditTransaction = { openAdd(it) },
                    onBack = { back() }
                )

                is Screen.Categories -> CategoryManagementScreen(
                    categories = categories,
                    onAddCategory = { name, isIncome, color -> viewModel.addCategory(name, isIncome, color) },
                    onUpdateCategoryColor = { category, color -> viewModel.updateCategoryColor(category, color) },
                    onDeleteCategory = { viewModel.deleteCategory(it) },
                    onBack = { back() }
                )

                is Screen.Budget -> BudgetScreen(
                    categories = categories,
                    budgets = budgets,
                    onBudgetChange = { name, isIncome, amount -> viewModel.setBudget(name, isIncome, amount) },
                    onBack = { back() }
                )

                is Screen.Sync -> SyncScreen(
                    state = syncState,
                    conflicts = conflicts,
                    onSave = { url, token, onStart -> viewModel.saveSyncSettings(url, token, onStart) },
                    onSyncNow = { viewModel.syncNow() },
                    onTestConnection = { viewModel.testConnection() },
                    onOpenConflicts = { open(Screen.Conflicts) },
                    onBack = { back() }
                )

                is Screen.Conflicts -> ConflictScreen(
                    conflicts = conflicts,
                    describeLocal = { viewModel.describeLocal(it) },
                    onKeepLocal = { viewModel.keepLocal(it) },
                    onUseServer = { viewModel.useServer(it) },
                    onBack = { back() }
                )

                is Screen.ToCategorize -> ToCategorizeScreen(
                    transactions = toCategorize,
                    categories = categories,
                    rules = rules,
                    syncState = syncState,
                    onSyncChipClick = openSyncSettings,
                    onCategorize = { uids, cat, remember -> viewModel.categorize(uids, cat, remember) },
                    onConfirmAllSuggestions = { viewModel.confirmAllSuggestions() },
                    onRuleState = { r, state -> viewModel.setRuleState(r, state) },
                    onRuleCategory = { r, cat -> viewModel.updateRuleCategory(r, cat) },
                    onBack = { back() }
                )

                is Screen.CsvImport -> CsvImportScreen(
                    state = csvResult,
                    onPickFile = { pickCsv() },
                    onApply = { viewModel.applyCsvMatches() },
                    onBack = { viewModel.clearCsvResult(); back() }
                )
            }
        }
    }
}
