package dev.plattnericus.pokyh.data.network

import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * One answer for everyone who asks the same thing at the same moment.
 *
 * Right after signing in, the home page, the bell, the notifications and the widgets each read
 * the inbox, the to-dos, the reminders and this week's lessons, all within a second: a slow
 * connection carried every one of them three or four times. The first one asks, the others wait
 * for its answer, and it is handed out for [FRESH_MS] more.
 *
 * "The same" is the address with the account's own headers, so accounts never share. A write to a
 * server, an event from its live stream and a pull-to-refresh ([forget]) end what is held: whoever
 * asks after a change gets the change. Only small JSON answers are held, in memory.
 */
object SharedAnswers : Interceptor {
    private const val FRESH_MS = 3_000L
    private const val LARGEST = 2L * 1024 * 1024

    /** Writes that change nothing a page shows: they come in between all the time. */
    private val SILENT = listOf("/usage", "/auth/", "/push/", "/users/me/bell")

    private class Kept(val template: Response, val type: MediaType?, val body: ByteArray, val at: Long)

    /** A question on its way; [answer] stays null when it can't be shared. */
    private class Asked(val host: String) {
        val done = CountDownLatch(1)
        @Volatile var answer: Kept? = null
    }

    private val lock = Any()
    private val asked = HashMap<String, Asked>()

    private fun now() = System.nanoTime() / 1_000_000

    /** From here on everything is asked anew; [host]: at this server only. */
    fun forget(host: String? = null) = synchronized(lock) {
        if (host == null) asked.clear() else asked.values.removeAll { it.host == host }
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.method != "GET") {
            val counts = SILENT.none { it in request.url.encodedPath }
            if (counts) forget(request.url.host)
            return try {
                chain.proceed(request)
            } finally {
                // And once more: what was read while it was being written may be from before.
                if (counts) forget(request.url.host)
            }
        }
        if (request.header("Accept")?.contains("event-stream") == true || request.header("Range") != null) return chain.proceed(request)

        val key = keyOf(request)
        var mine: Asked? = null
        val theirs = synchronized(lock) {
            asked.values.removeAll { a -> a.answer.let { it != null && now() - it.at > FRESH_MS } }
            asked[key] ?: Asked(request.url.host).let { asked[key] = it; mine = it; null }
        }
        if (theirs != null) {
            while (!theirs.done.await(40, TimeUnit.MILLISECONDS)) if (chain.call().isCanceled()) throw IOException("Canceled")
            return theirs.answer?.let { copy(it, request) } ?: chain.proceed(request)
        }
        return ask(chain, request, key, mine!!)
    }

    private fun ask(chain: Interceptor.Chain, request: Request, key: String, own: Asked): Response {
        try {
            val response = chain.proceed(request)
            val type = response.body.contentType()
            if (response.code != 200 || type?.subtype?.contains("json") != true || response.body.contentLength() > LARGEST) return response
            val bytes = response.body.bytes()
            val kept = Kept(response.newBuilder().body(ByteArray(0).toResponseBody(type)).build(), type, bytes, now())
            if (bytes.size <= LARGEST) own.answer = kept
            return copy(kept, request)
        } finally {
            synchronized(lock) { if (own.answer == null && asked[key] === own) asked.remove(key) }
            own.done.countDown()
        }
    }

    private fun copy(kept: Kept, request: Request): Response =
        kept.template.newBuilder().request(request).body(kept.body.toResponseBody(kept.type)).build()

    private fun keyOf(request: Request): String = buildString {
        append(request.url)
        for ((name, value) in request.headers) append('\n').append(name.lowercase()).append(':').append(value)
    }
}
