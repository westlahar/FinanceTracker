package nl.haddem.financetracker.sync

/** In-memory Pi-server volgens het afgesproken protocol (schema 1 en 2). */
class FakeSyncServer(private val tokenName: String = "app", var schema: Int = SCHEMA_VERSION) : SyncApi {
    data class Stored(val record: RemoteRecord)

    val records = linkedMapOf<String, RemoteRecord>()
    var seq = 0L
    var pageSize = 500
    val pushes = mutableListOf<List<PushRecord>>()
    /** Hook om "tijdens het versturen" iets te doen. */
    var beforePushReturns: suspend () -> Unit = {}

    override suspend fun health() = Health(true, seq, schema)
    val pushSchemas = mutableListOf<Int>()

    override suspend fun changes(since: Long, limit: Int): ChangesPage {
        val all = records.values.filter { it.seq > since }.sortedBy { it.seq }
        val page = all.take(minOf(limit, pageSize))
        val more = all.size > page.size
        return ChangesPage(page, seq, more, page.lastOrNull()?.seq ?: since)
    }

    override suspend fun push(records: List<PushRecord>, schema: Int): List<PushResult> {
        pushes += records
        pushSchemas += schema
        val results = records.map { accept(it, tokenName) }
        beforePushReturns()
        return results
    }

    /** Schrijven namens een andere client (bijv. een bot). */
    fun write(type: RecordType, uid: String, data: RecordData?, deleted: Boolean = false, by: String = "bot") {
        val current = records[uid]
        accept(PushRecord(type, uid, current?.version ?: 0, deleted, data), by)
    }

    private fun accept(p: PushRecord, by: String): PushResult {
        val current = records[p.uid]
        val data = p.data ?: current?.data
        if (current != null && p.baseVersion == current.version - 1 && current.deleted == p.deleted && current.data == data) {
            return PushResult(p.uid, PushStatus.OK, current.version, current.seq, null) // idempotente retry
        }
        if ((current?.version ?: 0) != p.baseVersion) {
            return PushResult(p.uid, PushStatus.CONFLICT, current?.version, null, current)
        }
        if (p.type == RecordType.TRANSACTION && data is TransactionData && data.externalId != null) {
            // externalId blijft bezet, ook na verwijderen.
            val taken = records.values.firstOrNull {
                it.uid != p.uid && it.type == RecordType.TRANSACTION &&
                    (it.data as? TransactionData)?.let { d -> d.source == data.source && d.externalId == data.externalId } == true
            }
            if (taken != null) return PushResult(p.uid, PushStatus.INVALID, null, null, null, error = "duplicate_external_id", existingUid = taken.uid)
        }
        if (p.type == RecordType.TRANSACTION && data is TransactionData && data.categoryUid.isEmpty() && data.status != "to_categorize") {
            return PushResult(p.uid, PushStatus.INVALID, null, null, null, error = "missing_field:categoryUid")
        }
        if (p.type == RecordType.CATEGORY && !p.deleted && data is CategoryData) {
            val clash = records.values.firstOrNull {
                it.uid != p.uid && it.type == RecordType.CATEGORY && !it.deleted &&
                    (it.data as CategoryData).isIncome == data.isIncome &&
                    it.data.name.trim().equals(data.name.trim(), ignoreCase = true)
            }
            if (clash != null) return PushResult(p.uid, PushStatus.CONFLICT, null, null, clash, "duplicate_name")
        }
        val stored = RemoteRecord(p.type, p.uid, p.baseVersion + 1, ++seq, 1000L + seq, by, p.deleted, data)
        records[p.uid] = stored
        return PushResult(p.uid, PushStatus.OK, stored.version, stored.seq, null)
    }
}
