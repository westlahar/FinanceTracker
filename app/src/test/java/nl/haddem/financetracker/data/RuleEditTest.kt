package nl.haddem.financetracker.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Actieve regels wijzigen: zelfde uid (update op de Pi), en "Onthoud dit" maakt geen tweede regel. */
@RunWith(RobolectricTestRunner::class)
class RuleEditTest {
    private val db: AppDatabase = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(), AppDatabase::class.java
    ).allowMainThreadQueries().build()
    private val categorizer = Categorizer(db)
    private val care = Category(name = "Verzorging", isIncome = false, colorArgb = 1)
    private val insurance = Category(name = "Verzekeringen", isIncome = false, colorArgb = 2)

    @After fun close() = db.close()

    private fun setup() = runBlocking { listOf(care, insurance).forEach { db.categoryDao().upsert(it) } }

    @Test fun editingRuleKeepsUidChangesCategoryAndMarksDirty() = runBlocking {
        setup()
        val rule = Rule(uid = "r1", categoryUid = care.uid, merchant = "Taf", state = RULE_ACTIVE, version = 3, dirty = false)
        db.ruleDao().upsert(rule)

        categorizer.updateRuleCategory(rule, insurance.uid)

        val all = db.ruleDao().getAll().first()
        assertEquals(1, all.size)
        val edited = all.single()
        assertEquals("r1", edited.uid)
        assertEquals(insurance.uid, edited.categoryUid)
        assertEquals(RULE_ACTIVE, edited.state)
        assertEquals(3, edited.version)
        assertTrue(edited.dirty)
    }

    @Test fun rememberReusesExistingRuleForSameMerchant() = runBlocking {
        setup()
        db.ruleDao().upsert(Rule(uid = "r1", categoryUid = care.uid, merchant = "Taf", state = RULE_ACTIVE, dirty = false))
        db.ruleDao().upsert(Rule(uid = "r2", categoryUid = care.uid, merchant = "taf", state = RULE_ACTIVE, dirty = false))
        db.transactionDao().insert(
            Transaction(uid = "t1", amount = 4200, isIncome = false, category = "", note = "", date = 1000,
                status = STATUS_TO_CATEGORIZE, merchant = " TAF ")
        )

        categorizer.categorize(listOf("t1"), insurance.uid, remember = true)

        val all = db.ruleDao().getAll().first()
        assertEquals(2, all.size) // geen nieuwe regel
        val active = all.filter { it.state == RULE_ACTIVE }
        assertEquals(1, active.size)
        assertEquals("r1", active.single().uid)
        assertEquals(insurance.uid, active.single().categoryUid)
        assertTrue(active.single().dirty)
        val other = all.single { it.uid == "r2" }
        assertEquals(RULE_REJECTED, other.state)
        assertTrue(other.dirty)
    }

    @Test fun incomeTransactionCanBeCategorizedAsIncome() = runBlocking {
        val salary = Category(name = "Salaris", isIncome = true, colorArgb = 3)
        db.categoryDao().upsert(salary)
        db.transactionDao().insert(
            Transaction(uid = "t2", amount = 300_000, isIncome = true, category = "", note = "", date = 1000,
                status = STATUS_TO_CATEGORIZE, merchant = "Werkgever")
        )

        categorizer.categorize(listOf("t2"), salary.uid)

        val t = db.transactionDao().getByUid("t2")!!
        assertTrue(t.isIncome)
        assertEquals(salary.uid, t.categoryUid)
        assertEquals("Salaris", t.category)
        assertEquals(STATUS_OK, t.status)
    }
}
