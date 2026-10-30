package nl.haddem.financetracker.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "budgets",
    indices = [Index(value = ["categoryUid", "isIncome"])]
)
data class Budget(
    @PrimaryKey val uid: String = newUid(),
    val categoryUid: String,
    /** Lokale weergavenaam van de categorie (wordt niet gesynchroniseerd). */
    val categoryName: String,
    val isIncome: Boolean,
    /** Begroot bedrag in centen. */
    val amount: Long,
    val version: Int = 0,
    val deleted: Boolean = false,
    val dirty: Boolean = true,
    val updatedAt: Long = 0,
    val updatedBy: String = ""
)
