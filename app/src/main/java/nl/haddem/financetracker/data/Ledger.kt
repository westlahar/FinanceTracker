package nl.haddem.financetracker.data

import kotlin.math.abs

/** Naam van de spaarcategorie zoals Dashboard en Sparen die herkennen. */
const val SAVINGS_CATEGORY_NAME = "Sparen & Beleggen"

/**
 * Vaste uitgavencategorie voor interne overboekingen (bijv. Rabo -> T212-betaalkaart).
 * Telt in GEEN enkel totaal mee, anders tellen de T212-uitgaven dubbel.
 * Blijft wel zichtbaar in de transactielijst (die gebruikt [expandForTotals] niet).
 */
const val INTERNAL_TRANSFER_CATEGORY_NAME = "Eigen rekening"

fun isInternalTransferName(name: String): Boolean =
    name.trim().equals(INTERNAL_TRANSFER_CATEGORY_NAME, ignoreCase = true)

fun isSavingsName(name: String): Boolean = name.trim().equals(SAVINGS_CATEGORY_NAME, ignoreCase = true)

/** Categorieën die beide kanten op kiesbaar zijn: Eigen rekening en Sparen (inkomend = opname van spaargeld). */
fun isBothWaysName(name: String): Boolean = isInternalTransferName(name) || isSavingsName(name)

/**
 * Categorieën die je voor een transactie of regel met deze richting kunt kiezen:
 * dezelfde richting, plus altijd [INTERNAL_TRANSFER_CATEGORY_NAME] en [SAVINGS_CATEGORY_NAME]
 * (ook voor inkomend geld), zonder dubbelen.
 */
fun selectableCategories(categories: List<Category>, isIncome: Boolean): List<Category> =
    categories
        .filter { !it.deleted && (it.isIncome == isIncome || isBothWaysName(it.name)) }
        .sortedBy { isBothWaysName(it.name) && it.isIncome != isIncome }
        .distinctBy { if (isBothWaysName(it.name)) it.name.trim().lowercase() else it.uid }
        .sortedBy { it.name }

/** Interne overboeking: op naam, of op uid als de categorie-rij bekend is. */
fun isInternalTransfer(t: Transaction, internalCategory: Category? = null): Boolean =
    isInternalTransferName(t.category) ||
        (internalCategory != null && t.categoryUid.isNotEmpty() && t.categoryUid == internalCategory.uid)

/**
 * Eén plek waar transacties worden omgezet naar "boekingen" voor alle totalen
 * (saldo, categorieën, begrotingsboog, taart, Sparen).
 *
 * - Een T212-transactie met roundUpAmount telt precies zoals de oude losse
 *   afrondingstransactie: een extra uitgave in de spaarcategorie op dezelfde datum.
 * - T212-bedragen tellen altijd als uitgave.
 * - Transacties zonder categorie tellen als uitgave onder "Te categoriseren".
 * - Transacties in [INTERNAL_TRANSFER_CATEGORY_NAME] vallen er helemaal uit (ook hun afronding).
 *
 * Virtuele afrondingsregels hebben id = -id van de bron-transactie.
 */
fun expandForTotals(
    transactions: List<Transaction>,
    savingsCategory: Category?,
    internalCategory: Category? = null
): List<Transaction> {
    val savingsName = savingsCategory?.name ?: SAVINGS_CATEGORY_NAME
    return buildList {
        transactions.forEach { t ->
            if (t.deleted || isInternalTransfer(t, internalCategory)) return@forEach
            val base = when {
                t.source == SOURCE_T212 -> t.copy(amount = abs(t.amount), isIncome = false)
                else -> t
            }
            add(if (base.needsCategory || base.category.isBlank()) base.copy(category = TO_CATEGORIZE_LABEL) else base)
            if (t.roundUpAmount > 0L) {
                add(
                    Transaction(
                        id = -t.id,
                        uid = t.uid + "#roundup",
                        amount = t.roundUpAmount,
                        isIncome = false,
                        category = savingsName,
                        categoryUid = savingsCategory?.uid ?: "",
                        note = "Round-up van ${t.merchant ?: t.category}",
                        date = t.date,
                        dirty = false
                    )
                )
            }
        }
    }
}

/** Tekst voor op de transactieregel, bijv. "+€ 0,55 naar Sparen". */
fun roundUpLabel(t: Transaction): String? =
    if (t.roundUpAmount > 0L) "+${formatCents(t.roundUpAmount)} naar Sparen" else null

// ---- Aggregaties op (uitgeklapte) boekingen; gebruikt door Dashboard en Sparen ----

fun totalIncome(entries: List<Transaction>): Long = entries.filter { it.isIncome }.sumOf { it.amount }
fun totalExpense(entries: List<Transaction>): Long = entries.filter { !it.isIncome }.sumOf { it.amount }
fun balanceOf(entries: List<Transaction>): Long = totalIncome(entries) - totalExpense(entries)

fun expensesByCategory(entries: List<Transaction>): Map<String, Long> =
    entries.filter { !it.isIncome }.groupBy { it.category }.mapValues { (_, l) -> l.sumOf { it.amount } }

fun savingsEntries(entries: List<Transaction>, savingsName: String = SAVINGS_CATEGORY_NAME): List<Transaction> =
    entries.filter { it.category == savingsName }

// ---- Spaarsaldo: inleg (uitgave in Sparen) min opname (inkomend geld in Sparen) ----

/** Bijdrage aan het spaarsaldo: inleg telt op, opname (inkomend) telt af. */
fun savingsDelta(t: Transaction): Long = if (t.isIncome) -abs(t.amount) else abs(t.amount)

/** Netto spaarsaldo van spaarboekingen (zie [savingsEntries]). */
fun netSavings(savings: List<Transaction>): Long = savings.sumOf(::savingsDelta)
fun savingsDeposited(savings: List<Transaction>): Long = savings.filter { !it.isIncome }.sumOf { abs(it.amount) }
fun savingsWithdrawn(savings: List<Transaction>): Long = savings.filter { it.isIncome }.sumOf { abs(it.amount) }

const val ROUND_UP_POT = "Round-ups"
const val OTHER_SAVINGS_POT = "Overig sparen"

data class SavingsPot(val name: String, val deposited: Long, val withdrawn: Long) {
    val net: Long get() = deposited - withdrawn
}

/**
 * Spaarpotten, grootste netto eerst. Inleg hoort bij de pot van de winkelnaam (bijv. "Huis").
 * De naam bij een opname is niet betrouwbaar (kan ook de rekeninghouder zijn), dus een opname
 * hoort alleen bij een pot als die naam al als inleg-pot bestaat; anders "Overig sparen".
 */
fun savingsPots(savings: List<Transaction>): List<SavingsPot> {
    fun key(name: String) = name.trim().lowercase()
    val depositPots = savings.filter { !it.isIncome && !it.uid.endsWith("#roundup") }
        .mapNotNull { it.merchant?.trim()?.takeIf(String::isNotEmpty) }
        .associateBy(::key)
    fun potOf(t: Transaction): String = when {
        t.uid.endsWith("#roundup") -> ROUND_UP_POT
        else -> t.merchant?.let { depositPots[key(it)] } ?: OTHER_SAVINGS_POT
    }
    return savings.groupBy(::potOf)
        .map { (name, list) -> SavingsPot(name, savingsDeposited(list), savingsWithdrawn(list)) }
        .sortedWith(compareByDescending<SavingsPot> { it.net }.thenBy { it.name })
}
