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

/**
 * Afronden omhoog op [step] centen; restant in centen (0 als al rond).
 * Zelfde formule als de Pi: (step - |amount| % step) % step.
 */
fun roundUpRemainderCents(amountCents: Long, step: Long = 100L): Long {
    if (amountCents == 0L || step <= 0L) return 0L
    return (step - kotlin.math.abs(amountCents) % step) % step
}
