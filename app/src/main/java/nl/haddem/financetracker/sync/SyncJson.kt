package nl.haddem.financetracker.sync

import org.json.JSONArray
import org.json.JSONObject

/** JSON-vertaling van het sync-protocol (schema 1). */
object SyncJson {

    fun encodeData(data: RecordData): JSONObject = when (data) {
        is TransactionData -> JSONObject()
            .put("amount", data.amount)
            .put("isIncome", data.isIncome)
            .put("categoryUid", data.categoryUid)
            .put("category", data.category)
            .put("note", data.note)
            .put("date", data.date)
        is CategoryData -> JSONObject()
            .put("name", data.name)
            .put("isIncome", data.isIncome)
            .put("colorArgb", data.colorArgb)
        is BudgetData -> JSONObject()
            .put("categoryUid", data.categoryUid)
            .put("isIncome", data.isIncome)
            .put("amount", data.amount)
    }

    fun decodeData(type: RecordType, json: JSONObject): RecordData = when (type) {
        RecordType.TRANSACTION -> TransactionData(
            amount = json.getLong("amount"),
            isIncome = json.getBoolean("isIncome"),
            categoryUid = json.optString("categoryUid", ""),
            category = json.optString("category", ""),
            note = json.optString("note", ""),
            date = json.getLong("date")
        )
        RecordType.CATEGORY -> CategoryData(
            name = json.getString("name"),
            isIncome = json.getBoolean("isIncome"),
            colorArgb = json.optLong("colorArgb", 0xFF78909C).toInt()
        )
        RecordType.BUDGET -> BudgetData(
            categoryUid = json.getString("categoryUid"),
            isIncome = json.getBoolean("isIncome"),
            amount = json.getLong("amount")
        )
    }

    fun encodePush(records: List<PushRecord>): String {
        val array = JSONArray()
        records.forEach { r ->
            val obj = JSONObject()
                .put("type", r.type.wire)
                .put("uid", r.uid)
                .put("baseVersion", r.baseVersion)
                .put("deleted", r.deleted)
            r.data?.let { obj.put("data", encodeData(it)) }
            array.put(obj)
        }
        return JSONObject().put("records", array).toString()
    }

    fun encodeRemote(r: RemoteRecord): String {
        val obj = JSONObject()
            .put("type", r.type.wire)
            .put("uid", r.uid)
            .put("version", r.version)
            .put("seq", r.seq)
            .put("updatedAt", r.updatedAt)
            .put("updatedBy", r.updatedBy)
            .put("deleted", r.deleted)
        r.data?.let { obj.put("data", encodeData(it)) }
        return obj.toString()
    }

    fun decodeRemote(json: JSONObject): RemoteRecord? {
        val type = RecordType.fromWire(json.optString("type")) ?: return null
        val dataJson = json.optJSONObject("data")
        return RemoteRecord(
            type = type,
            uid = json.getString("uid"),
            version = json.getInt("version"),
            seq = json.optLong("seq", 0),
            updatedAt = json.optLong("updatedAt", 0),
            updatedBy = json.optString("updatedBy", ""),
            deleted = json.optBoolean("deleted", false),
            data = dataJson?.let { decodeData(type, it) }
        )
    }

    fun decodeRemote(text: String): RemoteRecord? = decodeRemote(JSONObject(text))

    fun decodeChanges(text: String, since: Long): ChangesPage {
        val json = JSONObject(text)
        val array = json.optJSONArray("records") ?: JSONArray()
        val records = (0 until array.length()).mapNotNull { decodeRemote(array.getJSONObject(it)) }
        val serverSeq = json.optLong("serverSeq", since)
        val more = json.optBoolean("more", false)
        val nextSince = when {
            json.has("nextSince") -> json.getLong("nextSince")
            records.isNotEmpty() -> records.maxOf { it.seq }
            else -> serverSeq
        }
        return ChangesPage(records, serverSeq, more, nextSince)
    }

    fun decodePushResults(text: String): List<PushResult> {
        val array = JSONObject(text).optJSONArray("results") ?: JSONArray()
        return (0 until array.length()).map { i ->
            val r = array.getJSONObject(i)
            val status = when (r.optString("status")) {
                "ok" -> PushStatus.OK
                "conflict" -> PushStatus.CONFLICT
                else -> PushStatus.INVALID
            }
            PushResult(
                uid = r.getString("uid"),
                status = status,
                version = if (r.has("version") && !r.isNull("version")) r.getInt("version") else null,
                seq = if (r.has("seq") && !r.isNull("seq")) r.getLong("seq") else null,
                server = r.optJSONObject("server")?.let { decodeRemote(it) },
                error = r.optString("error").takeIf { it.isNotEmpty() }
            )
        }
    }

    fun decodeHealth(text: String): Health {
        val json = JSONObject(text)
        return Health(
            ok = json.optBoolean("ok", false),
            serverSeq = json.optLong("serverSeq", 0),
            schema = json.optInt("schema", 0)
        )
    }
}
