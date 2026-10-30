package nl.haddem.financetracker.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "transactions")
data class Transaction(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Bedrag in centen (bijv. €12,50 → 1250). */
    val amount: Long,
    val isIncome: Boolean,
    val category: String,
    val note: String = "",
    val date: Long = System.currentTimeMillis()
)
