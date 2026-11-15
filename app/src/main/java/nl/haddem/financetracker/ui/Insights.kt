package nl.haddem.financetracker.ui

import nl.haddem.financetracker.data.SOURCE_MANUAL
import nl.haddem.financetracker.data.SOURCE_T212
import nl.haddem.financetracker.data.TO_CATEGORIZE_LABEL
import nl.haddem.financetracker.data.Transaction
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/*
 * Pure rekenfuncties voor de schermen van richting B (grafieken, filters, budgetkleuren).
 * Werken op de "ledger" (zie expandForTotals) voor totalen en op ruwe transacties voor lijsten.
 */

const val SOURCE_RABO = "rabo"

/** Salarisperiode [startDate, endDate) in lokale dagen. */
data class Period(val startDate: LocalDate, val endDate: LocalDate, val zone: ZoneId) {
    val start: Long get() = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
    val endExclusive: Long get() = endDate.atStartOfDay(zone).toInstant().toEpochMilli()
    val days: Int get() = ChronoUnit.DAYS.between(startDate, endDate).toInt()
    /** Laatste dag die nog bij de periode hoort. */
    val lastDate: LocalDate get() = endDate.minusDays(1)

    operator fun contains(millis: Long): Boolean = millis >= start && millis < endExclusive

    /** 0 = eerste dag van de periode. */
    fun dayIndex(millis: Long): Int =
        ChronoUnit.DAYS.between(startDate, Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()).toInt()

    /** Maand waar het grootste deel van de periode in valt, bijv. 25 okt – 24 nov → "nov". */
    fun monthLabel(): String = startDate.plusDays(days / 2L).month
        .getDisplayName(java.time.format.TextStyle.SHORT, NL).trimEnd('.')

    fun monthName(): String = startDate.plusDays(days / 2L).month
        .getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, NL)
}

private val NL: Locale = Locale.forLanguageTag("nl-NL")

/**
 * Zelfde periode als het oude Dashboard: vanaf de salarisdag tot de dag vóór de salarisdag
 * een maand later. [offset] 0 = huidige periode, -1 = vorige.
 */
fun salaryPeriod(
    salaryDay: Int,
    offset: Int,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault()
): Period {
    val day = salaryDay.coerceIn(1, 28)
    val base = if (today.dayOfMonth >= day) today.withDayOfMonth(day)
    else today.minusMonths(1).withDayOfMonth(day)
    val start = base.plusMonths(offset.toLong())
    return Period(start, start.plusMonths(1), zone)
}

data class PeriodTotal(val offset: Int, val period: Period, val cents: Long)

/**
 * Totaal per periode, oudste eerst: [count] periodes eindigend bij [lastOffset].
 * Alleen boekingen met richting [isIncome]; optioneel één categorie (op naam).
 */
fun periodTotals(
    entries: List<Transaction>,
    salaryDay: Int,
    lastOffset: Int,
    count: Int,
    isIncome: Boolean = false,
    category: String? = null,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault()
): List<PeriodTotal> {
    val relevant = entries.filter { it.isIncome == isIncome && (category == null || it.category == category) }
    return (lastOffset - count + 1..lastOffset).map { offset ->
        val period = salaryPeriod(salaryDay, offset, today, zone)
        PeriodTotal(offset, period, relevant.filter { it.date in period }.sumOf { it.amount })
    }
}

/** Cumulatieve uitgaven per dag; element i = totaal t/m dag i van de periode. */
fun cumulativeByDay(entries: List<Transaction>, period: Period, isIncome: Boolean = false): List<Long> {
    val perDay = LongArray(period.days)
    entries.forEach { t ->
        if (t.isIncome == isIncome && t.date in period) {
            perDay[period.dayIndex(t.date).coerceIn(0, period.days - 1)] += t.amount
        }
    }
    var running = 0L
    return perDay.map { running += it; running }
}

/** Waarde van een cumulatieve reeks op dag [dayIndex]; na het eind telt de laatste waarde. */
fun cumulativeAt(series: List<Long>, dayIndex: Int): Long = when {
    series.isEmpty() || dayIndex < 0 -> 0L
    else -> series[dayIndex.coerceAtMost(series.lastIndex)]
}

/** Netto spaarverloop per dag in [period]: inleg min opname, cumulatief (alleen spaarboekingen meegeven). */
fun savingsCumulativeByDay(savings: List<Transaction>, period: Period): List<Long> =
    cumulativeByDay(savings, period, isIncome = false).zip(cumulativeByDay(savings, period, isIncome = true)) { a, b -> a - b }

/** Netto spaarsaldo aan het eind van elke periode (alle spaarboekingen vóór het periode-einde). */
fun savingsBalanceAtEnd(savings: List<Transaction>, periods: List<Period>): List<Long> =
    periods.map { p -> nl.haddem.financetracker.data.netSavings(savings.filter { it.date < p.endExclusive }) }

data class CategoryAmount(val name: String, val cents: Long)

/** Uitgaven (of inkomsten) per categorie, grootste eerst, zonder nulbedragen. */
fun categoryTotals(entries: List<Transaction>, period: Period, isIncome: Boolean = false): List<CategoryAmount> =
    entries.filter { it.isIncome == isIncome && it.date in period }
        .groupBy { it.category.ifBlank { TO_CATEGORIZE_LABEL } }
        .map { (name, list) -> CategoryAmount(name, list.sumOf { it.amount }) }
        .filter { it.cents > 0L }
        .sortedWith(compareByDescending<CategoryAmount> { it.cents }.thenBy { it.name })

enum class AccountFilter(val label: String) {
    ALL("Alle"), RABO("Rabo"), T212("Trading 212"), MANUAL("Handmatig");

    fun matches(t: Transaction): Boolean = when (this) {
        ALL -> true
        RABO -> t.source == SOURCE_RABO
        T212 -> t.source == SOURCE_T212
        MANUAL -> t.source != SOURCE_RABO && t.source != SOURCE_T212
    }
}

fun sourceLabel(source: String): String = when (source) {
    SOURCE_RABO -> "Rabo"
    SOURCE_T212 -> "Trading 212"
    SOURCE_MANUAL, "" -> "Handmatig"
    else -> source.replaceFirstChar { it.uppercase() }
}

/** Naam zoals in lijsten getoond: winkel, anders notitie, anders categorie. */
fun displayTitle(t: Transaction): String =
    t.merchant?.takeIf { it.isNotBlank() } ?: t.note.takeIf { it.isNotBlank() } ?: displayCategory(t)

fun displayCategory(t: Transaction): String =
    if (t.needsCategory || t.category.isBlank()) TO_CATEGORIZE_LABEL else t.category

/** Bedrag zonder valutateken, voor zoeken: 1234 → "12,34". */
private fun plainAmount(cents: Long): String = abs(cents).let { "${it / 100},${"%02d".format(it % 100)}" }

/**
 * Filter op rekening en zoektekst (winkel, notitie, categorie of bedrag; "7.45" vindt ook "7,45").
 */
fun filterTransactions(list: List<Transaction>, account: AccountFilter, query: String): List<Transaction> {
    val q = query.trim().lowercase(NL)
    return list.filter { t ->
        account.matches(t) && (q.isEmpty() ||
            t.merchant.orEmpty().lowercase(NL).contains(q) ||
            t.note.lowercase(NL).contains(q) ||
            displayCategory(t).lowercase(NL).contains(q) ||
            plainAmount(t.amount).contains(q.replace('.', ',')))
    }
}

enum class BudgetLevel { NONE, OK, WARN, OVER }

/** Groen tot 80 %, oranje tot en met 100 %, rood daarboven. */
fun budgetLevel(spent: Long, budget: Long): BudgetLevel = when {
    budget <= 0L -> BudgetLevel.NONE
    spent > budget -> BudgetLevel.OVER
    spent * 100 >= budget * 80 -> BudgetLevel.WARN
    else -> BudgetLevel.OK
}

/** Ronde bovengrens voor een grafiekas in centen (1-2-2,5-5-10 reeks), minimaal € 10. */
fun niceAxisMax(maxCents: Long): Long {
    val target = maxOf(maxCents, 1000L)
    var magnitude = 100L
    while (magnitude * 10 < target) magnitude *= 10
    return listOf(1L, 2L, 5L, 10L).map { it * magnitude }.plus(magnitude * 25 / 10).sorted()
        .first { it >= target }
}

/** Korte aslabel: 150000 → "1,5k", 25000 → "250". */
fun compactEuros(cents: Long): String {
    val euros = cents / 100
    return if (euros >= 1000) {
        val tenths = (euros + 50) / 100
        if (tenths % 10 == 0L) "${tenths / 10}k" else "${tenths / 10},${tenths % 10}k"
    } else euros.toString()
}

/** "zojuist", "12 min geleden", "3 uur geleden", "gisteren", anders "4 nov". */
fun relativeTime(millis: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
    val minutes = (now - millis) / 60_000
    val day = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return when {
        minutes < 1 -> "zojuist"
        minutes < 60 -> "$minutes min geleden"
        day == today -> "${minutes / 60} uur geleden"
        day == today.minusDays(1) -> "gisteren"
        else -> java.time.format.DateTimeFormatter.ofPattern("d MMM", NL).format(day).trimEnd('.')
    }
}
