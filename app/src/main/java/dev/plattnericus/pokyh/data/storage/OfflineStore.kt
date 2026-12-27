package dev.plattnericus.pokyh.data.storage

import dev.plattnericus.pokyh.state.Feedback
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import dev.plattnericus.pokyh.core.diagnostics.CrashLog
import dev.plattnericus.pokyh.core.calm.Work
import android.util.LruCache
import dev.plattnericus.pokyh.data.model.AppError
import kotlinx.serialization.KSerializer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A value plus where it came from.
 *
 * [savedAt] is what the "Stand …" label on a screen reads, and it is meaningful for fresh values
 * too — a screen loaded two minutes ago and one restored from last Tuesday look identical
 * otherwise, and the difference is the whole point of showing cached data at all.
 */
data class CachedValue<T>(
    val value: T,
    /** Epoch millis. For [stale] values, when this copy was written; otherwise now. */
    val savedAt: Long,
    /** True when the network failed and this came off the disk. */
    val stale: Boolean,
)

/**
 * Fetch-then-fall-back-to-disk, in one place.
 *
 * Every screen wants the same three things — show the server's answer, keep a copy, and show
 * that copy (with its age) when the server can't be reached — and before this each of them had
 * to build that itself, so none of them did. The result was an app that logged in offline and
 * then showed empty screens.
 *
 * **The copy is written on every success, not on a TTL.** Disk here is a fallback, not a cache
 * to serve from: the network answer always wins when there is one, so there is no staleness
 * window to tune and no risk of showing yesterday's timetable to someone who is online.
 *
 * **A session expiry is never absorbed.** It is not a connectivity problem, and swallowing it
 * would leave the user looking at last week's data with no way to understand why nothing
 * refreshes — the caller has to see it so it can send them to re-authenticate.
 */
@Singleton
class OfflineStore @Inject constructor(
    private val diskCache: DiskCache,
) {

    /**
     * What was read or stored since the app started: a page opened again, or one whose data was
     * loaded ahead, has it in its first frame. Reading it from the disk takes a few frames, in which
     * the page would show its placeholder.
     */
    private class Kept(val value: Any?, val savedAt: Long)
    private val memory = LruCache<String, Kept>(120)
    /** Bumped when stored copies are deleted: what was on its way to the disk then stays away. */
    private var era = 0

    init {
        diskCache.onForget { synchronized(memory) { era++; memory.evictAll() } }
    }

    private val _changed = MutableSharedFlow<String>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** The keys whose value turned out to be another one than before. */
    val changed: SharedFlow<String> = _changed.asSharedFlow()

    // One after the other, so the newest copy of a key is the one that stays.
    private val writing = CoroutineScope(SupervisorJob() + Work.waiting.limitedParallelism(1) + CrashLog.background)

    @Suppress("UNCHECKED_CAST")
    private fun <T> kept(key: String): CachedValue<T>? = memory[key]?.let { CachedValue(it.value as T, it.savedAt, stale = true) }

    /** Keeps [value] and returns it, or the equal one that was there: a page then sees that nothing changed. */
    @Suppress("UNCHECKED_CAST")
    private fun <T> keep(key: String, value: T, serializer: KSerializer<T>): T {
        val now = System.currentTimeMillis()
        val before = memory[key]
        val same = before != null && before.value == value
        val result = if (same) before.value as T else value
        val written = synchronized(memory) { memory.put(key, Kept(result, now)); era }
        if (!same) _changed.tryEmit(key)
        writing.launch {
            if (written != era) return@launch
            if (!same || !diskCache.touch(key)) diskCache.write(key, value, serializer)
        }
        return result
    }

    suspend fun <T> load(
        key: String,
        serializer: KSerializer<T>,
        fetch: suspend () -> T,
    ): CachedValue<T> {
        try {
            val fresh = fetch()
            val value = withContext(Work.reading) { keep(key, fresh, serializer) }
            return CachedValue(value, System.currentTimeMillis(), stale = false)
        } catch (e: Throwable) {
            if (e is AppError && e.isSessionExpired) throw e
            if (e is CancellationException) throw e
            return peek(key, serializer)?.also { Feedback.storedCopyStoodIn() } ?: throw e
        }
    }

    /**
     * What is on disk, without touching the network.
     *
     * For painting a screen from its last known state *before* the request comes back, so a
     * cold start on a slow connection shows the timetable rather than a spinner.
     */
    /** Store a value that arrived some other way than [load] — an SSE push, say — so the offline
     * copy is as current as what was last on screen. */
    suspend fun <T> save(key: String, value: T, serializer: KSerializer<T>) {
        withContext(Work.reading) { keep(key, value, serializer) }
    }

    suspend fun <T> peek(key: String, serializer: KSerializer<T>): CachedValue<T>? {
        kept<T>(key)?.let { return it }
        val then = era
        val cached = diskCache.read(key, serializer) ?: return null
        val savedAt = diskCache.savedAt(key) ?: 0L
        // Something newer may have come while this was read.
        synchronized(memory) { if (then == era && memory[key] == null) memory.put(key, Kept(cached, savedAt)) }
        return kept(key) ?: CachedValue(cached, savedAt, stale = true)
    }

    /** Where an account's activity is kept: the bell reads it, the profile shows it. */
    fun activityKey(username: String) = "activity-${username.trim().lowercase()}"

    /** Keeps [value] only for as long as the app runs, never on the disk; gone with the account like the rest. */
    fun remember(key: String, value: Any) {
        synchronized(memory) { memory.put(key, Kept(value, System.currentTimeMillis())) }
    }

    /** What is in memory already, for a page's first frame. */
    fun <T> now(key: String): CachedValue<T>? = kept(key)
}
