package nl.haddem.financetracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import nl.haddem.financetracker.data.Category
import nl.haddem.financetracker.data.RULE_ACTIVE
import nl.haddem.financetracker.data.RULE_PROPOSED
import nl.haddem.financetracker.data.RULE_REJECTED
import nl.haddem.financetracker.data.Rule
import nl.haddem.financetracker.data.T212Csv
import nl.haddem.financetracker.data.Transaction
import nl.haddem.financetracker.data.formatCents
import nl.haddem.financetracker.data.selectableCategories
import nl.haddem.financetracker.ui.theme.LocalFinanceColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private val nlDateTime = SimpleDateFormat("EEE d MMM HH:mm", Locale.forLanguageTag("nl-NL"))

@Composable
fun ToCategorizeScreen(
    transactions: List<Transaction>,
    categories: List<Category>,
    rules: List<Rule>,
    syncState: SyncUiState,
    onSyncChipClick: () -> Unit,
    onCategorize: (uids: List<String>, categoryUid: String, remember: Boolean) -> Unit,
    onConfirmAllSuggestions: () -> Unit,
    onRuleState: (Rule, String) -> Unit,
    onRuleCategory: (Rule, String) -> Unit,
    onBack: () -> Unit
) {
    val fc = LocalFinanceColors.current
    val active = categories.filter { !it.deleted }
    val byUid = active.associateBy { it.uid }
    val colors = remember(categories) { categoryColorMap(categories) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var rememberRule by remember { mutableStateOf(false) }
    var pickFor by remember { mutableStateOf<List<String>?>(null) }
    val proposed = rules.filter { it.state == RULE_PROPOSED }
    val activeRules = rules.filter { it.state == RULE_ACTIVE }
    var editRule by remember { mutableStateOf<Rule?>(null) }
    // Geselecteerde uids die niet meer in de lijst staan (al gecategoriseerd) vallen weg.
    val present = transactions.map { it.uid }.toSet()
    LaunchedEffect(present) { selected = selected intersect present }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenTitle("Te categoriseren", onBack = onBack) {
                if (transactions.isNotEmpty()) CountBadge(transactions.size)
            }
            SyncStatusChip(syncState, onSyncChipClick, Modifier.padding(start = 20.dp, top = 2.dp))

            LazyColumn(
                Modifier.weight(1f).padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(top = 10.dp, bottom = if (selected.isNotEmpty()) 120.dp else 24.dp)
            ) {
                item {
                    BCard(contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
                        Row(
                            Modifier.fillMaxWidth().clickable { rememberRule = !rememberRule },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = rememberRule, onCheckedChange = { rememberRule = it })
                            Text("Onthoud dit (maak een regel per winkel)", Modifier.weight(1f))
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(start = 6.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${transactions.size} transactie(s) · ${formatCents(transactions.sumOf { abs(it.amount) })}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = onConfirmAllSuggestions,
                                enabled = transactions.any { it.suggestedCategoryUid in byUid }
                            ) { Text("Alle suggesties ✓") }
                        }
                    }
                }
                if (transactions.isNotEmpty()) {
                    item {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (selected.isEmpty()) "← categorie kiezen · → suggestie bevestigen · tik om te selecteren"
                                else "${selected.size} van ${transactions.size} geselecteerd",
                                style = MaterialTheme.typography.labelMedium,
                                color = fc.faint,
                                modifier = Modifier.weight(1f)
                            )
                            LinkText(if (selected.size == transactions.size) "Niets selecteren" else "Alles selecteren") {
                                selected = if (selected.size == transactions.size) emptySet() else present
                            }
                        }
                    }
                } else {
                    item {
                        EmptyState("Alles is gecategoriseerd", "Nieuwe transacties van de Pi zonder categorie verschijnen hier.")
                    }
                }
                items(transactions, key = { it.uid }) { t ->
                    val suggestion = t.suggestedCategoryUid?.let { byUid[it] }
                    SwipeInboxRow(
                        t = t,
                        colors = colors,
                        suggestion = suggestion,
                        isSelected = t.uid in selected,
                        onToggle = { selected = if (t.uid in selected) selected - t.uid else selected + t.uid },
                        onConfirm = { suggestion?.let { onCategorize(listOf(t.uid), it.uid, rememberRule) } },
                        onPick = { pickFor = listOf(t.uid) }
                    )
                }
                if (proposed.isNotEmpty()) {
                    item { SectionLabel("Voorgestelde regels", Modifier.padding(start = 0.dp)) }
                    items(proposed, key = { "rule-" + it.uid }) { r ->
                        BCard(contentPadding = PaddingValues(0.dp)) {
                            ListItem(
                                headlineContent = { Text("${r.merchant ?: "Elke winkel"} → ${byUid[r.categoryUid]?.name ?: "?"}") },
                                supportingContent = { Text(describeRule(r)) },
                                trailingContent = {
                                    Row {
                                        TextButton(onClick = { onRuleState(r, RULE_ACTIVE) }) { Text("Goedkeuren") }
                                        TextButton(onClick = { onRuleState(r, RULE_REJECTED) }) { Text("Afwijzen") }
                                    }
                                },
                                colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent)
                            )
                        }
                    }
                }
                if (activeRules.isNotEmpty()) {
                    item { SectionLabel("Actieve regels · tik om te wijzigen", Modifier.padding(start = 0.dp)) }
                    items(activeRules, key = { "active-" + it.uid }) { r ->
                        BCard(contentPadding = PaddingValues(0.dp)) {
                            ListItem(
                                headlineContent = { Text("${r.merchant ?: "Elke winkel"} → ${byUid[r.categoryUid]?.name ?: "?"}") },
                                supportingContent = { Text(describeRule(r)) },
                                leadingContent = { byUid[r.categoryUid]?.let { ColorDot(androidx.compose.ui.graphics.Color(it.colorArgb), 10) } },
                                modifier = Modifier.clickable { editRule = r },
                                colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent)
                            )
                        }
                    }
                }
            }
        }

        if (selected.isNotEmpty()) {
            SelectionBar(
                count = selected.size,
                totalCents = transactions.filter { it.uid in selected }.sumOf { if (it.isIncome) abs(it.amount) else -abs(it.amount) },
                onClear = { selected = emptySet() },
                onPick = { pickFor = selected.toList() },
                modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp)
            )
        }
    }

    editRule?.let { rule ->
        AlertDialog(
            onDismissRequest = { editRule = null },
            title = { Text("Regel: ${rule.merchant ?: "Elke winkel"}") },
            text = {
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(selectableCategories(active, rule.isIncome), key = { it.uid }) { c ->
                        Text(
                            if (c.uid == rule.categoryUid) "✓ ${c.name}" else c.name,
                            Modifier.fillMaxWidth().clickable {
                                if (c.uid != rule.categoryUid) onRuleCategory(rule, c.uid)
                                editRule = null
                            }.padding(12.dp)
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { editRule = null }) { Text("Annuleren") } },
            dismissButton = {
                TextButton(onClick = { onRuleState(rule, RULE_REJECTED); editRule = null }) { Text("Uitzetten") }
            }
        )
    }

    pickFor?.let { uids ->
        // Alleen categorieën met dezelfde richting (inkomen/uitgave) als de gekozen transacties.
        val directions = transactions.filter { it.uid in uids }.map { it.isIncome }.toSet()
        CategoryPickerDialog(
            categories = active,
            directions = directions,
            title = if (uids.size > 1) "Categorie voor ${uids.size} transacties" else "Kies categorie",
            header = {
                Row(Modifier.fillMaxWidth().clickable { rememberRule = !rememberRule }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = rememberRule, onCheckedChange = { rememberRule = it })
                    Text("Onthoud dit", style = MaterialTheme.typography.bodyMedium)
                }
            },
            onPick = { c ->
                onCategorize(uids, c.uid, rememberRule)
                selected = selected - uids.toSet()
                pickFor = null
            },
            onDismiss = { pickFor = null }
        )
    }
}

/** Inbox-regel: naar links vegen = categorie kiezen, naar rechts = suggestie bevestigen. */
@Composable
private fun SwipeInboxRow(
    t: Transaction,
    colors: Map<String, Int>,
    suggestion: Category?,
    isSelected: Boolean,
    onToggle: () -> Unit,
    onConfirm: () -> Unit,
    onPick: () -> Unit
) {
    val fc = LocalFinanceColors.current
    val state = rememberSwipeToDismissBoxState()
    val scope = rememberCoroutineScope()
    val shape = RoundedCornerShape(16.dp)
    SwipeToDismissBox(
        state = state,
        modifier = Modifier.clip(shape),
        enableDismissFromStartToEnd = suggestion != null,
        onDismiss = { direction ->
            when (direction) {
                SwipeToDismissBoxValue.EndToStart -> onPick()
                SwipeToDismissBoxValue.StartToEnd -> onConfirm()
                SwipeToDismissBoxValue.Settled -> Unit
            }
            scope.launch { state.reset() }
        },
        backgroundContent = {
            val toStart = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            Row(
                Modifier.fillMaxSize().background(if (toStart) fc.income else MaterialTheme.colorScheme.primary)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (toStart) Arrangement.Start else Arrangement.End
            ) {
                val onColor = MaterialTheme.colorScheme.onPrimary
                Icon(if (toStart) Icons.Default.Check else Icons.Default.Sell, contentDescription = null, tint = onColor)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (toStart) suggestion?.name ?: "" else "Categorie",
                    color = onColor, fontWeight = FontWeight.SemiBold
                )
            }
        }
    ) {
        Surface(
            shape = shape,
            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            BTransactionRow(
                t, colors,
                subtitle = "${nlDateTime.format(Date(t.date))} · ${sourceLabel(t.source)}",
                onClick = onToggle,
                leading = { Checkbox(checked = isSelected, onCheckedChange = { onToggle() }, Modifier.size(38.dp)) },
                below = { SuggestionChips(suggestion, onConfirm = onConfirm, onOther = onPick) }
            )
        }
    }
}

@Composable
private fun SelectionBar(count: Int, totalCents: Long, onClear: () -> Unit, onPick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        shadowElevation = 6.dp
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Categorie voor $count geselecteerd", fontWeight = FontWeight.SemiBold)
                Text(
                    "Totaal ${if (totalCents >= 0) "+" else "−"} ${formatCents(abs(totalCents))}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onClear) { Icon(Icons.Default.Close, contentDescription = "Selectie wissen") }
            Button(onClick = onPick) {
                Icon(Icons.Default.Sell, contentDescription = null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Kiezen")
            }
        }
    }
}

private fun describeRule(r: Rule): String = listOfNotNull(
    if (r.minAmount != null || r.maxAmount != null)
        "${r.minAmount?.let { formatCents(it) } ?: "…"} – ${r.maxAmount?.let { formatCents(it) } ?: "…"}" else null,
    if (r.timeFrom != null || r.timeTo != null) "${r.timeFrom ?: "…"}–${r.timeTo ?: "…"}" else null,
    r.weekdayList.takeIf { it.isNotEmpty() }?.joinToString(" ") { listOf("ma", "di", "wo", "do", "vr", "za", "zo")[(it - 1).coerceIn(0, 6)] }
).joinToString(" · ").ifEmpty { "Altijd" }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CsvImportScreen(
    state: CsvImportState?,
    onPickFile: () -> Unit,
    onApply: () -> Unit,
    onBack: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("T212-CSV importeren") },
            navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Terug") }
            }
        )
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            item {
                Text(
                    "Kies een transactie-export uit Trading 212. Het bestand wordt alleen op deze telefoon gelezen. " +
                        "Winkelnamen worden gekoppeld op bedrag: de T212-uitgave moet binnen 3 dagen na de aankoop staan. Twijfelgevallen laten we aan jou.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Button(onClick = onPickFile, modifier = Modifier.padding(vertical = 8.dp)) { Text("CSV kiezen") }
                state?.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
            val result = state?.result
            if (result != null) {
                item {
                    Text("Gekoppeld: ${result.matched.size}", style = MaterialTheme.typography.titleMedium)
                    if (result.matched.isNotEmpty()) {
                        Button(onClick = onApply, enabled = !state.applied) {
                            Text(if (state.applied) "Winkelnamen toegepast" else "Winkelnamen toepassen")
                        }
                    }
                }
                items(result.matched) { m -> CsvLineRow(m.line, "→ ${formatCents(abs(m.transaction.amount))} op ${nlDateTime.format(Date(m.transaction.date))}") }
                item { Text("Twijfel: ${result.ambiguous.size}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp)) }
                items(result.ambiguous) { a -> CsvLineRow(a.line, "${a.candidates.size} mogelijke transacties; niet automatisch gekoppeld") }
                item { Text("Geen match: ${result.unmatched.size}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp)) }
                items(result.unmatched) { l -> CsvLineRow(l, "Geen T212-uitgave met dit bedrag binnen 3 dagen na de aankoop") }
            }
        }
    }
}

@Composable
private fun CsvLineRow(line: T212Csv.Line, detail: String) {
    ListItem(
        headlineContent = { Text("${line.merchant} · ${formatCents(line.amountCents)}") },
        supportingContent = { Text("${nlDateTime.format(Date(line.timeMs))} · $detail") }
    )
}
