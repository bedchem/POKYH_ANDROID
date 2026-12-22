package dev.plattnericus.pokyh.data.untis

import dev.plattnericus.pokyh.data.model.ApiOutage
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.School
import dev.plattnericus.pokyh.data.register.RegisterClient
import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A sign-in while WebUntis is down is told apart from a refused one; nothing leaves the machine. */
class UntisOutageTest {
    private val school = School("teststadt", "teststadt.webuntis.com", "Teststadt", "")

    /** What signing in throws when WebUntis answers everything like this. */
    private fun signIn(code: Int, body: String, password: String = "x"): Throwable {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("")
                .body(body.toResponseBody("text/html".toMediaType())).build()
        }.build()
        return failure(http, password)
    }

    private fun failure(http: OkHttpClient, password: String = "x"): Throwable = runBlocking {
        runCatching { UntisClient(http, RegisterClient(http) { null }).login("anna", password, null, school) }.exceptionOrNull()!!
    }

    @Test
    fun `an error page is an outage`() {
        for (code in listOf(200, 403, 502, 503)) {
            val e = signIn(code, "<!DOCTYPE html><html><body>Bad Gateway</body></html>")
            assertTrue("HTTP $code: $e", e is AppError && e.untisFault)
        }
        assertTrue((signIn(503, "") as AppError).untisFault)
    }

    @Test
    fun `an error page for an app key is an outage`() {
        assertTrue((signIn(503, "", password = "ABCDEFGHIJKLMNOP") as AppError).untisFault)
    }

    @Test
    fun `a wrong password is none`() {
        val e = signIn(200, """{"jsonrpc":"2.0","id":"1","error":{"message":"bad credentials","code":-8504}}""")
        assertFalse((e as AppError).untisFault)
    }

    @Test
    fun `an error page ends no session, the login page does`() {
        assertTrue(turnedAway(503).untisFault)
        assertFalse(turnedAway(503).isSessionExpired)
        assertTrue(turnedAway(200).isSessionExpired)
        assertTrue(turnedAway(401).isSessionExpired)
    }

    @Test
    fun `no answer stays a network error`() {
        val http = OkHttpClient.Builder().addInterceptor { throw IOException("reset") }.build()
        assertTrue(failure(http) is IOException)
    }

    @Test
    fun `the backend's answer`() {
        val json = Json { ignoreUnknownKeys = true }
        assertNull(json.decodeFromString<ApiOutage>("""{"outage":false,"popup":null}""").popup)
        val popup = json.decodeFromString<ApiOutage>(
            """{"outage":true,"popup":{"id":"0a7a6e55-bb43-86c8-abf5-cf1da1c78a51","revision":2,"title":"WebUntis: Störung","html":"<p>x</p>","showCount":1,"startsAt":"2026-12-22T10:00:00.000Z","endsAt":"2026-12-22T10:10:00.000Z","slotMs":null}}""",
        ).popup!!
        assertEquals(2, popup.revision)
        assertNull(popup.slotMs)
    }
}
