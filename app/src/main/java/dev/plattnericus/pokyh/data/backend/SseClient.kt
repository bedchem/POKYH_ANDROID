package dev.plattnericus.pokyh.data.backend

import dev.plattnericus.pokyh.data.network.SharedAnswers
import java.util.concurrent.TimeUnit
import okhttp3.Dispatcher
import dev.plattnericus.pokyh.BuildConfig
import dev.plattnericus.pokyh.data.model.ApiComment
import dev.plattnericus.pokyh.data.model.ApiReminder
import dev.plattnericus.pokyh.data.model.ApiTodo
import dev.plattnericus.pokyh.data.model.DishCommentCounts
import dev.plattnericus.pokyh.data.model.DishRatingEvent
import dev.plattnericus.pokyh.data.model.DishRatingsResponse
import dev.plattnericus.pokyh.core.status.PokyhService
import dev.plattnericus.pokyh.core.status.ServiceWatch
import dev.plattnericus.pokyh.data.network.Config
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Live-Updates via Server-Sent Events (POKYH-Backend, kein iOS-Pendant — reines
 * Android-Feature). Baut pro Aufruf eine eigene [EventSource]-Verbindung auf; kein
 * eigenes Reconnect/Backoff jenseits dessen, was OkHttp's `EventSource` bereits mitbringt
 * — bei endgültigem Fehler wird der Flow geschlossen, Aufrufer starten durch erneutes
 * Sammeln (`collect`) neu.
 */
@Singleton
class SseClient @Inject constructor(
    okHttpClient: OkHttpClient,
    private val backendClient: BackendClient,
    private val watch: ServiceWatch,
) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Streams stay open, so they have a dispatcher of their own: on the shared one they took the
     * places OkHttp allows per host, and a comment or a rating waited until a stream broke off.
     * The backend's heartbeat comes every 30 s, so a stream may be silent for longer than that.
     */
    private val factory = EventSources.createFactory(
        okHttpClient.newBuilder()
            .dispatcher(Dispatcher().apply { maxRequestsPerHost = 64 })
            .readTimeout(75, TimeUnit.SECONDS)
            .build(),
    )

    private class Unauthorized : Exception()

    fun sseTodos(token: String): Flow<List<ApiTodo>> =
        reconnecting(token) { t -> connect(Config.Routes.sseTodos, t) { json.decodeFromString(it) } }

    fun sseReminders(classId: String, token: String): Flow<List<ApiReminder>> =
        reconnecting(token) { t -> connect(Config.Routes.sseReminders(classId), t) { json.decodeFromString(it) } }

    fun sseReminderComments(reminderId: String, token: String): Flow<List<ApiComment>> =
        reconnecting(token) { t -> connect(Config.Routes.sseReminderComments(reminderId), t) { json.decodeFromString(it) } }

    fun sseDishRatings(dishId: String, token: String): Flow<DishRatingsResponse> =
        reconnecting(token) { t -> connect(Config.Routes.sseDishRatings(dishId), t) { json.decodeFromString(it) } }

    fun sseDishComments(dishId: String, token: String): Flow<List<ApiComment>> =
        reconnecting(token) { t -> connect(Config.Routes.sseDishComments(dishId), t) { json.decodeFromString(it) } }

    /** How many comments the dishes of the own menu have, whenever that changes — web or app. */
    fun sseDishCommentCounts(token: String): Flow<DishCommentCounts> =
        reconnecting(token) { t -> connect(Config.Routes.sseDishCommentCounts, t) { json.decodeFromString(it) } }

    /** What moderators decided about the account, on connect and whenever it changes. */
    fun sseAccount(token: String): Flow<dev.plattnericus.pokyh.data.model.ApiStanding> =
        reconnecting(token) { t -> connect(Config.Routes.sseAccount, t, event = "standing") { json.decodeFromString(it) } }

    /** What happens in the chat about the account's Mensa request; ends with the connection. */
    fun sseMensaChat(token: String): Flow<dev.plattnericus.pokyh.data.model.MensaChatEvent> =
        connect(Config.Routes.sseAccount, token, event = "mensaChat") { json.decodeFromString(it) }

    /** Ratings of every dish, whenever anyone votes — web or app. */
    fun sseAllDishRatings(token: String): Flow<DishRatingEvent> =
        reconnecting(token) { t -> connect(Config.Routes.sseAllDishRatings, t) { json.decodeFromString(it) } }

    /**
     * Mensa votes and comments must keep arriving live: a dropped connection (network switch,
     * server restart) is reopened with backoff instead of ending the stream for good.
     * An access token that ran out (after an hour) is renewed first.
     * Cancellation of the collector still ends it.
     */
    private fun <T> reconnecting(token: String, open: (token: String) -> Flow<T>): Flow<T> = flow {
        var backoffMs = 1_000L
        var current = token
        while (true) {
            try {
                open(current).collect {
                    backoffMs = 1_000L
                    emit(it)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Unauthorized) {
                backendClient.tokenRenewal?.invoke(current)?.let { current = it }
            } catch (_: Throwable) {
                // fall through to the retry
            }
            // At once when the server is back.
            withTimeoutOrNull(backoffMs) { watch.back.first { it == PokyhService.BACKEND } }
            backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
        }
    }

    /**
     * One connection to `Config.backendURL + path`. The named events (`event: <name>`) are read
     * with [decode], only those named [event] where a stream carries several; unnamed ones are
     * heartbeats. The token goes in the headers, not in the address, where logs would keep it.
     */
    private fun <T> connect(path: String, token: String, event: String? = null, decode: (String) -> T): Flow<T> = callbackFlow {
        val request = Request.Builder()
            .url(Config.backendURL + path)
            .header("Accept", "text/event-stream")
            .header("X-API-Key", BuildConfig.BACKEND_API_KEY)
            .header("Authorization", "Bearer $token")
            .build()
        val listener = object : EventSourceListener() {
            /** The first event only says how things stand; each one after it that something changed. */
            private var started = false

            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                if (type == null) return
                if (started) SharedAnswers.forget(request.url.host)
                started = true
                if (event != null && type != event) return
                val value = runCatching { decode(data) }.getOrNull() ?: return
                trySend(value)
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                close(if (response?.code == 401) Unauthorized() else t)
            }

            override fun onClosed(eventSource: EventSource) {
                close()
            }
        }
        val eventSource = factory.newEventSource(request, listener)
        awaitClose { eventSource.cancel() }
    }
}
