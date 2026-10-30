package nl.haddem.financetracker.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncConflictDao {
    @Query("SELECT * FROM sync_conflicts ORDER BY createdAt ASC")
    fun getAll(): Flow<List<SyncConflict>>

    @Query("SELECT * FROM sync_conflicts WHERE uid = :uid")
    suspend fun get(uid: String): SyncConflict?

    @Query("SELECT uid FROM sync_conflicts")
    suspend fun uids(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(conflict: SyncConflict)

    @Query("DELETE FROM sync_conflicts WHERE uid = :uid")
    suspend fun delete(uid: String)
}
