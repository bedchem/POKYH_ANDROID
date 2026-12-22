package dev.plattnericus.pokyh.data.backend

import dev.plattnericus.pokyh.BuildConfig
import dev.plattnericus.pokyh.data.model.ApiComment
import dev.plattnericus.pokyh.data.model.ApiReminder
import dev.plattnericus.pokyh.data.model.ApiTodo
import dev.plattnericus.pokyh.data.model.DishCommentCounts
import dev.plattnericus.pokyh.data.model.DishRatingEvent
import dev.plattnericus.pokyh.data.model.DishRatingsResponse
import dev.plattnericus.pokyh.data.network.Config
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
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
    private val okHttpClient: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val factory = EventSources.createFactory(okHttpClient)

    fun sseTodos(token: String): Flow<List<ApiTodo>> =
        connect(Config.Routes.sseTodos, token) { json.decodeFromString(it) }

    fun sseReminders(classId: String, token: String): Flow<List<ApiReminder>> =
        connect(Config.Routes.sseReminders(classId), token) { json.decodeFromString(it) }

    fun sseReminderComments(reminderId: String, token: String): Flow<List<ApiComment>> =
        reconnecting { connect(Config.Routes.sseReminderComments(reminderId), token) { json.decodeFromString(it) } }

    fun sseDishRatings(dishId: String, token: String): Flow<DishRatingsResponse> =
        reconnecting { connect(Config.Routes.sseDishRatings(dishId), token) { json.decodeFromString(it) } }

    fun sseDishComments(dishId: String, token: String): Flow<List<ApiComment>> =
        reconnecting { connect(Config.Routes.sseDishComments(dishId), token) { json.decodeFromString(it) } }

    /** How many comments the dishes of the own menu have, whenever that changes — web or app. */
    fun sseDishCommentCounts(token: String): Flow<DishCommentCounts> =
        reconnecting { connect(Config.Routes.sseDishCommentCounts, token) { json.decodeFromString(it) } }

    /** What moderators decided about the account, on connect and whenever it changes. */
    fun sseAccount(token: String): Flow<dev.plattnericus.pokyh.data.model.ApiStanding> =
        reconnecting { connect(Config.Routes.sseAccount, token, event = "standing") { json.decodeFromString(it) } }

    /** What happens in the chat about the account's Mensa request; ends with the connection. */
    fun sseMensaChat(token: String): Flow<dev.plattnericus.pokyh.data.model.MensaChatEvent> =
        connect(Config.Routes.sseAccount, token, event = "mensaChat") { json.decodeFromString(it) }

    /** Ratings of every dish, whenever anyone votes — web or app. */
    fun sseAllDishRatings(token: String): Flow<DishRatingEvent> =
        reconnecting { connect(Config.Routes.sseAllDishRatings, token) { json.decodeFromString(it) } }

    /**
     * Mensa votes and comments must keep arriving live: a dropped connection (network switch,
     * server restart) is reopened with backoff instead of ending the stream for good.
     * Cancellation of the collector still ends it.
     */
    private fun <T> reconnecting(open: () -> Flow<T>): Flow<T> = flow {
        var backoffMs = 1_000L
        while (true) {
            try {
                open().collect {
                    backoffMs = 1_000L
                    emit(it)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // fall through to the retry
            }
            delay(backoffMs)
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
            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                if (type == null || (event != null && type != event)) return
                val value = runCatching { decode(data) }.getOrNull() ?: return
                trySend(value)
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                close(t)
            }

            override fun onClosed(eventSource: EventSource) {
                close()
            }
        }
        val eventSource = factory.newEventSource(request, listener)
        awaitClose { eventSource.cancel() }
    }
}
