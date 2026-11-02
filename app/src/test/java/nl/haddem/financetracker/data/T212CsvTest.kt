package nl.haddem.financetracker.data

import org.junit.Assert.*
import org.junit.Test

class T212CsvTest {
    private val csv = """
        Action,Time,Notes,ID,Total,Currency (Total),Merchant name,Merchant category
        Card debit,2026-06-29 08:10:20,,a1,-12.45,EUR,"Albert Heijn 1234, Utrecht",RETAIL_STORES
        Round up,2026-06-29 08:10:21,,a2,-0.55,EUR,,
        Card debit,2026-06-29 12:00:00,,a3,-3.80,EUR,Coffee Co,RESTAURANTS
        Card debit,2026-06-29 12:01:00,,a4,-3.80,EUR,Coffee Co,RESTAURANTS
        Deposit,2026-06-29 13:00:00,,a5,100.00,EUR,,
        Card debit,2026-06-30 09:00:00,,a6,-50.00,EUR,Bol,ONLINE
        Spending cashback,2026-06-30 09:00:01,,a7,0.50,EUR,,
    """.trimIndent()

    private fun utc(s: String) = T212Csv.parseUtc(s)!!
    private fun t212(uid: String, amount: Long, time: String) = Transaction(
        uid = uid, amount = amount, isIncome = false, category = "", note = "", date = utc(time),
        source = SOURCE_T212, status = STATUS_TO_CATEGORIZE
    )

    @Test fun parsesOnlyCardDebitsAndSkipsRoundUps() {
        val lines = T212Csv.parse(csv)
        assertEquals(listOf("Albert Heijn 1234, Utrecht", "Coffee Co", "Coffee Co", "Bol"), lines.map { it.merchant })
        assertEquals(listOf(1245L, 380L, 380L, 5000L), lines.map { it.amountCents })
        assertEquals(1_782_720_620_000L, lines.first().timeMs) // 2026-06-29T08:10:20Z
    }

    @Test fun timesAreUtcIncludingOffsetVariant() {
        assertEquals(utc("2026-06-29 08:10:20"), utc("2026-06-29 08:10:20+00:00"))
        assertEquals(utc("2026-06-29 08:10:20"), utc("2026-06-29 10:10:20+02:00"))
        assertEquals(utc("2026-06-29 08:10:20"), utc("2026-06-29 08:10:20.123"))
    }

    @Test fun headerWithTimeUtcAlsoWorks() {
        val lines = T212Csv.parse("Action,Time (UTC),Total,Merchant name\nCard debit,2026-06-29 08:10:20,-1.00,X")
        assertEquals(1, lines.size)
    }

    @Test fun rejectsOtherCsv() {
        assertThrows(IllegalArgumentException::class.java) { T212Csv.parse("a,b\n1,2") }
    }

    @Test fun matchesUniqueAndLeavesAmbiguousAndUnmatchedToUser() {
        val tx = listOf(
            t212("ah", 1245, "2026-06-29 08:12:00"),          // 1m40s later → match
            t212("c1", -380, "2026-06-29 12:00:30"),          // twee regels, twee transacties dichtbij → twijfel
            t212("c2", 380, "2026-06-29 12:00:40"),
            t212("far", 5000, "2026-06-30 09:30:00"),         // 30 min → geen match
            Transaction(uid = "manual", amount = 5000, isIncome = false, category = "X", note = "", date = utc("2026-06-30 09:00:00"))
        )
        val r = T212Csv.match(T212Csv.parse(csv), tx)
        assertEquals(listOf("ah"), r.matched.map { it.transaction.uid })
        assertEquals("Albert Heijn 1234, Utrecht", r.matched.single().line.merchant)
        assertEquals(2, r.ambiguous.size)
        assertTrue(r.ambiguous.all { a -> a.candidates.map { it.uid }.toSet() == setOf("c1", "c2") })
        assertEquals(listOf("Bol"), r.unmatched.map { it.merchant }) // handmatige transactie telt niet
    }

    @Test fun oneTransactionClaimedByTwoLinesIsAmbiguous() {
        val r = T212Csv.match(T212Csv.parse(csv), listOf(t212("c", 380, "2026-06-29 12:00:30")))
        assertTrue(r.matched.isEmpty())
        assertEquals(2, r.ambiguous.size)
    }

    /** Geanonimiseerde kopie van de structuur van Harms echte export (okt 2026): "Gross Total", tijd met +00:00, gequote velden. */
    @Test fun parsesGrossTotalExport() {
        val text = javaClass.getResource("/t212/gross-total-export.csv")!!.readText()
        val lines = T212Csv.parse(text)
        assertEquals(
            listOf("Gemeente Voorbeeld", "Testwinkel A", "Testwinkel B", "Bakker Test", "Service BV Test"),
            lines.map { it.merchant }
        )
        assertEquals(listOf(1234L, 150L, 799L, 320L, 2500L), lines.map { it.amountCents })
        assertEquals(utc("2026-10-30 11:06:42"), lines.first().timeMs)
    }
}
