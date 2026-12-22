package dev.plattnericus.pokyh.data.untis

import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BearerRenewalTest {
    private val now = 1_800_000_000_000L
    private fun jwt(expiresInMs: Long?) = "h." + Base64.getUrlEncoder().withoutPadding()
        .encodeToString((if (expiresInMs == null) "{}" else """{"exp":${(now + expiresInMs) / 1000},"tenant_id":"77"}""").toByteArray()) + ".s"

    private val minted = AtomicInteger()
    private val sent = mutableListOf<String?>()
    private var answer: () -> Pair<Int, String> = { 200 to jwt(600_000) }

    /** Answers everything itself; nothing goes to a network. */
    private val plain = OkHttpClient.Builder().addInterceptor { chain ->
        val r = chain.request()
        val (code, body) = if (r.url.encodedPath == "/WebUntis/api/token/new") {
            minted.incrementAndGet()
            assertNull("the old token stays away", r.header("Authorization"))
            answer()
        } else {
            sent += r.header("Authorization")
            200 to "{}"
        }
        Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(code).message("x").body(body.toResponseBody()).build()
    }.build()
    private val client = OkHttpClient.Builder().addInterceptor(BearerRenewal(plain) { now }).addInterceptor(plain.interceptors[0]).build()

    private fun call(token: String, session: String = "a") = client.newCall(
        Request.Builder().url("https://x.webuntis.com/WebUntis/api/rest/view/v1/messages?x=1").header("Cookie", "JSESSIONID=$session").header("Authorization", "Bearer $token").build(),
    ).execute().close()

    @Test
    fun `a token that is about to end is replaced, once for all calls`() {
        call(jwt(30_000)); call(jwt(-5_000)); call(jwt(30_000))
        assertEquals(1, minted.get())
        assertEquals(List(3) { "Bearer ${jwt(600_000)}" }, sent)
        call(jwt(30_000), session = "b")
        assertEquals("another session has its own", 2, minted.get())
    }

    @Test
    fun `a good token, or one that says nothing, goes out as it is`() {
        for (t in listOf(jwt(300_000), jwt(null), "opaque")) call(t)
        assertEquals(0, minted.get())
        assertEquals(listOf("Bearer ${jwt(300_000)}", "Bearer ${jwt(null)}", "Bearer opaque"), sent)
    }

    @Test
    fun `without a new one the old one is tried`() {
        for (a in listOf(500 to "", 200 to "<html>a.b.c</html>", 200 to "{}")) {
            answer = { a }
            call(jwt(30_000))
        }
        assertEquals(List(3) { "Bearer ${jwt(30_000)}" }, sent)
        assertEquals("a.b.c", mintedToken("\"a.b.c\""))
        assertEquals("a.b.c", mintedToken("""{"access_token":"a.b.c"}"""))
    }
}
