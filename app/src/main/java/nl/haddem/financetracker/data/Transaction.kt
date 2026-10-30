package nl.haddem.financetracker.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "transactions",
    indices = [Index(value = ["uid"], unique = true), Index(value = ["categoryUid"])]
)
data class Transaction(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Bedrag in centen (bijv. €12,50 → 1250). */
    val amount: Long,
    val isIncome: Boolean,
    /** Weergavenaam van de categorie; de koppeling loopt via [categoryUid]. */
    val category: String,
    val note: String = "",
    val date: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "") val categoryUid: String = "",
    @ColumnInfo(defaultValue = "") val uid: String = newUid(),
    @ColumnInfo(defaultValue = "0") val version: Int = 0,
    @ColumnInfo(defaultValue = "0") val deleted: Boolean = false,
    /** True zolang de Pi deze wijziging nog niet heeft. */
    @ColumnInfo(defaultValue = "1") val dirty: Boolean = true,
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
    @ColumnInfo(defaultValue = "") val updatedBy: String = ""
)
