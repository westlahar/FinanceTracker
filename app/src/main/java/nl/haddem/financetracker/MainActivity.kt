package nl.haddem.financetracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import nl.haddem.financetracker.ui.AddTransactionScreen
import nl.haddem.financetracker.ui.CategoryManagementScreen
import nl.haddem.financetracker.ui.TransactionListScreen
import nl.haddem.financetracker.ui.TransactionViewModel
import nl.haddem.financetracker.ui.theme.FinanceTrackerTheme
import nl.haddem.financetracker.ui.BudgetScreen
import nl.haddem.financetracker.data.Transaction
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import nl.haddem.financetracker.ui.SavingsScreen
import androidx.compose.material.icons.Icons
import androidx.compose.material3.FloatingActionButton
import androidx.compose.ui.unit.dp
import nl.haddem.financetracker.ui.SettingsScreen
import nl.haddem.financetracker.ui.SyncScreen
import nl.haddem.financetracker.ui.ConflictScreen
import nl.haddem.financetracker.ui.ToCategorizeScreen
import nl.haddem.financetracker.ui.CsvImportScreen
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.fillMaxSize
import nl.haddem.financetracker.ui.DashboardScreen
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height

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
    // Bottom tabs
    data object Dashboard : Screen()
    data object Transactions : Screen()
    data object Savings : Screen()

    // Sub-schermen (bovenop de tabs)
    data object Add : Screen()
    data object Categories : Screen()
    data object Budget : Screen()
    data object Settings : Screen()
    data object Sync : Screen()
    data object Conflicts : Screen()
    data object ToCategorize : Screen()
    data object CsvImport : Screen()
}
private fun Screen.toTabIndex(): Int = when (this) {
    is Screen.Dashboard -> 0
    is Screen.Transactions -> 1
    is Screen.Savings -> 2
    else -> 0
}

private fun tabIndexToScreen(index: Int): Screen = when (index) {
    0 -> Screen.Dashboard
    1 -> Screen.Transactions
    else -> Screen.Savings
}
@Composable
fun FinanceTrackerApp(viewModel: TransactionViewModel) {
    var currentScreen by remember { mutableStateOf<Screen>(Screen.Dashboard) }
    var transactionToEdit by remember { mutableStateOf<Transaction?>(null) }
    var periodOffset by remember { mutableIntStateOf(0) }
    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { 3 }
    )
    val scope = rememberCoroutineScope()

    fun goToTab(screen: Screen) {
        currentScreen = screen
        scope.launch {
            pagerState.animateScrollToPage(screen.toTabIndex())
        }
    }
    val transactions by viewModel.transactions.collectAsState()
    val categories by viewModel.categories.collectAsState()
    val salaryDay by viewModel.salaryDay.collectAsState()
    val themeMode by viewModel.themeMode.collectAsState()
    val budgets by viewModel.budgets.collectAsState()
    val syncState by viewModel.syncState.collectAsState()
    val conflicts by viewModel.conflicts.collectAsState()
    val ledger by viewModel.ledger.collectAsState()
    val toCategorize by viewModel.toCategorize.collectAsState()
    val rules by viewModel.rules.collectAsState()
    val roundUpSetting by viewModel.roundUpSetting.collectAsState()
    val csvResult by viewModel.csvResult.collectAsState()
    val csvPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importT212Csv(uri) }

    // Welke tab is actief (voor de bottom bar)
    val selectedTab = when (currentScreen) {
        is Screen.Dashboard, is Screen.Categories, is Screen.Budget -> Screen.Dashboard
        is Screen.Transactions, is Screen.Add -> Screen.Transactions
        is Screen.Savings -> Screen.Savings
        else -> Screen.Dashboard
    }

    Scaffold(
        bottomBar = {
            if (currentScreen is Screen.Dashboard ||
                currentScreen is Screen.Transactions ||
                currentScreen is Screen.Savings
            ) {

                NavigationBar (
                    windowInsets = WindowInsets(0, 0, 0, 0),
                    modifier = Modifier.height(64.dp)
                ){
                    NavigationBarItem(
                        selected = pagerState.currentPage == 0,
                        onClick = { goToTab(Screen.Dashboard) },
                        icon = { Icon(Icons.Default.Dashboard, contentDescription = "Dashboard") },
                        label = null,
                        alwaysShowLabel = false
                    )
                    NavigationBarItem(
                        selected = pagerState.currentPage == 1,
                        onClick = { goToTab(Screen.Transactions) },
                        icon = { Icon(Icons.Default.Payments, contentDescription = "Transacties") },
                        label = null,
                        alwaysShowLabel = false
                    )
                    NavigationBarItem(
                        selected = pagerState.currentPage == 2,
                        onClick = { goToTab(Screen.Savings) },
                        icon = { Icon(Icons.Default.Savings, contentDescription = "Sparen") },
                        label = null,
                        alwaysShowLabel = false
                    )
                }
            }
        },
                floatingActionButton = {
            if (currentScreen is Screen.Dashboard ||
                currentScreen is Screen.Transactions ||
                currentScreen is Screen.Savings
            ) {
                FloatingActionButton(
                    onClick = {
                        transactionToEdit = null
                        currentScreen = Screen.Add
                    }
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Transactie toevoegen")
                }
            }
        }
            ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (currentScreen) {
                is Screen.Dashboard,
                is Screen.Transactions,
                is Screen.Savings -> {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        beyondViewportPageCount = 0
                    ) { page ->
                        when (page) {
                            0 -> DashboardScreen(
                                transactions = ledger,
                                toCategorize = toCategorize,
                                onOpenToCategorize = { currentScreen = Screen.ToCategorize },
                                categories = categories,
                                budgets = budgets,
                                salaryDay = salaryDay,
                                periodOffset = periodOffset,
                                onPeriodOffsetChange = { periodOffset = it },
                                onOpenSettings = { currentScreen = Screen.Settings }
                            )
                            1 -> TransactionListScreen(
                                transactions = transactions,
                                salaryDay = salaryDay,
                                periodOffset = periodOffset,
                                onPeriodOffsetChange = { periodOffset = it },
                                onEdit = {
                                    transactionToEdit = it
                                    currentScreen = Screen.Add
                                },
                                onDelete = { viewModel.deleteTransaction(it) },
                                onOpenSettings = { currentScreen = Screen.Settings },
                                onAddTransaction = {
                                    transactionToEdit = null
                                    currentScreen = Screen.Add
                                }
                            )
                            else -> SavingsScreen(
                                transactions = ledger,
                                salaryDay = salaryDay,
                                periodOffset = periodOffset,
                                onAddTransaction = {
                                    transactionToEdit = null
                                    currentScreen = Screen.Add
                                }
                            )
                        }
                    }

                }

                is Screen.Add -> {
                    AddTransactionScreen(
                        categories = categories,
                        existingTransaction = transactionToEdit,
                        onSave = { transaction, roundUp ->
                            if (transactionToEdit != null) {
                                viewModel.updateTransaction(transaction)
                            } else {
                                viewModel.addTransaction(transaction, roundUp = roundUp)
                            }
                            transactionToEdit = null
                            currentScreen = Screen.Transactions
                            scope.launch {
                                pagerState.animateScrollToPage(1)
                            }
                        },
                        onCancel = {
                            transactionToEdit = null
                            currentScreen = Screen.Transactions
                            scope.launch {
                                pagerState.animateScrollToPage(1)
                            }
                        }
                    )
                }

                is Screen.Categories -> {
                    CategoryManagementScreen(
                        categories = categories,
                        onAddCategory = { name, isIncome, color ->
                            viewModel.addCategory(name, isIncome, color)
                        },
                        onUpdateCategoryColor = { category, color ->
                            viewModel.updateCategoryColor(category, color)
                        },
                        onDeleteCategory = { viewModel.deleteCategory(it) },
                        onBack = { currentScreen = Screen.Settings }
                    )
                }

                is Screen.Budget -> {
                    BudgetScreen(
                        categories = categories,
                        budgets = budgets,
                        onBudgetChange = { name, isIncome, amount ->
                            viewModel.setBudget(name, isIncome, amount)
                        },
                        onBack = { currentScreen = Screen.Settings }
                    )
                }
                is Screen.Settings -> {
                    SettingsScreen(
                        salaryDay = salaryDay,
                        onSalaryDayChange = { viewModel.setSalaryDay(it) },
                        themeMode = themeMode,
                        onThemeModeChange = { viewModel.setThemeMode(it) },
                        onOpenBudget = { currentScreen = Screen.Budget },
                        onOpenCategories = { currentScreen = Screen.Categories },
                        syncState = syncState,
                        conflictCount = conflicts.size,
                        onOpenSync = { currentScreen = Screen.Sync },
                        onSyncNow = { viewModel.syncNow() },
                        onBack = { currentScreen = tabIndexToScreen(pagerState.currentPage) },
                        roundUpEnabled = roundUpSetting?.let { it.enabled && !it.deleted } ?: false,
                        onRoundUpChange = { viewModel.setRoundUp(it) },
                        toCategorizeCount = toCategorize.size,
                        onOpenToCategorize = { currentScreen = Screen.ToCategorize },
                        onOpenCsvImport = { currentScreen = Screen.CsvImport }
                    )
                }
                is Screen.Sync -> {
                    SyncScreen(
                        state = syncState,
                        conflicts = conflicts,
                        onSave = { url, token, onStart -> viewModel.saveSyncSettings(url, token, onStart) },
                        onSyncNow = { viewModel.syncNow() },
                        onTestConnection = { viewModel.testConnection() },
                        onOpenConflicts = { currentScreen = Screen.Conflicts },
                        onBack = { currentScreen = Screen.Settings }
                    )
                }
                is Screen.Conflicts -> {
                    ConflictScreen(
                        conflicts = conflicts,
                        describeLocal = { viewModel.describeLocal(it) },
                        onKeepLocal = { viewModel.keepLocal(it) },
                        onUseServer = { viewModel.useServer(it) },
                        onBack = { currentScreen = Screen.Sync }
                    )
                }
                is Screen.ToCategorize -> {
                    ToCategorizeScreen(
                        transactions = toCategorize,
                        categories = categories,
                        rules = rules,
                        onCategorize = { uids, cat, remember -> viewModel.categorize(uids, cat, remember) },
                        onConfirmAllSuggestions = { viewModel.confirmAllSuggestions() },
                        onRuleState = { r, state -> viewModel.setRuleState(r, state) },
                        onRuleCategory = { r, cat -> viewModel.updateRuleCategory(r, cat) },
                        onBack = { currentScreen = Screen.Dashboard }
                    )
                }
                is Screen.CsvImport -> {
                    CsvImportScreen(
                        state = csvResult,
                        onPickFile = { csvPicker.launch(arrayOf("text/*", "application/csv", "text/comma-separated-values")) },
                        onApply = { viewModel.applyCsvMatches() },
                        onBack = { viewModel.clearCsvResult(); currentScreen = Screen.Settings }
                    )
                }
            }
        }
    }
}