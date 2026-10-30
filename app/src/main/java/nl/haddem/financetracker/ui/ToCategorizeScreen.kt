package nl.haddem.financetracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import nl.haddem.financetracker.data.Category
import nl.haddem.financetracker.data.RULE_ACTIVE
import nl.haddem.financetracker.data.RULE_PROPOSED
import nl.haddem.financetracker.data.RULE_REJECTED
import nl.haddem.financetracker.data.Rule
import nl.haddem.financetracker.data.T212Csv
import nl.haddem.financetracker.data.Transaction
import nl.haddem.financetracker.data.formatCents
import nl.haddem.financetracker.data.selectableCategories
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private val nlDateTime = SimpleDateFormat("EEE d MMM HH:mm", Locale.forLanguageTag("nl-NL"))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToCategorizeScreen(
    transactions: List<Transaction>,
    categories: List<Category>,
    rules: List<Rule>,
    onCategorize: (uids: List<String>, categoryUid: String, remember: Boolean) -> Unit,
    onConfirmAllSuggestions: () -> Unit,
    onRuleState: (Rule, String) -> Unit,
    onRuleCategory: (Rule, String) -> Unit,
    onBack: () -> Unit
) {
    val active = categories.filter { !it.deleted }
    val byUid = active.associateBy { it.uid }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var rememberRule by remember { mutableStateOf(false) }
    var pickFor by remember { mutableStateOf<List<String>?>(null) }
    val proposed = rules.filter { it.state == RULE_PROPOSED }
    val activeRules = rules.filter { it.state == RULE_ACTIVE }
    var editRule by remember { mutableStateOf<Rule?>(null) }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Te categoriseren") },
            navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Terug") }
            }
        )
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(
                "${transactions.size} transactie(s) · ${formatCents(transactions.sumOf { abs(it.amount) })}",
                style = MaterialTheme.typography.titleSmall
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = rememberRule, onCheckedChange = { rememberRule = it })
                Text("Onthoud dit (maak een regel per winkel)")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onConfirmAllSuggestions,
                    enabled = transactions.any { it.suggestedCategoryUid in byUid }
                ) { Text("Alles met suggestie bevestigen") }
                Button(onClick = { pickFor = selected.toList() }, enabled = selected.isNotEmpty()) {
                    Text("Categorie (${selected.size})")
                }
            }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            items(transactions, key = { it.uid }) { t ->
                val suggestion = t.suggestedCategoryUid?.let { byUid[it] }
                Row(
                    Modifier.fillMaxWidth().clickable {
                        selected = if (t.uid in selected) selected - t.uid else selected + t.uid
                    }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = t.uid in selected, onCheckedChange = {
                        selected = if (it) selected + t.uid else selected - t.uid
                    })
                    Column(Modifier.weight(1f)) {
                        Text(t.merchant ?: t.note.ifBlank { "Onbekende winkel" }, fontWeight = FontWeight.Medium)
                        Text(
                            "${nlDateTime.format(Date(t.date))} · ${formatCents(abs(t.amount))}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (suggestion != null) {
                        // Eén tik bevestigt de suggestie.
                        AssistChip(
                            onClick = { onCategorize(listOf(t.uid), suggestion.uid, rememberRule); selected = selected - t.uid },
                            label = { Text("✓ ${suggestion.name}") }
                        )
                    } else {
                        TextButton(onClick = { pickFor = listOf(t.uid) }) { Text("Kies") }
                    }
                }
                HorizontalDivider()
            }
            if (proposed.isNotEmpty()) {
                item {
                    Text(
                        "Voorgestelde regels",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                    )
                }
                items(proposed, key = { "rule-" + it.uid }) { r ->
                    ListItem(
                        headlineContent = { Text("${r.merchant ?: "Elke winkel"} → ${byUid[r.categoryUid]?.name ?: "?"}") },
                        supportingContent = { Text(describeRule(r)) },
                        trailingContent = {
                            Row {
                                TextButton(onClick = { onRuleState(r, RULE_ACTIVE) }) { Text("Goedkeuren") }
                                TextButton(onClick = { onRuleState(r, RULE_REJECTED) }) { Text("Afwijzen") }
                            }
                        }
                    )
                }
            }
            if (activeRules.isNotEmpty()) {
                item {
                    Text(
                        "Actieve regels",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                    )
                }
                items(activeRules, key = { "active-" + it.uid }) { r ->
                    ListItem(
                        headlineContent = { Text("${r.merchant ?: "Elke winkel"} → ${byUid[r.categoryUid]?.name ?: "?"}") },
                        supportingContent = { Text(describeRule(r)) },
                        modifier = Modifier.clickable { editRule = r }
                    )
                }
            }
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
        AlertDialog(
            onDismissRequest = { pickFor = null },
            title = { Text("Kies categorie") },
            text = {
                if (directions.size > 1) {
                    Text("Je hebt inkomsten en uitgaven tegelijk gekozen. Kies alleen inkomsten of alleen uitgaven.")
                } else LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(selectableCategories(active, directions.singleOrNull() ?: false), key = { it.uid }) { c ->
                        Text(
                            c.name,
                            Modifier.fillMaxWidth().clickable {
                                onCategorize(uids, c.uid, rememberRule)
                                selected = selected - uids.toSet()
                                pickFor = null
                            }.padding(12.dp)
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickFor = null }) { Text("Annuleren") } }
        )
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
                        "Winkelnamen worden gekoppeld op bedrag en tijd (±5 minuten). Twijfelgevallen laten we aan jou.",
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
                items(result.unmatched) { l -> CsvLineRow(l, "Geen T212-transactie met dit bedrag rond deze tijd") }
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
