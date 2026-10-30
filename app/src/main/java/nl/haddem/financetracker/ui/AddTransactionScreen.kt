package nl.haddem.financetracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import nl.haddem.financetracker.data.Category
import nl.haddem.financetracker.data.Transaction
import nl.haddem.financetracker.data.parseEurosToCents
import java.text.SimpleDateFormat
import java.util.*

/** DatePicker levert UTC-midnight; zet om naar lokale kalenderdag (12:00) tegen dagverschuiving. */
private fun utcMillisToLocalDayMillis(utcMillis: Long): Long {
    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        timeInMillis = utcMillis
    }
    return Calendar.getInstance().apply {
        clear()
        set(Calendar.YEAR, utc.get(Calendar.YEAR))
        set(Calendar.MONTH, utc.get(Calendar.MONTH))
        set(Calendar.DAY_OF_MONTH, utc.get(Calendar.DAY_OF_MONTH))
        set(Calendar.HOUR_OF_DAY, 12)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

/** Lokale dag → UTC-midnight voor initialSelectedDateMillis van DatePicker. */
private fun localDayMillisToUtcMillis(localMillis: Long): Long {
    val local = Calendar.getInstance().apply { timeInMillis = localMillis }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(Calendar.YEAR, local.get(Calendar.YEAR))
        set(Calendar.MONTH, local.get(Calendar.MONTH))
        set(Calendar.DAY_OF_MONTH, local.get(Calendar.DAY_OF_MONTH))
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

private fun centsToAmountInput(cents: Long): String {
    val euros = cents / 100
    val rem = (cents % 100).toInt()
    return if (rem == 0) euros.toString() else "$euros,${rem.toString().padStart(2, '0')}"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTransactionScreen(
    categories: List<Category>,
    existingTransaction: Transaction? = null,
    onSave: (Transaction, Boolean) -> Unit,
    onCancel: () -> Unit
) {
    var amountText by remember {
        mutableStateOf(existingTransaction?.amount?.let { centsToAmountInput(it) } ?: "")
    }
    var isIncome by remember { mutableStateOf(existingTransaction?.isIncome ?: false) }
    var category by remember { mutableStateOf(existingTransaction?.category ?: "") }
    var note by remember { mutableStateOf(existingTransaction?.note ?: "") }
    var selectedDateMillis by remember {
        mutableStateOf(existingTransaction?.date ?: System.currentTimeMillis())
    }
    var showDatePicker by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var roundUp by remember { mutableStateOf(false) }

    val currentCategories = categories
        .filter { it.isIncome == isIncome }
        .map { it.name }
        .sorted()

    // Wis categorie als die niet bij het gekozen type past (nieuw én bewerken)
    LaunchedEffect(isIncome, categories) {
        if (category.isNotBlank()) {
            val stillValid = categories.any { it.name == category && it.isIncome == isIncome }
            if (!stillValid) {
                category = ""
            }
        }
    }

    val dateFormat = SimpleDateFormat("d MMMM yyyy", Locale("nl", "NL"))
    val formattedDate = dateFormat.format(Date(selectedDateMillis))
    val parsedAmountCents = parseEurosToCents(amountText)

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    if (existingTransaction == null) "Transactie toevoegen"
                    else "Transactie bewerken"
                )
            },
            navigationIcon = {
                IconButton(onClick = onCancel) {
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it },
                label = { Text("Bedrag") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                prefix = { Text("€ ") }
            )

            if (existingTransaction == null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = roundUp,
                        onCheckedChange = { roundUp = it }
                    )
                    Text(
                        text = "Afronden + rest naar Sparen & Beleggen",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .clickable { roundUp = !roundUp }
                    )
                }
            }

            Text("Type", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = isIncome,
                    onClick = { isIncome = true },
                    label = { Text("Inkomsten") }
                )
                FilterChip(
                    selected = !isIncome,
                    onClick = { isIncome = false },
                    label = { Text("Uitgaven") }
                )
            }

            OutlinedTextField(
                value = formattedDate,
                onValueChange = {},
                readOnly = true,
                label = { Text("Datum") },
                modifier = Modifier.fillMaxWidth(),
                trailingIcon = {
                    IconButton(onClick = { showDatePicker = true }) {
                        Icon(Icons.Default.DateRange, contentDescription = "Kies datum")
                    }
                }
            )

            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = it }
            ) {
                OutlinedTextField(
                    value = category,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Categorie") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(),
                    placeholder = { Text("Kies een categorie") }
                )
                ExposedDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    if (currentCategories.isEmpty()) {
                        DropdownMenuItem(
                            text = { Text("Geen categorieën beschikbaar") },
                            onClick = { expanded = false },
                            enabled = false
                        )
                    } else {
                        currentCategories.forEach { item ->
                            DropdownMenuItem(
                                text = { Text(item) },
                                onClick = {
                                    category = item
                                    expanded = false
                                }
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Notitie (optioneel)") },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.weight(1f))

            Button(
                onClick = {
                    val amountCents = parsedAmountCents
                    if (amountCents != null && amountCents > 0L && category.isNotBlank()) {
                        val transaction = Transaction(
                            id = existingTransaction?.id ?: 0,
                            amount = amountCents,
                            isIncome = isIncome,
                            category = category,
                            note = note.trim(),
                            date = selectedDateMillis
                        )
                        // Round-up alleen bij nieuwe uitgaven; ViewModel handelt de tweede insert af
                        val doRoundUp = existingTransaction == null && roundUp && !isIncome
                        onSave(transaction, doRoundUp)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = parsedAmountCents != null && parsedAmountCents > 0L && category.isNotBlank()
            ) {
                Text("Opslaan")
            }
        }
    }

    if (showDatePicker) {
        DatePickerDialog(
            initialDateMillis = selectedDateMillis,
            onDateSelected = { millis ->
                if (millis != null) {
                    selectedDateMillis = utcMillisToLocalDayMillis(millis)
                }
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerDialog(
    initialDateMillis: Long,
    onDateSelected: (Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = localDayMillisToUtcMillis(initialDateMillis)
    )

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                onDateSelected(datePickerState.selectedDateMillis)
                onDismiss()
            }) {
                Text("OK")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Annuleren")
            }
        }
    ) {
        DatePicker(state = datePickerState)
    }
}
