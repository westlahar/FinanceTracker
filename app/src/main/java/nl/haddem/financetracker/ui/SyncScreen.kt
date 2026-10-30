package nl.haddem.financetracker.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import nl.haddem.financetracker.data.SyncConflict
import nl.haddem.financetracker.data.formatCents
import nl.haddem.financetracker.sync.BudgetData
import nl.haddem.financetracker.sync.CategoryData
import nl.haddem.financetracker.sync.RemoteRecord
import nl.haddem.financetracker.sync.RuleData
import nl.haddem.financetracker.sync.SettingData
import nl.haddem.financetracker.sync.SyncJson
import nl.haddem.financetracker.sync.TransactionData
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Status van de laatste sync, voor Instellingen en het sync-scherm. */
fun syncSummary(state: SyncUiState): String = when {
    state.running -> "Bezig met synchroniseren…"
    !state.hasToken -> "Nog niet ingesteld"
    state.lastStatus.isNotEmpty() && state.lastSyncAt > 0 ->
        state.lastStatus + " — laatst gelukt " + formatDateTime(state.lastSyncAt)
    state.lastStatus.isNotEmpty() -> state.lastStatus
    else -> "Nog niet gesynchroniseerd"
}

private fun formatDateTime(millis: Long): String =
    SimpleDateFormat("d MMM HH:mm", Locale.forLanguageTag("nl-NL")).format(Date(millis))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncScreen(
    state: SyncUiState,
    conflicts: List<SyncConflict>,
    onSave: (baseUrl: String, newToken: String?, syncOnStart: Boolean) -> Unit,
    onSyncNow: () -> Unit,
    onTestConnection: () -> Unit,
    onOpenConflicts: () -> Unit,
    onBack: () -> Unit
) {
    var url by remember(state.baseUrl) { mutableStateOf(state.baseUrl) }
    var token by remember { mutableStateOf("") }
    var syncOnStart by remember(state.syncOnStart) { mutableStateOf(state.syncOnStart) }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Synchronisatie met de Pi") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Terug")
                }
            }
        )
        Column(
            modifier = Modifier.weight(1f).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("Adres van de Pi (via Tailscale)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = token,
                onValueChange = { token = it },
                label = { Text(if (state.hasToken) "Nieuw token (leeg = huidige houden)" else "Token") },
                supportingText = { Text(if (state.hasToken) "Er is een token opgeslagen" else "Maak het token aan op de Pi") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth()
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                Text("Synchroniseren bij opstarten", modifier = Modifier.weight(1f).padding(top = 12.dp))
                Switch(checked = syncOnStart, onCheckedChange = { syncOnStart = it })
            }
            Button(
                onClick = {
                    onSave(url, token.takeIf { it.isNotBlank() }, syncOnStart)
                    token = ""
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Opslaan") }

            HorizontalDivider()

            Text(syncSummary(state), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onSyncNow, enabled = !state.running && state.hasToken) {
                    Text("Nu synchroniseren")
                }
                OutlinedButton(onClick = onTestConnection, enabled = !state.running) {
                    Text("Verbinding testen")
                }
            }
            if (conflicts.isNotEmpty()) {
                ListItem(
                    headlineContent = { Text("${conflicts.size} conflict(en) — jij kiest") },
                    supportingContent = { Text("Deze records worden niet gesynchroniseerd tot je een keuze maakt") },
                    trailingContent = { TextButton(onClick = onOpenConflicts) { Text("Bekijken") } }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConflictScreen(
    conflicts: List<SyncConflict>,
    describeLocal: suspend (SyncConflict) -> String?,
    onKeepLocal: (SyncConflict) -> Unit,
    onUseServer: (SyncConflict) -> Unit,
    onBack: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Conflicten") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Terug")
                }
            }
        )
        if (conflicts.isEmpty()) {
            Text("Geen conflicten.", modifier = Modifier.padding(16.dp))
        }
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(conflicts, key = { it.uid }) { conflict ->
                val local by produceState<String?>(null, conflict) { value = describeLocal(conflict) }
                val server = remember(conflict.serverJson) {
                    conflict.serverJson?.let { runCatching { SyncJson.decodeRemote(it) }.getOrNull() }
                }
                val isName = conflict.kind == "name"
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            when (conflict.type) {
                                "transaction" -> "Transactie"
                                "category" -> if (isName) "Categorie met dezelfde naam" else "Categorie"
                                "setting" -> "Instelling afronden"
                                "rule" -> "Regel"
                                else -> "Begroting"
                            },
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text("Op deze telefoon: ${local ?: "—"}")
                        Text(
                            "Op de Pi: ${server?.let { describeRemote(it) } ?: "onbekend"}" +
                                (server?.updatedBy?.takeIf { it.isNotEmpty() }?.let { " (door $it)" } ?: "")
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onKeepLocal(conflict) }) {
                                Text(if (isName) "Lokaal hernoemen" else "Mijn versie houden")
                            }
                            Button(onClick = { onUseServer(conflict) }, enabled = server != null) {
                                Text(if (isName) "Pi-categorie gebruiken" else "Versie van Pi")
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun describeRemote(r: RemoteRecord): String {
    if (r.deleted) return "Verwijderd"
    return when (val d = r.data) {
        is TransactionData -> "${if (d.isIncome) "+" else "-"}${formatCents(d.amount)} · ${d.category}" +
            (if (d.note.isNotBlank()) " · ${d.note}" else "")
        is CategoryData -> d.name
        is BudgetData -> formatCents(d.amount)
        is SettingData -> if (d.enabled) "Afronden aan (stap ${formatCents(d.step)})" else "Afronden uit"
        is RuleData -> "Regel ${d.merchant ?: ""} (${d.state})"
        null -> "—"
    }
}
