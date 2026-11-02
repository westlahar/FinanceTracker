package nl.haddem.financetracker.data

import java.math.BigDecimal
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/**
 * Lokale verwerking van een Trading 212-transactie-export (CSV).
 * Het bestand verlaat de telefoon niet; we vullen alleen de winkelnaam (merchant)
 * aan bij T212-transacties die de Pi al heeft aangemaakt.
 */
object T212Csv {

    data class Line(val timeMs: Long, val amountCents: Long, val merchant: String, val rawTime: String)

    data class Match(val line: Line, val transaction: Transaction)
    data class Ambiguous(val line: Line, val candidates: List<Transaction>)

    data class Result(
        val matched: List<Match>,
        val ambiguous: List<Ambiguous>,
        val unmatched: List<Line>
    )

    /** Kaartbetalingen uit de export; afrondingsregels en overige acties worden overgeslagen. */
    fun parse(text: String): List<Line> {
        val rows = text.removePrefix("\uFEFF").lines().filter { it.isNotBlank() }.map { splitCsv(it) }
        if (rows.isEmpty()) return emptyList()
        val header = rows.first().map { it.trim().lowercase() }
        fun col(vararg names: String) = header.indexOfFirst { h -> names.any { h == it || h.startsWith("$it ") } }
        val action = col("action")
        val time = col("time")
        // Nieuwere exports heten "Gross Total" i.p.v. "Total".
        val total = col("total", "gross total")
        val merchant = col("merchant name")
        require(action >= 0 && time >= 0 && total >= 0 && merchant >= 0) {
            "Geen Trading 212-transactie-export (kolommen Action, Time, Total, Merchant name ontbreken)"
        }
        return rows.drop(1).mapNotNull { row ->
            val act = row.getOrNull(action)?.trim()?.lowercase() ?: return@mapNotNull null
            if ("round" in act || act != "card debit") return@mapNotNull null
            val name = row.getOrNull(merchant)?.trim().orEmpty()
            val cents = row.getOrNull(total)?.trim()?.toBigDecimalOrNull()?.abs()
                ?.movePointRight(2)?.setScale(0, java.math.RoundingMode.HALF_UP)?.toLong() ?: return@mapNotNull null
            val rawTime = row.getOrNull(time)?.trim() ?: return@mapNotNull null
            val ms = parseUtc(rawTime) ?: return@mapNotNull null
            if (name.isEmpty() || cents == 0L) null else Line(ms, cents, name, rawTime)
        }
    }

    /** T212 exporteert tijden in UTC ("2026-06-29 01:10:20", soms met "+00:00"). */
    fun parseUtc(value: String): Long? = runCatching {
        val v = value.trim().replace('T', ' ')
        if (v.length > 19 && (v.contains('+') || v.endsWith("Z"))) {
            OffsetDateTime.parse(v.replace(' ', 'T').replace("Z", "+00:00")).toInstant().toEpochMilli()
        } else {
            LocalDateTime.parse(v.take(19), DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                .toInstant(ZoneOffset.UTC).toEpochMilli()
        }
    }.getOrNull()

    /** De Pi geeft T212-transacties de tijd van verwerking (vaak 's nachts, uren tot dagen na de aankoop). */
    const val WINDOW_AFTER_MS: Long = 3 * 24 * 60 * 60_000L
    /** Kleine marge voor klokverschil: een transactie mag iets vóór de aankooptijd liggen. */
    const val WINDOW_BEFORE_MS: Long = 10 * 60_000L
    /** Twee kandidaten waarvan de afstand minder dan dit verschilt, zijn even aannemelijk. */
    const val TIE_MS: Long = 30 * 60_000L

    /**
     * Koppelt CSV-regels (aankoopmoment, UTC) aan T212-uitgaven van de Pi (verwerkingsmoment).
     * Voorwaarden: exact hetzelfde bedrag, een uitgave, en een transactietijd van
     * [WINDOW_BEFORE_MS] vóór tot [WINDOW_AFTER_MS] ná de aankoop. Tijden zijn epoch-milliseconden,
     * dus tijdzones spelen geen rol zolang de CSV-tijd als UTC is gelezen ([parseUtc]).
     *
     * Per bedrag vormen regels en kandidaten groepjes (wie overlapt met wie):
     * - één regel: de dichtstbijzijnde latere transactie, tenzij een tweede bijna even dichtbij ligt;
     * - meerdere regels met dezelfde winkelnaam: op volgorde van tijd koppelen (welke welke is maakt
     *   voor de naam niet uit);
     * - meerdere regels met verschillende winkels: niet gokken, alles naar de gebruiker.
     * Een transactie wordt nooit aan twee regels gekoppeld.
     */
    fun match(lines: List<Line>, transactions: List<Transaction>): Result {
        val t212 = transactions.filter { it.source == SOURCE_T212 && !it.deleted && !it.isIncome }
        fun inWindow(line: Line, t: Transaction) =
            abs(t.amount) == line.amountCents &&
                t.date >= line.timeMs - WINDOW_BEFORE_MS && t.date <= line.timeMs + WINDOW_AFTER_MS
        // Op index, zodat twee identieke CSV-regels (zelfde seconde, bedrag en winkel) los blijven.
        val cands: List<List<Transaction>> = lines.map { line -> t212.filter { inWindow(line, it) } }

        val matched = mutableListOf<Pair<Int, Match>>()
        val ambiguous = mutableListOf<Pair<Int, Ambiguous>>()
        val unmatched = mutableListOf<Int>()
        val seen = BooleanArray(lines.size)

        for (i in lines.indices) {
            if (seen[i]) continue
            if (cands[i].isEmpty()) { seen[i] = true; unmatched += i; continue }
            // Groepje: alle regels en transacties die via gedeelde kandidaten met elkaar verbonden zijn.
            val groupLines = linkedSetOf(i)
            val groupTx = linkedMapOf<String, Transaction>()
            var grew = true
            while (grew) {
                grew = false
                groupLines.toList().forEach { g -> cands[g].forEach { if (groupTx.put(it.uid, it) == null) grew = true } }
                lines.indices.forEach { j ->
                    if (j !in groupLines && cands[j].any { it.uid in groupTx }) { groupLines += j; grew = true }
                }
            }
            groupLines.forEach { seen[it] = true }

            if (groupLines.size == 1) {
                val line = lines[i]
                val byDistance = cands[i].sortedBy { abs(it.date - line.timeMs) }
                val best = byDistance.first()
                val second = byDistance.getOrNull(1)
                if (second == null || abs(second.date - line.timeMs) - abs(best.date - line.timeMs) >= TIE_MS) {
                    matched += i to Match(line, best)
                } else {
                    ambiguous += i to Ambiguous(line, byDistance)
                }
                continue
            }

            val sortedIdx = groupLines.sortedBy { lines[it].timeMs }
            val sortedTx = groupTx.values.sortedBy { it.date }
            val sameMerchant = sortedIdx.map { lines[it].merchant.trim().lowercase() }.distinct().size == 1
            val pairs = if (sameMerchant) chronologicalPairs(sortedIdx.map { lines[it] }, sortedTx, ::inWindow) else null
            if (pairs != null) {
                sortedIdx.zip(pairs).forEach { matched += it }
            } else {
                sortedIdx.forEach { j -> ambiguous += j to Ambiguous(lines[j], cands[j].sortedBy { it.date }) }
            }
        }
        // Volgorde van de CSV aanhouden voor de weergave.
        return Result(
            matched.sortedBy { it.first }.map { it.second },
            ambiguous.sortedBy { it.first }.map { it.second },
            unmatched.sorted().map { lines[it] }
        )
    }

    /**
     * Koppelt de k-de regel aan de vroegste nog vrije transactie in zijn venster (beide op tijd gesorteerd).
     * Lukt dat niet voor elke regel, dan null (niet gokken).
     */
    private fun chronologicalPairs(
        lines: List<Line>, tx: List<Transaction>, inWindow: (Line, Transaction) -> Boolean
    ): List<Match>? {
        if (tx.size != lines.size) return null
        val used = mutableSetOf<String>()
        return lines.map { l ->
            val t = tx.firstOrNull { it.uid !in used && inWindow(l, it) } ?: return null
            used += t.uid
            Match(l, t)
        }
    }

    private fun String.toBigDecimalOrNull(): BigDecimal? = runCatching { BigDecimal(this) }.getOrNull()

    private fun splitCsv(line: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && quoted && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == ',' && !quoted -> { out += sb.toString(); sb.clear() }
                else -> sb.append(c)
            }
            i++
        }
        out += sb.toString()
        return out
    }
}
