package nl.haddem.financetracker.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions WHERE deleted = 0 ORDER BY date DESC")
    fun getAll(): Flow<List<Transaction>>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getById(id: Long): Transaction?

    @Query("SELECT * FROM transactions WHERE uid = :uid")
    suspend fun getByUid(uid: String): Transaction?

    @Query("SELECT * FROM transactions WHERE dirty = 1")
    suspend fun getDirty(): List<Transaction>

    /** Aantal lokale wijzigingen (alle gesynchroniseerde tabellen) dat nog naar de Pi moet. Alleen lezen. */
    @Query(
        """
        SELECT (SELECT COUNT(*) FROM transactions WHERE dirty = 1)
             + (SELECT COUNT(*) FROM categories WHERE dirty = 1)
             + (SELECT COUNT(*) FROM budgets WHERE dirty = 1)
             + (SELECT COUNT(*) FROM rules WHERE dirty = 1)
             + (SELECT COUNT(*) FROM round_up_setting WHERE dirty = 1)
        """
    )
    fun observePendingCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(transaction: Transaction)

    @Query(
        """
        UPDATE transactions
        SET categoryUid = :newUid, category = :newName, dirty = 1
        WHERE categoryUid = :oldUid AND deleted = 0
        """
    )
    suspend fun reassignCategory(oldUid: String, newUid: String, newName: String)

    /** Alleen de lokale weergavenaam bijwerken (na hernoemen op de Pi). */
    @Query("UPDATE transactions SET category = :name WHERE categoryUid = :categoryUid")
    suspend fun refreshCategoryName(categoryUid: String, name: String)

    @Query("SELECT * FROM transactions WHERE deleted = 0 AND status = 'to_categorize' ORDER BY date DESC")
    fun getToCategorize(): Flow<List<Transaction>>

    @Query("SELECT * FROM transactions WHERE deleted = 0 AND source = 't212'")
    suspend fun getT212(): List<Transaction>

    @Query("SELECT * FROM transactions WHERE uid IN (:uids)")
    suspend fun getByUids(uids: List<String>): List<Transaction>

    @Query("DELETE FROM transactions WHERE uid = :uid")
    suspend fun hardDelete(uid: String)
}
