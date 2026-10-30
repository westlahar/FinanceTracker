package nl.haddem.financetracker.sync

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import nl.haddem.financetracker.data.AppDatabase
import nl.haddem.financetracker.data.Budget
import nl.haddem.financetracker.data.Category
import nl.haddem.financetracker.data.Transaction
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Echte Room-database + nep-Pi: test merge- en conflictgedrag van begin tot eind. */
@RunWith(RobolectricTestRunner::class)
class SyncEngineTest {

    private class Client {
        val db: AppDatabase = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(), AppDatabase::class.java
        ).allowMainThreadQueries().build()
        var seq = 0L
        val store = RoomSyncStore(db, { seq }, { seq = it })
        fun engine(server: SyncApi) = SyncEngine(server, store)
    }

    private val server = FakeSyncServer()
    private val phone = Client()
    private val clients = mutableListOf(phone)

    @After fun close() = clients.forEach { it.db.close() }

    private fun newClient() = Client().also { clients += it }

    private fun seed(c: Client) = runBlocking {
        val cat = Category(name = "Boodschappen", isIncome = false, colorArgb = 7)
        c.db.categoryDao().upsert(cat)
        c.db.transactionDao().insert(Transaction(amount = 1250, isIncome = false, category = cat.name, categoryUid = cat.uid, note = "AH"))
        c.db.budgetDao().upsert(Budget(categoryUid = cat.uid, categoryName = cat.name, isIncome = false, amount = 40000))
        cat
    }

    @Test fun firstSyncPushesEverythingAndMarksClean() = runBlocking {
        seed(phone)
        val report = phone.engine(server).sync()
        assertEquals(3, report.pushed)
        assertEquals(3, server.records.size)
        assertTrue(phone.store.pendingChanges().isEmpty())
        assertTrue(server.records.values.all { it.version == 1 })
        // Categorie gaat vóór budget en transactie.
        assertEquals(RecordType.CATEGORY, server.pushes.first().first().type)
    }

    @Test fun secondClientReceivesRecordsAndRenamesFollow() = runBlocking {
        val cat = seed(phone)
        phone.engine(server).sync()
        val tablet = newClient()
        tablet.engine(server).sync()
        assertEquals(1250L, tablet.db.transactionDao().getAll().first().single().amount)
        assertEquals("Boodschappen", tablet.db.budgetDao().getAll().first().single().categoryName)

        server.write(RecordType.CATEGORY, cat.uid, CategoryData("Supermarkt", false, 7))
        phone.engine(server).sync()
        assertEquals("Supermarkt", phone.db.transactionDao().getAll().first().single().category)
        assertEquals("Supermarkt", phone.db.budgetDao().getAll().first().single().categoryName)
    }

    @Test fun concurrentEditBecomesConflictAndIsNeverOverwritten() = runBlocking {
        seed(phone)
        phone.engine(server).sync()
        val t = phone.db.transactionDao().getAll().first().single()
        // De bot wijzigt op de Pi, de telefoon lokaal.
        server.write(RecordType.TRANSACTION, t.uid, (server.records[t.uid]!!.data as TransactionData).copy(note = "bot"))
        phone.db.transactionDao().insert(t.copy(note = "telefoon", dirty = true))

        val report = phone.engine(server).sync()
        assertEquals(1, report.conflicts)
        assertEquals("telefoon", phone.db.transactionDao().getByUid(t.uid)!!.note)
        assertEquals("bot", (server.records[t.uid]!!.data as TransactionData).note)
        assertNotNull(phone.db.syncConflictDao().get(t.uid))
        // Volgende sync: nog steeds niets overschreven of verstuurd.
        phone.engine(server).sync()
        assertEquals("telefoon", phone.db.transactionDao().getByUid(t.uid)!!.note)
        assertEquals(2, server.records[t.uid]!!.version)
    }

    @Test fun keepLocalRepostsOnServerVersion() = runBlocking {
        seed(phone)
        phone.engine(server).sync()
        val t = phone.db.transactionDao().getAll().first().single()
        server.write(RecordType.TRANSACTION, t.uid, (server.records[t.uid]!!.data as TransactionData).copy(note = "bot"))
        phone.db.transactionDao().insert(t.copy(note = "telefoon", dirty = true))
        phone.engine(server).sync()

        phone.store.keepLocal(phone.db.syncConflictDao().get(t.uid)!!)
        val lastPushBefore = server.pushes.size
        phone.engine(server).sync()
        assertEquals(2, server.pushes[lastPushBefore].single().baseVersion)
        assertEquals("telefoon", (server.records[t.uid]!!.data as TransactionData).note)
        assertEquals(3, server.records[t.uid]!!.version)
        assertNull(phone.db.syncConflictDao().get(t.uid))
    }

    @Test fun useServerTakesPiVersion() = runBlocking {
        seed(phone)
        phone.engine(server).sync()
        val t = phone.db.transactionDao().getAll().first().single()
        server.write(RecordType.TRANSACTION, t.uid, (server.records[t.uid]!!.data as TransactionData).copy(note = "bot"))
        phone.db.transactionDao().insert(t.copy(note = "telefoon", dirty = true))
        phone.engine(server).sync()

        phone.store.useServer(phone.db.syncConflictDao().get(t.uid)!!)
        val local = phone.db.transactionDao().getByUid(t.uid)!!
        assertEquals("bot", local.note)
        assertFalse(local.dirty)
        assertTrue(phone.store.pendingChanges().isEmpty())
    }

    @Test fun deletesTravelAsTombstones() = runBlocking {
        seed(phone)
        phone.engine(server).sync()
        val t = phone.db.transactionDao().getAll().first().single()
        phone.db.transactionDao().insert(t.copy(deleted = true, dirty = true))
        phone.engine(server).sync()
        assertTrue(server.records[t.uid]!!.deleted)
        assertNull("delete stuurt geen data", server.pushes.last().single().data)

        val tablet = newClient()
        tablet.engine(server).sync()
        assertTrue(tablet.db.transactionDao().getAll().first().isEmpty())
    }

    @Test fun neverSyncedDeleteIsNotSent() = runBlocking {
        val cat = Category(name = "Tijdelijk", isIncome = false, deleted = true)
        phone.db.categoryDao().upsert(cat)
        phone.engine(server).sync()
        assertTrue(server.records.isEmpty())
    }

    @Test fun duplicateCategoryNameIsAConflictNotAMerge() = runBlocking {
        server.write(RecordType.CATEGORY, "11111111-1111-1111-1111-111111111111", CategoryData("Huisdier", false, 1))
        // Lokaal aangemaakt vóór de pull binnenkwam.
        val mine = Category(name = "huisdier ", isIncome = false)
        phone.db.categoryDao().upsert(mine)
        phone.db.transactionDao().insert(Transaction(amount = 500, isIncome = false, category = "huisdier ", categoryUid = mine.uid))
        phone.seq = 0
        val report = phone.engine(server).sync()
        assertTrue(report.conflicts >= 1)
        val conflict = phone.db.syncConflictDao().get(mine.uid)!!
        assertEquals("name", conflict.kind)
        assertEquals(1, server.records.values.count { it.type == RecordType.CATEGORY })

        // Gebruiker kiest de Pi-categorie: transactie verhuist, eigen categorie vervalt.
        phone.store.useServer(conflict)
        phone.engine(server).sync()
        val t = phone.db.transactionDao().getAll().first().single()
        assertEquals("11111111-1111-1111-1111-111111111111", t.categoryUid)
        assertEquals(listOf("Huisdier"), phone.db.categoryDao().getActive().map { it.name })
        assertEquals("11111111-1111-1111-1111-111111111111", (server.records[t.uid]!!.data as TransactionData).categoryUid)
    }

    @Test fun keepLocalOnNameConflictRenames() = runBlocking {
        server.write(RecordType.CATEGORY, "11111111-1111-1111-1111-111111111111", CategoryData("Huisdier", false, 1))
        val mine = Category(name = "Huisdier", isIncome = false)
        phone.db.categoryDao().upsert(mine)
        // Eerst pushen zonder pull, zodat de server de dubbele naam meldt.
        phone.seq = server.seq
        phone.engine(server).sync()
        phone.store.keepLocal(phone.db.syncConflictDao().get(mine.uid)!!)
        phone.engine(server).sync()
        assertEquals("Huisdier (2)", (server.records[mine.uid]!!.data as CategoryData).name)
    }

    @Test fun editDuringPushStaysDirty() = runBlocking {
        val cat = seed(phone)
        server.beforePushReturns = {
            val c = phone.db.categoryDao().getByUid(cat.uid)!!
            phone.db.categoryDao().upsert(c.copy(colorArgb = 99, dirty = true))
            server.beforePushReturns = {}
        }
        phone.engine(server).sync()
        val local = phone.db.categoryDao().getByUid(cat.uid)!!
        assertTrue(local.dirty)
        assertEquals(1, local.version)
        phone.engine(server).sync()
        assertEquals(99, (server.records[cat.uid]!!.data as CategoryData).colorArgb)
        assertFalse(phone.db.categoryDao().getByUid(cat.uid)!!.dirty)
    }

    @Test fun pagesUntilMoreIsFalse() = runBlocking {
        repeat(7) { server.write(RecordType.CATEGORY, "00000000-0000-0000-0000-00000000000$it", CategoryData("C$it", false, it)) }
        server.pageSize = 3
        phone.engine(server).sync()
        assertEquals(7, phone.db.categoryDao().getActive().size)
        assertEquals(7L, phone.seq)
    }

    @Test fun retryAfterLostResponseIsIdempotent() = runBlocking {
        val cat = seed(phone)
        phone.engine(server).sync()
        // Antwoord "kwijt": lokaal nog versie 0 en dirty, server heeft versie 1.
        val c = phone.db.categoryDao().getByUid(cat.uid)!!
        phone.db.categoryDao().upsert(c.copy(version = 0, dirty = true))
        phone.seq = server.seq
        val report = phone.engine(server).sync()
        assertEquals(0, report.conflicts)
        assertFalse(phone.db.categoryDao().getByUid(cat.uid)!!.dirty)
    }
}
