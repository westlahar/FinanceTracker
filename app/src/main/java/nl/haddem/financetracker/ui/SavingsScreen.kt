package nl.haddem.financetracker.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import nl.haddem.financetracker.data.Transaction
import nl.haddem.financetracker.data.formatCents
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavingsScreen(
    transactions: List<Transaction>,
    salaryDay: Int,
    periodOffset: Int = 0,
    onAddTransaction: () -> Unit = {}
) {
    val savings = remember(transactions) {
        transactions
            .filter { it.category == "Sparen & Beleggen" }
            .sortedByDescending { it.date }
    }

    val totalSaved = savings.sumOf { it.amount }
    val growthPoints = remember(savings) { buildMonthlySavingsGrowth(savings) }
    val dateFormat = remember { SimpleDateFormat("d MMM yyyy", Locale.forLanguageTag("nl-NL")) }
    val periodDateFormat = remember { SimpleDateFormat("d MMM", Locale.forLanguageTag("nl-NL")) }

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
    val periodSavings = remember(savings, periodStart.timeInMillis, periodEnd.timeInMillis) {
        savings.filter {
            it.date >= periodStart.timeInMillis && it.date <= periodEnd.timeInMillis
        }
    }
    val periodSaved = periodSavings.sumOf { it.amount }
    val periodDepositCount = periodSavings.size
    val periodLabel =
        "${periodDateFormat.format(periodStart.time)} – ${periodDateFormat.format(periodEnd.time)}"

    // 0 = totaal, 1 = salarisperiode, 2 = spaargroei
    // frontFace/backFace voorkomen de flits: nieuwe kant wordt pas gezet vóór die helft zichtbaar is
    var currentFace by remember { mutableIntStateOf(0) }
    var frontFace by remember { mutableIntStateOf(0) }
    var backFace by remember { mutableIntStateOf(1) }
    var flipOdd by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (flipOdd) 180f else 0f,
        animationSpec = tween(durationMillis = 450),
        label = "savingsCardFlip"
    )
    val density = LocalDensity.current.density
    val showingFace = if (rotation <= 90f) frontFace else backFace

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text("Sparen", style = MaterialTheme.typography.titleLarge)
            },
            windowInsets = WindowInsets(0, 0, 0, 0)
        )

        Column(modifier = Modifier.weight(1f)) {
            AppCard(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .graphicsLayer {
                        rotationY = rotation
                        cameraDistance = 16f * density
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        if (savings.isEmpty()) return@clickable
                        val next = (currentFace + 1) % 3
                        if (!flipOdd) {
                            // 0 → 180: achterkant krijgt de nieuwe face
                            backFace = next
                        } else {
                            // 180 → 0: voorkant krijgt de nieuwe face
                            frontFace = next
                        }
                        currentFace = next
                        flipOdd = !flipOdd
                    }
            ) {
                val faceModifier = if (rotation > 90f) {
                    Modifier
                        .fillMaxWidth()
                        .graphicsLayer { rotationY = 180f }
                } else {
                    Modifier.fillMaxWidth()
                }

                when (showingFace) {
                    1 -> {
                        Column(
                            modifier = faceModifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Deze salarisperiode",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = periodLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = formatCents(periodSaved),
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (periodDepositCount == 1) "1 storting"
                                else "$periodDepositCount stortingen",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Tik voor spaargroei",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    2 -> {
                        Column(
                            modifier = faceModifier.padding(16.dp)
                        ) {
                            SavingsGrowthChart(points = growthPoints)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Tik voor totaal",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            )
                        }
                    }
                    else -> {
                        Column(
                            modifier = faceModifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Totaal gespaard",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = formatCents(totalSaved),
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${savings.size} stortingen",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (savings.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Tik voor deze salarisperiode",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            if (savings.isEmpty()) {
                EmptyState(
                    title = "Nog niets gespaard",
                    message = "Zet iets opzij via een uitgave in “Sparen & Beleggen”, of gebruik afronden bij een nieuwe uitgave.",
                    actionLabel = "Transactie toevoegen",
                    onAction = onAddTransaction,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(bottom = 96.dp)
                ) {
                    items(savings, key = { it.id }) { transaction ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = dateFormat.format(Date(transaction.date)),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    if (transaction.note.isNotBlank()) {
                                        Text(
                                            text = transaction.note,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Text(
                                    text = formatCents(transaction.amount),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
            }
        }
    }
}
