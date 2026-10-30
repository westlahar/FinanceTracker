package nl.haddem.financetracker.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE deleted = 0 ORDER BY name ASC")
    fun getAll(): Flow<List<Category>>

    @Query("SELECT * FROM categories WHERE deleted = 0 ORDER BY name ASC")
    suspend fun getActive(): List<Category>

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun countAll(): Int

    @Query("SELECT * FROM categories WHERE uid = :uid")
    suspend fun getByUid(uid: String): Category?

    @Query(
        """
        SELECT * FROM categories
        WHERE deleted = 0 AND isIncome = :isIncome AND lower(trim(name)) = lower(trim(:name))
        LIMIT 1
        """
    )
    suspend fun findActive(name: String, isIncome: Boolean): Category?

    @Query("SELECT * FROM categories WHERE dirty = 1")
    suspend fun getDirty(): List<Category>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(category: Category)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(categories: List<Category>)
}
