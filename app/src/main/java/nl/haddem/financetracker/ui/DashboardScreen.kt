package nl.haddem.financetracker.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.em
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nl.haddem.financetracker.data.Budget
import nl.haddem.financetracker.data.Category
import nl.haddem.financetracker.data.TO_CATEGORIZE_LABEL
import nl.haddem.financetracker.data.Transaction
import nl.haddem.financetracker.data.formatCents
import nl.haddem.financetracker.data.netSavings
import nl.haddem.financetracker.data.savingsEntries
import nl.haddem.financetracker.data.totalExpense
import nl.haddem.financetracker.data.totalIncome
import nl.haddem.financetracker.ui.theme.LocalFinanceColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private val dayMonth = DateTimeFormatter.ofPattern("d MMM", Locale.forLanguageTag("nl-NL"))
internal fun shortDate(d: LocalDate): String = dayMonth.format(d).replace(".", "")

/**
 * "€ 1.284,37" met kleinere centen. Altijd op één regel: bij grote bedragen of grote
 * systeemletters krimpt de tekst tot hij past.
 */
@Composable
fun BigAmount(cents: Long, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    val text = formatCents(cents)
    val comma = text.lastIndexOf(',')
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    BasicText(
        buildAnnotatedString {
            if (comma < 0) append(text) else {
                append(text.substring(0, comma))
                withStyle(SpanStyle(fontSize = 0.6.em, color = muted)) { append(text.substring(comma)) }
            }
        },
        modifier = modifier,
        style = TextStyle(
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.02).em,
            color = color.takeOrElse { LocalContentColor.current }
        ),
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 34.sp, stepSize = 1.sp)
    )
}

/** Periode-navigator: ‹ 25 okt – 24 nov ›, met "Terug naar nu" als je terugbladert. */
@Composable
fun PeriodNavigator(period: Period, periodOffset: Int, salaryDay: Int, onPeriodOffsetChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onPeriodOffsetChange(periodOffset - 1) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Vorige periode")
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "${shortDate(period.startDate)} – ${shortDate(period.lastDate)}",
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
            )
            if (periodOffset == 0) {
                Text(
                    "Huidige periode · start ${salaryDay}e",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    "Terug naar nu",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { onPeriodOffsetChange(0) }.padding(2.dp)
                )
            }
        }
        IconButton(onClick = { onPeriodOffsetChange(periodOffset + 1) }, enabled = periodOffset < 0) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Volgende periode")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CardHeader(title: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    // FlowRow: past de titel niet naast de knoppen (grote letters), dan komen de knoppen eronder
    // in plaats van dat de titel woord voor woord wordt afgebroken.
    FlowRow(
        modifier.fillMaxWidth().padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(end = 8.dp))
        trailing()
    }
}

@Composable
fun LinkText(text: String, onClick: () -> Unit) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.clickable(onClick = onClick).padding(4.dp)
    )
}

@Composable
fun DashboardScreen(
    transactions: List<Transaction>,
    categories: List<Category>,
    budgets: List<Budget>,
    salaryDay: Int,
    periodOffset: Int,
    onPeriodOffsetChange: (Int) -> Unit,
    syncState: SyncUiState,
    onSyncChipClick: () -> Unit,
    toCategorize: List<Transaction>,
    onOpenToCategorize: () -> Unit,
    onCategorize: (uid: String, categoryUid: String) -> Unit,
    onOpenCategory: (String) -> Unit,
    onOpenBudgets: () -> Unit
) {
    val fc = LocalFinanceColors.current
    val today = LocalDate.now()
    val period = remember(salaryDay, periodOffset, today) { salaryPeriod(salaryDay, periodOffset, today) }
    val previous = remember(salaryDay, periodOffset, today) { salaryPeriod(salaryDay, periodOffset - 1, today) }
    val inPeriod = remember(transactions, period) { transactions.filter { it.date in period } }
    val spent = totalExpense(inPeriod)
    val income = totalIncome(inPeriod)
    val saved = netSavings(savingsEntries(inPeriod))
    val colors = remember(categories) { categoryColorMap(categories) }

    val current = remember(transactions, period) { cumulativeByDay(transactions, period) }
    val prevSeries = remember(transactions, previous) { cumulativeByDay(transactions, previous) }
    val todayIndex = if (periodOffset == 0) period.dayIndex(System.currentTimeMillis()) else null
    val compareIndex = todayIndex ?: (period.days - 1)
    val delta = cumulativeAt(current, compareIndex) - cumulativeAt(prevSeries, compareIndex)

    var yearView by rememberSaveable { mutableStateOf(false) }
    val barCount = if (yearView) 12 else 6
    val lastOffset = minOf(0, periodOffset + barCount - 1).coerceAtLeast(periodOffset)
    val bars = remember(transactions, salaryDay, lastOffset, barCount, today) {
        periodTotals(transactions, salaryDay, lastOffset, barCount, today = today)
    }
    val byCategory = remember(transactions, period) { categoryTotals(transactions, period) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SyncStatusChip(syncState, onSyncChipClick, Modifier.padding(start = 20.dp, end = 16.dp, top = 12.dp))
        Text(
            "Uitgegeven in ${period.monthName()}",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 20.dp, end = 16.dp, top = 8.dp)
        )
        BigAmount(spent, Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp))
        if (spent > 0 || cumulativeAt(prevSeries, compareIndex) > 0) {
            val more = delta > 0
            Text(
                (if (more) "▲ ${formatCents(delta)} meer" else "▼ ${formatCents(abs(delta))} minder") +
                    " dan ${previous.monthName()}" + if (todayIndex != null) " op dezelfde dag" else "",
                style = MaterialTheme.typography.bodySmall,
                color = if (more) fc.warning else fc.income,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
        }
        PeriodNavigator(period, periodOffset, salaryDay, onPeriodOffsetChange)

        StatTileRow(Modifier.padding(horizontal = 14.dp)) { tile ->
            StatTile(formatCents(income), "Inkomsten", tile, fc.income)
            StatTile(formatCents(income - spent), "Saldo", tile, if (income - spent >= 0) fc.income else fc.expense)
            StatTile(formatCents(saved), "Gespaard", tile)
        }

        BCard(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            CardHeader("Uitgaven per maand") {
                SegmentedToggle(listOf(false to "6 mnd", true to "1 jaar"), yearView) { yearView = it }
            }
            PeriodBarChart(
                bars, periodOffset, onPeriodOffsetChange,
                selectedTag = todayIndex?.let { "t/m ${today.dayOfMonth}" }
            )
        }

        BCard(Modifier.padding(horizontal = 14.dp)) {
            CardHeader("Cumulatief") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LegendItem(fc.income, period.monthName())
                    LegendItem(fc.faint, previous.monthName(), dashed = true)
                }
            }
            CumulativeChart(current, prevSeries, todayIndex) {
                Text(shortDate(period.startDate), style = MaterialTheme.typography.labelSmall, color = fc.faint)
                Spacer(Modifier.weight(1f))
                if (todayIndex != null) Text("vandaag", style = MaterialTheme.typography.labelSmall, color = fc.income)
                Spacer(Modifier.weight(1f))
                Text(shortDate(period.lastDate), style = MaterialTheme.typography.labelSmall, color = fc.faint)
            }
        }

        BCard(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            CardHeader("Categorieën") { LinkText("Alles", onOpenBudgets) }
            if (byCategory.isEmpty()) {
                Text("Nog geen uitgaven in deze periode", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                CategoryBars(byCategory.take(6), colors, onOpenCategory)
            }
        }

        ReviewInboxCard(
            toCategorize = toCategorize,
            categories = categories,
            colors = colors,
            onOpenAll = onOpenToCategorize,
            onCategorize = onCategorize,
            modifier = Modifier.padding(horizontal = 14.dp)
        )

        BudgetArcCard(
            transactions = inPeriod,
            categories = categories,
            budgets = budgets,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
        Spacer(Modifier.height(88.dp))
    }
}

/** Te categoriseren op het overzicht: drie nieuwste, suggestie met één tik bevestigen. */
@Composable
fun ReviewInboxCard(
    toCategorize: List<Transaction>,
    categories: List<Category>,
    colors: Map<String, Int>,
    onOpenAll: () -> Unit,
    onCategorize: (uid: String, categoryUid: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val active = categories.filter { !it.deleted }
    val byUid = active.associateBy { it.uid }
    var pickFor by remember { mutableStateOf<Transaction?>(null) }
    BCard(modifier, contentPadding = PaddingValues(vertical = 12.dp)) {
        CardHeader("Te categoriseren", Modifier.padding(horizontal = 14.dp)) {
            if (toCategorize.isNotEmpty()) CountBadge(toCategorize.size)
            Spacer(Modifier.width(8.dp))
            LinkText("Alles bekijken", onOpenAll)
        }
        if (toCategorize.isEmpty()) {
            Text(
                "Alles is gecategoriseerd ✓",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp)
            )
        }
        toCategorize.take(3).forEachIndexed { i, t ->
            if (i > 0) BDivider()
            val suggestion = t.suggestedCategoryUid?.let { byUid[it] }
            BTransactionRow(
                t, colors,
                subtitle = "${relativeDay(t.date)} · ${sourceLabel(t.source)}",
                onClick = null,
                below = {
                    SuggestionChips(
                        suggestion = suggestion,
                        onConfirm = { suggestion?.let { onCategorize(t.uid, it.uid) } },
                        onOther = { pickFor = t }
                    )
                }
            )
        }
    }
    pickFor?.let { t ->
        CategoryPickerDialog(
            categories = active,
            directions = setOf(t.isIncome),
            onPick = { onCategorize(t.uid, it.uid); pickFor = null },
            onDismiss = { pickFor = null }
        )
    }
}

@Composable
fun SuggestionChips(suggestion: Category?, onConfirm: () -> Unit, onOther: () -> Unit) {
    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (suggestion != null) {
            val c = Color(suggestion.colorArgb)
            Surface(
                onClick = onConfirm,
                shape = RoundedCornerShape(8.dp),
                color = Color.Transparent,
                border = BorderStroke(1.dp, c)
            ) {
                Text(
                    "✓ ${suggestion.name}", color = c, style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
        Surface(onClick = onOther, shape = RoundedCornerShape(8.dp), color = LocalFinanceColors.current.track) {
            Text(
                if (suggestion != null) "Anders…" else "Kies categorie…",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

/** "Vandaag", "Gisteren" of "31 okt". */
fun relativeDay(millis: Long): String {
    val d = java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when (d) {
        today -> "Vandaag"
        today.minusDays(1) -> "Gisteren"
        else -> shortDate(d)
    }
}

/** De bestaande begrotingsboog (voor) en taart per categorie (achter); tik om te draaien. */
@Composable
private fun BudgetArcCard(
    transactions: List<Transaction>,
    categories: List<Category>,
    budgets: List<Budget>,
    modifier: Modifier = Modifier
) {
    var showPie by rememberSaveable { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (showPie) 180f else 0f, tween(450), label = "budgetCardFlip")
    val density = LocalDensity.current.density
    val colors = categoryColorMap(categories)
    val totalBudgetedIncome = budgets.filter { it.isIncome }.sumOf { it.amount }
    val slices = budgets
        .filter { !it.isIncome && it.amount > 0L }
        .sortedByDescending { it.amount }
        .map { BudgetArcSlice(it.categoryName, it.amount, categoryColor(it.categoryName, colors)) } +
        listOfNotNull(
            transactions.filter { !it.isIncome && it.category == TO_CATEGORIZE_LABEL }.sumOf { it.amount }
                .takeIf { it > 0L }
                ?.let { BudgetArcSlice(TO_CATEGORIZE_LABEL, it, Color(0xFF9E9E9E)) }
        )
    BCard(
        modifier
            .graphicsLayer { rotationY = rotation; cameraDistance = 16f * density }
            .clickable(remember { MutableInteractionSource() }, indication = null) { showPie = !showPie }
    ) {
        if (rotation <= 90f) {
            CardHeader("Begroting")
            BudgetIncomeArcChart(budgetedIncomeCents = totalBudgetedIncome, expenseBudgets = slices)
            Text(
                "Tik voor uitgaven per categorie", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)
            )
        } else {
            Column(Modifier.graphicsLayer { rotationY = 180f }) {
                ExpensePieChart(
                    expensesByCategory = nl.haddem.financetracker.data.expensesByCategory(transactions),
                    categoryColors = categories.filter { !it.isIncome }.associate { it.name to it.colorArgb }
                )
                Text(
                    "Tik voor begrotingsboog", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)
                )
            }
        }
    }
}
