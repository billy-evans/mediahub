package local.mediahub.watchtower.data

import kotlinx.coroutines.test.runTest
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import local.mediahub.watchtower.domain.Overview

/**
 * Contract tests for the repository's read path against a real HTTP server:
 * success, JSON decode, 401 mapping, offline fallback to cache and the
 * never-cache-writes rule. No Android classes are involved.
 */
class WatchtowerRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var repo: WatchtowerRepository
    private lateinit var cache: FakeCache
    private lateinit var diag: FakeDiag

    private class FakeCookies : SessionCookies {
        private var has = false
        override fun cookieJar(): CookieJar = object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                if (cookies.any { it.name == "mh_session" }) has = true
            }
            override fun loadForRequest(url: HttpUrl): List<Cookie> = emptyList()
        }
        override fun hasSession(): Boolean = has
        override fun clearCookies() { has = false }
    }

    private class FakeCache : ReadCache {
        val map = mutableMapOf<String, Pair<String, Long>>()
        var puts = 0
        override suspend fun put(key: String, payloadJson: String) {
            puts++
            map[key] = payloadJson to 0L
        }
        override suspend fun get(key: String): Pair<String, Long>? = map[key]
    }

    private class FakeDiag : DiagnosticSink {
        val entries = mutableListOf<Diagnostics.Entry>()
        override fun record(method: String, path: String, status: Int, code: String?, message: String): Diagnostics.Entry {
            val e = Diagnostics.Entry("d-test-${entries.size}", System.currentTimeMillis(), method, path, status, code, message)
            entries += e
            return e
        }
    }

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        cache = FakeCache()
        diag = FakeDiag()
        val api = ApiClient(FakeCookies())
        repo = WatchtowerRepository(api, cache, diag)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `overview decodes and caches`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(OVERVIEW_JSON))
        repo.configure(server.url("/").toString(), "staging")

        val res = repo.overview()

        assertTrue(res is NetResult.Ok)
        val ok = res as NetResult.Ok
        assertEquals("working", ok.value.ai.state)
        assertEquals("staging", ok.value.env)
        assertEquals(1, ok.value.ai.workingCount)
        assertFalse(ok.stale)
        assertEquals(1, cache.puts)
        assertNotNull(cache.map["overview"])
        assertEquals("/api/mobile/overview", server.takeRequest().path)
    }

    @Test
    fun `401 maps to an error with the server message and a diagnostic id`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(401)
                .setBody("""{"error":"Session expired","code":"unauthorized","requestId":"req-9"}""")
        )
        repo.configure(server.url("/").toString(), "staging")

        val res = repo.overview()

        assertTrue(res is NetResult.Err)
        val err = res as NetResult.Err
        assertEquals(401, err.status)
        assertEquals("unauthorized", err.code)
        assertEquals("Session expired", err.message)
        assertEquals("req-9", err.diagnosticId)
        assertEquals(1, diag.entries.size)
        assertEquals(401, diag.entries.first().status)
    }

    @Test
    fun `offline falls back to the cached payload with its age`() = runTest {
        cache.map["overview"] = OVERVIEW_JSON to 12_345L
        repo.configure("http://127.0.0.1:1", "staging")

        val res = repo.overview()

        assertTrue(res is NetResult.Ok)
        val ok = res as NetResult.Ok
        assertEquals("working", ok.value.ai.state)
        assertTrue(ok.stale)
        assertEquals(12_345L, ok.staleAgeMs)
        assertEquals(1, diag.entries.size)
        assertEquals("network", diag.entries.first().code)
    }

    @Test
    fun `write is never served from cache`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"success":true,"message":"ok"}"""))
        repo.configure(server.url("/").toString(), "staging")

        val res = repo.ackAlert("a-1")

        assertTrue(res is NetResult.Ok)
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/mobile/alerts/a-1/ack", req.path)
        assertEquals(0, cache.puts)
    }

    @Test
    fun `malformed json becomes an error, not a crash`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("not json at all"))
        repo.configure(server.url("/").toString(), "staging")

        val res = repo.overview()

        assertTrue(res is NetResult.Err)
        assertEquals(1, diag.entries.size)
    }

    @Test
    fun `query parameters are encoded`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"items":[],"total":0}"""))
        repo.configure(server.url("/").toString(), "staging")

        repo.agents(state = "working", q = "big buck bunny")

        val path = server.takeRequest().path.orEmpty()
        assertTrue(path.startsWith("/api/mobile/agents?"))
        assertTrue(path.contains("state=working"))
        assertTrue(path.contains("q=big+buck+bunny") || path.contains("q=big%20buck%20bunny"))
    }

    private companion object {
        const val OVERVIEW_JSON = """
        {
          "version": 1,
          "env": "staging",
          "generatedAt": "2026-11-27T04:00:00.000Z",
          "ai": {
            "state": "working",
            "workingCount": 1,
            "stalledCount": 0,
            "failedCount": 0,
            "idleCount": 0,
            "waitingCount": 0,
            "available": true
          },
          "health": { "state": "ok", "alerts": [] },
          "alerts": []
        }
        """
    }
}
