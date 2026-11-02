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

    /**
     * Koppelt regels aan T212-transacties op bedrag + tijd (binnen [toleranceMs]).
     * Alleen een unieke één-op-één koppeling telt; al het andere gaat naar de gebruiker.
     */
    fun match(lines: List<Line>, transactions: List<Transaction>, toleranceMs: Long = 5 * 60_000L): Result {
        val t212 = transactions.filter { it.source == SOURCE_T212 && !it.deleted }
        val candidatesPerLine = lines.associateWith { line ->
            t212.filter { abs(it.amount) == line.amountCents && abs(it.date - line.timeMs) <= toleranceMs }
        }
        // Hoe vaak wordt een transactie door een regel genoemd?
        val claims = candidatesPerLine.values.flatten().groupingBy { it.uid }.eachCount()
        val matched = mutableListOf<Match>()
        val ambiguous = mutableListOf<Ambiguous>()
        val unmatched = mutableListOf<Line>()
        candidatesPerLine.forEach { (line, candidates) ->
            when {
                candidates.isEmpty() -> unmatched += line
                candidates.size == 1 && claims[candidates[0].uid] == 1 -> matched += Match(line, candidates[0])
                else -> ambiguous += Ambiguous(line, candidates)
            }
        }
        return Result(matched, ambiguous, unmatched)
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
