package nl.haddem.financetracker.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import nl.haddem.financetracker.data.Category
import nl.haddem.financetracker.data.SOURCE_T212
import nl.haddem.financetracker.data.Transaction
import nl.haddem.financetracker.data.formatCents
import nl.haddem.financetracker.data.isInternalTransferName
import nl.haddem.financetracker.ui.theme.LocalFinanceColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val NL = Locale.forLanguageTag("nl-NL")
private val weekdayDate = DateTimeFormatter.ofPattern("EEE d MMM", NL)
private val timeOfDay = DateTimeFormatter.ofPattern("HH:mm", NL)

private fun localDate(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()

private fun dayHeader(d: LocalDate): String {
    val today = LocalDate.now()
    val base = weekdayDate.format(d).replace(".", "")
    return when (d) {
        today -> "Vandaag · $base"
        today.minusDays(1) -> "Gisteren · $base"
        else -> base
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionListScreen(
    transactions: List<Transaction>,
    categories: List<Category>,
    salaryDay: Int,
    periodOffset: Int,
    onPeriodOffsetChange: (Int) -> Unit,
    syncState: SyncUiState,
    onSyncChipClick: () -> Unit,
    onEdit: (Transaction) -> Unit,
    onDelete: (Transaction) -> Unit,
    onAddTransaction: () -> Unit = {}
) {
    val fc = LocalFinanceColors.current
    var selectedTransaction by remember { mutableStateOf<Transaction?>(null) }
    var showActionDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var accountName by rememberSaveable { mutableStateOf(AccountFilter.ALL.name) }
    val account = AccountFilter.valueOf(accountName)
    var selectedCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var categoryExpanded by remember { mutableStateOf(false) }

    val period = remember(salaryDay, periodOffset) { salaryPeriod(salaryDay, periodOffset) }
    val periodTransactions = remember(transactions, period) {
        transactions.filter { it.date in period }.sortedByDescending { it.date }
    }
    val availableCategories = remember(periodTransactions) {
        periodTransactions.map { displayCategory(it) }.distinct().sorted()
    }
    LaunchedEffect(availableCategories, selectedCategory) {
        if (selectedCategory != null && selectedCategory !in availableCategories) selectedCategory = null
    }
    val listToShow = remember(periodTransactions, account, query, selectedCategory) {
        filterTransactions(periodTransactions, account, query)
            .filter { selectedCategory == null || displayCategory(it) == selectedCategory }
    }
    val grouped = remember(listToShow) { listToShow.groupBy { localDate(it.date) } }
    val colors = remember(categories) { categoryColorMap(categories) }
    val counts = remember(periodTransactions) {
        AccountFilter.entries.associateWith { f -> periodTransactions.count { f.matches(it) } }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Transacties")
        SyncStatusChip(syncState, onSyncChipClick, Modifier.padding(start = 20.dp, top = 2.dp))

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Zoek op naam, bedrag of categorie") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                    Icon(Icons.Default.Close, contentDescription = "Zoektekst wissen")
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Search),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedBorderColor = fc.cardBorder
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)
        )

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AccountFilter.entries
                .filter { it != AccountFilter.MANUAL || (counts[it] ?: 0) > 0 || account == it }
                .forEach { f ->
                    FilterChip(
                        selected = account == f,
                        onClick = { accountName = f.name },
                        label = { Text("${f.label}  ${counts[f] ?: 0}") },
                        leadingIcon = if (f == AccountFilter.ALL) null else {
                            { ColorDot(accountColor(f), 8) }
                        },
                        shape = RoundedCornerShape(20.dp)
                    )
                }
            Box {
                FilterChip(
                    selected = selectedCategory != null,
                    onClick = { categoryExpanded = true },
                    label = { Text(selectedCategory ?: "Categorie", maxLines = 1) },
                    trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null, Modifier.size(16.dp)) },
                    shape = RoundedCornerShape(20.dp)
                )
                DropdownMenu(expanded = categoryExpanded, onDismissRequest = { categoryExpanded = false }) {
                    DropdownMenuItem(text = { Text("Alle categorieën") }, onClick = { selectedCategory = null; categoryExpanded = false })
                    availableCategories.forEach { c ->
                        DropdownMenuItem(text = { Text(c) }, onClick = { selectedCategory = c; categoryExpanded = false })
                    }
                }
            }
        }
        PeriodNavigator(period, periodOffset, salaryDay, onPeriodOffsetChange)

        if (listToShow.isEmpty()) {
            val filtered = selectedCategory != null || query.isNotBlank() || account != AccountFilter.ALL
            EmptyState(
                title = if (filtered) "Geen transacties" else "Nog geen transacties",
                message = if (filtered) "Niets gevonden met deze filters in deze periode."
                else "In deze periode staat nog niets. Voeg je eerste inkomst of uitgave toe.",
                actionLabel = if (filtered) "Filters wissen" else "Transactie toevoegen",
                onAction = if (filtered) {
                    { selectedCategory = null; query = ""; accountName = AccountFilter.ALL.name }
                } else onAddTransaction,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 14.dp),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                grouped.forEach { (day, dayTransactions) ->
                    item(key = "day_$day") {
                        // Dagtotaal zonder 'Eigen rekening', net als de andere totalen.
                        val net = dayTransactions.filterNot { isInternalTransferName(it.category) }
                            .sumOf { if (it.isIncome) it.amount else -kotlin.math.abs(it.amount) }
                        Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 14.dp, bottom = 6.dp)) {
                            Text(
                                dayHeader(day).uppercase(NL), style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold, color = fc.faint, modifier = Modifier.weight(1f)
                            )
                            Text(
                                (if (net >= 0) "+ " else "− ") + formatCents(kotlin.math.abs(net)),
                                style = MaterialTheme.typography.labelMedium, color = fc.faint
                            )
                        }
                        BCard(contentPadding = PaddingValues(0.dp)) {
                            dayTransactions.forEachIndexed { i, t ->
                                if (i > 0) BDivider()
                                val time = if (t.source == SOURCE_T212 || t.source == SOURCE_RABO)
                                    " · " + timeOfDay.format(Instant.ofEpochMilli(t.date).atZone(ZoneId.systemDefault())) else ""
                                val subtitle = displayCategory(t) + time +
                                    (if (t.merchant != null && t.note.isNotBlank()) " · ${t.note}" else "")
                                BTransactionRow(t, colors, subtitle, onClick = {
                                    selectedTransaction = t
                                    showActionDialog = true
                                })
                            }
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
fun accountColor(f: AccountFilter) = when (f) {
    AccountFilter.RABO -> LocalFinanceColors.current.warning
    AccountFilter.T212 -> androidx.compose.ui.graphics.Color(0xFF29B6F6)
    else -> LocalFinanceColors.current.faint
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
