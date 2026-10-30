package nl.haddem.financetracker.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budgets WHERE deleted = 0")
    fun getAll(): Flow<List<Budget>>

    @Query("SELECT * FROM budgets WHERE uid = :uid")
    suspend fun getByUid(uid: String): Budget?

    @Query("SELECT * FROM budgets WHERE deleted = 0 AND categoryUid = :categoryUid AND isIncome = :isIncome LIMIT 1")
    suspend fun getActiveFor(categoryUid: String, isIncome: Boolean): Budget?

    @Query("SELECT * FROM budgets WHERE deleted = 0 AND categoryUid = :categoryUid")
    suspend fun getActiveForCategory(categoryUid: String): List<Budget>

    @Query("SELECT * FROM budgets WHERE dirty = 1")
    suspend fun getDirty(): List<Budget>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(budget: Budget)

    @Query("UPDATE budgets SET categoryName = :name WHERE categoryUid = :categoryUid")
    suspend fun refreshCategoryName(categoryUid: String, name: String)
}
