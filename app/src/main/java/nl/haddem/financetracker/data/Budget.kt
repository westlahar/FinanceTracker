package nl.haddem.financetracker.data

import androidx.room.Entity

@Entity(
    tableName = "budgets",
    primaryKeys = ["categoryName", "isIncome"]
)
data class Budget(
    val categoryName: String,
    val isIncome: Boolean,
    /** Begroot bedrag in centen. */
    val amount: Long
)
