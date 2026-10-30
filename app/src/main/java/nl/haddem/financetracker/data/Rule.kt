package nl.haddem.financetracker.data

import androidx.room.Entity
import androidx.room.PrimaryKey

const val RULE_PROPOSED = "proposed"
const val RULE_ACTIVE = "active"
const val RULE_REJECTED = "rejected"

/** Categoriseringsregel (record type "rule"). Tijden in Europe/Amsterdam, "HH:MM". */
@Entity(tableName = "rules")
data class Rule(
    @PrimaryKey val uid: String = newUid(),
    val categoryUid: String,
    val isIncome: Boolean = false,
    val minAmount: Long? = null,
    val maxAmount: Long? = null,
    val timeFrom: String? = null,
    val timeTo: String? = null,
    /** ISO-weekdagen 1 (ma) t/m 7 (zo), komma-gescheiden; leeg = elke dag. */
    val weekdays: String = "",
    val merchant: String? = null,
    val priority: Int = 0,
    val state: String = RULE_PROPOSED,
    val version: Int = 0,
    val deleted: Boolean = false,
    val dirty: Boolean = true,
    val updatedAt: Long = 0,
    val updatedBy: String = ""
) {
    val weekdayList: List<Int> get() = weekdays.split(',').mapNotNull { it.trim().toIntOrNull() }
}
