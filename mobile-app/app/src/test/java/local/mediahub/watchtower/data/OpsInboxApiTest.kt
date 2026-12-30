package local.mediahub.watchtower.data

import kotlinx.coroutines.test.runTest
import okhttp3.CookieJar
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OpsInboxApiTest {

    private lateinit var server: MockWebServer
    private lateinit var api: ApiClient
    private lateinit var repo: WatchtowerRepository

    private class FakeCookies : SessionCookies {
        override fun cookieJar(): CookieJar = CookieJar.NO_COOKIES
        override fun hasSession(): Boolean = true
        override fun clearCookies() {}
    }

    private class FakeCache : ReadCache {
        override suspend fun put(key: String, payloadJson: String) {}
        override suspend fun get(key: String): Pair<String, Long>? = null
    }

    private class FakeDiag : DiagnosticSink {
        override fun record(method: String, path: String, status: Int, code: String?, message: String): Diagnostics.Entry =
            Diagnostics.Entry("d-inbox", System.currentTimeMillis(), method, path, status, code, message)
    }

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        api = ApiClient(FakeCookies()).apply {
            baseUrl = server.url("/").toString().trimEnd('/')
        }
        repo = WatchtowerRepository(api, FakeCache(), FakeDiag())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `getInbox decodes needs, questions, notes, updates and summary badgeCount`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(SAMPLE_INBOX_JSON))

        val res = repo.opsInbox()
        val req = server.takeRequest()

        assertTrue(res is NetResult.Ok)
        val state = (res as NetResult.Ok).value
        assertEquals("GET", req.method)
        assertEquals("/api/inbox", req.path)
        assertEquals(1, state.needs.size)
        assertEquals("play-store", state.needs[0].id)
        assertEquals(1, state.questions.size)
        assertEquals(listOf("Windows", "Linux"), state.questions[0].options)
        assertEquals(1, state.notes.size)
        assertEquals(1, state.updates.size)
        assertEquals(2, state.summary.badgeCount)
    }

    @Test
    fun `markNeedDone posts to encoded need done route`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true,"needs":[],"questions":[],"notes":[],"updates":[],"summary":{"openNeeds":0,"unansweredQuestions":0,"unreadNotes":0}}"""))

        val res = repo.markInboxNeedDone("play-store")
        val req = server.takeRequest()

        assertTrue(res is NetResult.Ok)
        assertEquals("POST", req.method)
        assertEquals("/api/inbox/needs/play-store/done", req.path)
        assertEquals("{}", req.body.readUtf8())
    }

    @Test
    fun `replyQuestion posts reply payload to encoded question route`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(SAMPLE_INBOX_JSON))

        val res = repo.replyInboxQuestion("laptop-os", "Linux")
        val req = server.takeRequest()

        assertTrue(res is NetResult.Ok)
        assertEquals("POST", req.method)
        assertEquals("/api/inbox/questions/laptop-os/reply", req.path)
        assertEquals("""{"reply":"Linux"}""", req.body.readUtf8())
    }

    @Test
    fun `addNote and deleteNote hit notes endpoints cleanly`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(SAMPLE_INBOX_JSON))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true,"needs":[],"questions":[],"notes":[],"updates":[],"summary":{"openNeeds":0,"unansweredQuestions":0,"unreadNotes":0}}"""))

        val addRes = repo.addInboxNote("Please test Firefox PiP")
        val addReq = server.takeRequest()
        assertTrue(addRes is NetResult.Ok)
        assertEquals("POST", addReq.method)
        assertEquals("/api/inbox/notes", addReq.path)
        assertEquals("""{"text":"Please test Firefox PiP"}""", addReq.body.readUtf8())

        val delRes = repo.deleteInboxNote("note-1")
        val delReq = server.takeRequest()
        assertTrue(delRes is NetResult.Ok)
        assertEquals("DELETE", delReq.method)
        assertEquals("/api/inbox/notes/note-1", delReq.path)
    }

    private companion object {
        const val SAMPLE_INBOX_JSON = """
        {
          "needs": [
            {"id":"play-store","title":"Play Console","detail":"Optional","optional":true,"createdAt":"2026-12-30T00:00:00Z"}
          ],
          "questions": [
            {"id":"laptop-os","prompt":"Which OS?","options":["Windows","Linux"],"reply":null,"repliedAt":null,"createdAt":"2026-12-30T00:00:00Z"}
          ],
          "notes": [
            {"id":"note-1","text":"Test note","ack":false,"createdAt":"2026-12-30T00:00:00Z"}
          ],
          "updates": [
            {"id":"upd-1","version":"v2.4.0","summary":"Ops Inbox live","optional":false,"rollbackCmd":"git revert abc123","createdAt":"2026-12-30T00:00:00Z"}
          ],
          "summary": {"openNeeds":1,"unansweredQuestions":1,"unreadNotes":1}
        }
        """
    }
}
