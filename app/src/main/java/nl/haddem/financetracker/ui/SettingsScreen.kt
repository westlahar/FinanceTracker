package nl.haddem.financetracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import nl.haddem.financetracker.ui.theme.ThemeMode

@OptIn(ExperimentalMaterial3Api::class)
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
    onOpenSync: () -> Unit,
    onSyncNow: () -> Unit,
    onBack: () -> Unit,
    roundUpEnabled: Boolean = false,
    onRoundUpChange: (Boolean) -> Unit = {},
    toCategorizeCount: Int = 0,
    onOpenToCategorize: () -> Unit = {},
    onOpenCsvImport: () -> Unit = {}
) {
    var showSalaryDayDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Instellingen") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Terug"
                    )
                }
            }
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ListItem(
                headlineContent = { Text("Salarisdag") },
                supportingContent = { Text("Start van de periode: de ${salaryDay}e") },
                trailingContent = {
                    Icon(Icons.Default.Edit, contentDescription = null)
                },
                modifier = Modifier.clickable { showSalaryDayDialog = true }
            )

            HorizontalDivider()

            ListItem(
                headlineContent = { Text("Thema") },
                supportingContent = { Text(themeMode.labelNl + " — " + themeMode.descriptionNl) },
                leadingContent = {
                    Icon(Icons.Default.DarkMode, contentDescription = null)
                },
                trailingContent = {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                },
                modifier = Modifier.clickable { showThemeDialog = true }
            )

            HorizontalDivider()

            ListItem(
                headlineContent = { Text("Begroting") },
                supportingContent = { Text("Geraamde inkomsten en uitgaven") },
                trailingContent = {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                },
                modifier = Modifier.clickable(onClick = onOpenBudget)
            )

            HorizontalDivider()

            ListItem(
                headlineContent = { Text("Categorieën") },
                supportingContent = { Text("Beheer inkomsten- en uitgavencategorieën") },
                trailingContent = {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                },
                modifier = Modifier.clickable(onClick = onOpenCategories)
            )

            HorizontalDivider()

            ListItem(
                headlineContent = { Text("Synchronisatie met de Pi") },
                supportingContent = {
                    Text(
                        syncSummary(syncState) +
                            if (conflictCount > 0) "\n$conflictCount conflict(en) wachten op jouw keuze" else ""
                    )
                },
                leadingContent = { Icon(Icons.Default.Sync, contentDescription = null) },
                modifier = Modifier.clickable(onClick = onOpenSync)
            )
            Button(
                onClick = onSyncNow,
                enabled = syncState.hasToken && !syncState.running,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Nu synchroniseren")
            }

            HorizontalDivider()

            ListItem(
                headlineContent = { Text("T212-uitgaven altijd afronden") },
                supportingContent = { Text("Afronding naar hele euro's gaat naar Sparen & Beleggen") },
                trailingContent = { Switch(checked = roundUpEnabled, onCheckedChange = onRoundUpChange) },
                modifier = Modifier.clickable { onRoundUpChange(!roundUpEnabled) }
            )
            ListItem(
                headlineContent = { Text("Te categoriseren") },
                supportingContent = { Text(if (toCategorizeCount == 0) "Alles is gecategoriseerd" else "$toCategorizeCount transactie(s) en regels") },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                modifier = Modifier.clickable(onClick = onOpenToCategorize)
            )
            ListItem(
                headlineContent = { Text("T212-CSV importeren") },
                supportingContent = { Text("Winkelnamen aanvullen; het bestand blijft op je telefoon") },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                modifier = Modifier.clickable(onClick = onOpenCsvImport)
            )
        }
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
