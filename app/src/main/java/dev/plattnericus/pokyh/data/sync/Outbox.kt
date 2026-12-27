package dev.plattnericus.pokyh.data.sync

import dev.plattnericus.pokyh.state.Feedback
import dev.plattnericus.pokyh.core.calm.Work
import dev.plattnericus.pokyh.core.status.NetworkMonitor
import dev.plattnericus.pokyh.core.widgets.WidgetDataBridge
import dev.plattnericus.pokyh.data.backend.BackendClient
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.storage.DiskCache
import dev.plattnericus.pokyh.state.AppState
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/** A Todo or Erinnerung created without a server to send it to. */
@Serializable
data class OutboxItem(
    val id: String,
    /** The account it was created in — only that account's session may send it. */
    val username: String,
    val kind: Kind,
    val title: String,
    /** Todo `details` / Erinnerung `body`. */
    val text: String,
    /** Todo `dueAt` / Erinnerung `remindAt`. */
    val date: String?,
    val createdAt: Long,
) {
    @Serializable
    enum class Kind {
        Todo,
        Reminder,

        /** A to-do ticked off in the widget; [text] is its id. */
        Tick,
    }
}

/**
 * New Todos and Erinnerungen that are waiting for a connection.
 *
 * **Sending does not depend on a screen being open.** The outbox watches the session and the
 * network itself: the moment there is a POKYH token (an offline session upgrading, or a normal
 * sign-in) or the phone comes back online, it sends whatever is queued for that account. The
 * screens only read [pending] to show the queued items in their lists.
 *
 * Persisted on disk, so a queued item survives the app being closed before the internet returns.
 * A request the server *rejects* is dropped rather than retried forever — only a connection
 * failure keeps an item queued.
 */
@Singleton
class Outbox @Inject constructor(
    private val diskCache: DiskCache,
    private val backendClient: BackendClient,
    private val appState: AppState,
    private val networkMonitor: NetworkMonitor,
    private val widgets: WidgetDataBridge,
) {
    // A failure in work started here is logged, never the end of the app.
    private val scope = CoroutineScope(SupervisorJob() + Work.waiting + dev.plattnericus.pokyh.core.diagnostics.CrashLog.background)
    private val mutex = Mutex()
    private val serializer = ListSerializer(OutboxItem.serializer())

    private val _pending = MutableStateFlow<List<OutboxItem>>(emptyList())
    val pending: StateFlow<List<OutboxItem>> = _pending.asStateFlow()

    private var started = false

    /** Called once from the Application. Loads the queue and starts watching for a chance to send. */
    fun start() {
        if (started) return
        started = true
        scope.launch {
            mutex.withLock { restore() }
            // The lock counts too: what was refused behind it waits to be said (see [flush]).
            combine(appState.session, networkMonitor.online, appState.phase) { s, online, phase -> Triple(s?.username to phase, s?.apiToken, online) }
                .distinctUntilChanged()
                .collect { (_, token, online) -> if (token != null && online) flush() }
        }
    }

    private var restored = false

    /** The stored queue, before anything is added to it: a widget can wake the app with a tick. */
    private suspend fun restore() {
        if (restored) return
        _pending.value = diskCache.read(KEY, serializer).orEmpty()
        restored = true
    }

    /** Stored before it returns: the process a widget woke may not live much longer. */
    suspend fun tickTodo(username: String, id: String) {
        val item = OutboxItem(UUID.randomUUID().toString(), username.trim().lowercase(), OutboxItem.Kind.Tick, "", id, null, System.currentTimeMillis())
        mutex.withLock {
            restore()
            persist(_pending.value + item)
        }
        flush()
    }

    fun enqueue(kind: OutboxItem.Kind, username: String, title: String, text: String, date: String?) {
        val item = OutboxItem(
            id = UUID.randomUUID().toString(),
            username = username.trim().lowercase(),
            kind = kind,
            title = title,
            text = text,
            date = date,
            createdAt = System.currentTimeMillis(),
        )
        scope.launch {
            mutex.withLock {
                restore()
                persist(_pending.value + item)
            }
            // Maybe the connection is already back — no reason to wait for the next change.
            flush()
        }
    }

    fun remove(id: String) {
        scope.launch {
            mutex.withLock {
                restore()
                persist(_pending.value.filterNot { it.id == id })
            }
        }
    }

    /** Send everything queued for the signed-in account. Safe to call any time. */
    fun flush() {
        scope.launch {
            val sent = mutex.withLock {
                restore()
                sendQueued()
            }
            if (sent > 0) Feedback.done { it.queuedSent(sent) }
        }
    }

    /** How many entries went out; none where one was refused, that weighs more and says so itself. */
    private suspend fun sendQueued(): Int {
        val session = appState.session.value ?: return 0
        val token = session.apiToken ?: return 0
        val mine = _pending.value.filter { it.username == session.username.trim().lowercase() }
        var sent = 0
        var refused = false
        for (item in mine) {
            try {
                when (item.kind) {
                    OutboxItem.Kind.Todo ->
                        backendClient.createTodo(session.username, item.title, item.text, item.date, token)
                    OutboxItem.Kind.Reminder -> {
                        // No class yet (still resolving, or none at all): keep it for later.
                        val classId = session.classId ?: continue
                        backendClient.createReminder(classId, item.title, item.text, item.date.orEmpty(), token)
                    }
                    OutboxItem.Kind.Tick ->
                        backendClient.updateTodo(session.username, item.text, true, token, java.time.Instant.ofEpochMilli(item.createdAt).toString())
                }
                // A tick in the widget isn't something written offline.
                if (item.kind != OutboxItem.Kind.Tick) sent++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e.isConnectionProblem()) break // still offline — keep the rest
                // The sign-in ran out and could not be renewed now: not a refusal of the
                // item. Kept for the next token, which starts another flush.
                if ((e as? AppError)?.httpCode == 401) break
                // Rejected by the server: dropped rather than retried forever, and said.
                if (item.kind == OutboxItem.Kind.Tick) {
                    widgets.untickTodo(item.text)
                    Feedback.failed(e) { it.notSaved }
                } else {
                    // Locked: nobody would see that it was refused. The next round says it.
                    if (Feedback.isLocked) continue
                    refused = true
                    Feedback.failed(e) { it.queuedRefused(item.title) }
                }
            }
            persist(_pending.value.filterNot { it.id == item.id })
        }
        return if (refused) 0 else sent
    }

    /** "Alle Daten löschen" — the queue goes with everything else. */
    fun clear() {
        scope.launch { mutex.withLock { persist(emptyList()) } }
    }

    private suspend fun persist(list: List<OutboxItem>) {
        _pending.value = list
        diskCache.write(KEY, list, serializer)
    }

    /** Worth retrying later: no connection, the server is struggling, or the token expired
     * (a fresh sign-in brings a new one). Anything else is the request itself being refused. */
    private fun Throwable.isConnectionProblem(): Boolean {
        if (this is IOException) return true
        if (this !is AppError) return false
        val code = httpCode
        return isNetwork || code == null || code >= 500 || code == 401 || code == 408 || code == 429
    }

    companion object {
        /** File name `outbox_v1.json` — "Cache leeren" keeps it (it is not a cache). */
        const val KEY = "outbox-v1"
    }
}
