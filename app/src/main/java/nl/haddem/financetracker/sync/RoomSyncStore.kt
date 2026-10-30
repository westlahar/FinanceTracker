package nl.haddem.financetracker.sync

import androidx.room.withTransaction
import nl.haddem.financetracker.data.AppDatabase
import nl.haddem.financetracker.data.Budget
import nl.haddem.financetracker.data.Category
import nl.haddem.financetracker.data.SyncConflict
import nl.haddem.financetracker.data.Transaction

/** Interface tussen de sync-engine en Room. De lokale database blijft de bron van waarheid. */
class RoomSyncStore(
    private val db: AppDatabase,
    private val readSeq: () -> Long,
    private val writeSeq: (Long) -> Unit
) : SyncStore {

    private val transactions = db.transactionDao()
    private val categories = db.categoryDao()
    private val budgets = db.budgetDao()
    private val conflicts = db.syncConflictDao()

    override suspend fun pendingChanges(): List<LocalRecord> {
        val blocked = conflicts.uids().toSet()
        return (categories.getDirty().map { it.toLocal() } +
            budgets.getDirty().map { it.toLocal() } +
            transactions.getDirty().map { it.toLocal() })
            .filterNot { it.uid in blocked }
    }

    override suspend fun find(type: RecordType, uid: String): LocalRecord? = when (type) {
        RecordType.CATEGORY -> categories.getByUid(uid)?.toLocal()
        RecordType.BUDGET -> budgets.getByUid(uid)?.toLocal()
        RecordType.TRANSACTION -> transactions.getByUid(uid)?.toLocal()
    }

    override suspend fun applyRemote(record: RemoteRecord) = db.withTransaction {
        when (record.type) {
            RecordType.CATEGORY -> {
                val existing = categories.getByUid(record.uid)
                val data = record.data as? CategoryData
                val base = existing ?: data?.let { Category(name = it.name, isIncome = it.isIncome, uid = record.uid) }
                    ?: return@withTransaction
                val updated = base.copy(
                    name = data?.name ?: base.name,
                    isIncome = data?.isIncome ?: base.isIncome,
                    colorArgb = data?.colorArgb ?: base.colorArgb,
                    version = record.version, deleted = record.deleted, dirty = false,
                    updatedAt = record.updatedAt, updatedBy = record.updatedBy
                )
                categories.upsert(updated)
                if (existing != null && existing.name != updated.name) {
                    transactions.refreshCategoryName(updated.uid, updated.name)
                    budgets.refreshCategoryName(updated.uid, updated.name)
                }
            }
            RecordType.BUDGET -> {
                val existing = budgets.getByUid(record.uid)
                val data = record.data as? BudgetData
                val base = existing ?: data?.let {
                    Budget(uid = record.uid, categoryUid = it.categoryUid, categoryName = "", isIncome = it.isIncome, amount = it.amount)
                } ?: return@withTransaction
                val categoryUid = data?.categoryUid ?: base.categoryUid
                budgets.upsert(
                    base.copy(
                        categoryUid = categoryUid,
                        categoryName = categories.getByUid(categoryUid)?.name ?: base.categoryName,
                        isIncome = data?.isIncome ?: base.isIncome,
                        amount = data?.amount ?: base.amount,
                        version = record.version, deleted = record.deleted, dirty = false,
                        updatedAt = record.updatedAt, updatedBy = record.updatedBy
                    )
                )
            }
            RecordType.TRANSACTION -> {
                val existing = transactions.getByUid(record.uid)
                val data = record.data as? TransactionData
                val base = existing ?: data?.let {
                    Transaction(uid = record.uid, amount = it.amount, isIncome = it.isIncome, category = it.category)
                } ?: return@withTransaction
                val categoryUid = data?.categoryUid ?: base.categoryUid
                val categoryName = data?.category?.takeIf { it.isNotBlank() }
                    ?: categories.getByUid(categoryUid)?.name ?: base.category
                transactions.insert(
                    base.copy(
                        amount = data?.amount ?: base.amount,
                        isIncome = data?.isIncome ?: base.isIncome,
                        categoryUid = categoryUid,
                        category = categoryName,
                        note = data?.note ?: base.note,
                        date = data?.date ?: base.date,
                        version = record.version, deleted = record.deleted, dirty = false,
                        updatedAt = record.updatedAt, updatedBy = record.updatedBy
                    )
                )
            }
        }
    }

    override suspend fun markPushed(sent: LocalRecord, newVersion: Int) = db.withTransaction {
        val current = find(sent.type, sent.uid) ?: return@withTransaction
        // Is het record tijdens het versturen opnieuw gewijzigd, dan blijft het dirty.
        val dirty = current.data != sent.data || current.deleted != sent.deleted
        setVersion(sent.type, sent.uid, newVersion, dirty)
    }

    private suspend fun setVersion(type: RecordType, uid: String, version: Int, dirty: Boolean) {
        when (type) {
            RecordType.CATEGORY -> categories.getByUid(uid)?.let { categories.upsert(it.copy(version = version, dirty = dirty)) }
            RecordType.BUDGET -> budgets.getByUid(uid)?.let { budgets.upsert(it.copy(version = version, dirty = dirty)) }
            RecordType.TRANSACTION -> transactions.getByUid(uid)?.let { transactions.insert(it.copy(version = version, dirty = dirty)) }
        }
    }

    override suspend fun hasConflict(uid: String): Boolean = conflicts.get(uid) != null

    override suspend fun saveConflict(type: RecordType, uid: String, kind: ConflictKind, server: RemoteRecord?) {
        conflicts.upsert(
            SyncConflict(uid = uid, type = type.wire, kind = kind.wire, serverJson = server?.let { SyncJson.encodeRemote(it) })
        )
    }

    override suspend fun lastSeq(): Long = readSeq()
    override suspend fun saveLastSeq(seq: Long) = writeSeq(seq)

    // ---- Conflict oplossen (altijd een keuze van de gebruiker) ----

    /** Lokale versie houden: bij de volgende sync wordt die over de serverversie heen gezet. */
    suspend fun keepLocal(conflict: SyncConflict) = db.withTransaction {
        val type = RecordType.fromWire(conflict.type) ?: return@withTransaction
        val server = conflict.serverJson?.let { SyncJson.decodeRemote(it) }
        if (ConflictKind.fromWire(conflict.kind) == ConflictKind.NAME && type == RecordType.CATEGORY) {
            // Zelfde naam bestaat al op de Pi: lokale categorie krijgt een vrije naam.
            val local = categories.getByUid(conflict.uid)
            if (local != null) {
                val taken = setOfNotNull((server?.data as? CategoryData)?.name?.lowercase())
                val newName = freeName(local.name, local.isIncome, local.uid, taken)
                categories.upsert(local.copy(name = newName, dirty = true))
                transactions.refreshCategoryName(local.uid, newName)
                budgets.refreshCategoryName(local.uid, newName)
            }
        } else if (server != null) {
            find(type, conflict.uid)?.let { setVersion(type, conflict.uid, server.version, dirty = true) }
        }
        conflicts.delete(conflict.uid)
    }

    /** Versie van de Pi gebruiken: lokale wijziging vervalt. */
    suspend fun useServer(conflict: SyncConflict) = db.withTransaction {
        val type = RecordType.fromWire(conflict.type) ?: return@withTransaction
        val server = conflict.serverJson?.let { SyncJson.decodeRemote(it) }
        if (server == null) {
            conflicts.delete(conflict.uid)
            return@withTransaction
        }
        if (ConflictKind.fromWire(conflict.kind) == ConflictKind.NAME && type == RecordType.CATEGORY) {
            // De categorie van de Pi gebruiken; lokale transacties en budgetten verhuizen erheen.
            applyRemote(server)
            val target = categories.getByUid(server.uid)
            val local = categories.getByUid(conflict.uid)
            if (target != null && local != null) {
                transactions.reassignCategory(local.uid, target.uid, target.name)
                budgets.getActiveForCategory(local.uid).forEach { b ->
                    val clash = budgets.getActiveFor(target.uid, b.isIncome)
                    budgets.upsert(
                        if (clash != null) b.copy(deleted = true, dirty = true)
                        else b.copy(categoryUid = target.uid, categoryName = target.name, dirty = true)
                    )
                }
                categories.upsert(local.copy(deleted = true, dirty = true))
            }
        } else {
            applyRemote(server)
        }
        conflicts.delete(conflict.uid)
    }

    private suspend fun freeName(name: String, isIncome: Boolean, selfUid: String, taken: Set<String>): String {
        var n = 2
        while (true) {
            val candidate = "$name ($n)"
            val existing = categories.findActive(candidate, isIncome)
            if (candidate.lowercase() !in taken && (existing == null || existing.uid == selfUid)) return candidate
            n++
        }
    }
}

fun Category.toLocal() = LocalRecord(RecordType.CATEGORY, uid, version, deleted, dirty, CategoryData(name, isIncome, colorArgb))
fun Budget.toLocal() = LocalRecord(RecordType.BUDGET, uid, version, deleted, dirty, BudgetData(categoryUid, isIncome, amount))
fun Transaction.toLocal() = LocalRecord(
    RecordType.TRANSACTION, uid, version, deleted, dirty,
    TransactionData(amount, isIncome, categoryUid, category, note, date)
)
