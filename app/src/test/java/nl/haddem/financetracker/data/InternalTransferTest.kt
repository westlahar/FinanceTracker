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

/** "Eigen rekening": telt nergens mee, en de categorie wordt idempotent aangemaakt. */
@RunWith(RobolectricTestRunner::class)
class InternalTransferTest {
    private val db: AppDatabase = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(), AppDatabase::class.java
    ).allowMainThreadQueries().build()
    private val dao = db.categoryDao()

    @After fun close() = db.close()

    private val savings = Category(name = SAVINGS_CATEGORY_NAME, isIncome = false, colorArgb = 1)
    private val internal = Category(name = INTERNAL_TRANSFER_CATEGORY_NAME, isIncome = false, colorArgb = 2)
    private val day = 1_780_000_000_000L

    private val base = listOf(
        Transaction(id = 1, amount = 300_000, isIncome = true, category = "Salaris", note = "", date = day),
        Transaction(id = 2, amount = 1245, isIncome = false, category = "Boodschappen", note = "", date = day),
        Transaction(id = 3, amount = 5000, isIncome = false, category = SAVINGS_CATEGORY_NAME, categoryUid = savings.uid, note = "Inleg", date = day)
    )

    private val transfers = listOf(
        // Op naam
        Transaction(id = 10, amount = 20_000, isIncome = false, category = INTERNAL_TRANSFER_CATEGORY_NAME,
            categoryUid = internal.uid, note = "Naar T212", date = day),
        // Op uid, naam anders geschreven
        Transaction(id = 11, amount = 7_500, isIncome = false, category = "eigen rekening ", categoryUid = internal.uid, note = "", date = day),
        // Alleen uid bekend (naam leeg), ook met afronding
        Transaction(id = 12, amount = 999, isIncome = false, category = "", categoryUid = internal.uid, note = "", date = day,
            source = SOURCE_T212, externalId = "x", roundUpAmount = 1),
        // Terugboeking als inkomen
        Transaction(id = 13, amount = 4_000, isIncome = true, category = INTERNAL_TRANSFER_CATEGORY_NAME, note = "", date = day)
    )

    @Test fun internalTransfersDoNotAffectAnyTotal() {
        val without = expandForTotals(base, savings, internal)
        val with = expandForTotals(base + transfers, savings, internal)

        assertEquals(balanceOf(without), balanceOf(with))
        assertEquals(totalExpense(without), totalExpense(with))
        assertEquals(totalIncome(without), totalIncome(with))
        assertEquals(expensesByCategory(without), expensesByCategory(with))
        assertFalse(expensesByCategory(with).keys.any { isInternalTransferName(it) })
        assertEquals(savingsEntries(without), savingsEntries(with))
        assertEquals(300_000L - 1245 - 5000, balanceOf(with))
    }

    @Test fun seedingIsIdempotentAndReusesExisting() = runBlocking {
        ensureInternalTransferCategory(dao)
        ensureInternalTransferCategory(dao)
        val first = dao.getActive().filter { isInternalTransferName(it.name) }
        assertEquals(1, first.size)
        assertTrue(first.single().dirty)
        assertFalse(first.single().isIncome)
        assertTrue(first.single().uid.matches(Regex("[0-9a-f-]{36}")))
    }

    @Test fun existingCategoryFromPiIsReused() = runBlocking {
        val fromPi = Category(name = "eigen rekening", isIncome = false, colorArgb = 3, version = 4, dirty = false)
        dao.upsert(fromPi)
        ensureInternalTransferCategory(dao)
        val all = dao.getActive()
        assertEquals(listOf(fromPi.uid), all.filter { isInternalTransferName(it.name) }.map { it.uid })
        assertFalse(dao.getByUid(fromPi.uid)!!.dirty)
    }

    @Test fun incomeTransferCategorizedAsInternalKeepsIncomeAndStaysOutOfTotals() = runBlocking {
        listOf(savings, internal).forEach { dao.upsert(it) }
        val salary = Category(name = "Salaris", isIncome = true, colorArgb = 3)
        dao.upsert(salary)
        val incoming = Transaction(uid = "in1", amount = 25_000, isIncome = true, category = "", note = "", date = day,
            source = "rabo", status = STATUS_TO_CATEGORIZE, merchant = "T212")
        db.transactionDao().insert(incoming)

        // Kiesbaar voor inkomsten, precies één keer
        val forIncome = selectableCategories(dao.getAll().first(), isIncome = true)
        assertEquals(listOf(INTERNAL_TRANSFER_CATEGORY_NAME, "Salaris", SAVINGS_CATEGORY_NAME), forIncome.map { it.name })
        assertEquals(1, selectableCategories(dao.getAll().first(), isIncome = false).count { isInternalTransferName(it.name) })

        Categorizer(db).categorize(listOf("in1"), internal.uid, remember = true)

        val t = db.transactionDao().getByUid("in1")!!
        assertTrue(t.isIncome)
        assertEquals(internal.uid, t.categoryUid)
        assertEquals(INTERNAL_TRANSFER_CATEGORY_NAME, t.category)
        assertEquals(STATUS_OK, t.status)
        // Regel houdt de richting van de transactie
        assertTrue(db.ruleDao().getAll().first().single().isIncome)

        val without = expandForTotals(base, savings, internal)
        val with = expandForTotals(base + t, savings, internal)
        assertEquals(balanceOf(without), balanceOf(with))
        assertEquals(totalIncome(without), totalIncome(with))
        assertEquals(totalExpense(without), totalExpense(with))
        assertEquals(savingsEntries(without), savingsEntries(with))
    }
}
