package dev.plattnericus.pokyh.core.calm

import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.Flow
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Whether something large moves on the screen: the app opening, one page sliding over another, a
 * list under the finger. A motion is only smooth if nothing else happens during it, so what can wait
 * a moment does: answers that would change the page, and work nobody sees.
 */
object Calm {
    private val motions = AtomicInteger()
    private val still = MutableStateFlow(true)
    private val turn = Mutex()

    /** A motion begins; every one of them ends with [ended]. */
    fun began() {
        motions.incrementAndGet()
        still.value = false
    }

    fun ended() {
        if (motions.decrementAndGet() <= 0) still.value = true
    }

    /**
     * Until nothing moves, [LONGEST] at most. Those who waited go on one after the other, a frame
     * apart: all at once would only move the stutter behind the motion.
     */
    suspend fun await() {
        if (still.value) return
        withTimeoutOrNull(LONGEST) { still.first { it } }
        turn.withLock { delay(FRAME) }
    }

    /** For work nobody waits for: only once it has been calm for [quiet] milliseconds. */
    suspend fun awaitLong(quiet: Long = 600) {
        while (true) {
            still.first { it }
            if (withTimeoutOrNull(quiet) { still.first { !it } } == null) return
        }
    }

    private const val LONGEST = 2_500L
    private const val FRAME = 24L
}

/**
 * What a page is told: the newest state there is, never during a motion, and not each of ten answers
 * by itself when they arrive together. Whoever collects this draws the page once instead of ten times.
 */
fun <T> StateFlow<T>.calmly(): Flow<T> = flow {
    collect {
        Calm.await()
        emit(value)
        delay(TOGETHER)
    }
}

/** What arrives within this is shown together (ms). */
private const val TOGETHER = 60L
