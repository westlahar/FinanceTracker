package nl.haddem.financetracker.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import nl.haddem.financetracker.data.Category
import nl.haddem.financetracker.data.CategoryColors
import nl.haddem.financetracker.data.SavingsPot
import nl.haddem.financetracker.data.Transaction
import nl.haddem.financetracker.data.formatCents
import nl.haddem.financetracker.data.netSavings
import nl.haddem.financetracker.data.savingsDeposited
import nl.haddem.financetracker.data.savingsEntries
import nl.haddem.financetracker.data.savingsPots
import nl.haddem.financetracker.data.savingsWithdrawn
import nl.haddem.financetracker.ui.theme.LocalFinanceColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/**
 * Sparen als spiegel van het overzicht: groot bedrag voor de periode, tegels, inleg per maand
 * (opnames onder de nullijn), spaargroei en spaarpotten met netto naast in/uit.
 * [transactions] is de ledger (zie expandForTotals); opname = inkomend geld in "Sparen & Beleggen".
 */
@Composable
fun SavingsScreen(
    transactions: List<Transaction>,
    categories: List<Category>,
    salaryDay: Int,
    periodOffset: Int,
    onPeriodOffsetChange: (Int) -> Unit,
    onAddTransaction: () -> Unit = {}
) {
    val fc = LocalFinanceColors.current
    val today = LocalDate.now()
    val savings = remember(transactions) { savingsEntries(transactions).sortedByDescending { it.date } }
    val period = remember(salaryDay, periodOffset, today) { salaryPeriod(salaryDay, periodOffset, today) }
    val previous = remember(salaryDay, periodOffset, today) { salaryPeriod(salaryDay, periodOffset - 1, today) }
    val inPeriod = remember(savings, period) { savings.filter { it.date in period } }
    val colors = remember(categories) { categoryColorMap(categories) }

    if (savings.isEmpty()) {
        Column(Modifier.fillMaxSize()) {
            ScreenTitle("Sparen")
            EmptyState(
                title = "Nog niets gespaard",
                message = "Zet iets opzij via een uitgave in “Sparen & Beleggen”, of gebruik afronden bij een nieuwe uitgave.",
                actionLabel = "Transactie toevoegen",
                onAction = onAddTransaction,
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    val current = remember(savings, period) { savingsCumulativeByDay(savings, period) }
    val prevSeries = remember(savings, previous) { savingsCumulativeByDay(savings, previous) }
    val todayIndex = if (periodOffset == 0) period.dayIndex(System.currentTimeMillis()) else null
    val compareIndex = todayIndex ?: (period.days - 1)
    val delta = cumulativeAt(current, compareIndex) - cumulativeAt(prevSeries, compareIndex)

    var yearView by rememberSaveable { mutableStateOf(false) }
    val barCount = if (yearView) 12 else 6
    val lastOffset = minOf(0, periodOffset + barCount - 1).coerceAtLeast(periodOffset)
    val deposits = remember(savings, salaryDay, lastOffset, barCount, today) {
        periodTotals(savings, salaryDay, lastOffset, barCount, isIncome = false, today = today)
    }
    val withdrawals = remember(savings, salaryDay, lastOffset, barCount, today) {
        periodTotals(savings, salaryDay, lastOffset, barCount, isIncome = true, today = today).map { it.cents }
    }
    // Lijn tekent niet onder nul (oude inleg staat mogelijk niet in de tracker); de tegels tonen het echte bedrag.
    val growth = remember(savings, deposits) { savingsBalanceAtEnd(savings, deposits.map { it.period }).map { it.coerceAtLeast(0L) } }
    val pots = remember(savings) { savingsPots(savings) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(
            "Gespaard in ${period.monthName()}",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 20.dp, end = 16.dp, top = 12.dp)
        )
        BigAmount(netSavings(inPeriod), Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp))
        if (inPeriod.isNotEmpty() || cumulativeAt(prevSeries, compareIndex) != 0L) {
            val more = delta >= 0
            Text(
                (if (more) "▲ ${formatCents(delta)} meer" else "▼ ${formatCents(abs(delta))} minder") +
                    " dan ${previous.monthName()}" + if (todayIndex != null) " op dezelfde dag" else "",
                style = MaterialTheme.typography.bodySmall,
                color = if (more) fc.income else fc.warning,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
        }
        PeriodNavigator(period, periodOffset, salaryDay, onPeriodOffsetChange)

        StatTileRow(Modifier.padding(horizontal = 14.dp)) { tile ->
            StatTile(formatCents(netSavings(savings)), "Totaal netto", tile)
            StatTile(formatCents(savingsDeposited(inPeriod)), "Ingelegd", tile, fc.income)
            StatTile(formatCents(savingsWithdrawn(inPeriod)), "Opgenomen", tile, fc.expense)
        }

        BCard(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            CardHeader("Inleg per maand") {
                SegmentedToggle(listOf(false to "6 mnd", true to "1 jaar"), yearView) { yearView = it }
            }
            PeriodBarChart(
                deposits, periodOffset, onPeriodOffsetChange,
                color = fc.income, negative = withdrawals
            )
            if (withdrawals.any { it > 0L }) {
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LegendItem(fc.income, "inleg")
                    LegendItem(fc.expense, "opname")
                }
            }
        }

        BCard(Modifier.padding(horizontal = 14.dp)) {
            CardHeader("Spaargroei") { LegendItem(fc.income, "netto saldo") }
            CumulativeChart(growth, emptyList(), null) {
                // Zoals op het overzicht: begin, midden en eind onder de lijn.
                listOf(deposits.first(), deposits[deposits.size / 2], deposits.last()).forEachIndexed { i, t ->
                    if (i > 0) Spacer(Modifier.weight(1f))
                    Text(t.period.monthLabel(), style = MaterialTheme.typography.labelSmall, color = fc.faint)
                }
            }
        }

        BCard(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            CardHeader("Per spaarpot")
            Text(
                "Netto ${formatCents(netSavings(savings))} · bruto ingelegd ${formatCents(savingsDeposited(savings))}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            val max = pots.maxOfOrNull { abs(it.net) }?.coerceAtLeast(1L) ?: 1L
            pots.forEachIndexed { i, pot -> PotRow(pot, Color(POT_COLORS[i % POT_COLORS.size]), max) }
        }

        BCard(Modifier.padding(horizontal = 14.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
            CardHeader("Laatste boekingen", Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
            savings.take(10).forEachIndexed { i, t ->
                if (i > 0) BDivider()
                val day = shortDate(Instant.ofEpochMilli(t.date).atZone(ZoneId.systemDefault()).toLocalDate())
                BTransactionRow(t, colors, (if (t.isIncome) "Opname" else "Inleg") + " · $day", onClick = null)
            }
        }
        Spacer(Modifier.height(88.dp))
    }
}

/** Vaste potkleuren uit [CategoryColors.palette]: indigo, blauw, amber, paars, cyaan, lichtgroen (geen rood). */
private val POT_COLORS = listOf(0xFF5C6BC0, 0xFF42A5F5, 0xFFFFCA28, 0xFFAB47BC, 0xFF26C6DA, 0xFF9CCC65).map { it.toInt() }
    .also { colors -> check(colors.all { it in CategoryColors.palette }) }

/** Spaarpot: balk naar netto, eronder wat erin en eruit ging. */
@Composable
private fun PotRow(pot: SavingsPot, color: Color, max: Long) {
    val fc = LocalFinanceColors.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ColorDot(color)
            Spacer(Modifier.width(8.dp))
            Text(
                pot.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(112.dp)
            )
            ProgressBar(abs(pot.net).toFloat() / max, if (pot.net < 0) fc.expense else color, Modifier.weight(1f))
            Text(
                (if (pot.net < 0) "− " else "") + formatCents(abs(pot.net)), style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                modifier = Modifier.widthIn(min = 76.dp).padding(start = 8.dp).wrapContentWidth(Alignment.End)
            )
        }
        Text(
            "in ${formatCents(pot.deposited)} · uit ${formatCents(pot.withdrawn)}",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp)
        )
    }
}
