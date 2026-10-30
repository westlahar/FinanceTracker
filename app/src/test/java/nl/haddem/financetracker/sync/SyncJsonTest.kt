package nl.haddem.financetracker.sync

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SyncJsonTest {
    @Test fun pushSendsOnlyAgreedFields() {
        val json = JSONObject(
            SyncJson.encodePush(
                listOf(
                    PushRecord(RecordType.TRANSACTION, "a", 0, false, TransactionData(1250, false, "c", "Boodschappen", "", 5)),
                    PushRecord(RecordType.CATEGORY, "c", 2, false, CategoryData("Boodschappen", false, -1)),
                    PushRecord(RecordType.BUDGET, "b", 1, false, BudgetData("c", false, 20000)),
                    PushRecord(RecordType.TRANSACTION, "d", 3, true, null)
                )
            )
        )
        val records = json.getJSONArray("records")
        fun keys(i: Int, field: String) = records.getJSONObject(i).getJSONObject(field).keys().asSequence().toSet()
        assertEquals(setOf("amount", "isIncome", "categoryUid", "category", "note", "date"), keys(0, "data"))
        assertEquals(setOf("name", "isIncome", "colorArgb"), keys(1, "data"))
        assertEquals(setOf("categoryUid", "isIncome", "amount"), keys(2, "data"))
        assertEquals(setOf("type", "uid", "baseVersion", "deleted"), records.getJSONObject(3).keys().asSequence().toSet())
        assertEquals("transaction", records.getJSONObject(0).getString("type"))
    }

    @Test fun changesPageUsesNextSince() {
        val page = SyncJson.decodeChanges(
            """{"schema":1,"records":[{"type":"budget","uid":"b","version":2,"seq":7,"updatedAt":9,
               "updatedBy":"bot","deleted":true}],"serverSeq":20,"more":true,"nextSince":7}""",
            since = 0
        )
        assertTrue(page.more)
        assertEquals(7, page.nextSince)
        assertNull(page.records.single().data)
        assertTrue(page.records.single().deleted)
    }

    @Test fun pushResultsParseConflictWithServerRecord() {
        val results = SyncJson.decodePushResults(
            """{"schema":1,"results":[{"uid":"x","status":"ok","version":1,"seq":3},
               {"uid":"y","status":"conflict","version":4,"server":{"type":"category","uid":"z","version":4,"seq":2,
               "updatedAt":1,"updatedBy":"bot","deleted":false,"data":{"name":"Huur","isIncome":false,"colorArgb":5}}},
               {"uid":"q","status":"invalid","error":"unknown_field:foo"}]}"""
        )
        assertEquals(PushStatus.OK, results[0].status)
        assertEquals("z", results[1].server!!.uid)
        assertEquals(CategoryData("Huur", false, 5), results[1].server!!.data)
        assertEquals("unknown_field:foo", results[2].error)
    }

    @Test fun remoteRoundTrip() {
        val r = RemoteRecord(RecordType.TRANSACTION, "u", 3, 9, 100, "app", false, TransactionData(5, true, "c", "Salaris", "n", 1))
        assertEquals(r, SyncJson.decodeRemote(SyncJson.encodeRemote(r)))
    }
}
