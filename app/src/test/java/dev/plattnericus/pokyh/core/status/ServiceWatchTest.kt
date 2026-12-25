package dev.plattnericus.pokyh.core.status

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A server that is away is asked until it answers, and its return is told once. */
class ServiceWatchTest {
    private val home = "https://example.org/health".toHttpUrl()
    private val pace = Pace(first = 20, most = 60, quiet = 200, quietest = 800, forgets = 5_000)

    private inner class Server(scope: CoroutineScope) {
        val lost = MutableStateFlow<HttpUrl?>(null)
        val online = MutableStateFlow(true)
        /** After how many questions it answers. */
        var answersAfter = Int.MAX_VALUE
        var asked = 0
        val told = mutableListOf<Long>()
        private val began = System.nanoTime()
        fun now() = (System.nanoTime() - began) / 1_000_000
        val watch = Watch(online, ::now, ask = { asked++; if (asked >= answersAfter) lost.value = null }, pace = pace) { told += now() }
        val job: Job = scope.launch { watch.follow(lost) }
        suspend fun until(what: () -> Boolean) = withTimeout(3_000) { while (!what()) delay(5) }
    }

    @Test fun `asks until it answers, then tells once`() = runBlocking {
        val s = Server(this)
        s.answersAfter = 3
        s.lost.value = home
        s.until { s.told.isNotEmpty() }
        delay(150)
        assertEquals(3, s.asked)
        assertEquals(1, s.told.size)
        s.job.cancel()
    }

    @Test fun `says nothing about a server that was never away`() = runBlocking {
        val s = Server(this)
        delay(100)
        assertEquals(0, s.asked)
        assertTrue(s.told.isEmpty())
        s.job.cancel()
    }

    @Test fun `waits for a network and asks at once when there is one`() = runBlocking {
        val s = Server(this)
        s.answersAfter = 1
        s.online.value = false
        s.lost.value = home
        delay(150)
        assertEquals(0, s.asked)
        s.online.value = true
        s.until { s.told.size == 1 }
        assertEquals(1, s.asked)
        s.job.cancel()
    }

    @Test fun `the answer to another request is enough`() = runBlocking {
        val s = Server(this)
        s.lost.value = home
        delay(5)
        s.lost.value = null
        s.until { s.told.size == 1 }
        s.job.cancel()
    }

    @Test fun `one address that always fails is not told every time`() = runBlocking {
        val s = Server(this)
        // Its server answers other requests: lost, back, lost, back.
        repeat(3) {
            s.lost.value = home
            delay(10)
            s.lost.value = null
            val seen = it + 1
            s.until { s.told.size == seen }
        }
        assertTrue("second after ${s.told[1] - s.told[0]} ms", s.told[1] - s.told[0] >= 190)
        assertTrue("third after ${s.told[2] - s.told[1]} ms", s.told[2] - s.told[1] >= 390)
        s.job.cancel()
    }
}
