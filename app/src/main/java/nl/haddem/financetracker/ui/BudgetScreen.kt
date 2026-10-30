package nl.haddem.financetracker.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import nl.haddem.financetracker.data.Budget
import nl.haddem.financetracker.data.isInternalTransferName
import nl.haddem.financetracker.data.Category
import nl.haddem.financetracker.data.formatCents
import nl.haddem.financetracker.data.parseEurosToCents

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetScreen(
    categories: List<Category>,
    budgets: List<Budget>,
    onBudgetChange: (categoryName: String, isIncome: Boolean, amountCents: Long) -> Unit,
    onBack: () -> Unit
) {
    // "Eigen rekening" telt nergens mee, dus ook geen begroting.
    val expenseCategories = categories.filter { !it.isIncome && !isInternalTransferName(it.name) }.sortedBy { it.name }
    val incomeCategories = categories.filter { it.isIncome }.sortedBy { it.name }

    val budgetMap = budgets.associateBy { "${it.categoryName}_${it.isIncome}" }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
                title = { Text("Begroting") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Terug"
                        )
                    }
                }
            )

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            item {
                Text(
                    text = "Geraamde uitgaven",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }

            items(expenseCategories, key = { "exp_${it.id}" }) { category ->
                val key = "${category.name}_false"
                val currentAmount = budgetMap[key]?.amount ?: 0L

                BudgetItem(
                    categoryName = category.name,
                    currentAmountCents = currentAmount,
                    onAmountChange = { newAmount ->
                        onBudgetChange(category.name, false, newAmount)
                    }
                )
            }

            item {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Geraamd inkomen",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }

            items(incomeCategories, key = { "inc_${it.id}" }) { category ->
                val key = "${category.name}_true"
                val currentAmount = budgetMap[key]?.amount ?: 0L

                BudgetItem(
                    categoryName = category.name,
                    currentAmountCents = currentAmount,
                    onAmountChange = { newAmount ->
                        onBudgetChange(category.name, true, newAmount)
                    }
                )
            }

            item {
                Spacer(modifier = Modifier.height(24.dp))
                val totalExpenseBudget = budgets.filter { !it.isIncome }.sumOf { it.amount }
                val totalIncomeBudget = budgets.filter { it.isIncome }.sumOf { it.amount }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Totaal geraamd", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Inkomsten")
                            Text(
                                formatCents(totalIncomeBudget),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Uitgaven")
                            Text(
                                formatCents(totalExpenseBudget),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Saldo", fontWeight = FontWeight.Bold)
                            Text(
                                formatCents(totalIncomeBudget - totalExpenseBudget),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    
    }
}

@Composable
fun BudgetItem(
    categoryName: String,
    currentAmountCents: Long,
    onAmountChange: (Long) -> Unit
) {
    fun centsToInput(cents: Long): String {
        if (cents <= 0L) return ""
        val euros = cents / 100
        val rem = (cents % 100).toInt()
        return if (rem == 0) euros.toString() else "$euros,${rem.toString().padStart(2, '0')}"
    }

    var text by remember { mutableStateOf(centsToInput(currentAmountCents)) }
    var isFocused by remember { mutableStateOf(false) }

    // Sync van buitenaf alleen als het veld geen focus heeft
    LaunchedEffect(currentAmountCents, isFocused) {
        if (!isFocused) {
            text = centsToInput(currentAmountCents)
        }
    }

    // Debounce: schrijf pas na 450ms stilte naar Room
    LaunchedEffect(text) {
        delay(450)
        val parsed = if (text.isBlank()) 0L else parseEurosToCents(text) ?: return@LaunchedEffect
        if (parsed != currentAmountCents) {
            onAmountChange(parsed)
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = AppCardShape,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        colors = appCardColors()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = categoryName,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f)
            )

            OutlinedTextField(
                value = text,
                onValueChange = { new ->
                    if (new.isEmpty() || new.matches(Regex("^\\d*([.,]\\d{0,2})?$"))) {
                        text = new
                    }
                },
                label = { Text("Bedrag") },
                prefix = { Text("€ ") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier
                    .width(140.dp)
                    .onFocusChanged { isFocused = it.isFocused }
            )
        }
    }
}
