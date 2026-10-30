package nl.haddem.financetracker.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface RoundUpSettingDao {
    @Query("SELECT * FROM round_up_setting WHERE uid = '$ROUND_UP_SETTING_UID'")
    fun observe(): Flow<RoundUpSetting?>

    @Query("SELECT * FROM round_up_setting WHERE uid = :uid")
    suspend fun getByUid(uid: String): RoundUpSetting?

    @Query("SELECT * FROM round_up_setting WHERE dirty = 1")
    suspend fun getDirty(): List<RoundUpSetting>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(setting: RoundUpSetting)
}

@Dao
interface RuleDao {
    @Query("SELECT * FROM rules WHERE deleted = 0 ORDER BY priority DESC")
    fun getAll(): Flow<List<Rule>>

    @Query("SELECT * FROM rules WHERE uid = :uid")
    suspend fun getByUid(uid: String): Rule?

    @Query("SELECT * FROM rules WHERE dirty = 1")
    suspend fun getDirty(): List<Rule>

    /** Niet-verwijderde regels voor een winkel (getrimd, hoofdletterongevoelig); actieve eerst. */
    @Query(
        "SELECT * FROM rules WHERE deleted = 0 AND merchant IS NOT NULL AND LOWER(TRIM(merchant)) = LOWER(TRIM(:merchant)) " +
            "ORDER BY CASE state WHEN '$RULE_ACTIVE' THEN 0 ELSE 1 END, priority DESC, uid"
    )
    suspend fun getByMerchant(merchant: String): List<Rule>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: Rule)
}
