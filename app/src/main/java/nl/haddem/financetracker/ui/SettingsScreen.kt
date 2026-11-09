package nl.haddem.financetracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import nl.haddem.financetracker.ui.theme.LocalFinanceColors
import nl.haddem.financetracker.ui.theme.ThemeMode

/** Instellingen-tab (richting B): Pi-sync, import, weergave en overige instellingen. */
@Composable
fun SettingsScreen(
    salaryDay: Int,
    onSalaryDayChange: (Int) -> Unit,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    onOpenBudget: () -> Unit,
    onOpenCategories: () -> Unit,
    syncState: SyncUiState,
    conflictCount: Int,
    pendingCount: Int,
    onOpenSync: () -> Unit,
    onOpenConflicts: () -> Unit,
    onSyncNow: () -> Unit,
    roundUpEnabled: Boolean,
    onRoundUpChange: (Boolean) -> Unit,
    toCategorizeCount: Int,
    onOpenToCategorize: () -> Unit,
    t212Active: Boolean,
    onT212ActiveChange: (Boolean) -> Unit,
    onPickT212Csv: () -> Unit
) {
    val fc = LocalFinanceColors.current
    var showSalaryDayDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showRaboInfo by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ScreenTitle("Instellingen")

        SectionLabel("Synchronisatie")
        BCard(Modifier.padding(horizontal = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val ok = syncState.hasToken && !syncFailed(syncState)
                ColorDot(if (!syncState.hasToken) fc.faint else if (ok) fc.income else fc.expense, 10)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Raspberry Pi", fontWeight = FontWeight.SemiBold)
                    Text(
                        when {
                            !syncState.hasToken -> "Nog niet ingesteld"
                            syncState.running -> "Bezig met synchroniseren…"
                            syncState.lastSyncAt > 0 -> "Laatste sync: " + relativeTime(syncState.lastSyncAt) +
                                syncState.lastStatus.takeIf { it.isNotEmpty() }.let { if (it != null) " · $it" else "" }
                            else -> syncSummary(syncState)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (syncFailed(syncState)) fc.expense else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onOpenSync) { Text("Instellen") }
            }
            Spacer(Modifier.height(10.dp))
            StatTileRow { tile ->
                StatTile(pendingCount.toString(), "wachtend", tile)
                StatTile(
                    conflictCount.toString(),
                    if (conflictCount == 1) "conflict" else "conflicten",
                    tile.clickable(enabled = conflictCount > 0, onClick = onOpenConflicts),
                    if (conflictCount > 0) fc.warning else Color.Unspecified
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onSyncNow,
                    enabled = syncState.hasToken && !syncState.running,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Sync, contentDescription = null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Nu synchroniseren")
                }
                if (conflictCount > 0) {
                    OutlinedButton(onClick = onOpenConflicts) { Text("Conflicten ($conflictCount)") }
                }
            }
        }

        SectionLabel("Importeren")
        BCard(Modifier.padding(horizontal = 14.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            SettingRow(
                title = "Trading 212 actief",
                subtitle = "Uit: T212-import en -hints verbergen. Bestaande T212-gegevens blijven zichtbaar.",
                onClick = { onT212ActiveChange(!t212Active) },
                trailing = { Switch(checked = t212Active, onCheckedChange = onT212ActiveChange) }
            )
            if (t212Active) {
                BDivider()
                SettingRow(
                    title = "Trading 212",
                    subtitle = "CSV-export: winkelnamen aanvullen. Het bestand blijft op je telefoon.",
                    dot = Color(0xFF29B6F6),
                    trailing = { OutlinedButton(onClick = onPickT212Csv) { Text("CSV kiezen") } }
                )
            }
            BDivider()
            SettingRow(
                title = "Rabobank",
                subtitle = "Komt binnen via de Pi-sync",
                dot = fc.warning,
                onClick = { showRaboInfo = true }
            )
        }

        SectionLabel("Weergave")
        BCard(Modifier.padding(horizontal = 14.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            SettingRow("Thema", themeMode.labelNl + " — " + themeMode.descriptionNl, onClick = { showThemeDialog = true })
            BDivider()
            SettingRow("Begin van de periode", "Salarisdag: de ${salaryDay}e van de maand", onClick = { showSalaryDayDialog = true })
        }

        SectionLabel("Overig")
        BCard(Modifier.padding(horizontal = 14.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            SettingRow(
                "T212-uitgaven altijd afronden",
                "Afronding naar hele euro's gaat naar Sparen & Beleggen",
                onClick = { onRoundUpChange(!roundUpEnabled) },
                trailing = { Switch(checked = roundUpEnabled, onCheckedChange = onRoundUpChange) }
            )
            BDivider()
            SettingRow(
                "Te categoriseren & regels",
                if (toCategorizeCount == 0) "Alles is gecategoriseerd" else "$toCategorizeCount transactie(s) wachten",
                onClick = onOpenToCategorize
            )
            BDivider()
            SettingRow("Categorieën beheren", "Namen, kleuren, inkomsten en uitgaven", onClick = onOpenCategories)
            BDivider()
            SettingRow("Begroting instellen", "Geraamde inkomsten en uitgaven per categorie", onClick = onOpenBudget)
        }
        Spacer(Modifier.height(96.dp))
    }

    if (showRaboInfo) {
        AlertDialog(
            onDismissRequest = { showRaboInfo = false },
            title = { Text("Rabobank") },
            text = {
                Text(
                    "Rabobank-transacties worden op de Pi ingelezen en komen via de sync in de app. " +
                        "Een Rabo-CSV direct in de app importeren kan (nog) niet."
                )
            },
            confirmButton = { TextButton(onClick = { showRaboInfo = false }) { Text("Oké") } }
        )
    }

    if (showSalaryDayDialog) {
        SalaryDayDialog(
            currentDay = salaryDay,
            onConfirm = {
                onSalaryDayChange(it)
                showSalaryDayDialog = false
            },
            onDismiss = { showSalaryDayDialog = false }
        )
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text("Thema kiezen") },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = mode == themeMode,
                                    onClick = {
                                        onThemeModeChange(mode)
                                        showThemeDialog = false
                                    },
                                    role = Role.RadioButton
                                )
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = mode == themeMode,
                                onClick = null
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(mode.labelNl, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    mode.descriptionNl,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) {
                    Text("Sluiten")
                }
            }
        )
    }
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String,
    onClick: (() -> Unit)? = null,
    dot: Color? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dot != null) {
            ColorDot(dot, 10)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        when {
            trailing != null -> trailing()
            onClick != null -> Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}
