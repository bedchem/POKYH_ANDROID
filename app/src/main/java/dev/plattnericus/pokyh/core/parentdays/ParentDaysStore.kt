package dev.plattnericus.pokyh.core.parentdays

import dev.plattnericus.pokyh.core.diagnostics.CrashLog
import dev.plattnericus.pokyh.data.model.ParentDay
import dev.plattnericus.pokyh.data.model.ParentDayState
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.data.storage.OfflineStore
import dev.plattnericus.pokyh.data.untis.UntisClient
import dev.plattnericus.pokyh.state.AppState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer

/**
 * The parent-teacher days ("Sprechtage") that are coming up, for Home, the School tab, the search and
 * their own page. Only read from WebUntis, and only for accounts that have it; the last answer stays
 * on the phone, so Home has them in its first frame.
 */
@Singleton
class ParentDaysStore @Inject constructor(
    private val appState: AppState,
    private val untisClient: UntisClient,
    private val offlineStore: OfflineStore,
) {
    /** A day and what to say about it now. */
    data class Coming(val day: ParentDay, val state: ParentDayState)

    data class State(
        val days: List<Coming> = emptyList(),
        /** WebUntis has said it, now or earlier: no days means there are none. */
        val known: Boolean = false,
        /** It could not be asked, and nothing is stored either. */
        val failed: Boolean = false,
    )

    private data class Read(val days: List<ParentDay> = emptyList(), val known: Boolean = false, val failed: Boolean = false)

    // A failure in work started here is logged, never the end of the app.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + CrashLog.background)
    private val read = MutableStateFlow(Read())
    private val clock = MutableStateFlow(ParentDay.now())

    /** Changes only when a day comes, goes or its registration moves on, not with every minute. */
    val state: StateFlow<State> = combine(read, clock) { r, now ->
        State(r.days.filterNot { it.isOver(now) }.map { Coming(it, it.stateAt(now)) }, r.known, r.failed)
    }.stateIn(scope, SharingStarted.Eagerly, State())

    private val serializer = ListSerializer(ParentDay.serializer())
    private var owner: String? = null
    private var asking: Job? = null
    private var askedAt = 0L

    init {
        scope.launch {
            appState.session.map { it?.let(::keyOf) }.distinctUntilChanged().collectLatest { key ->
                owner = key
                asking?.cancel()
                asking = null
                askedAt = 0L
                val stored = key?.let { offlineStore.now<List<ParentDay>>(it) ?: offlineStore.peek(it, serializer) }
                read.value = Read(stored?.value.orEmpty(), known = stored != null)
            }
        }
        // While one can register: whoever comes back to the app may have done so in WebUntis just now.
        scope.launch {
            appState.shown.collect { shown ->
                val open = state.value.days.any { it.state == ParentDayState.Open || it.state == ParentDayState.Registered }
                if (shown && open && System.currentTimeMillis() - askedAt > OPEN_AGAIN_MS) launch { load(force = true) }
            }
        }
        // While the app is open and a day is near, its registration opens and closes by the clock.
        scope.launch {
            combine(appState.shown, read) { shown, r -> shown && r.days.isNotEmpty() }.distinctUntilChanged().collectLatest { look ->
                while (look) {
                    clock.value = ParentDay.now()
                    delay(LOOK_MS)
                }
            }
        }
    }

    /** Null for accounts without WebUntis, which has the days. */
    private fun keyOf(s: UserSession): String? = if (s.hasUntis && !s.isRegister) "parentdays-${s.username.trim().lowercase()}" else null

    /**
     * Asks WebUntis, at most every ten minutes unless [force]d. Quiet: without an answer the last one
     * stays, and it never signs anyone out.
     */
    suspend fun load(force: Boolean = false) = withContext(Dispatchers.Main.immediate) {
        val session = appState.session.value ?: return@withContext
        val key = keyOf(session) ?: return@withContext
        if (!force && read.value.known && System.currentTimeMillis() - askedAt < AGAIN_MS) return@withContext
        val job = asking?.takeIf { it.isActive } ?: scope.launch { ask(session, key) }.also { asking = it }
        job.join()
    }

    private suspend fun ask(session: UserSession, key: String) {
        try {
            val answer = offlineStore.load(key, serializer) { untisClient.parentDays(session) }
            if (owner != key) return
            clock.value = ParentDay.now()
            read.value = Read(answer.value, known = true)
            if (!answer.stale) askedAt = System.currentTimeMillis()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (owner == key && !read.value.known) read.value = Read(failed = true)
        }
    }

    /** The debug gallery's sample days (src/debug), until WebUntis says something else. */
    @androidx.annotation.VisibleForTesting
    internal fun show(days: List<ParentDay>) {
        read.value = Read(days, known = true)
    }

    private companion object {
        const val AGAIN_MS = 10 * 60_000L
        const val OPEN_AGAIN_MS = 15_000L
        const val LOOK_MS = 15_000L
    }
}
