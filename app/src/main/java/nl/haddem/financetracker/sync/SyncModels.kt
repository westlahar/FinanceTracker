package nl.haddem.financetracker.sync

import java.io.IOException

/** Recordtypes zoals afgesproken met de Pi (schema 1). */
enum class RecordType(val wire: String) {
    CATEGORY("category"), BUDGET("budget"), TRANSACTION("transaction");

    companion object {
        fun fromWire(value: String): RecordType? = entries.firstOrNull { it.wire == value }
    }
}

/** Alleen de afgesproken velden: de server weigert onbekende velden. */
sealed interface RecordData

data class TransactionData(
    val amount: Long,
    val isIncome: Boolean,
    val categoryUid: String,
    val category: String,
    val note: String,
    val date: Long
) : RecordData

data class CategoryData(val name: String, val isIncome: Boolean, val colorArgb: Int) : RecordData

data class BudgetData(val categoryUid: String, val isIncome: Boolean, val amount: Long) : RecordData

/** Een record zoals de Pi het teruggeeft. Bij een delete kan [data] ontbreken. */
data class RemoteRecord(
    val type: RecordType,
    val uid: String,
    val version: Int,
    val seq: Long,
    val updatedAt: Long,
    val updatedBy: String,
    val deleted: Boolean,
    val data: RecordData?
)

/** De lokale toestand van één record, los van Room. */
data class LocalRecord(
    val type: RecordType,
    val uid: String,
    val version: Int,
    val deleted: Boolean,
    val dirty: Boolean,
    val data: RecordData
)

data class PushRecord(
    val type: RecordType,
    val uid: String,
    val baseVersion: Int,
    val deleted: Boolean,
    /** Wordt bij een delete weggelaten; de server houdt dan de laatste data. */
    val data: RecordData?
)

enum class PushStatus { OK, CONFLICT, INVALID }

data class PushResult(
    val uid: String,
    val status: PushStatus,
    val version: Int?,
    val seq: Long?,
    val server: RemoteRecord?,
    val error: String? = null
)

data class ChangesPage(
    val records: List<RemoteRecord>,
    val serverSeq: Long,
    val more: Boolean,
    val nextSince: Long
)

data class Health(val ok: Boolean, val serverSeq: Long, val schema: Int)

/** HTTP-fout van de Pi (401 = token ongeldig, 400 = fout verzoek, 413 = te groot). */
class SyncHttpException(val code: Int, message: String) : IOException(message)

interface SyncApi {
    suspend fun health(): Health
    suspend fun changes(since: Long, limit: Int = 500): ChangesPage
    suspend fun push(records: List<PushRecord>): List<PushResult>
}

const val SCHEMA_VERSION = 1
const val MAX_RECORDS_PER_POST = 500
/** Ruim onder de 1 MB-grens van de server. */
const val MAX_BODY_BYTES = 900_000
