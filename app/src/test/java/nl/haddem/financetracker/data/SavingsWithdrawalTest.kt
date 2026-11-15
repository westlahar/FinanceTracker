package nl.haddem.financetracker.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Opname van spaargeld = inkomend geld in "Sparen & Beleggen": telt af van het spaarsaldo. */
@RunWith(RobolectricTestRunner::class)
class SavingsWithdrawalTest {
    private val savings = Category(name = SAVINGS_CATEGORY_NAME, isIncome = false, colorArgb = 1)
    private val salary = Category(name = "Salaris", isIncome = true, colorArgb = 2)
    private val internal = Category(name = INTERNAL_TRANSFER_CATEGORY_NAME, isIncome = false, colorArgb = 3)
    private val day = 1_780_000_000_000L

    private fun deposit(id: Long, cents: Long, merchant: String?) = Transaction(
        id = id, amount = cents, isIncome = false, category = savings.name, categoryUid = savings.uid,
        date = day, merchant = merchant, source = "rabo"
    )
    private fun withdrawal(id: Long, cents: Long, merchant: String?) = Transaction(
        id = id, amount = cents, isIncome = true, category = savings.name, categoryUid = savings.uid,
        date = day, merchant = merchant, source = "rabo"
    )

    private val base = listOf(
        Transaction(id = 1, amount = 300_000, isIncome = true, category = salary.name, date = day),
        deposit(2, 60_000, "Huis"),
        deposit(3, 40_000, "Huis"),
        deposit(4, 25_000, "Vrij Spaargeld"),
        Transaction(id = 5, amount = 1_224, isIncome = false, category = "Boodschappen", date = day,
            source = SOURCE_T212, externalId = "t1", roundUpAmount = 76)
    )

    @Test fun withdrawalLowersSavingsBalance() {
        val before = savingsEntries(expandForTotals(base, savings, internal))
        val after = savingsEntries(expandForTotals(base + withdrawal(10, 30_000, "Huis"), savings, internal))
        assertEquals(125_076L, netSavings(before))
        assertEquals(95_076L, netSavings(after))
        assertEquals(125_076L, savingsDeposited(after))
        assertEquals(30_000L, savingsWithdrawn(after))
    }

    @Test fun incomingSavingsBookingIsNoLongerAdded() {
        val ledger = expandForTotals(base + withdrawal(10, 30_000, "Huis"), savings, internal)
        val entries = savingsEntries(ledger)
        // Vroeger telde sumOf { amount } de opname óp; nu gaat hij eraf.
        assertTrue(netSavings(entries) < entries.sumOf { it.amount })
        assertEquals(entries.sumOf { it.amount } - 2 * 30_000L, netSavings(entries))
        // Op de betaalrekening is het gewoon geld dat binnenkomt: saldo stijgt, uitgaven per categorie blijven gelijk.
        val without = expandForTotals(base, savings, internal)
        assertEquals(balanceOf(without) + 30_000L, balanceOf(ledger))
        assertEquals(expensesByCategory(without), expensesByCategory(ledger))
    }

    @Test fun netAndGrossPerPot() {
        val ledger = expandForTotals(
            base + withdrawal(10, 30_000, " huis ") + withdrawal(11, 5_000, "H. Westland eo W. van den Hardenberg") +
                withdrawal(12, 1_000, null) + deposit(13, 2_000, null),
            savings, internal
        )
        val pots = savingsPots(savingsEntries(ledger)).associateBy { it.name }
        assertEquals(SavingsPot("Huis", 100_000, 30_000), pots["Huis"])
        assertEquals(70_000L, pots.getValue("Huis").net)
        assertEquals(SavingsPot("Vrij Spaargeld", 25_000, 0), pots["Vrij Spaargeld"])
        assertEquals(SavingsPot(ROUND_UP_POT, 76, 0), pots[ROUND_UP_POT])
        // Onbekende naam bij opname of inleg zonder naam: nette verzamelpot, geen pot per rekeninghouder.
        assertEquals(SavingsPot(OTHER_SAVINGS_POT, 2_000, 6_000), pots[OTHER_SAVINGS_POT])
        assertEquals(setOf("Huis", "Vrij Spaargeld", ROUND_UP_POT, OTHER_SAVINGS_POT), pots.keys)
        // Netto van alle potten = netto spaarsaldo
        assertEquals(netSavings(savingsEntries(ledger)), pots.values.sumOf { it.net })
        assertEquals("Huis", savingsPots(savingsEntries(ledger)).first().name)
    }

    @Test fun savingsSelectableForIncomeOnce() {
        val cats = listOf(savings, salary, internal, Category(name = "Boodschappen", isIncome = false, colorArgb = 4))
        assertEquals(listOf(INTERNAL_TRANSFER_CATEGORY_NAME, "Salaris", SAVINGS_CATEGORY_NAME), selectableCategories(cats, true).map { it.name })
        assertEquals(1, selectableCategories(cats, false).count { isSavingsName(it.name) })
    }

    private val db: AppDatabase = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(), AppDatabase::class.java
    ).allowMainThreadQueries().build()

    @After fun close() = db.close()

    @Test fun rememberingWithdrawalKeepsDirectionAndLeavesDepositRule() = runBlocking {
        listOf(savings, salary).forEach { db.categoryDao().upsert(it) }
        val depositRule = Rule(uid = "huis-in", categoryUid = savings.uid, isIncome = false, merchant = "Huis", state = RULE_PROPOSED)
        db.ruleDao().upsert(depositRule)
        db.transactionDao().insert(
            Transaction(uid = "w1", amount = 30_000, isIncome = true, category = "", date = day,
                source = "rabo", status = STATUS_TO_CATEGORIZE, merchant = "Huis")
        )

        Categorizer(db).categorize(listOf("w1"), savings.uid, remember = true)

        val t = db.transactionDao().getByUid("w1")!!
        assertTrue(t.isIncome)
        assertEquals(savings.uid, t.categoryUid)
        val rules = db.ruleDao().getAll().first()
        assertEquals(depositRule, rules.single { it.uid == "huis-in" })
        val incoming = rules.single { it.uid != "huis-in" }
        assertTrue(incoming.isIncome)
        assertEquals(savings.uid, incoming.categoryUid)
        assertFalse(rules.any { it.state == RULE_REJECTED })
    }
}
