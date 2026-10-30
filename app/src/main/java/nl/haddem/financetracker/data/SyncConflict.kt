package nl.haddem.financetracker.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Een wijziging die niet automatisch samengevoegd mag worden.
 * De lokale versie blijft gewoon in zijn eigen tabel staan; hier staat de serverkant.
 */
@Entity(tableName = "sync_conflicts")
data class SyncConflict(
    @PrimaryKey val uid: String,
    /** "transaction", "category" of "budget". */
    val type: String,
    /** "version" (iemand anders wijzigde hetzelfde record) of "name" (dubbele categorienaam). */
    val kind: String,
    /** Serverrecord als JSON (zelfde vorm als in GET /v1/changes), of null als onbekend. */
    val serverJson: String?,
    val createdAt: Long = System.currentTimeMillis()
)
