package nl.haddem.financetracker.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Minimale client op HttpURLConnection. Het token gaat alleen in de
 * Authorization-header en wordt nooit gelogd of in een foutmelding gezet.
 */
class HttpSyncApi(
    baseUrl: String,
    private val token: String
) : SyncApi {

    private val base = baseUrl.trim().trimEnd('/')

    override suspend fun health(): Health =
        SyncJson.decodeHealth(request("GET", "/v1/health", body = null, auth = false))

    override suspend fun changes(since: Long, limit: Int): ChangesPage =
        SyncJson.decodeChanges(request("GET", "/v1/changes?since=$since&limit=$limit", null, auth = true), since)

    override suspend fun push(records: List<PushRecord>, schema: Int): List<PushResult> =
        SyncJson.decodePushResults(request("POST", "/v1/changes", SyncJson.encodePush(records, schema), auth = true))

    private suspend fun request(method: String, path: String, body: String?, auth: Boolean): String =
        withContext(Dispatchers.IO) {
            val connection = URL(base + path).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = method
                connection.connectTimeout = 10_000
                connection.readTimeout = 30_000
                connection.setRequestProperty("Accept", "application/json")
                if (auth) connection.setRequestProperty("Authorization", "Bearer $token")
                if (body != null) {
                    val bytes = body.toByteArray(Charsets.UTF_8)
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    connection.setFixedLengthStreamingMode(bytes.size)
                    connection.outputStream.use { it.write(bytes) }
                }
                val code = connection.responseCode
                if (code != 200) {
                    connection.errorStream?.close()
                    throw SyncHttpException(code, "HTTP $code")
                }
                connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                connection.disconnect()
            }
        }
}
