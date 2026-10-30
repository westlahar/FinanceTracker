package nl.haddem.financetracker.sync

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import nl.haddem.financetracker.data.*
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Schema 2: te categoriseren, regels, afrondingsinstelling, externalId-duplicaten. */
@RunWith(RobolectricTestRunner::class)
class Schema2SyncTest {
    private val db: AppDatabase = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(), AppDatabase::class.java
    ).allowMainThreadQueries().build()
    private var seq = 0L
    private val store = RoomSyncStore(db, { seq }, { seq = it })
    private val server = FakeSyncServer()
    private val categorizer = Categorizer(db)
    private fun sync() = runBlocking { SyncEngine(server, store).sync() }

    private val groceries = Category(name = "Boodschappen", isIncome = false, colorArgb = 1)
    private val coffee = Category(name = "Eten & Drinken", isIncome = false, colorArgb = 2)
    private val savings = Category(name = SAVINGS_CATEGORY_NAME, isIncome = false, colorArgb = 3)

    @After fun close() = db.close()

    private fun piTransaction(uid: String, amount: Long, merchant: String?, suggested: String? = null, ext: String = uid) =
        server.write(
            RecordType.TRANSACTION, uid,
            TransactionData(amount, false, "", "", "", 1000, "t212", ext, "to_categorize", suggested, merchant, 0)
        )

    private fun setup() = runBlocking {
        listOf(groceries, coffee, savings).forEach { db.categoryDao().upsert(it) }
        sync()
    }

    @Test fun bulkCategorizeWithRememberCreatesRulesAndSyncs() = runBlocking {
        setup()
        piTransaction("t1", 1245, "AH")
        piTransaction("t2", 899, "AH")
        piTransaction("t3", 380, "Coffee Co", suggested = coffee.uid)
        piTransaction("t4", 500, null, suggested = "bestaat-niet")
        sync()
        assertEquals(4, db.transactionDao().getToCategorize().first().size)

        categorizer.categorize(listOf("t1", "t2"), groceries.uid, remember = true)
        val confirmed = categorizer.confirmAllSuggestions(db.transactionDao().getToCategorize().first())
        assertEquals(1, confirmed) // alleen t3; t4 heeft een onbekende suggestie

        val left = db.transactionDao().getToCategorize().first()
        assertEquals(listOf("t4"), left.map { it.uid })
        val t1 = db.transactionDao().getByUid("t1")!!
        assertEquals(STATUS_OK, t1.status); assertEquals(groceries.uid, t1.categoryUid); assertEquals("Boodschappen", t1.category)
        assertEquals(coffee.uid, db.transactionDao().getByUid("t3")!!.categoryUid)

        val rules = db.ruleDao().getAll().first()
        assertEquals(1, rules.size) // één regel per winkel, niet per transactie
        assertEquals(RULE_ACTIVE, rules.single().state)
        assertEquals("AH", rules.single().merchant)

        val report = sync()
        assertEquals(2, report.schema)
        assertTrue(report.invalid.isEmpty())
        val onPi = server.records.getValue("t1").data as TransactionData
        assertEquals("ok", onPi.status); assertEquals(groceries.uid, onPi.categoryUid); assertEquals("AH", onPi.merchant)
        assertEquals(RecordType.RULE, server.records.getValue(rules.single().uid).type)
    }

    @Test fun proposedRuleCanBeApprovedOrRejected() = runBlocking {
        setup()
        server.write(RecordType.RULE, "r1", RuleData(coffee.uid, false, null, 600, "07:00", "11:00", listOf(1, 2, 3, 4, 5), null, 1, "proposed"))
        server.write(RecordType.RULE, "r2", RuleData(groceries.uid, false, null, null, null, null, emptyList(), "Jumbo", 0, "proposed"))
        sync()
        val rules = db.ruleDao().getAll().first().associateBy { it.uid }
        assertEquals(listOf(1, 2, 3, 4, 5), rules.getValue("r1").weekdayList)
        categorizer.setRuleState(rules.getValue("r1"), RULE_ACTIVE)
        categorizer.setRuleState(rules.getValue("r2"), RULE_REJECTED)
        sync()
        assertEquals("active", (server.records.getValue("r1").data as RuleData).state)
        assertEquals("rejected", (server.records.getValue("r2").data as RuleData).state)
        assertEquals(2, server.records.getValue("r1").version)
    }

    @Test fun roundUpSettingIsCreatedWithFixedUidAndBaseVersion0() = runBlocking {
        setup()
        categorizer.setRoundUp(true)
        sync()
        val push = server.pushes.last().single { it.type == RecordType.SETTING }
        assertEquals(ROUND_UP_SETTING_UID, push.uid)
        assertEquals(0, push.baseVersion)
        assertEquals(SettingData(true, 100, savings.uid), push.data)
        categorizer.setRoundUp(false)
        sync()
        assertEquals(1, server.pushes.last().single().baseVersion)
        assertFalse((server.records.getValue(ROUND_UP_SETTING_UID).data as SettingData).enabled)
    }

    @Test fun schema1ServerGetsOnlySchema1FieldsAndNoSettingsOrRules() = runBlocking {
        server.schema = 1
        setup()
        categorizer.setRoundUp(true)
        db.ruleDao().upsert(Rule(categoryUid = groceries.uid, merchant = "AH", state = RULE_ACTIVE))
        db.transactionDao().insert(Transaction(amount = 100, isIncome = false, category = groceries.name, categoryUid = groceries.uid, note = "", date = 1))
        val report = sync()
        assertEquals(1, report.schema)
        assertTrue(server.pushes.flatten().none { it.type == RecordType.SETTING || it.type == RecordType.RULE })
        assertEquals(listOf(1), server.pushSchemas.distinct())
        val sent = JSONObject(SyncJson.encodePush(server.pushes.last().map { it }, schema = 1))
        val data = sent.getJSONArray("records").getJSONObject(0).getJSONObject("data")
        assertFalse(data.has("source"))
        // Setting en regel blijven klaarstaan voor als de Pi schema 2 krijgt.
        assertEquals(2, store.pendingChanges().size)
        server.schema = 2
        sync()
        assertTrue(store.pendingChanges().isEmpty())
    }

    @Test fun duplicateExternalIdDropsLocalCopyAndKeepsPiVersion() = runBlocking {
        setup()
        piTransaction("pi-uid", 1245, "AH", ext = "T212-1")
        // Lokaal per ongeluk dezelfde T212-transactie onder een nieuwe uid.
        db.transactionDao().insert(
            Transaction(uid = "local-dup", amount = 1245, isIncome = false, category = "", note = "", date = 1000,
                source = SOURCE_T212, externalId = "T212-1", status = STATUS_TO_CATEGORIZE)
        )
        val report = sync()
        assertTrue(report.invalid.isEmpty())
        assertNull(db.transactionDao().getByUid("local-dup"))
        assertNotNull(db.transactionDao().getByUid("pi-uid"))
        sync()
        assertNull(db.transactionDao().getByUid("local-dup"))
    }

    @Test fun pulledRoundUpIsKeptAndCountedInLedger() = runBlocking {
        setup()
        server.write(
            RecordType.TRANSACTION, "t",
            TransactionData(1245, false, groceries.uid, groceries.name, "", 1000, "t212", "x", "ok", null, "AH", 55)
        )
        sync()
        val t = db.transactionDao().getByUid("t")!!
        assertEquals(55L, t.roundUpAmount)
        val ledger = expandForTotals(db.transactionDao().getAll().first(), savings)
        assertEquals(55L, expensesByCategory(ledger)[SAVINGS_CATEGORY_NAME])
        assertEquals(-1300L, balanceOf(ledger))
    }

    @Test fun deleteWithoutDataKeepsSchema2Fields() = runBlocking {
        setup()
        piTransaction("t", 1245, "AH")
        sync()
        server.write(RecordType.TRANSACTION, "t", null, deleted = true)
        sync()
        val t = db.transactionDao().getByUid("t")!!
        assertTrue(t.deleted)
        assertEquals("AH", t.merchant)
        assertEquals("T212".lowercase(), t.source)
    }

    @Test fun csvMerchantsAreAppliedAndSynced() = runBlocking {
        setup()
        piTransaction("t", 1245, null)
        sync()
        val tx = db.transactionDao().getT212()
        val csvTime = "2026-01-01 00:00:00"
        db.transactionDao().insert(tx.single().copy(date = T212Csv.parseUtc(csvTime)!! + 60_000))
        val result = T212Csv.match(
            T212Csv.parse("Action,Time,Total,Merchant name\nCard debit,$csvTime,-12.45,Albert Heijn"),
            db.transactionDao().getT212()
        )
        categorizer.applyMerchants(result.matched)
        assertEquals("Albert Heijn", db.transactionDao().getByUid("t")!!.merchant)
        sync()
        assertEquals("Albert Heijn", (server.records.getValue("t").data as TransactionData).merchant)
    }
}
