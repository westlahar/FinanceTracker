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

    @Test fun matchesWithinDaysAfterPurchaseAndIgnoresManual() {
        val tx = listOf(
            t212("ah", 1245, "2026-06-29 08:12:00"),
            t212("c1", -380, "2026-06-29 12:00:30"),          // twee regels "Coffee Co", twee transacties → op volgorde
            t212("c2", 380, "2026-06-29 12:00:40"),
            t212("bol", 5000, "2026-06-30 23:30:00"),         // ruim een halve dag later → nog steeds match
            Transaction(uid = "manual", amount = 5000, isIncome = false, category = "X", note = "", date = utc("2026-06-30 09:00:00"))
        )
        val r = T212Csv.match(T212Csv.parse(csv), tx)
        assertEquals(listOf("ah", "c1", "c2", "bol"), r.matched.map { it.transaction.uid })
        assertEquals("Albert Heijn 1234, Utrecht", r.matched.first().line.merchant)
        assertTrue(r.ambiguous.isEmpty())
        assertTrue(r.unmatched.isEmpty())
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

    // ---- Pi-tijd = verwerkingsmoment, niet aankoopmoment (bug okt/nov 2026) ----

    private val ams = java.time.ZoneId.of("Europe/Amsterdam")
    private fun local(s: String) = java.time.LocalDateTime.parse(s.replace(' ', 'T')).atZone(ams).toInstant().toEpochMilli()
    private fun t212At(uid: String, amount: Long, ms: Long, income: Boolean = false) = Transaction(
        uid = uid, amount = amount, isIncome = income, category = "", note = "", date = ms,
        source = SOURCE_T212, status = STATUS_TO_CATEGORIZE
    )
    private fun line(time: String, total: String, name: String) = "Card debit,$time,,id-$name,-$total,EUR,\"$name\",RETAIL"
    private fun export(vararg rows: String) =
        (listOf("Action,Time (UTC),Notes,ID,Gross Total,Currency (Gross Total),Merchant name,Merchant category") + rows).joinToString("\n")

    /** Het voorbeeld van Harm, geanonimiseerd: aankopen za 31 okt, de Pi zet ze op zo 1 nov 01:45–01:50. */
    @Test fun purchasesMatchNightlyPiTimestamps() {
        val csvText = export(
            line("2026-10-31 10:26:00+00:00", "19.46", "Fruitkraam Test"),   // 11:26 Amsterdam
            line("2026-10-31 14:02:11+00:00", "65.00", "Tuincentrum Test"),
            line("2026-10-31 15:40:00+00:00", "11.03", "Slager Test"),
            line("2026-10-30 19:15:00+00:00", "8.84", "Tweedehands Test"),
            line("2026-10-31 09:05:00+00:00", "1.58", "Bazaar Test")
        )
        val tx = listOf(
            t212At("fruit", 1946, local("2026-11-01 01:50")),
            t212At("tuin", 6500, local("2026-11-01 01:49")),
            t212At("slager", 1103, local("2026-11-01 01:49")),
            t212At("tweede", 884, local("2026-11-01 01:46")),
            t212At("bazaar", 158, local("2026-11-01 01:45"))
        )
        val r = T212Csv.match(T212Csv.parse(csvText), tx)
        assertEquals(listOf("fruit", "tuin", "slager", "tweede", "bazaar"), r.matched.map { it.transaction.uid })
        assertEquals(listOf("Fruitkraam Test", "Tuincentrum Test", "Slager Test", "Tweedehands Test", "Bazaar Test"), r.matched.map { it.line.merchant })
        assertTrue(r.ambiguous.isEmpty() && r.unmatched.isEmpty())
    }

    @Test fun csvTimeIsUtcNotAmsterdam() {
        val l = T212Csv.parse(export(line("2026-10-31 10:26:00+00:00", "19.46", "X"))).single()
        assertEquals(local("2026-10-31 11:26"), l.timeMs)                  // wintertijd: UTC+1
        assertEquals(local("2026-07-01 12:00"), T212Csv.parseUtc("2026-07-01 10:00:00+00:00"))  // zomertijd: UTC+2
        // Een transactie een uur vóór de aankoop (alsof de CSV-tijd lokale tijd was) telt niet.
        val r = T212Csv.match(listOf(l), listOf(t212At("vroeg", 1946, local("2026-10-31 10:26"))))
        assertEquals(1, r.unmatched.size)
    }

    @Test fun windowIsAFewMinutesBeforeToThreeDaysAfter() {
        val l = T212Csv.parse(export(line("2026-10-31 10:26:00+00:00", "19.46", "X"))).single()
        fun m(ms: Long) = T212Csv.match(listOf(l), listOf(t212At("t", 1946, ms))).matched.size
        assertEquals(1, m(l.timeMs - 5 * 60_000))
        assertEquals(1, m(l.timeMs + 3 * 24 * 3_600_000L - 60_000))
        assertEquals(0, m(l.timeMs + 4 * 24 * 3_600_000L))
        assertEquals(0, m(l.timeMs - 3_600_000))
    }

    @Test fun onlyExpensesWithExactAmount() {
        val l = T212Csv.parse(export(line("2026-10-31 10:26:00+00:00", "19.46", "X"))).single()
        val r = T212Csv.match(listOf(l), listOf(
            t212At("inkomen", 1946, l.timeMs + 3_600_000, income = true),
            t212At("cent-ernaast", 1947, l.timeMs + 3_600_000)
        ))
        assertEquals(1, r.unmatched.size)
    }

    @Test fun prefersClosestButNotWhenTwoAreAlmostEqual() {
        val l = T212Csv.parse(export(line("2026-10-31 10:26:00+00:00", "1.58", "X"))).single()
        val clear = T212Csv.match(listOf(l), listOf(
            t212At("later", 158, l.timeMs + 2 * 24 * 3_600_000L),
            t212At("dichtbij", 158, l.timeMs + 15 * 3_600_000L)
        ))
        assertEquals(listOf("dichtbij"), clear.matched.map { it.transaction.uid })

        val tie = T212Csv.match(listOf(l), listOf(
            t212At("a", 158, l.timeMs + 15 * 3_600_000L),
            t212At("b", 158, l.timeMs + 15 * 3_600_000L + 10 * 60_000)
        ))
        assertTrue(tie.matched.isEmpty())
        assertEquals(setOf("a", "b"), tie.ambiguous.single().candidates.map { it.uid }.toSet())
    }

    @Test fun sameAmountDifferentShopsIsNotGuessed() {
        val lines = T212Csv.parse(export(
            line("2026-10-31 09:00:00+00:00", "1.58", "Winkel A"),
            line("2026-10-31 12:00:00+00:00", "1.58", "Winkel B")
        ))
        val r = T212Csv.match(lines, listOf(
            t212At("n1", 158, local("2026-11-01 01:45")),
            t212At("n2", 158, local("2026-11-01 01:46"))
        ))
        assertTrue(r.matched.isEmpty())
        assertEquals(2, r.ambiguous.size)
    }

    @Test fun sameShopTwiceUsesEachTransactionOnce() {
        val lines = T212Csv.parse(export(
            line("2026-10-30 09:00:00+00:00", "1.58", "Winkel A"),
            line("2026-10-31 09:00:00+00:00", "1.58", "Winkel A")
        ))
        val r = T212Csv.match(lines, listOf(
            t212At("n2", 158, local("2026-11-01 01:45")),
            t212At("n1", 158, local("2026-10-31 01:45"))
        ))
        assertEquals(listOf("n1", "n2"), r.matched.map { it.transaction.uid })
        // Drie transacties voor twee regels: niet raden welke er overblijft.
        val extra = T212Csv.match(lines, listOf(
            t212At("n1", 158, local("2026-10-31 01:45")),
            t212At("n2", 158, local("2026-11-01 01:45")),
            t212At("n3", 158, local("2026-11-01 01:47"))
        ))
        assertTrue(extra.matched.isEmpty())
        assertEquals(2, extra.ambiguous.size)
    }

    @Test fun identicalRowsStaySeparate() {
        val row = line("2026-10-31 09:00:00+00:00", "2.50", "Automaat Test")
        val lines = T212Csv.parse(export(row, row))
        assertEquals(2, lines.size)
        val r = T212Csv.match(lines, listOf(
            t212At("x1", 250, local("2026-11-01 01:45")),
            t212At("x2", 250, local("2026-11-01 01:46"))
        ))
        assertEquals(setOf("x1", "x2"), r.matched.map { it.transaction.uid }.toSet())
    }
}
