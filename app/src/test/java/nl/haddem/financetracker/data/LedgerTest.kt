package nl.haddem.financetracker.data

import nl.haddem.financetracker.ui.buildMonthlySavingsGrowth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Harde eis: een T212-transactie met roundUpAmount telt PRECIES zoals de oude aanpak
 * met een losse afrondingstransactie (uitgave in "Sparen & Beleggen", zelfde datum).
 */
class LedgerTest {
    private val savings = Category(name = SAVINGS_CATEGORY_NAME, isIncome = false, colorArgb = 1)
    private val groceries = Category(name = "Boodschappen", isIncome = false, colorArgb = 2)
    private val day1 = 1_780_000_000_000L
    private val day2 = day1 + 40L * 86_400_000L

    private val salary = Transaction(id = 1, amount = 300_000, isIncome = true, category = "Salaris", note = "", date = day1)

    /** Oude aanpak: uitgave + losse round-up-transactie. */
    private val oldWay = listOf(
        salary,
        Transaction(id = 2, amount = 1245, isIncome = false, category = groceries.name, categoryUid = groceries.uid, note = "", date = day1),
        Transaction(id = 3, amount = 55, isIncome = false, category = SAVINGS_CATEGORY_NAME, categoryUid = savings.uid, note = "Round-up", date = day1),
        Transaction(id = 4, amount = 380, isIncome = false, category = groceries.name, categoryUid = groceries.uid, note = "", date = day2),
        Transaction(id = 5, amount = 20, isIncome = false, category = SAVINGS_CATEGORY_NAME, categoryUid = savings.uid, note = "Round-up", date = day2),
        Transaction(id = 6, amount = 5000, isIncome = false, category = SAVINGS_CATEGORY_NAME, categoryUid = savings.uid, note = "Inleg", date = day2)
    )

    /** Nieuwe aanpak: T212-transacties met roundUpAmount (bedrag kan negatief binnenkomen). */
    private val newWay = listOf(
        salary,
        Transaction(id = 2, amount = 1245, isIncome = false, category = groceries.name, categoryUid = groceries.uid, note = "", date = day1,
            source = SOURCE_T212, externalId = "x1", roundUpAmount = 55),
        Transaction(id = 4, amount = -380, isIncome = false, category = groceries.name, categoryUid = groceries.uid, note = "", date = day2,
            source = SOURCE_T212, externalId = "x2", roundUpAmount = 20),
        Transaction(id = 6, amount = 5000, isIncome = false, category = SAVINGS_CATEGORY_NAME, categoryUid = savings.uid, note = "Inleg", date = day2)
    )

    @Test fun roundUpCountsExactlyLikeSeparateTransaction() {
        val old = expandForTotals(oldWay, savings)
        val new = expandForTotals(newWay, savings)

        // Saldo, inkomsten, uitgaven
        assertEquals(balanceOf(old), balanceOf(new))
        assertEquals(totalExpense(old), totalExpense(new))
        assertEquals(300_000L - 1245 - 55 - 380 - 20 - 5000, balanceOf(new))
        // Categorie-uitgaven (boog-segment, taart)
        assertEquals(expensesByCategory(old), expensesByCategory(new))
        assertEquals(5075L, expensesByCategory(new)[SAVINGS_CATEGORY_NAME])
        // Sparen: totaal, per periode (datum) en de spaargroei-grafiek
        val oldSav = savingsEntries(old)
        val newSav = savingsEntries(new)
        assertEquals(oldSav.sumOf { it.amount }, newSav.sumOf { it.amount })
        assertEquals(oldSav.groupBy { it.date }.mapValues { it.value.sumOf { t -> t.amount } },
            newSav.groupBy { it.date }.mapValues { it.value.sumOf { t -> t.amount } })
        assertEquals(buildMonthlySavingsGrowth(oldSav), buildMonthlySavingsGrowth(newSav))
    }

    @Test fun virtualRowsHaveUniqueIdsAndNoRoundUpWithoutAmount() {
        val new = expandForTotals(newWay, savings)
        assertEquals(new.size, new.map { it.id }.toSet().size)
        assertEquals(newWay.size + 2, new.size)
        assertTrue(new.filter { it.id < 0 }.all { it.category == SAVINGS_CATEGORY_NAME && !it.isIncome })
    }

    @Test fun uncategorizedCountsAsExpenseUnderOwnLabel() {
        val t = Transaction(id = 9, amount = 700, isIncome = false, category = "", note = "", date = day1,
            source = SOURCE_T212, status = STATUS_TO_CATEGORIZE)
        val out = expandForTotals(listOf(salary, t), savings)
        assertEquals(700L, expensesByCategory(out)[TO_CATEGORIZE_LABEL])
        assertEquals(300_000L - 700, balanceOf(out))
    }

    @Test fun deletedTransactionsAndTheirRoundUpsDisappear() {
        val out = expandForTotals(newWay.map { if (it.id == 2L) it.copy(deleted = true) else it }, savings)
        assertEquals(300_000L - 380 - 20 - 5000, balanceOf(out))
    }

    @Test fun labelOnRow() {
        assertEquals("+" + formatCents(55) + " naar Sparen", roundUpLabel(newWay[1]))
        assertEquals(null, roundUpLabel(salary))
    }
}
