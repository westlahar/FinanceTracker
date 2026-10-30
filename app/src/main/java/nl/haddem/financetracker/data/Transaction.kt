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
    @ColumnInfo(defaultValue = "") val updatedBy: String = "",
    // ---- schema 2 ----
    /** "manual" of "t212". */
    @ColumnInfo(defaultValue = SOURCE_MANUAL) val source: String = SOURCE_MANUAL,
    /** Id bij de bron (bijv. T212); uniek per bron op de Pi. */
    val externalId: String? = null,
    /** "ok" of "to_categorize". */
    @ColumnInfo(defaultValue = STATUS_OK) val status: String = STATUS_OK,
    val suggestedCategoryUid: String? = null,
    val merchant: String? = null,
    /** Afrondingsbedrag in centen dat naar Sparen gaat (alleen T212). */
    @ColumnInfo(defaultValue = "0") val roundUpAmount: Long = 0
) {
    val needsCategory: Boolean get() = status == STATUS_TO_CATEGORIZE
}

const val SOURCE_MANUAL = "manual"
const val SOURCE_T212 = "t212"
const val STATUS_OK = "ok"
const val STATUS_TO_CATEGORIZE = "to_categorize"
/** Weergavenaam voor transacties zonder categorie. */
const val TO_CATEGORIZE_LABEL = "Te categoriseren"
