package dev.plattnericus.pokyh.data.network

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class SharedAnswersTest {
    private val reached = AtomicInteger()

    /** Answers with how often it was asked, after [wait] ms, without any network. */
    private fun server(wait: Long = 0, code: Int = 200, type: String = "application/json") = OkHttpClient.Builder()
        .addInterceptor(SharedAnswers)
        .addInterceptor(Interceptor { chain ->
            val nth = reached.incrementAndGet()
            Thread.sleep(wait)
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_2).code(code).message("")
                .body("$nth".toResponseBody(type.toMediaType())).build()
        })
        .build()

    private fun OkHttpClient.get(path: String = "/todos", account: String = "anna"): String =
        newCall(Request.Builder().url("https://pokyh.test$path").header("Authorization", account).build()).execute().use { it.body.string() }

    private fun OkHttpClient.post(path: String) =
        newCall(Request.Builder().url("https://pokyh.test$path").post("{}".toRequestBody()).build()).execute().close()

    @Before
    fun clear() {
        SharedAnswers.forget()
    }

    @Test
    fun `asked at the same moment, the server is asked once`() {
        val client = server(wait = 150)
        val pool = Executors.newFixedThreadPool(5)
        val start = CountDownLatch(1)
        val answers = (1..5).map { pool.submit<String> { start.await(); client.get() } }
        start.countDown()
        assertEquals(List(5) { "1" }, answers.map { it.get(5, TimeUnit.SECONDS) })
        assertEquals(1, reached.get())
        pool.shutdown()
    }

    @Test
    fun `accounts and addresses never share`() {
        val client = server()
        assertEquals("1", client.get(account = "anna"))
        assertEquals("2", client.get(account = "ben"))
        assertEquals("3", client.get(path = "/reminders"))
        assertEquals("1", client.get(account = "anna"))
    }

    @Test
    fun `after a change everything is asked anew`() {
        val client = server()
        client.get()
        client.post("/todos")
        assertEquals("3", client.get())
        client.post("/usage")
        assertEquals("3", client.get())
        SharedAnswers.forget()
        assertEquals("5", client.get())
    }

    @Test
    fun `errors and other files are not kept`() {
        val failing = server(code = 503)
        failing.get()
        assertEquals("2", failing.get())
        val picture = server(type = "image/png")
        picture.get()
        assertEquals("4", picture.get())
    }

    @Test
    fun `who waits for a failed answer asks for itself`() {
        val client = server(wait = 120, code = 500)
        val pool = Executors.newFixedThreadPool(2)
        val answers = (1..2).map { pool.submit<String> { client.get() } }.map { it.get(5, TimeUnit.SECONDS) }
        assertEquals(setOf("1", "2"), answers.toSet())
        pool.shutdown()
    }
}
