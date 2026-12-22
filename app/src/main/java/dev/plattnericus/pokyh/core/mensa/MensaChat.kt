package dev.plattnericus.pokyh.core.mensa

import android.os.Build
import android.os.SystemClock
import dev.plattnericus.pokyh.core.chat.ChatCrypto
import dev.plattnericus.pokyh.core.i18n.MensaRequestStrings
import dev.plattnericus.pokyh.data.backend.BackendClient
import dev.plattnericus.pokyh.data.backend.SseClient
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.ChatWireMessage
import dev.plattnericus.pokyh.data.model.ChatWireState
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.data.storage.ChatDevice
import dev.plattnericus.pokyh.data.storage.ChatKeyStore
import dev.plattnericus.pokyh.state.AppState
import java.io.IOException
import java.security.GeneralSecurityException
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A message as the chat shows it. */
data class ChatMessage(
    val id: String,
    val mine: Boolean,
    /** Null: this device cannot decrypt it. */
    val text: String?,
    val at: Instant,
    val edited: Boolean = false,
    val state: State,
    /** Why it didn't go out (with [State.Failed]). */
    val failure: ChatFailure? = null,
) {
    enum class State { Sending, Sent, Seen, Failed }
}

/** Why something in the chat didn't work, said in one sentence on the page. */
enum class ChatFailure {
    Offline, Server, Session, TooMany, Full, Closed, Key, Refused, Generic;

    fun text(t: MensaRequestStrings): String = when (this) {
        Offline -> t.chatErrOffline
        Server -> t.chatErrServer
        Session -> t.chatErrSession
        TooMany -> t.chatErrTooMany
        Full -> t.chatErrFull
        Closed -> t.chatErrClosed
        Key -> t.chatErrKey
        Refused -> t.chatErrRefused
        Generic -> t.chatErrGeneric
    }

    companion object {
        fun of(error: Throwable): ChatFailure {
            if (error is IOException || (error is AppError && error.isNetwork)) return Offline
            if (error is GeneralSecurityException) return Key
            if (error !is AppError) return Generic
            if (error.isSessionExpired || error.httpCode == 401) return Session
            return when (error.code) {
                "too_many_messages", "too_many_devices" -> TooMany
                "conversation_full" -> Full
                "no_request", "no_message" -> Closed
                "not_keyed", "not_a_participant", "already_keyed" -> Key
                "bad_cipher", "bad_id", "bad_wrap", "bad_key", "message_too_long" -> Refused
                else -> when (error.httpCode ?: 0) {
                    429 -> TooMany
                    404 -> Closed
                    400, 413, 422 -> Refused
                    in 500..599 -> Server
                    else -> Generic
                }
            }
        }
    }
}

/**
 * The conversation about the account's Mensa request with the team, end-to-end encrypted
 * ([ChatCrypto]): this device has its own key, the conversation's comes wrapped for it, and it
 * wraps that one in turn for devices that joined later. It exists only while the request does.
 * As iOS' `MensaChatStore`; used from the main thread.
 */
@Singleton
class MensaChat @Inject constructor(
    private val appState: AppState,
    private val backendClient: BackendClient,
    private val sseClient: SseClient,
    private val requests: MensaRequests,
    private val keys: ChatKeyStore,
) {
    data class UiState(
        val messages: List<ChatMessage> = emptyList(),
        val loaded: Boolean = false,
        val failure: ChatFailure? = null,
        /** The conversation has a key, and this device waits for another one to pass it on. */
        val keyPending: Boolean = false,
        val teamTyping: Boolean = false,
    )

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private var account = ""
    private var key: ByteArray? = null
    private var wire: ChatWireState? = null
    private var registered: String? = null
    private var lastKeyFailure: ChatFailure? = null
    private var lastTyping = 0L
    private val loading = Mutex()

    private suspend fun device(s: UserSession): ChatDevice {
        val device = keys.of(s.username)
        if (registered != device.id) {
            appState.withFreshApiToken { backendClient.registerChatDevice(device.id, device.publicKey, "${Build.MANUFACTURER} ${Build.MODEL}".trim(), it) }
            registered = device.id
        }
        return device
    }

    /** Loads the conversation; shown, the team's messages count as read. */
    suspend fun load() = loading.withLock { reload() }

    private suspend fun reload() {
        val s = appState.session.value ?: return fail(ChatFailure.Session)
        if (account != s.username) {
            forget()
            account = s.username
        }
        try {
            val device = device(s)
            val next = appState.withFreshApiToken { backendClient.mensaChat(device.id, it) }
            if (wire?.threadId != next.threadId) key = null
            if (key == null) key = next.key?.let { wrapped -> quietly { ChatCrypto.unwrap(wrapped, next.threadId, device.id, device.privateKey) } }
            wire = next
            key?.let { passOn(it, next) }

            val shown = next.messages.map { it.toMessage(next.threadId) }
            val ids = shown.mapTo(HashSet()) { it.id }
            _ui.update { ui ->
                // What could not go out yet stays, below the rest.
                val waiting = ui.messages.filter { (it.state == ChatMessage.State.Failed || it.state == ChatMessage.State.Sending) && it.id !in ids }
                ui.copy(messages = shown + waiting, loaded = true, failure = null, keyPending = next.keyed && key == null)
            }
            val read = next.unread == 0 || quietly { appState.withFreshApiToken { backendClient.readMensaChat(it) } } != null
            requests.chatStands(if (read) 0 else next.unread, next.messages.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(ChatFailure.of(e))
        }
    }

    private fun fail(why: ChatFailure) = _ui.update { it.copy(failure = why, loaded = true) }

    /** Devices that joined later get the key from this one. */
    private suspend fun passOn(key: ByteArray, chat: ChatWireState) {
        val wraps = wraps(key, chat, chat.participants.filter { it.id in chat.missing })
        if (wraps.isNotEmpty()) quietly { appState.withFreshApiToken { backendClient.addMensaChatWraps(wraps, it) } }
    }

    private fun wraps(key: ByteArray, chat: ChatWireState, devices: List<ChatWireState.Participant>): Map<String, ChatCrypto.WrappedKey> =
        devices.mapNotNull { p ->
            // A device whose public key isn't one is left out, not a reason for the others to wait.
            runCatching { p.id to ChatCrypto.wrap(key, chat.threadId, p.id, p.publicKey) }.getOrNull()
        }.toMap()

    private fun ChatWireMessage.toMessage(thread: String) = ChatMessage(
        id = id,
        mine = mine,
        text = key?.let { k ->
            cipher?.let { c ->
                val from = ChatCrypto.Side.entries.firstOrNull { it.wire == side } ?: return@let null
                runCatching { ChatCrypto.open(c, k, thread, id, from) }.getOrNull()
            }
        },
        at = runCatching { Instant.parse(createdAt) }.getOrDefault(Instant.now()),
        edited = editedAt != null,
        state = if (mine && !seen) ChatMessage.State.Sent else ChatMessage.State.Seen,
    )

    /** The conversation's key; the first message makes it, wrapped for every device of both sides. */
    private suspend fun ensureKey(s: UserSession): ByteArray? {
        key?.let { return it }
        val chat = wire?.takeUnless { it.keyed } ?: return null
        val made = ChatCrypto.newConversationKey()
        return try {
            appState.withFreshApiToken { backendClient.setMensaChatKey(keys.of(s.username).id, wraps(made, chat, chat.participants), it) }
            lastKeyFailure = null
            made.also { key = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The team made it at the same moment: that one is taken. Anything else is said on the message.
            lastKeyFailure = if ((e as? AppError)?.code == "already_keyed") null else ChatFailure.of(e)
            load()
            key
        }
    }

    /** Sends a message: shown at once, with a clock until the server has it. [retrying]: one that didn't go out. */
    suspend fun send(text: String, retrying: String? = null) {
        val body = MensaRequestRules.message(text) ?: return
        val id = retrying ?: UUID.randomUUID().toString()
        if (_ui.value.messages.any { it.id == id }) {
            mark(id, ChatMessage.State.Sending)
        } else {
            _ui.update { it.copy(messages = it.messages + ChatMessage(id, mine = true, text = body, at = Instant.now(), state = ChatMessage.State.Sending)) }
        }
        val s = appState.session.value ?: return mark(id, ChatMessage.State.Failed, ChatFailure.Session)
        if (wire == null) load()
        try {
            val key = ensureKey(s)
            val chat = wire
            if (key == null || chat == null) return mark(id, ChatMessage.State.Failed, lastKeyFailure ?: _ui.value.failure ?: ChatFailure.Key)
            val sealed = ChatCrypto.seal(body, key, chat.threadId, id, ChatCrypto.Side.User)
            appState.withFreshApiToken { backendClient.sendMensaChatMessage(id, sealed, it) }
            mark(id, ChatMessage.State.Sent)
        } catch (e: CancellationException) {
            mark(id, ChatMessage.State.Failed, ChatFailure.Generic)
            throw e
        } catch (e: Exception) {
            // Sent before, only the answer got lost.
            if ((e as? AppError)?.code == "message_exists") mark(id, ChatMessage.State.Sent) else mark(id, ChatMessage.State.Failed, ChatFailure.of(e))
        }
    }

    private fun mark(id: String, state: ChatMessage.State, why: ChatFailure? = null) = change(id) { it.copy(state = state, failure = why) }

    private fun change(id: String, with: (ChatMessage) -> ChatMessage) =
        _ui.update { ui -> ui.copy(messages = ui.messages.map { if (it.id == id) with(it) else it }) }

    /** Changes an own message's text, encrypted anew for the same id: null when it worked, else why not. */
    suspend fun edit(id: String, text: String): ChatFailure? {
        val body = MensaRequestRules.message(text) ?: return ChatFailure.Refused
        val chat = wire ?: return ChatFailure.Key
        val key = key ?: return ChatFailure.Key
        return try {
            val sealed = ChatCrypto.seal(body, key, chat.threadId, id, ChatCrypto.Side.User)
            appState.withFreshApiToken { backendClient.editMensaChatMessage(id, sealed, it) }
            change(id) { it.copy(text = body, edited = true) }
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ChatFailure.of(e)
        }
    }

    /** The team sees that something is being written, at most every few seconds; nothing is kept. */
    suspend fun typed() {
        val now = SystemClock.elapsedRealtime()
        if (wire == null || now - lastTyping < TYPING_EVERY_MS) return
        lastTyping = now
        quietly { appState.withFreshApiToken { backendClient.typingMensaChat(it) } }
    }

    /** Follows the account's live stream while the chat shows; reopened with a growing wait after a drop. */
    suspend fun follow() = coroutineScope {
        var typing: Job? = null
        var wait = RECONNECT_FIRST_MS
        while (true) {
            // Also catches up with what came while there was no stream.
            load()
            val started = SystemClock.elapsedRealtime()
            quietly {
                appState.withFreshApiToken { token ->
                    sseClient.sseMensaChat(token).collect { event ->
                        if (event.kind == "typing") {
                            if (event.fromTeam) {
                                typing?.cancel()
                                typing = launch {
                                    _ui.update { it.copy(teamTyping = true) }
                                    delay(TYPING_SHOWN_MS)
                                    _ui.update { it.copy(teamTyping = false) }
                                }
                            }
                        } else {
                            if (event.kind == "message" && event.fromTeam) {
                                typing?.cancel()
                                _ui.update { it.copy(teamTyping = false) }
                            }
                            load()
                        }
                    }
                }
            }
            if (SystemClock.elapsedRealtime() - started > RECONNECT_MOST_MS) wait = RECONNECT_FIRST_MS
            delay(wait)
            wait = (wait * 2).coerceAtMost(RECONNECT_MOST_MS)
        }
    }

    /** Nothing of the conversation stays: another account, or the request was withdrawn. */
    fun forget() {
        key = null
        wire = null
        registered = null
        account = ""
        lastKeyFailure = null
        _ui.value = UiState()
    }

    private suspend fun <T> quietly(work: suspend () -> T): T? = try {
        work()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val TYPING_EVERY_MS = 3_000L
        const val TYPING_SHOWN_MS = 6_000L
        const val RECONNECT_FIRST_MS = 1_000L
        const val RECONNECT_MOST_MS = 30_000L
    }
}
