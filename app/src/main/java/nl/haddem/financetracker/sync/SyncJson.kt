package nl.haddem.financetracker.sync

import org.json.JSONArray
import org.json.JSONObject

/** JSON-vertaling van het sync-protocol (schema 1). */
object SyncJson {

    /** Alleen de velden die het schema van de server kent (onbekende velden = invalid). */
    fun encodeData(data: RecordData, schema: Int = 2): JSONObject = when (data) {
        is TransactionData -> JSONObject()
            .put("amount", data.amount)
            .put("isIncome", data.isIncome)
            .put(
                "categoryUid",
                if (data.categoryUid.isEmpty() && schema >= 2 && data.status == "to_categorize") JSONObject.NULL
                else data.categoryUid
            )
            .put("category", data.category)
            .put("note", data.note)
            .put("date", data.date)
            .apply {
                if (schema >= 2) {
                    put("source", data.source)
                    put("externalId", data.externalId ?: JSONObject.NULL)
                    put("status", data.status)
                    put("suggestedCategoryUid", data.suggestedCategoryUid ?: JSONObject.NULL)
                    put("merchant", data.merchant ?: JSONObject.NULL)
                    put("roundUpAmount", data.roundUpAmount)
                }
            }
        is SettingData -> JSONObject()
            .put("enabled", data.enabled)
            .put("step", data.step)
            .put("savingsCategoryUid", data.savingsCategoryUid ?: JSONObject.NULL)
        is RuleData -> JSONObject()
            .put("categoryUid", data.categoryUid)
            .put("isIncome", data.isIncome)
            .put("minAmount", data.minAmount ?: JSONObject.NULL)
            .put("maxAmount", data.maxAmount ?: JSONObject.NULL)
            .put("timeFrom", data.timeFrom ?: JSONObject.NULL)
            .put("timeTo", data.timeTo ?: JSONObject.NULL)
            .put("weekdays", JSONArray(data.weekdays))
            .put("merchant", data.merchant ?: JSONObject.NULL)
            .put("priority", data.priority)
            .put("state", data.state)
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
            categoryUid = json.str("categoryUid") ?: "",
            category = json.str("category") ?: "",
            note = json.str("note") ?: "",
            date = json.getLong("date"),
            source = json.str("source") ?: "manual",
            externalId = json.str("externalId"),
            status = json.str("status") ?: "ok",
            suggestedCategoryUid = json.str("suggestedCategoryUid"),
            merchant = json.str("merchant"),
            roundUpAmount = json.optLong("roundUpAmount", 0)
        )
        RecordType.SETTING -> SettingData(
            enabled = json.optBoolean("enabled", false),
            step = json.optLong("step", 100),
            savingsCategoryUid = json.str("savingsCategoryUid")
        )
        RecordType.RULE -> RuleData(
            categoryUid = json.getString("categoryUid"),
            isIncome = json.optBoolean("isIncome", false),
            minAmount = json.long("minAmount"),
            maxAmount = json.long("maxAmount"),
            timeFrom = json.str("timeFrom"),
            timeTo = json.str("timeTo"),
            weekdays = json.optJSONArray("weekdays")?.let { a -> (0 until a.length()).map { a.getInt(it) } } ?: emptyList(),
            merchant = json.str("merchant"),
            priority = json.optInt("priority", 0),
            state = json.str("state") ?: "proposed"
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

    private fun JSONObject.str(key: String): String? = if (has(key) && !isNull(key)) getString(key) else null
    private fun JSONObject.long(key: String): Long? = if (has(key) && !isNull(key)) getLong(key) else null

    fun encodePush(records: List<PushRecord>, schema: Int = 2): String {
        val array = JSONArray()
        records.forEach { r ->
            val obj = JSONObject()
                .put("type", r.type.wire)
                .put("uid", r.uid)
                .put("baseVersion", r.baseVersion)
                .put("deleted", r.deleted)
            r.data?.let { obj.put("data", encodeData(it, schema)) }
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
                "forbidden" -> PushStatus.FORBIDDEN
                else -> PushStatus.INVALID
            }
            PushResult(
                uid = r.getString("uid"),
                status = status,
                version = if (r.has("version") && !r.isNull("version")) r.getInt("version") else null,
                seq = if (r.has("seq") && !r.isNull("seq")) r.getLong("seq") else null,
                server = r.optJSONObject("server")?.let { decodeRemote(it) },
                error = r.str("error") ?: r.str("reason"),
                existingUid = r.str("existingUid")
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
