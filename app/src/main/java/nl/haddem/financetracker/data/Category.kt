package nl.haddem.financetracker.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "categories",
    indices = [Index(value = ["name", "isIncome"], unique = true)]
)
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val isIncome: Boolean,
    /** ARGB-kleur voor UI en pie chart. */
    val colorArgb: Int = 0xFF78909C.toInt()
)
