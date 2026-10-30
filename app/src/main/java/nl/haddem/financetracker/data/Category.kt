package nl.haddem.financetracker.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/** Sync-id: altijd een UUID in kleine letters (eis van de Pi-server). */
fun newUid(): String = UUID.randomUUID().toString().lowercase()

@Entity(
    tableName = "categories",
    // Geen unieke index op naam meer: verwijderde categorieën blijven als tombstone
    // bestaan en een dubbele naam van de Pi moet als conflict zichtbaar worden.
    indices = [Index(value = ["uid"], unique = true), Index(value = ["name", "isIncome"])]
)
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val isIncome: Boolean,
    /** ARGB-kleur voor UI en pie chart. */
    val colorArgb: Int = 0xFF78909C.toInt(),
    @ColumnInfo(defaultValue = "") val uid: String = newUid(),
    @ColumnInfo(defaultValue = "0") val version: Int = 0,
    @ColumnInfo(defaultValue = "0") val deleted: Boolean = false,
    @ColumnInfo(defaultValue = "1") val dirty: Boolean = true,
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
    @ColumnInfo(defaultValue = "") val updatedBy: String = ""
)
