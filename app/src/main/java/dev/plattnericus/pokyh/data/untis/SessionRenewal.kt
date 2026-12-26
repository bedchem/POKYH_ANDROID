package dev.plattnericus.pokyh.data.untis

import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.UserSession
import java.io.IOException
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * WebUntis ends a session that was not used for a while, so an app that was left open, or is come
 * back to, asks with one that is gone. It is then signed in again with the saved password: once,
 * for all the requests that came back together, and each of them is asked once more.
 *
 * Before, the first of them sent the app back to its lock screen, also one that had been asked with
 * the session from before the fingerprint a moment ago. Only what can't be signed in again by itself
 * is the end of the session for a page now ([Outcome.Ended]).
 */
class SessionRenewal(
    private val now: () -> Long,
    /** The account of the ended session signed in again; throws what is in the way. */
    private val signIn: suspend (ended: UserSession) -> UserSession,
) {
    sealed interface Outcome {
        class Renewed(val session: UserSession) : Outcome

        /** Not without the person: no saved password, a changed one, or a code is wanted. */
        data object Ended : Outcome

        /** Can't be told now: no connection, or this session is so new that it can't be what is wrong. */
        class Away(val why: Throwable?) : Outcome
    }

    private class Failure(val id: String, val at: Long, val why: Throwable)

    private val one = Mutex()

    /** By the id of an ended session: the one that came after it. */
    private val after = Recent<UserSession>()
    private val born = Recent<Long>()
    private val ended = Recent<Unit>()
    private var failure: Failure? = null

    /** [s], or what took its place: a page may still hold the session it was opened with. */
    fun newest(s: UserSession): UserSession {
        var id = s.sessionId
        var next: UserSession? = null
        // Never longer than what is kept, however it is linked.
        repeat(KEPT) { after[id]?.let { next = it; id = it.sessionId } }
        return next?.let { s.copy(sessionId = it.sessionId, bearerToken = it.bearerToken) } ?: s
    }

    suspend fun renew(s: UserSession): Outcome {
        if (currentCoroutineContext()[Key] != null) return Outcome.Ended
        return one.withLock {
            val known = newest(s)
            val id = s.sessionId
            val made = born[id]
            val failed = failure
            when {
                known.sessionId != id -> Outcome.Renewed(known)
                ended[id] != null -> Outcome.Ended
                made != null && now() - made < FRESH_MS -> Outcome.Away(null)
                failed != null && failed.id == id && now() - failed.at < AGAIN_MS -> Outcome.Away(failed.why)
                else -> signInFor(s)
            }
        }
    }

    private suspend fun signInFor(s: UserSession): Outcome = try {
        val next = withContext(Signing) { signIn(s) }
        if (next.sessionId == s.sessionId) {
            Outcome.Away(null)
        } else {
            after[s.sessionId] = next
            born[next.sessionId] = now()
            failure = null
            Outcome.Renewed(newest(s))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e.passes()) {
            failure = Failure(s.sessionId, now(), e)
            Outcome.Away(e)
        } else {
            // Asked again, a refused password would only count towards WebUntis' lock-out.
            ended[s.sessionId] = Unit
            Outcome.Ended
        }
    }

    private fun Exception.passes(): Boolean = this is IOException || (this is AppError && (isNetwork || untisFault))

    /** Marks what a sign-in itself asks for: that never waits for another one. */
    object Signing : AbstractCoroutineContextElement(Key), CoroutineContext.Element

    private object Key : CoroutineContext.Key<Signing>

    /** The newest few, by session id; asked from every thread. */
    private class Recent<T : Any> {
        private val kept = object : LinkedHashMap<String, T>() {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, T>?): Boolean = size > KEPT
        }

        @Synchronized operator fun get(id: String): T? = kept[id]
        @Synchronized operator fun set(id: String, value: T) { kept[id] = value }
    }

    companion object {
        private const val KEPT = 8

        /** A session this new has not ended: what it is turned away for is something else. */
        const val FRESH_MS = 60_000L

        /** After no connection, the requests that failed along with it don't each try again. */
        const val AGAIN_MS = 10_000L
    }
}
