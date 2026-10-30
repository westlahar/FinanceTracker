package nl.haddem.financetracker.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import nl.haddem.financetracker.data.Budget
import nl.haddem.financetracker.data.Category
import nl.haddem.financetracker.data.CategoryColors
import nl.haddem.financetracker.data.TO_CATEGORIZE_LABEL
import nl.haddem.financetracker.data.Transaction
import nl.haddem.financetracker.data.formatCents
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    transactions: List<Transaction>,
    categories: List<Category>,
    budgets: List<Budget>,
    salaryDay: Int,
    periodOffset: Int,
    onPeriodOffsetChange: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    toCategorize: List<Transaction> = emptyList(),
    onOpenToCategorize: () -> Unit = {}
) {
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var categoryExpanded by remember { mutableStateOf(false) }
    var showBudgetPie by remember { mutableStateOf(false) }
    val budgetCardRotation by animateFloatAsState(
        targetValue = if (showBudgetPie) 180f else 0f,
        animationSpec = tween(durationMillis = 450),
        label = "budgetCardFlip"
    )
    var showSaldoBudget by remember { mutableStateOf(false) }
    val saldoCardRotation by animateFloatAsState(
        targetValue = if (showSaldoBudget) 180f else 0f,
        animationSpec = tween(durationMillis = 450),
        label = "saldoCardFlip"
    )
    val density = LocalDensity.current.density

    val periodStart = remember(salaryDay, periodOffset) {
        Calendar.getInstance().apply {
            if (get(Calendar.DAY_OF_MONTH) >= salaryDay) {
                set(Calendar.DAY_OF_MONTH, salaryDay)
            } else {
                add(Calendar.MONTH, -1)
                set(Calendar.DAY_OF_MONTH, salaryDay)
            }
            add(Calendar.MONTH, periodOffset)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    val periodEnd = remember(periodStart.timeInMillis) {
        Calendar.getInstance().apply {
            timeInMillis = periodStart.timeInMillis
            add(Calendar.MONTH, 1)
            add(Calendar.DAY_OF_MONTH, -1)
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
        }
    }

    val periodTransactions = remember(transactions, periodStart.timeInMillis, periodEnd.timeInMillis) {
        transactions.filter {
            it.date >= periodStart.timeInMillis && it.date <= periodEnd.timeInMillis
        }
    }

    val filteredPeriodTransactions = remember(periodTransactions, selectedCategory) {
        if (selectedCategory == null) periodTransactions
        else periodTransactions.filter { it.category == selectedCategory }
    }
    val expensesByCategory = remember(filteredPeriodTransactions) {
        nl.haddem.financetracker.data.expensesByCategory(filteredPeriodTransactions)
    }

    val availableCategories = periodTransactions
        .map { it.category }
        .distinct()
        .sorted()

    val totalIncome = nl.haddem.financetracker.data.totalIncome(filteredPeriodTransactions)
    val totalExpense = nl.haddem.financetracker.data.totalExpense(filteredPeriodTransactions)
    val balance = nl.haddem.financetracker.data.balanceOf(filteredPeriodTransactions)

    val budgetMap = budgets.associateBy { "${it.categoryName}_${it.isIncome}" }

    val budgetedIncome = if (selectedCategory == null) {
        budgets.filter { it.isIncome }.sumOf { it.amount }
    } else {
        budgetMap["${selectedCategory}_true"]?.amount ?: 0L
    }

    val budgetedExpense = if (selectedCategory == null) {
        budgets.filter { !it.isIncome }.sumOf { it.amount }
    } else {
        budgetMap["${selectedCategory}_false"]?.amount ?: 0L
    }

    val remainingIncome = budgetedIncome - totalIncome
    val remainingExpense = budgetedExpense - totalExpense
    val dateFormat = remember { SimpleDateFormat("d MMM", Locale.forLanguageTag("nl-NL")) }
    val periodText = "${dateFormat.format(periodStart.time)} – ${dateFormat.format(periodEnd.time)}"
    val periodSavings = nl.haddem.financetracker.data.savingsEntries(periodTransactions).sumOf { it.amount }

    val totalBudgetedIncome = budgets.filter { it.isIncome }.sumOf { it.amount }
    val categoryColorMap = categories.associate { it.name to it.colorArgb }
    val budgetArcSlices = budgets
        .filter { !it.isIncome && it.amount > 0L }
        .sortedByDescending { it.amount }
        .map { b ->
            BudgetArcSlice(
                name = b.categoryName,
                amountCents = b.amount,
                color = Color(
                    categoryColorMap[b.categoryName]
                        ?: CategoryColors.defaultForName(b.categoryName)
                )
            )
        } + listOfNotNull(
            // Niet-gecategoriseerde uitgaven apart in de boog.
            periodTransactions
                .filter { !it.isIncome && it.category == TO_CATEGORIZE_LABEL }
                .sumOf { it.amount }
                .takeIf { it > 0L }
                ?.let { BudgetArcSlice(name = TO_CATEGORIZE_LABEL, amountCents = it, color = Color(0xFF9E9E9E)) }
        )

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text("Overzicht", style = MaterialTheme.typography.titleLarge)
            },
            actions = {
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Default.Settings, contentDescription = "Instellingen")
                }
            },
            windowInsets = WindowInsets(0, 0, 0, 0)
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            if (toCategorize.isNotEmpty()) {
                AssistChip(
                    onClick = onOpenToCategorize,
                    label = {
                        Text("${toCategorize.size} te categoriseren · ${formatCents(toCategorize.sumOf { kotlin.math.abs(it.amount) })}")
                    },
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            // Subtiele periode-navigator + compacte categoriefilter
            AppCard(modifier = Modifier.padding(vertical = 6.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { onPeriodOffsetChange(periodOffset - 1) }) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = "Vorige periode"
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = periodText,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (periodOffset == 0) {
                                Text(
                                    text = "Huidige periode · start ${salaryDay}e",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                TextButton(
                                    onClick = { onPeriodOffsetChange(0) },
                                    contentPadding = PaddingValues(0.dp)
                                ) {
                                    Text("Terug naar nu", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        IconButton(
                            onClick = { onPeriodOffsetChange(periodOffset + 1) },
                            enabled = periodOffset < 0
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Volgende periode"
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Box {
                        val filterLabel = selectedCategory ?: "Alle categorieën"
                        FilterChip(
                            selected = selectedCategory != null,
                            onClick = { categoryExpanded = true },
                            label = {
                                Text(
                                    text = filterLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    Icons.Default.ArrowDropDown,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            modifier = Modifier.height(28.dp)
                        )
                        DropdownMenu(
                            expanded = categoryExpanded,
                            onDismissRequest = { categoryExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Alle categorieën") },
                                onClick = {
                                    selectedCategory = null
                                    categoryExpanded = false
                                }
                            )
                            availableCategories.forEach { category ->
                                DropdownMenuItem(
                                    text = { Text(category) },
                                    onClick = {
                                        selectedCategory = category
                                        categoryExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Saldo (voor) / werkelijk vs begroot (achter)
            AppCard(
                modifier = Modifier
                    .padding(vertical = 6.dp)
                    .graphicsLayer {
                        rotationY = saldoCardRotation
                        cameraDistance = 16f * density
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showSaldoBudget = !showSaldoBudget }
            ) {
                if (saldoCardRotation <= 90f) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Saldo deze periode",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = formatCents(balance),
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (balance >= 0) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.error
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    "Inkomsten",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = formatCents(totalIncome),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    "Uitgaven",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = formatCents(totalExpense),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Tik voor werkelijk vs begroot",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { rotationY = 180f }
                            .padding(20.dp)
                    ) {
                        Text(
                            text = "Werkelijk vs begroot",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Inkomsten", style = MaterialTheme.typography.bodySmall)
                            Text(
                                "${formatCents(totalIncome)} / ${formatCents(budgetedIncome)}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Uitgaven", style = MaterialTheme.typography.bodySmall)
                            Text(
                                "${formatCents(totalExpense)} / ${formatCents(budgetedExpense)}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Restant inkomen", style = MaterialTheme.typography.bodySmall)
                            Text(
                                formatCents(remainingIncome),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (remainingIncome <= 0) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Restant uitgavenbudget", style = MaterialTheme.typography.bodySmall)
                            Text(
                                formatCents(remainingExpense),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (remainingExpense >= 0) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.error
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Tik voor saldo",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        )
                    }
                }
            }


            // Begrotingsboog (voor) / pie chart uitgaven (achter)
            AppCard(
                modifier = Modifier
                    .padding(vertical = 6.dp)
                    .graphicsLayer {
                        rotationY = budgetCardRotation
                        cameraDistance = 16f * density
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showBudgetPie = !showBudgetPie }
            ) {
                if (budgetCardRotation <= 90f) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        BudgetIncomeArcChart(
                            budgetedIncomeCents = totalBudgetedIncome,
                            expenseBudgets = budgetArcSlices
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Tik voor uitgaven per categorie",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { rotationY = 180f }
                            .padding(16.dp)
                    ) {
                        ExpensePieChart(
                            expensesByCategory = expensesByCategory,
                            categoryColors = categories
                                .filter { !it.isIncome }
                                .associate { it.name to it.colorArgb }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Tik voor begrotingsboog",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        )
                    }
                }
            }

            // Grafieken
            AppCard(modifier = Modifier.padding(vertical = 6.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    IncomeExpenseBars(income = totalIncome, expense = totalExpense)
                    Spacer(modifier = Modifier.height(20.dp))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(16.dp))
                    BudgetProgressBar(spent = totalExpense, budgeted = budgetedExpense)
                    if (periodSavings > 0) {
                        Spacer(modifier = Modifier.height(16.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Gespaard deze periode", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = formatCents(periodSavings),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(96.dp))
        }
    }
}
