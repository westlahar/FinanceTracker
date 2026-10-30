package nl.haddem.financetracker.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budgets")
    fun getAll(): Flow<List<Budget>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(budget: Budget)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(budgets: List<Budget>)

    @Query("DELETE FROM budgets WHERE categoryName = :name AND isIncome = :isIncome")
    suspend fun delete(name: String, isIncome: Boolean)
}