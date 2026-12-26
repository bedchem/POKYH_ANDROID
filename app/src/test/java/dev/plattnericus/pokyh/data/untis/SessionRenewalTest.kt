package dev.plattnericus.pokyh.data.untis

import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.School
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.data.register.RegisterClient
import dev.plattnericus.pokyh.data.untis.SessionRenewal.Outcome
import java.util.Collections
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** An app left open for long asks with a session that has ended: it goes on without the lock screen. Nothing leaves the machine. */
class SessionRenewalTest {
    private var clock = 1_000_000L

    private fun session(id: String) = UserSession(
        sessionId = id, bearerToken = "", studentId = 7, klasseId = 1, klasseName = "4B", username = "anna", isParent = false,
        school = School("teststadt", "teststadt.webuntis.com", "Teststadt", ""),
    )

    private fun renewal(signIn: suspend (UserSession) -> UserSession) = SessionRenewal({ clock }, signIn)

    // ── The renewal itself ──

    @Test fun `requests that come back together share one sign-in`() = runBlocking {
        var signIns = 0
        val r = renewal { signIns++; delay(30); session("new") }
        val all = List(12) { async { r.renew(session("old")) } }.awaitAll()
        assertEquals(1, signIns)
        assertTrue(all.all { (it as Outcome.Renewed).session.sessionId == "new" })
    }

    @Test fun `a page with the session from before asks with the newest at once`() = runBlocking {
        var n = 0
        val r = renewal { session("s${++n}") }
        r.renew(session("s0"))
        clock += SessionRenewal.FRESH_MS
        r.renew(session("s1"))
        assertEquals("s2", r.newest(session("s0")).sessionId)
        assertEquals("s2", r.newest(session("s1")).sessionId)
        assertEquals("else", r.newest(session("else")).sessionId)
    }

    @Test fun `a refused password is tried once and then it is over`() = runBlocking {
        var signIns = 0
        val r = renewal { signIns++; throw AppError("no", refusal = AppError.Refusal.WrongCredentials) }
        repeat(3) { assertSame(Outcome.Ended, r.renew(session("old"))) }
        assertEquals(1, signIns)
    }

    @Test fun `without a saved password it is over`() = runBlocking {
        assertSame(Outcome.Ended, renewal { throw AppError.sessionExpired }.renew(session("old")))
        assertSame(Outcome.Ended, renewal { throw TwoFactorRequiredException(false) }.renew(session("old")))
    }

    @Test fun `no connection is not the end, and it is tried again later`() = runBlocking {
        var away = true
        var signIns = 0
        val r = renewal { signIns++; if (away) throw AppError.noConnection() else session("new") }
        assertTrue(r.renew(session("old")) is Outcome.Away)
        assertTrue(r.renew(session("old")) is Outcome.Away)
        assertEquals(1, signIns)
        away = false
        clock += SessionRenewal.AGAIN_MS
        assertTrue(r.renew(session("old")) is Outcome.Renewed)
    }

    @Test fun `a session just made is not what is wrong`() = runBlocking {
        var signIns = 0
        val r = renewal { signIns++; session("new") }
        r.renew(session("old"))
        assertTrue(r.renew(session("new")) is Outcome.Away)
        assertEquals(1, signIns)
    }

    @Test fun `what signing in asks for waits for no other sign-in`() = runBlocking {
        lateinit var r: SessionRenewal
        r = renewal { assertSame(Outcome.Ended, r.renew(session("on its way"))); session("new") }
        withTimeout(2_000) { assertTrue(r.renew(session("old")) is Outcome.Renewed) }
    }

    // ── Through the client ──

    private class Untis {
        val requests: MutableList<Request> = Collections.synchronizedList(mutableListOf())
        var alive = "new"
        var answer = """{"data":{"rows":[{"id":1,"subjectName":"M","creatorName":"X"}]}}"""

        private fun of(request: Request): Pair<Int, String> {
            val asks = Regex("JSESSIONID=([^;]*)").find(request.header("Cookie").orEmpty())?.groupValues?.get(1)
            return when {
                request.url.encodedPath.endsWith("jsonrpc.do") && asks != alive -> 200 to """{"error":{"code":-8520,"message":"not authenticated"}}"""
                asks != alive -> 401 to ""
                else -> 200 to answer
            }
        }

        val http: OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
            requests += chain.request()
            val (code, body) = of(chain.request())
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("").body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()

        fun client(renewal: SessionRenewal?) = UntisClient(http, RegisterClient(http) { null }).also { it.renewal = renewal }
        fun writes(method: String) = requests.count { it.method == method && !it.url.encodedPath.endsWith("jsonrpc.do") }
    }

    private fun UserSession.withToken() = copy(bearerToken = "a.b.c")

    @Test fun `reading goes on over an ended session`() = runBlocking {
        val untis = Untis()
        val events = untis.client(renewal { session("new").withToken() }).classregEvents(session("old").withToken(), 7, 2026)
        assertEquals(1, events.size)
        assertEquals(2, untis.requests.size)
    }

    @Test fun `the login page counts as ended, an error page does not`() = runBlocking {
        var signIns = 0
        val r = renewal { signIns++; session("new").withToken() }
        val untis = Untis().apply { alive = "old"; answer = "<html>login</html>" }
        runCatching { untis.client(r).classregEvents(session("old").withToken(), 7, 2026) }
        assertEquals(1, signIns)
    }

    @Test fun `without a connection the page is told so, not that it is signed out`() = runBlocking {
        val e = runCatching { Untis().client(renewal { throw AppError.noConnection() }).classregEvents(session("old").withToken(), 7, 2026) }.exceptionOrNull() as AppError
        assertTrue(e.isNetwork)
        assertFalse(e.isSessionExpired)
    }

    @Test fun `what can't be renewed is said to have ended`() = runBlocking {
        val e = runCatching { Untis().client(renewal { throw AppError.sessionExpired }).classregEvents(session("old").withToken(), 7, 2026) }.exceptionOrNull() as AppError
        assertTrue(e.isSessionExpired)
    }

    @Test fun `a write after a pause goes out once, with the new session`() = runBlocking {
        val untis = Untis()
        untis.client(renewal { session("new") }).deleteMessages(session("old"), listOf(5))
        assertEquals(1, untis.writes("DELETE"))
        assertTrue(untis.requests.last().header("Cookie")!!.contains("JSESSIONID=new"))
    }

    @Test fun `a write that is turned away is not sent again`() = runBlocking {
        // Ended between the look at the session and the write.
        val untis = Untis().apply { alive = "old" }
        val client = untis.client(renewal { session("new") })
        client.classregEvents(session("old").withToken(), 7, 2026)
        untis.alive = "new"
        val e = runCatching { client.deleteMessages(session("old"), listOf(5)) }.exceptionOrNull() as AppError
        assertTrue(e.isSessionExpired)
        assertEquals(1, untis.writes("DELETE"))
    }

    @Test fun `ending the session of a look in the background leaves the open one alone`() = runBlocking {
        val untis = Untis()
        val r = renewal { session("new") }
        r.renew(session("background"))
        untis.client(r).signOut(session("background"))
        assertTrue(untis.requests.single().header("Cookie")!!.contains("JSESSIONID=background"))
    }
}
