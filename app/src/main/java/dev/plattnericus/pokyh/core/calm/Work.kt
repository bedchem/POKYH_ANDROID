package dev.plattnericus.pokyh.core.calm

import android.os.Process
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Where everything happens that is not drawing: asking servers, reading their answers, working a
 * week out. The main thread draws every frame, and on a slow phone it has nothing to spare.
 *
 * These threads also stand back behind the ones that draw. The usual ones (Dispatchers.IO and
 * Default) ask for as much of the processor as the screen does, and a phone with few cores then
 * takes it from the frame that is due.
 */
object Work {
    /** Reads and reckons. Two at a time: more would only take turns with the drawing. */
    val reading: CoroutineDispatcher = quiet("pokyh-read", 2)

    /** Waits for servers and the disk, so there may be many. */
    val waiting: CoroutineDispatcher = quiet("pokyh-wait", 24)

    /**
     * Reads an answer off the main thread and hands it over once nothing on the screen moves
     * ([Calm]): what arrives changes the page, and that never falls into a motion.
     */
    suspend fun <T> read(block: suspend CoroutineScope.() -> T): T {
        val result = withContext(reading, block)
        Calm.await()
        return result
    }

    private fun quiet(name: String, threads: Int): CoroutineDispatcher {
        val count = AtomicInteger()
        return ThreadPoolExecutor(threads, threads, 20, TimeUnit.SECONDS, LinkedBlockingQueue()) { task ->
            Thread({
                // Just above the background group, which some phones all but stop.
                runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND - 1) }
                task.run()
            }, "$name-${count.incrementAndGet()}")
        }.apply { allowCoreThreadTimeOut(true) }.asCoroutineDispatcher()
    }
}
