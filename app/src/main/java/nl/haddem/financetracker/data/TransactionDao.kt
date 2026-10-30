package nl.haddem.financetracker.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY date DESC")
    fun getAll(): Flow<List<Transaction>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(transaction: Transaction)

    @Delete
    suspend fun delete(transaction: Transaction)

    @Query(
        """
        UPDATE transactions
        SET category = :newName
        WHERE category = :oldName AND isIncome = :isIncome
        """
    )
    suspend fun reassignCategory(oldName: String, isIncome: Boolean, newName: String)
}
