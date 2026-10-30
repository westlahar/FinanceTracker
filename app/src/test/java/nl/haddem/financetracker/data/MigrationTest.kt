package nl.haddem.financetracker.data

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    private val dbName = "migration-test"

    private val context: Context = ApplicationProvider.getApplicationContext()

    /**
     * Maakt een v4-database met precies het door Room geëxporteerde v4-schema.
     * Room voert daarna bij het openen de migratie uit en valideert het v5-schema
     * tegen de entities (gooit een exception bij elk verschil).
     */
    private fun createV4(fill: (SupportSQLiteDatabase) -> Unit) = createAt(4, fill)

    private fun createAt(version: Int, fill: (SupportSQLiteDatabase) -> Unit) {
        context.deleteDatabase(dbName)
        val schema = JSONObject(File("schemas/nl.haddem.financetracker.data.AppDatabase/$version.json").readText())
            .getJSONObject("database")
        val config = SupportSQLiteOpenHelper.Configuration.builder(context).name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    val entities = schema.getJSONArray("entities")
                    for (i in 0 until entities.length()) {
                        val e = entities.getJSONObject(i)
                        val table = e.getString("tableName")
                        db.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", table))
                        val indices = e.optJSONArray("indices") ?: continue
                        for (j in 0 until indices.length()) {
                            db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                        }
                    }
                    val setup = schema.getJSONArray("setupQueries")
                    for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }).build()
        FrameworkSQLiteOpenHelperFactory().create(config).let { helper ->
            fill(helper.writableDatabase)
            helper.close()
        }
    }

    private fun openV5() = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
        .addMigrations(*AppDatabase.ALL_MIGRATIONS)
        .allowMainThreadQueries()
        .build()

    private val uuid = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

    @Test
    fun migrate4To5KeepsDataAndAddsSyncFields() {
        createV4 { db ->
            db.execSQL("INSERT INTO categories (id, name, isIncome, colorArgb) VALUES (1, 'Boodschappen', 0, 11), (2, 'Salaris', 1, 22), (3, 'Overig', 0, 33)")
            db.execSQL("INSERT INTO transactions (id, amount, isIncome, category, note, date) VALUES (1, 1250, 0, 'Boodschappen', 'AH', 100), (2, 300000, 1, 'Salaris', '', 200), (3, 999, 0, 'Weggegooid', '', 300)")
            db.execSQL("INSERT INTO budgets (categoryName, isIncome, amount) VALUES ('Boodschappen', 0, 40000), ('Salaris', 1, 300000)")
        }

        val db = openV5()
        runBlocking {
            val categories = db.categoryDao().getActive()
            // Categorie die alleen in een transactie voorkwam is aangemaakt.
            assertEquals(setOf("Boodschappen", "Salaris", "Overig", "Weggegooid"), categories.map { it.name }.toSet())
            assertTrue(categories.all { uuid.matches(it.uid) && it.dirty && it.version == 0 && !it.deleted })
            assertEquals(11, categories.first { it.name == "Boodschappen" }.colorArgb)
            val byName = categories.associateBy { it.name }

            val transactions = db.transactionDao().getAll().first()
            assertEquals(3, transactions.size)
            assertEquals(3, transactions.map { it.uid }.toSet().size)
            transactions.forEach {
                assertTrue(uuid.matches(it.uid))
                assertEquals(byName.getValue(it.category).uid, it.categoryUid)
                assertTrue(it.dirty)
            }
            assertEquals(1250L, transactions.first { it.id == 1L }.amount)

            val budgets = db.budgetDao().getAll().first()
            assertEquals(2, budgets.size)
            assertEquals(byName.getValue("Boodschappen").uid, budgets.first { !it.isIncome }.categoryUid)
            assertEquals(40000L, budgets.first { !it.isIncome }.amount)
            assertTrue(budgets.all { uuid.matches(it.uid) && it.dirty })
        }
        db.close()
    }

    @Test
    fun emptyV4DatabaseMigratesAndValidates() {
        createV4 { }
        val db = openV5()
        runBlocking { assertEquals(0, db.categoryDao().countAll()) }
        db.close()
    }

    @Test
    fun migrate5To6DefaultsExistingRowsToManualOk() {
        createAt(5) { db ->
            db.execSQL("INSERT INTO categories (id, name, isIncome, colorArgb, uid, version, deleted, dirty, updatedAt, updatedBy) VALUES (1, 'Boodschappen', 0, 11, 'c1', 3, 0, 0, 5, 'app')")
            db.execSQL("INSERT INTO transactions (id, amount, isIncome, category, note, date, categoryUid, uid, version, deleted, dirty, updatedAt, updatedBy) VALUES (1, 1250, 0, 'Boodschappen', 'AH', 100, 'c1', 't1', 2, 0, 0, 5, 'app')")
        }
        val db = openV5() // opent met alle migraties t/m de huidige versie
        runBlocking {
            val t = db.transactionDao().getByUid("t1")!!
            assertEquals("manual", t.source)
            assertEquals("ok", t.status)
            assertEquals(0L, t.roundUpAmount)
            assertNull(t.externalId); assertNull(t.merchant); assertNull(t.suggestedCategoryUid)
            // Sync-staat blijft behouden: geen onnodige herverzending.
            assertEquals(2, t.version)
            assertFalse(t.dirty)
            assertNull(db.roundUpSettingDao().getByUid(ROUND_UP_SETTING_UID))
            assertTrue(db.ruleDao().getAll().first().isEmpty())
        }
        db.close()
    }
}
