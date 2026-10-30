package nl.haddem.financetracker.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import nl.haddem.financetracker.data.Transaction
import nl.haddem.financetracker.data.formatCents
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.RoundedCornerShape
private fun dayKey(millis: Long): String {
    val cal = Calendar.getInstance().apply { timeInMillis = millis }
    return "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}"
}

private fun dayLabel(millis: Long): String {
    val cal = Calendar.getInstance().apply { timeInMillis = millis }
    val today = Calendar.getInstance()
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    val dateFormatFull = SimpleDateFormat("d MMMM yyyy", Locale.forLanguageTag("nl-NL"))

    return when {
        cal.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
                cal.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR) -> "Vandaag"
        cal.get(Calendar.YEAR) == yesterday.get(Calendar.YEAR) &&
                cal.get(Calendar.DAY_OF_YEAR) == yesterday.get(Calendar.DAY_OF_YEAR) -> "Gisteren"
        else -> dateFormatFull.format(Date(millis))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionListScreen(
    transactions: List<Transaction>,
    salaryDay: Int,
    periodOffset: Int,
    onPeriodOffsetChange: (Int) -> Unit,
    onEdit: (Transaction) -> Unit,
    onDelete: (Transaction) -> Unit,
    onOpenSettings: () -> Unit,
    onAddTransaction: () -> Unit = {}
) {
    var selectedTransaction by remember { mutableStateOf<Transaction?>(null) }
    var showActionDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var categoryExpanded by remember { mutableStateOf(false) }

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

    val dateFormat = remember { SimpleDateFormat("d MMM", Locale.forLanguageTag("nl-NL")) }
    val periodText = "${dateFormat.format(periodStart.time)} – ${dateFormat.format(periodEnd.time)}"

    val periodTransactions = remember(transactions, periodStart.timeInMillis, periodEnd.timeInMillis) {
        transactions
            .filter { it.date >= periodStart.timeInMillis && it.date <= periodEnd.timeInMillis }
            .sortedByDescending { it.date }
    }
    val availableCategories = remember(periodTransactions) {
        periodTransactions.map { it.category }.distinct().sorted()
    }
    LaunchedEffect(availableCategories, selectedCategory) {
        if (selectedCategory != null && selectedCategory !in availableCategories) {
            selectedCategory = null
        }
    }
    val listToShow = remember(periodTransactions, selectedCategory) {
        if (selectedCategory == null) periodTransactions
        else periodTransactions.filter { it.category == selectedCategory }
    }
    val grouped = remember(listToShow) {
        listToShow.groupBy { dayKey(it.date) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
                title = {
                    Text(
                        "Transacties",
                        style = MaterialTheme.typography.titleLarge
                    )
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
        ) {
            AppCard(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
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
                            Icon(Icons.Default.KeyboardArrowLeft, contentDescription = "Vorige periode")
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = periodText,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (periodOffset != 0) {
                                TextButton(
                                    onClick = { onPeriodOffsetChange(0) },
                                    contentPadding = PaddingValues(0.dp)
                                ) {
                                    Text("Huidige periode", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        IconButton(
                            onClick = { onPeriodOffsetChange(periodOffset + 1) },
                            enabled = periodOffset < 0
                        ) {
                            Icon(Icons.Default.KeyboardArrowRight, contentDescription = "Volgende periode")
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

            if (listToShow.isEmpty()) {
                val emptyTitle = if (selectedCategory != null) "Geen transacties"
                else "Nog geen transacties"
                val emptyMessage = if (selectedCategory != null)
                    "Geen transacties in “$selectedCategory” voor deze periode."
                else
                    "In deze periode staat nog niets. Voeg je eerste inkomst of uitgave toe."
                EmptyState(
                    title = emptyTitle,
                    message = emptyMessage,
                    actionLabel = if (selectedCategory != null) "Filter wissen" else "Transactie toevoegen",
                    onAction = if (selectedCategory != null) {
                        { selectedCategory = null }
                    } else {
                        onAddTransaction
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                    contentPadding = PaddingValues(bottom = 96.dp)
                ) {
                    grouped.forEach { (_, dayTransactions) ->
                        val first = dayTransactions.first()
                        item(key = "header_${dayKey(first.date)}") {
                            Text(
                                text = dayLabel(first.date),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                            )
                        }
                        items(dayTransactions, key = { it.id }) { transaction ->
                            TransactionItem(
                                transaction = transaction,
                                onOpenActions = {
                                    selectedTransaction = transaction
                                    showActionDialog = true
                                }
                            )
                        }
                    }
                }
            }
        }
    
    }

    if (showActionDialog && selectedTransaction != null) {
        AlertDialog(
            onDismissRequest = { showActionDialog = false },
            title = { Text("Transactie") },
            text = { Text("Wat wil je doen met deze transactie?") },
            confirmButton = {
                TextButton(onClick = {
                    showActionDialog = false
                    selectedTransaction?.let { onEdit(it) }
                }) { Text("Bewerken") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showActionDialog = false
                    showDeleteConfirm = true
                }) { Text("Verwijderen", color = MaterialTheme.colorScheme.error) }
            }
        )
    }

    if (showDeleteConfirm && selectedTransaction != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Transactie verwijderen") },
            text = { Text("Weet je zeker dat je deze transactie wilt verwijderen?") },
            confirmButton = {
                TextButton(onClick = {
                    selectedTransaction?.let { onDelete(it) }
                    showDeleteConfirm = false
                    selectedTransaction = null
                }) { Text("Verwijderen", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    selectedTransaction = null
                }) { Text("Annuleren") }
            }
        )
    }
}
@Composable
fun SalaryDayDialog(
    currentDay: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(currentDay.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Salarisdag instellen") },
        text = {
            Column {
                Text(
                    "Op welke dag van de maand ontvang je je salaris?\n" +
                            "Het overzicht loopt dan van die dag tot de dag ervoor in de volgende maand."
                )
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { new ->
                        if (new.isEmpty() || new.toIntOrNull() in 1..28) {
                            text = new
                        }
                    },
                    label = { Text("Dag van de maand (1–28)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    text.toIntOrNull()?.let { onConfirm(it) }
                },
                enabled = text.toIntOrNull() in 1..28
            ) {
                Text("Opslaan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annuleren")
            }
        }
    )
}
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TransactionItem(
    transaction: Transaction,
    onOpenActions: () -> Unit
) {
    val amountText = formatCents(kotlin.math.abs(transaction.amount))
    val accent = if (transaction.isIncome) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.error
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onOpenActions,
                onLongClick = onOpenActions
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(36.dp)
                    .background(accent, RoundedCornerShape(2.dp))
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (transaction.needsCategory || transaction.category.isBlank())
                        nl.haddem.financetracker.data.TO_CATEGORIZE_LABEL else transaction.category,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )
                val subtitle = listOfNotNull(
                    transaction.merchant?.takeIf { it.isNotBlank() },
                    transaction.note.takeIf { it.isNotBlank() }
                ).joinToString(" · ")
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                nl.haddem.financetracker.data.roundUpLabel(transaction)?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Text(
                text = if (transaction.isIncome) "+ $amountText" else "- $amountText",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = accent
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }
}
@Composable
fun IncomeExpenseBars(
    income: Long,
    expense: Long,
    modifier: Modifier = Modifier
) {
    val max = maxOf(income, expense, 1L)

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Inkomsten vs Uitgaven",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(12.dp))

        // Inkomsten balk
        Text("Inkomsten  ${formatCents(income)}", style = MaterialTheme.typography.bodySmall)
        Spacer(modifier = Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { (income.toDouble() / max.toDouble()).toFloat() },
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Uitgaven balk
        Text("Uitgaven  ${formatCents(expense)}", style = MaterialTheme.typography.bodySmall)
        Spacer(modifier = Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { (expense.toDouble() / max.toDouble()).toFloat() },
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp),
            color = MaterialTheme.colorScheme.error,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
    }
}

@Composable
fun BudgetProgressBar(
    spent: Long,
    budgeted: Long,
    modifier: Modifier = Modifier
) {
    val progress = if (budgeted > 0L) (spent.toDouble() / budgeted.toDouble()).toFloat().coerceIn(0f, 1.5f) else 0f
    val overBudget = spent > budgeted

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Budget gebruikt",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "${(progress * 100).toInt()}%",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = if (overBudget) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        LinearProgressIndicator(
            progress = { progress.coerceAtMost(1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp),
            color = if (overBudget) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "${formatCents(spent)} van ${formatCents(budgeted)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}