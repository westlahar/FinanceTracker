package nl.haddem.financetracker.sync

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress

/** Echte HTTP-roundtrip tegen een lokale nep-server. */
class HttpSyncApiTest {
    private lateinit var server: HttpServer
    private val seenAuth = mutableListOf<String?>()
    private var lastBody = ""
    private val url get() = "http://127.0.0.1:${server.address.port}"

    @Before fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val auth = ex.requestHeaders.getFirst("Authorization")
            seenAuth += auth
            lastBody = ex.requestBody.readBytes().decodeToString()
            val path = ex.requestURI.toString()
            val (code, body) = when {
                path == "/v1/health" -> 200 to """{"ok":true,"serverSeq":4,"schema":1}"""
                auth != "Bearer goed" -> 401 to """{"error":"unauthorized"}"""
                path.startsWith("/v1/changes?since=3&limit=500") ->
                    200 to """{"schema":1,"records":[],"serverSeq":4,"more":false,"nextSince":4}"""
                ex.requestMethod == "POST" -> 200 to """{"schema":1,"results":[{"uid":"a","status":"ok","version":1,"seq":5}]}"""
                else -> 400 to "{}"
            }
            val bytes = body.toByteArray()
            ex.sendResponseHeaders(code, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
    }

    @After fun stop() = server.stop(0)

    @Test fun healthWorksWithoutToken() = runBlocking {
        assertEquals(Health(true, 4, 1), HttpSyncApi(url, "").health())
        assertNull(seenAuth.single())
    }

    @Test fun changesAndPushSendBearerToken() = runBlocking {
        val api = HttpSyncApi("$url/", "goed")
        assertEquals(4, api.changes(3).nextSince)
        val results = api.push(listOf(PushRecord(RecordType.CATEGORY, "a", 0, false, CategoryData("X", false, 1))))
        assertEquals(PushStatus.OK, results.single().status)
        assertTrue(lastBody.contains("\"baseVersion\":0"))
        assertEquals(listOf("Bearer goed", "Bearer goed"), seenAuth)
    }

    @Test fun badTokenGives401() = runBlocking {
        val e = runCatching { HttpSyncApi(url, "fout").changes(0) }.exceptionOrNull()
        assertEquals(401, (e as SyncHttpException).code)
        assertFalse("token mag niet in de foutmelding staan", e.message!!.contains("fout"))
    }
}
