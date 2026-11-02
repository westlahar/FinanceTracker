package nl.haddem.financetracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import nl.haddem.financetracker.data.Budget
import nl.haddem.financetracker.data.Category
import nl.haddem.financetracker.data.TO_CATEGORIZE_LABEL
import nl.haddem.financetracker.data.Transaction
import nl.haddem.financetracker.data.formatCents
import nl.haddem.financetracker.data.isInternalTransferName
import nl.haddem.financetracker.data.parseEurosToCents
import nl.haddem.financetracker.data.totalExpense
import nl.haddem.financetracker.data.totalIncome
import nl.haddem.financetracker.ui.theme.FinanceColors
import nl.haddem.financetracker.ui.theme.LocalFinanceColors
import java.time.LocalDate

fun levelColor(level: BudgetLevel, fc: FinanceColors, fallback: Color): Color = when (level) {
    BudgetLevel.NONE -> fallback
    BudgetLevel.OK -> fc.income
    BudgetLevel.WARN -> fc.warning
    BudgetLevel.OVER -> fc.expense
}

private data class BudgetRow(val name: String, val spent: Long, val budget: Long)

/** Rijen voor één richting: alles met een budget of met boekingen deze periode, grootste eerst. */
private fun budgetRows(entries: List<Transaction>, period: Period, budgets: List<Budget>, isIncome: Boolean): List<BudgetRow> {
    val spent = categoryTotals(entries, period, isIncome).associate { it.name to it.cents }
    val budgeted = budgets.filter { it.isIncome == isIncome && it.amount > 0 && !isInternalTransferName(it.categoryName) }
        .associate { it.categoryName to it.amount }
    return (spent.keys + budgeted.keys)
        .map { BudgetRow(it, spent[it] ?: 0L, budgeted[it] ?: 0L) }
        .sortedWith(compareByDescending<BudgetRow> { it.spent }.thenByDescending { it.budget }.thenBy { it.name })
}

@Composable
fun BudgetsOverviewScreen(
    transactions: List<Transaction>,
    categories: List<Category>,
    budgets: List<Budget>,
    salaryDay: Int,
    periodOffset: Int,
    onPeriodOffsetChange: (Int) -> Unit,
    syncState: SyncUiState,
    onSyncChipClick: () -> Unit,
    onOpenCategory: (name: String, isIncome: Boolean) -> Unit,
    onOpenToCategorize: () -> Unit,
    onEditBudgets: () -> Unit
) {
    val fc = LocalFinanceColors.current
    val period = remember(salaryDay, periodOffset) { salaryPeriod(salaryDay, periodOffset) }
    val inPeriod = remember(transactions, period) { transactions.filter { it.date in period } }
    val colors = remember(categories) { categoryColorMap(categories) }
    val expenseRows = remember(transactions, period, budgets) { budgetRows(transactions, period, budgets, false) }
    val incomeRows = remember(transactions, period, budgets) { budgetRows(transactions, period, budgets, true) }
    val spent = totalExpense(inPeriod)
    val income = totalIncome(inPeriod)
    val budgetedExpense = budgets.filter { !it.isIncome }.sumOf { it.amount }
    val budgetedIncome = budgets.filter { it.isIncome }.sumOf { it.amount }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenTitle("Budgetten") {
            TextButton(onClick = onEditBudgets) {
                Icon(Icons.Default.Edit, contentDescription = null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Instellen")
            }
        }
        SyncStatusChip(syncState, onSyncChipClick, Modifier.padding(start = 20.dp, top = 2.dp))
        PeriodNavigator(period, periodOffset, salaryDay, onPeriodOffsetChange)

        BCard(Modifier.padding(horizontal = 14.dp)) {
            CardHeader("Werkelijk vs begroot")
            SummaryLine("Uitgaven", spent, budgetedExpense, fc)
            Spacer(Modifier.height(10.dp))
            SummaryLine("Inkomsten", income, budgetedIncome, fc, isIncome = true)
        }

        SectionLabel("Uitgaven")
        BCard(Modifier.padding(horizontal = 14.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            if (expenseRows.isEmpty()) {
                Text("Nog geen uitgaven of budgetten", Modifier.padding(14.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            expenseRows.forEachIndexed { i, r ->
                if (i > 0) BDivider()
                BudgetRowItem(r, colors, fc) {
                    if (r.name == TO_CATEGORIZE_LABEL) onOpenToCategorize() else onOpenCategory(r.name, false)
                }
            }
        }
        SectionLabel("Inkomsten")
        BCard(Modifier.padding(horizontal = 14.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            if (incomeRows.isEmpty()) {
                Text("Nog geen inkomsten of budgetten", Modifier.padding(14.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            incomeRows.forEachIndexed { i, r ->
                if (i > 0) BDivider()
                BudgetRowItem(r, colors, fc, isIncome = true) { onOpenCategory(r.name, true) }
            }
        }
        Spacer(Modifier.height(96.dp))
    }
}

@Composable
private fun SummaryLine(label: String, actual: Long, budget: Long, fc: FinanceColors, isIncome: Boolean = false) {
    val level = if (isIncome) BudgetLevel.NONE else budgetLevel(actual, budget)
    Row(Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(
            if (budget > 0) "${formatCents(actual)} / ${formatCents(budget)}" else formatCents(actual),
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold
        )
    }
    Spacer(Modifier.height(4.dp))
    if (budget == 0L) {
        Text("Geen begroting ingesteld", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    ProgressBar(
        actual.toFloat() / budget,
        if (isIncome) fc.income else levelColor(level, fc, MaterialTheme.colorScheme.primary)
    )
    if (budget > 0) {
        val rest = budget - actual
        Text(
            if (isIncome) (if (rest > 0) "Nog ${formatCents(rest)} te ontvangen" else "Begrote inkomsten binnen")
            else (if (rest >= 0) "Nog ${formatCents(rest)} over" else "${formatCents(-rest)} over budget"),
            style = MaterialTheme.typography.bodySmall,
            color = if (!isIncome && rest < 0) fc.expense else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
private fun BudgetRowItem(r: BudgetRow, colors: Map<String, Int>, fc: FinanceColors, isIncome: Boolean = false, onClick: () -> Unit) {
    val catColor = categoryColor(r.name, colors)
    val level = if (isIncome) BudgetLevel.NONE else budgetLevel(r.spent, r.budget)
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ColorDot(catColor, 10)
            Spacer(Modifier.width(10.dp))
            Text(r.name, Modifier.weight(1f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (r.budget > 0) "${formatCents(r.spent)} / ${formatCents(r.budget)}" else formatCents(r.spent),
                style = MaterialTheme.typography.bodyMedium,
                color = if (level == BudgetLevel.OVER) fc.expense else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(6.dp))
        val fraction = if (r.budget > 0) r.spent.toFloat() / r.budget else if (r.spent > 0) 1f else 0f
        ProgressBar(fraction, if (r.budget > 0) levelColor(level, fc, catColor) else catColor.copy(alpha = 0.5f), height = 6)
    }
}

/** Categoriedetail: budgetring, statistiek, trend per periode en de transacties van deze periode. */
@Composable
fun CategoryDetailScreen(
    name: String,
    isIncome: Boolean,
    ledger: List<Transaction>,
    transactions: List<Transaction>,
    categories: List<Category>,
    budgets: List<Budget>,
    salaryDay: Int,
    periodOffset: Int,
    onPeriodOffsetChange: (Int) -> Unit,
    syncState: SyncUiState,
    onSyncChipClick: () -> Unit,
    onSetBudget: (Long) -> Unit,
    onEditTransaction: (Transaction) -> Unit,
    onBack: () -> Unit
) {
    val fc = LocalFinanceColors.current
    val colors = remember(categories) { categoryColorMap(categories) }
    val color = categoryColor(name, colors)
    val today = LocalDate.now()
    val period = remember(salaryDay, periodOffset, today) { salaryPeriod(salaryDay, periodOffset, today) }
    val budget = budgets.firstOrNull { it.categoryName == name && it.isIncome == isIncome }?.amount ?: 0L
    val spent = remember(ledger, period, name) {
        ledger.filter { it.isIncome == isIncome && it.category == name && it.date in period }.sumOf { it.amount }
    }
    var yearView by rememberSaveable { mutableStateOf(false) }
    val barCount = if (yearView) 12 else 6
    val lastOffset = minOf(0, periodOffset + barCount - 1)
    val trend = remember(ledger, name, salaryDay, lastOffset, barCount, today) {
        periodTotals(ledger, salaryDay, lastOffset, barCount, isIncome, name, today)
    }
    val history = remember(ledger, name, salaryDay, periodOffset, today) {
        periodTotals(ledger, salaryDay, periodOffset - 1, 6, isIncome, name, today)
    }
    val previousTotal = history.lastOrNull()?.cents ?: 0L
    val avg6 = history.sumOf { it.cents } / 6
    val elapsedDays = if (periodOffset == 0) period.dayIndex(System.currentTimeMillis()) + 1 else period.days
    val daysLeft = period.days - elapsedDays
    val level = if (isIncome) BudgetLevel.NONE else budgetLevel(spent, budget)
    val ringColor = if (isIncome) fc.income else levelColor(level, fc, color)
    val recent = remember(transactions, period, name) {
        transactions.filter { it.date in period && displayCategory(it) == name && it.isIncome == isIncome }
            .sortedByDescending { it.date }
    }
    var showAll by remember { mutableStateOf(false) }
    var editBudget by remember { mutableStateOf(false) }
    val canBudget = name != TO_CATEGORIZE_LABEL && !isInternalTransferName(name)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenTitle(name, onBack = onBack, leading = {
            ColorDot(color, 12)
            Spacer(Modifier.width(10.dp))
        }) {
            if (canBudget) IconButton(onClick = { editBudget = true }) {
                Icon(Icons.Default.Edit, contentDescription = "Budget wijzigen")
            }
        }
        SyncStatusChip(syncState, onSyncChipClick, Modifier.padding(start = 20.dp, top = 2.dp))
        PeriodNavigator(period, periodOffset, salaryDay, onPeriodOffsetChange)

        BCard(Modifier.padding(horizontal = 14.dp)) {
            val ring = @Composable { BudgetRing(if (budget > 0) spent.toFloat() / budget else null, ringColor) }
            val info = @Composable { m: Modifier ->
                Column(m) {
                    Text(
                        (if (isIncome) "Ontvangen in " else "Uitgegeven in ") + period.monthName(),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    BigAmount(spent, Modifier.fillMaxWidth())
                    if (budget > 0) {
                        val rest = budget - spent
                        Text(
                            "van ${formatCents(budget)} budget · " +
                                if (rest >= 0) "nog ${formatCents(rest)}" else "${formatCents(-rest)} erover",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (rest < 0 && !isIncome) fc.expense else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!isIncome && periodOffset == 0 && daysLeft > 0 && rest > 0) {
                            Text(
                                "$daysLeft dagen te gaan · ± ${formatCents(rest / daysLeft)} per dag",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else if (canBudget) {
                        LinkText("Budget instellen") { editBudget = true }
                    }
                }
            }
            // Grote systeemletters: ring boven de tekst, anders is er naast de ring te weinig ruimte.
            if (LocalDensity.current.fontScale >= 1.5f) {
                ring()
                Spacer(Modifier.height(10.dp))
                info(Modifier.fillMaxWidth())
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ring()
                    Spacer(Modifier.width(16.dp))
                    info(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(12.dp))
            StatTileRow { tile ->
                StatTile(formatCents(spent / elapsedDays.coerceAtLeast(1)), "gem. per dag", tile)
                StatTile(formatCents(avg6), "gem. 6 periodes", tile)
                val prevOver = !isIncome && budget > 0 && previousTotal > budget
                StatTile(
                    formatCents(previousTotal),
                    "${history.lastOrNull()?.period?.monthLabel() ?: "vorige"}${if (prevOver) " (over budget)" else ""}",
                    tile,
                    if (prevOver) fc.warning else Color.Unspecified
                )
            }
        }

        BCard(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            CardHeader("Trend") {
                SegmentedToggle(listOf(false to "6 mnd", true to "1 jaar"), yearView) { yearView = it }
            }
            PeriodBarChart(trend, periodOffset, onPeriodOffsetChange, budgetCents = budget.takeIf { it > 0 && !isIncome })
        }

        BCard(Modifier.padding(horizontal = 14.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
            CardHeader("Transacties deze periode", Modifier.padding(horizontal = 14.dp)) {
                if (recent.size > 5) LinkText(if (showAll) "Minder" else "Alle ${recent.size}") { showAll = !showAll }
            }
            if (recent.isEmpty()) {
                Text("Geen transacties", Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            (if (showAll) recent else recent.take(5)).forEachIndexed { i, t ->
                if (i > 0) BDivider()
                BTransactionRow(t, colors, "${displayCategory(t)} · ${relativeDay(t.date)}", onClick = { onEditTransaction(t) })
            }
        }
        Spacer(Modifier.height(96.dp))
    }

    if (editBudget) {
        var text by remember { mutableStateOf(if (budget > 0) "%d,%02d".format(budget / 100, budget % 100) else "") }
        val cents = parseEurosToCents(text)
        AlertDialog(
            onDismissRequest = { editBudget = false },
            title = { Text("Budget voor $name") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Bedrag per periode (leeg = geen budget)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { onSetBudget(cents ?: 0L); editBudget = false },
                    enabled = text.isBlank() || (cents != null && cents >= 0)
                ) { Text("Opslaan") }
            },
            dismissButton = { TextButton(onClick = { editBudget = false }) { Text("Annuleren") } }
        )
    }
}
