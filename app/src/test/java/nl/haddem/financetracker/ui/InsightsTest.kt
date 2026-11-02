package nl.haddem.financetracker.ui

import nl.haddem.financetracker.data.SOURCE_MANUAL
import nl.haddem.financetracker.data.SOURCE_T212
import nl.haddem.financetracker.data.STATUS_TO_CATEGORIZE
import nl.haddem.financetracker.data.TO_CATEGORIZE_LABEL
import nl.haddem.financetracker.data.Transaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class InsightsTest {
    private val zone = ZoneId.of("Europe/Amsterdam")
    private val today = LocalDate.of(2026, 11, 2)

    private fun at(date: String, hour: Int = 12): Long =
        LocalDate.parse(date).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun tx(
        date: String, cents: Long, income: Boolean = false, category: String = "Boodschappen",
        source: String = SOURCE_MANUAL, merchant: String? = null, note: String = "", hour: Int = 12
    ) = Transaction(amount = cents, isIncome = income, category = category, date = at(date, hour),
        source = source, merchant = merchant, note = note)

    @Test
    fun salaryPeriodBeforeAndAfterSalaryDay() {
        // 2 nov, salarisdag 25 → 25 okt t/m 24 nov
        val p = salaryPeriod(25, 0, today, zone)
        assertEquals(LocalDate.of(2026, 10, 25), p.startDate)
        assertEquals(LocalDate.of(2026, 11, 25), p.endDate)
        assertEquals(31, p.days)
        assertEquals("nov", p.monthLabel())
        // Salarisdag 1 → kalendermaand
        val m = salaryPeriod(1, -1, today, zone)
        assertEquals(LocalDate.of(2026, 10, 1), m.startDate)
        assertEquals(LocalDate.of(2026, 11, 1), m.endDate)
        assertEquals("okt", m.monthLabel())
    }

    @Test
    fun periodIncludesWholeLastDayAndExcludesNextStart() {
        val p = salaryPeriod(25, 0, today, zone)
        assertTrue(at("2026-10-25", 0) in p)
        assertTrue(LocalDate.of(2026, 11, 24).atTime(23, 59, 59, 999_000_000).atZone(zone).toInstant().toEpochMilli() in p)
        assertFalse(at("2026-11-25", 0) in p)
    }

    @Test
    fun periodTotalsGroupExpensesPerPeriodOldestFirst() {
        val entries = listOf(
            tx("2026-11-01", 1000), tx("2026-10-25", 500),       // huidige periode
            tx("2026-10-24", 700),                                // vorige periode
            tx("2026-10-26", 9999, income = true),                // inkomen telt niet mee
            tx("2026-09-10", 300, category = "Vervoer")           // twee periodes terug
        )
        val totals = periodTotals(entries, 25, 0, 3, today = today, zone = zone)
        assertEquals(listOf(-2, -1, 0), totals.map { it.offset })
        assertEquals(listOf(300L, 700L, 1500L), totals.map { it.cents })
        val vervoer = periodTotals(entries, 25, 0, 3, category = "Vervoer", today = today, zone = zone)
        assertEquals(listOf(300L, 0L, 0L), vervoer.map { it.cents })
    }

    @Test
    fun cumulativeSeriesRunsPerDayAndHoldsLastValue() {
        val p = salaryPeriod(1, 0, today, zone) // november, 30 dagen
        val entries = listOf(
            tx("2026-11-01", 100), tx("2026-11-01", 50, hour = 23),
            tx("2026-11-03", 200), tx("2026-11-30", 1),
            tx("2026-11-02", 5000, income = true), tx("2026-10-31", 777)
        )
        val series = cumulativeByDay(entries, p)
        assertEquals(30, series.size)
        assertEquals(150L, series[0])
        assertEquals(150L, series[1])
        assertEquals(350L, series[2])
        assertEquals(351L, series[29])
        assertEquals(351L, cumulativeAt(series, 40))
        assertEquals(0L, cumulativeAt(series, -1))
        assertEquals(0L, cumulativeAt(emptyList(), 3))
    }

    @Test
    fun categoryTotalsSortedByAmount() {
        val p = salaryPeriod(1, 0, today, zone)
        val entries = listOf(
            tx("2026-11-01", 100, category = "Vervoer"),
            tx("2026-11-02", 400, category = "Wonen"),
            tx("2026-11-03", 150, category = "Vervoer"),
            tx("2026-11-04", 10, category = ""),
            tx("2026-11-05", 999, income = true, category = "Salaris")
        )
        assertEquals(
            listOf(CategoryAmount("Wonen", 400), CategoryAmount("Vervoer", 250), CategoryAmount(TO_CATEGORIZE_LABEL, 10)),
            categoryTotals(entries, p)
        )
    }

    @Test
    fun accountFilterUsesSourceField() {
        val list = listOf(
            tx("2026-11-01", 100, source = SOURCE_RABO),
            tx("2026-11-01", 200, source = SOURCE_T212),
            tx("2026-11-01", 300, source = SOURCE_MANUAL)
        )
        assertEquals(3, filterTransactions(list, AccountFilter.ALL, "").size)
        assertEquals(listOf(100L), filterTransactions(list, AccountFilter.RABO, "").map { it.amount })
        assertEquals(listOf(200L), filterTransactions(list, AccountFilter.T212, "").map { it.amount })
        assertEquals(listOf(300L), filterTransactions(list, AccountFilter.MANUAL, "").map { it.amount })
        assertEquals("Trading 212", sourceLabel(SOURCE_T212))
        assertEquals("Rabo", sourceLabel(SOURCE_RABO))
    }

    @Test
    fun searchMatchesMerchantNoteCategoryAndAmount() {
        val list = listOf(
            tx("2026-11-01", 745, merchant = "Bakkerij Test", source = SOURCE_RABO),
            tx("2026-11-01", 1250, note = "Treinkaartje", category = "Vervoer"),
            tx("2026-11-01", 99, category = "Overig").copy(status = STATUS_TO_CATEGORIZE)
        )
        assertEquals(listOf(745L), filterTransactions(list, AccountFilter.ALL, "bakkerij").map { it.amount })
        assertEquals(listOf(1250L), filterTransactions(list, AccountFilter.ALL, "TREIN").map { it.amount })
        assertEquals(listOf(1250L), filterTransactions(list, AccountFilter.ALL, "vervoer").map { it.amount })
        assertEquals(listOf(745L), filterTransactions(list, AccountFilter.ALL, "7.45").map { it.amount })
        assertEquals(listOf(745L), filterTransactions(list, AccountFilter.ALL, "7,45").map { it.amount })
        assertEquals(listOf(99L), filterTransactions(list, AccountFilter.ALL, "te categoriseren").map { it.amount })
        assertTrue(filterTransactions(list, AccountFilter.T212, "bakkerij").isEmpty())
    }

    @Test
    fun budgetLevelThresholds() {
        assertEquals(BudgetLevel.NONE, budgetLevel(500, 0))
        assertEquals(BudgetLevel.OK, budgetLevel(799, 1000))
        assertEquals(BudgetLevel.WARN, budgetLevel(800, 1000))
        assertEquals(BudgetLevel.WARN, budgetLevel(1000, 1000))
        assertEquals(BudgetLevel.OVER, budgetLevel(1001, 1000))
    }
}

class InsightsFormatTest {
    @Test
    fun niceAxisMaxRoundsUp() {
        assertEquals(1000L, niceAxisMax(0))
        assertEquals(1000L, niceAxisMax(1000))
        assertEquals(2000L, niceAxisMax(1001))
        assertEquals(50_000L, niceAxisMax(45_000))
        assertEquals(200_000L, niceAxisMax(128_437))
        assertEquals(250_000L, niceAxisMax(201_000))
    }

    @Test
    fun compactEurosLabels() {
        assertEquals("0", compactEuros(0))
        assertEquals("250", compactEuros(25_000))
        assertEquals("1k", compactEuros(100_000))
        assertEquals("1,5k", compactEuros(150_000))
        assertEquals("2k", compactEuros(200_000))
    }

    @Test
    fun relativeTimeTexts() {
        val zone = java.time.ZoneId.of("Europe/Amsterdam")
        val now = java.time.LocalDate.of(2026, 11, 2).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals("zojuist", relativeTime(now - 30_000, now, zone))
        assertEquals("10 min geleden", relativeTime(now - 10 * 60_000, now, zone))
        assertEquals("3 uur geleden", relativeTime(now - 3 * 3_600_000, now, zone))
        assertEquals("gisteren", relativeTime(now - 20 * 3_600_000, now, zone))
        assertEquals("30 okt", relativeTime(now - 3 * 86_400_000L, now, zone))
    }
}

class AxisWidthTest {
    @Test fun axisReservesSpaceForWidestLabel() {
        // Neplettertype: 10 px per teken. "10k" (3 tekens) moet helemaal passen, plus marge.
        val width = axisWidthPx(1_000_000L, { it.length * 10 }, gapPx = 6f)
        assertEquals(compactEuros(1_000_000L).length * 10 + 6f, width, 0.01f)
        assertTrue(width >= 36f)
        assertTrue(axisWidthPx(100_000_000L, { it.length * 10 }, 6f) >= width)
    }
}
