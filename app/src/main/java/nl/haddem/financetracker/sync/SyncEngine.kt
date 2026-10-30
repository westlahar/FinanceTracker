package nl.haddem.financetracker.sync

/** Wat de sync-engine van de lokale opslag nodig heeft. */
interface SyncStore {
    /** Lokale wijzigingen die nog naar de Pi moeten (zonder open conflict). */
    suspend fun pendingChanges(): List<LocalRecord>
    suspend fun find(type: RecordType, uid: String): LocalRecord?
    /** Neem het serverrecord over (alleen aanroepen als dat veilig is). */
    suspend fun applyRemote(record: RemoteRecord)
    /** De Pi heeft [sent] als [newVersion] opgeslagen. */
    suspend fun markPushed(sent: LocalRecord, newVersion: Int)
    suspend fun hasConflict(uid: String): Boolean
    suspend fun saveConflict(type: RecordType, uid: String, kind: ConflictKind, server: RemoteRecord?)
    suspend fun lastSeq(): Long
    suspend fun saveLastSeq(seq: Long)
}

enum class ConflictKind(val wire: String) {
    /** Hetzelfde record is op de Pi én lokaal gewijzigd. */
    VERSION("version"),
    /** Er bestaat op de Pi al een (andere) categorie met dezelfde naam. */
    NAME("name");

    companion object {
        fun fromWire(value: String) = entries.firstOrNull { it.wire == value } ?: VERSION
    }
}

enum class PullDecision { APPLY, SKIP, CONFLICT }

/**
 * Beslist wat er met een binnenkomend serverrecord gebeurt. Nooit stil overschrijven:
 * heeft het lokale record onverstuurde wijzigingen en is de server verder, dan is het een conflict.
 */
fun decidePull(local: LocalRecord?, remote: RemoteRecord, hasConflict: Boolean): PullDecision = when {
    hasConflict -> PullDecision.CONFLICT
    local == null -> if (remote.data == null) PullDecision.SKIP else PullDecision.APPLY
    !local.dirty -> if (remote.version >= local.version) PullDecision.APPLY else PullDecision.SKIP
    remote.version <= local.version -> PullDecision.SKIP // lokale wijziging bouwt hierop voort
    sameContent(local, remote) -> PullDecision.APPLY       // al gelijk, geen echt conflict
    else -> PullDecision.CONFLICT
}

private fun sameContent(local: LocalRecord, remote: RemoteRecord): Boolean =
    local.deleted == remote.deleted && (remote.data == null || remote.data == local.data)

data class SyncReport(
    val pulled: Int = 0,
    val pushed: Int = 0,
    val conflicts: Int = 0,
    val invalid: List<String> = emptyList()
)

class SyncEngine(private val api: SyncApi, private val store: SyncStore) {

    suspend fun sync(): SyncReport {
        val (pulled, pullConflicts) = pull()
        val push = push()
        return push.copy(pulled = pulled, conflicts = pullConflicts + push.conflicts)
    }

    private suspend fun pull(): Pair<Int, Int> {
        var since = store.lastSeq()
        var applied = 0
        var conflicts = 0
        while (true) {
            val page = api.changes(since, MAX_RECORDS_PER_POST)
            for (remote in page.records) {
                val local = store.find(remote.type, remote.uid)
                when (decidePull(local, remote, store.hasConflict(remote.uid))) {
                    PullDecision.APPLY -> { store.applyRemote(remote); applied++ }
                    PullDecision.CONFLICT -> {
                        store.saveConflict(remote.type, remote.uid, ConflictKind.VERSION, remote)
                        conflicts++
                    }
                    PullDecision.SKIP -> Unit
                }
            }
            val next = if (page.more) page.nextSince else maxOf(page.nextSince, page.serverSeq)
            if (next > since) {
                since = next
                store.saveLastSeq(since)
            }
            if (!page.more || page.records.isEmpty()) break
        }
        return applied to conflicts
    }

    private suspend fun push(): SyncReport {
        // Nooit verstuurde records die lokaal al weg zijn, hoeven niet naar de Pi.
        val pending = store.pendingChanges().filterNot { it.version == 0 && it.deleted }
        var pushed = 0
        var conflicts = 0
        val invalid = mutableListOf<String>()
        for (batch in batches(pending)) {
            val sentByUid = batch.associateBy { it.uid }
            val results = api.push(batch.map { it.toPush() })
            for (result in results) {
                val sent = sentByUid[result.uid] ?: continue
                when (result.status) {
                    PushStatus.OK -> {
                        store.markPushed(sent, result.version ?: (sent.version + 1))
                        pushed++
                    }
                    PushStatus.CONFLICT -> {
                        val server = result.server
                        val kind = if (server != null && server.uid != sent.uid) ConflictKind.NAME else ConflictKind.VERSION
                        store.saveConflict(sent.type, sent.uid, kind, server)
                        conflicts++
                    }
                    PushStatus.INVALID -> invalid += "${sent.type.wire} ${sent.uid}: ${result.error ?: "invalid"}"
                }
            }
        }
        return SyncReport(pushed = pushed, conflicts = conflicts, invalid = invalid)
    }

    /** Max 500 records en ruim onder 1 MB per POST. */
    private fun batches(records: List<LocalRecord>): List<List<LocalRecord>> {
        val result = mutableListOf<List<LocalRecord>>()
        fun split(chunk: List<LocalRecord>) {
            val size = SyncJson.encodePush(chunk.map { it.toPush() }).toByteArray().size
            if (size <= MAX_BODY_BYTES || chunk.size == 1) result += chunk
            else {
                split(chunk.subList(0, chunk.size / 2))
                split(chunk.subList(chunk.size / 2, chunk.size))
            }
        }
        records.chunked(MAX_RECORDS_PER_POST).forEach { split(it) }
        return result
    }
}

fun LocalRecord.toPush() = PushRecord(
    type = type,
    uid = uid,
    baseVersion = version,
    deleted = deleted,
    data = if (deleted) null else data
)
