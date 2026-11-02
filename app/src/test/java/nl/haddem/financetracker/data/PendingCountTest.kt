package nl.haddem.financetracker.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** "Wachtend" op de sync-kaart telt alle nog niet verstuurde (dirty) records, ook tombstones. */
@RunWith(RobolectricTestRunner::class)
class PendingCountTest {
    private val db: AppDatabase = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(), AppDatabase::class.java
    ).allowMainThreadQueries().build()

    @After fun close() = db.close()

    @Test fun countsDirtyRecordsOverAllSyncedTables() = runBlocking {
        val food = Category(name = "Eten", isIncome = false, dirty = false)
        db.categoryDao().upsert(food)
        assertEquals(0, db.transactionDao().observePendingCount().first())

        db.transactionDao().insert(Transaction(amount = 100, isIncome = false, category = "Eten", dirty = true))
        db.transactionDao().insert(Transaction(amount = 200, isIncome = false, category = "Eten", dirty = false))
        db.transactionDao().insert(Transaction(amount = 300, isIncome = false, category = "Eten", deleted = true, dirty = true))
        db.budgetDao().upsert(Budget(categoryUid = food.uid, categoryName = "Eten", isIncome = false, amount = 5000))
        db.ruleDao().upsert(Rule(categoryUid = food.uid, merchant = "Jumbo", state = RULE_ACTIVE))

        assertEquals(4, db.transactionDao().observePendingCount().first())
    }
}
