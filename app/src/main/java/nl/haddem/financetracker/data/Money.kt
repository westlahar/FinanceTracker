package nl.haddem.financetracker.data

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

private val nlCurrency: NumberFormat =
    NumberFormat.getCurrencyInstance(Locale.forLanguageTag("nl-NL"))

/** Format centen als Nederlands eurobedrag. */
fun formatCents(cents: Long): String =
    nlCurrency.format(BigDecimal.valueOf(cents, 2))

/**
 * Parse gebruikersinvoer ("12,50" / "12.50") naar centen.
 * Leeg of ongeldig → null.
 */
fun parseEurosToCents(text: String): Long? {
    val normalized = text.trim().replace(",", ".")
    if (normalized.isEmpty()) return null
    return try {
        BigDecimal(normalized)
            .setScale(2, RoundingMode.HALF_UP)
            .movePointRight(2)
            .longValueExact()
    } catch (_: Exception) {
        null
    }
}

/** Afronden naar hele euro omhoog; restant in centen (0 als al rond). */
fun roundUpRemainderCents(amountCents: Long): Long {
    if (amountCents <= 0L) return 0L
    val rounded = ((amountCents + 99) / 100) * 100
    return rounded - amountCents
}
