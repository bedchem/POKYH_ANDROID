package dev.plattnericus.pokyh.data.backend

import dev.plattnericus.pokyh.state.Feedback
import dev.plattnericus.pokyh.core.calm.Work
import dev.plattnericus.pokyh.core.consent.BackgroundAnswer
import okhttp3.ResponseBody.Companion.toResponseBody
import dev.plattnericus.pokyh.BuildConfig
import dev.plattnericus.pokyh.core.art.ArtStyle
import dev.plattnericus.pokyh.core.util.TtlCache
import dev.plattnericus.pokyh.core.push.PushAddress
import dev.plattnericus.pokyh.data.model.ApiAccountActivity
import dev.plattnericus.pokyh.data.model.ApiClass
import dev.plattnericus.pokyh.data.model.ApiComment
import dev.plattnericus.pokyh.data.model.ApiErrorBody
import dev.plattnericus.pokyh.data.model.ApiStanding
import dev.plattnericus.pokyh.data.model.ApiOutage

import dev.plattnericus.pokyh.data.model.ApiNotifyChoices
import dev.plattnericus.pokyh.data.model.ApiPopup
import dev.plattnericus.pokyh.data.model.ApiSiteLook
import dev.plattnericus.pokyh.data.model.ApiSocialFeed
import dev.plattnericus.pokyh.data.model.ApiSocialItem
import dev.plattnericus.pokyh.data.model.ApiPopupsResponse
import dev.plattnericus.pokyh.data.model.ApiReminder
import dev.plattnericus.pokyh.data.model.ApiTodo
import dev.plattnericus.pokyh.data.model.ApiUser
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.AuthResponse
import dev.plattnericus.pokyh.data.model.Dish
import dev.plattnericus.pokyh.data.model.DishRatingsData
import dev.plattnericus.pokyh.data.model.DishRatingsResponse
import dev.plattnericus.pokyh.core.chat.ChatCrypto
import dev.plattnericus.pokyh.data.model.ChatWireState
import dev.plattnericus.pokyh.data.model.MensaRequestFields
import dev.plattnericus.pokyh.data.model.MensaRequestState
import dev.plattnericus.pokyh.data.model.MenuResponse
import dev.plattnericus.pokyh.data.model.toDomain
import dev.plattnericus.pokyh.data.network.Config
import dev.plattnericus.pokyh.core.status.PokyhService
import dev.plattnericus.pokyh.core.status.ServiceHealth
import dev.plattnericus.pokyh.data.storage.DiskCache
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.putJsonObject
import kotlin.math.roundToLong
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** POKYH-Backend-Client (api.pokyh.com): App-Auth, Todos, Erinnerungen, Klasse, Mensa. */
@Singleton
class BackendClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val diskCache: DiskCache,
    private val serviceHealth: ServiceHealth,
) {
    private val json = Json { ignoreUnknownKeys = true }
    /** For bodies the server reads field by field: empty and default ones are sent as well. */
    private val encodeAll = Json { encodeDefaults = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    // ── Auth ─────────────────────────────────────────────────────────────────

    /** Ergebnis des Server-zu-Server-Logins (mit Diagnose für die UI). */
    sealed interface UntisLoginResult {
        data class Ok(val token: String, val refresh: String) : UntisLoginResult
        /** The WebUntis session handed over has ended: sign in to WebUntis again, then once more here. */
        data object UntisSessionExpired : UntisLoginResult
        /** The backend could not reach WebUntis to check the session: the refresh token keeps the POKYH session going for now. */
        data class UntisUnavailable(val message: String) : UntisLoginResult
        /** HTTP-/Netzwerkfehler (Meldung). */
        data class Failed(val message: String) : UntisLoginResult
        /**
         * Dieses Gerät wurde von woanders abgemeldet (Website → Geräte & Anmeldungen, ein Admin).
         * Nur bei einer automatischen Anmeldung ([loginWithUntis] mit `renewal`): die Person
         * muss sich neu anmelden.
         */
        data class Revoked(val message: String) : UntisLoginResult
    }

    @Serializable
    private data class UntisLoginResponse(val token: String, val refreshToken: String)

    /**
     * Sign-in at the backend after the WebUntis sign-in, with the app's WebUntis session
     * ([untisSessionId], its JSESSIONID): the backend asks WebUntis itself whose it is and which
     * class the account belongs to; nothing the app works out counts (as on iOS). The server key
     * ships in every app and proves nothing on its own. `role = "parent"` only ever makes a new
     * account a parent's (own to-dos, the class name only, no reminders, an invisible member).
     *
     * [renewal]: die App meldet sich mit dem gespeicherten Passwort selbst wieder an (Start,
     * Fingerabdruck, Wiederverbinden) — keine Anmeldung durch die Person. Sie zählt nicht im
     * Anmeldeverlauf, und für ein von woanders abgemeldetes Gerät lehnt das Backend sie ab
     * ([UntisLoginResult.Revoked]).
     */
    suspend fun loginWithUntis(
        username: String,
        untisSessionId: String,
        role: String = "student",
        renewal: Boolean = false,
        /** The WebUntis school the account was checked at; the default one is left out (the backend's own). */
        school: dev.plattnericus.pokyh.data.model.School? = null,
        /** "office": signed in with the app key (Office 365), for the account's sign-ins. */
        method: String? = null,
    ): UntisLoginResult {
        if (untisSessionId.isBlank()) return UntisLoginResult.UntisSessionExpired
        val body = buildJsonObject {
            put("username", username)
            put("untisSessionId", untisSessionId)
            put("role", role)
            put("renewal", renewal)
            if (method != null) put("method", method)
            if (school != null && school != dev.plattnericus.pokyh.data.model.School.Default) {
                put("school", school.loginName)
                put("schoolName", school.name)
                put("schoolServer", school.server)
            }
        }
        val request = Request.Builder()
            .url(Config.backendURL + Config.Routes.authLogin)
            .header("Content-Type", "application/json")
            .header("X-Server-Key", BuildConfig.BACKEND_SERVER_KEY)
            .header("X-API-Key", BuildConfig.BACKEND_API_KEY)
            .post(body.toString().toRequestBody(jsonMediaType))
            .build()
        val response = try {
            execute(request)
        } catch (e: IOException) {
            return UntisLoginResult.Failed(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.noConnection)
        }
        return response.use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val body = runCatching { json.decodeFromString<ApiErrorBody>(text) }.getOrNull()
                val message = body?.error ?: "HTTP ${resp.code}"
                return@use when (body?.code) {
                    "session_revoked" -> UntisLoginResult.Revoked(message)
                    "untis_session_invalid" -> UntisLoginResult.UntisSessionExpired
                    "webuntis_unavailable" -> UntisLoginResult.UntisUnavailable(message)
                    else -> UntisLoginResult.Failed(message)
                }
            }
            val parsed = runCatching { json.decodeFromString<UntisLoginResponse>(text) }.getOrNull()
                ?: return@use UntisLoginResult.Failed(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.badAnswer)
            UntisLoginResult.Ok(parsed.token, parsed.refreshToken)
        }
    }

    /** New tokens for the device's POKYH session from its refresh token; null when it is no longer valid. */
    suspend fun refresh(refreshToken: String): Pair<String, String>? = runCatching {
        val body = buildJsonObject { put("refreshToken", refreshToken) }
        decode<UntisLoginResponse>(request("/auth/refresh", method = "POST", jsonBody = body.toString()))
    }.getOrNull()?.let { it.token to it.refreshToken }

    /** Direkter App-Login (Nicht-Untis-Konto): Benutzername + Passwort. */
    suspend fun login(username: String, password: String): AuthResponse {
        val body = buildJsonObject {
            put("username", username.lowercase())
            put("password", password)
        }
        return decode(request(Config.Routes.authLogin, method = "POST", jsonBody = body.toString()))
    }

    suspend fun register(username: String, password: String): AuthResponse {
        val body = buildJsonObject {
            put("username", username.lowercase())
            put("password", password)
        }
        return decode(request(Config.Routes.authRegister, method = "POST", jsonBody = body.toString()))
    }

    suspend fun me(token: String): ApiUser = decode(request(Config.Routes.authMe, token = token))

    /**
     * Deletes the POKYH account and what the backend keeps about it; every device is signed out.
     * The WebUntis account stays. A 404 means a backend from before this existed: the route
     * answers 204 even for an account that's already gone.
     */
    suspend fun deleteAccount(token: String) {
        request("/users/me", method = "DELETE", token = token)
    }

    // ── Datenschutz (backend routes/privacy.ts, users/me/export) ──

    @Serializable
    data class PrivacyStatus(
        val acknowledgedVersion: String? = null,
        val acknowledgedAt: String? = null,
        val usageStats: Boolean = false,
        val usageStatsAt: String? = null,
    )

    suspend fun privacyStatus(token: String): PrivacyStatus = decode(request("/privacy/status", token = token))

    /** Gives or withdraws the consent to the personal usage statistics. */
    suspend fun setUsageStats(enabled: Boolean, token: String) {
        request("/privacy/usage-stats", method = "PUT", token = token, jsonBody = buildJsonObject { put("enabled", enabled) }.toString())
    }

    /** Everything POKYH keeps about the account, as one JSON file. */
    suspend fun exportData(token: String): String = request("/users/me/export", token = token)

    // ── Geräte & Anmeldungen (backend routes/auth.ts /sessions, /login-history) ──

    /** A device signed in to the account. */
    @Serializable
    data class DeviceSession(
        val id: String,
        val current: Boolean = false,
        val client: String = "other",
        val platform: String = "other",
        val os: String = "",
        val browser: String = "",
        val model: String = "",
        val ip: String? = null,
        val country: String = "",
        val region: String? = null,
        val city: String? = null,
        val createdAt: String = "",
        val lastUsedAt: String = "",
    )

    /** One sign-in of the account. */
    @Serializable
    data class LoginEntry(
        val id: String,
        val at: String = "",
        val method: String = "",
        val client: String = "other",
        val platform: String = "other",
        val os: String = "",
        val browser: String = "",
        val model: String = "",
        val ip: String? = null,
        val country: String = "",
        val region: String? = null,
        val city: String? = null,
    )

    @Serializable
    private data class DeviceSessions(val sessions: List<DeviceSession> = emptyList())

    @Serializable
    data class LoginHistory(val logins: List<LoginEntry> = emptyList(), val keptDays: Int = 0)

    suspend fun deviceSessions(token: String): List<DeviceSession> =
        decode<DeviceSessions>(request("/auth/sessions", token = token)).sessions

    suspend fun signOutDevice(id: String, token: String) {
        request("/auth/sessions/" + id.urlEncoded(), method = "DELETE", token = token)
    }

    suspend fun signOutOtherDevices(token: String) {
        request("/auth/sessions/sign-out-others", method = "POST", token = token)
    }

    suspend fun loginHistory(token: String): LoginHistory = decode(request("/auth/login-history", token = token))

    // ── Am Computer anmelden (QR-Code der Website, backend services/qrLogin.ts) ──

    /** The website waiting for a scanned code: its device, place and address, as the backend saw them. */
    @Serializable
    data class QrLoginInfo(
        val label: String = "",
        val client: String = "web",
        val platform: String = "other",
        val ip: String? = null,
        val place: String = "",
        val expiresAt: String = "",
    )

    /** `null`: the code ran out (two minutes) or was used already. */
    suspend fun qrLoginInfo(code: String, token: String): QrLoginInfo? = try {
        decode(request("/auth/qr/${code.urlEncoded()}", token = token))
    } catch (e: AppError) {
        if (e.httpCode == 404) null else throw e
    }

    /**
     * Lets the website sign in as this account. [sessionId]: the app's own WebUntis session, which
     * the website takes over (no authenticator code needed); [password], where the app keeps it,
     * renews the website's sign-in later. `false`: the code ran out meanwhile.
     */
    suspend fun approveQrLogin(
        code: String,
        token: String,
        username: String,
        password: String?,
        sessionId: String?,
        school: Pair<String, String>?,
    ): Boolean {
        val body = buildJsonObject {
            put("username", username)
            if (!password.isNullOrEmpty()) put("password", password)
            if (!sessionId.isNullOrBlank()) put("sessionId", sessionId)
            if (school != null) {
                put("school", buildJsonObject {
                    put("loginName", school.first)
                    put("server", school.second)
                })
            }
        }
        return try {
            request("/auth/qr/${code.urlEncoded()}/approve", method = "POST", token = token, jsonBody = body.toString())
            true
        } catch (e: AppError) {
            if (e.httpCode == 404) false else throw e
        }
    }

    // ── Todos ────────────────────────────────────────────────────────────────

    suspend fun todos(username: String, token: String): List<ApiTodo> =
        decode(request(Config.Routes.todos(username.urlEncoded()), token = token))

    suspend fun createTodo(username: String, title: String, details: String, dueAt: String?, token: String): ApiTodo {
        val body = buildJsonObject {
            put("title", title)
            put("details", details)
            if (dueAt != null) put("dueAt", dueAt)
        }
        return decode(
            request(Config.Routes.todos(username.urlEncoded()), method = "POST", token = token, jsonBody = body.toString()),
        )
    }

    suspend fun updateTodo(username: String, id: String, done: Boolean, token: String, doneAt: String? = null) {
        val body = buildJsonObject {
            put("done", done)
            // When it was ticked off, as the web sends it: done items leave the list a day later.
            put("doneAt", doneAt?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
        }
        request(
            Config.Routes.todos(username.urlEncoded()) + "/" + id,
            method = "PATCH",
            token = token,
            jsonBody = body.toString(),
        )
    }

    /** Changes a to-do's title, details and due time; every device of the account sees it at once (SSE). */
    suspend fun editTodo(username: String, id: String, title: String, details: String, dueAt: String?, token: String) {
        val body = buildJsonObject {
            put("title", title)
            put("details", details)
            put("dueAt", dueAt?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: kotlinx.serialization.json.JsonNull)
        }
        request(Config.Routes.todos(username.urlEncoded()) + "/" + id, method = "PATCH", token = token, jsonBody = body.toString())
    }

    suspend fun deleteTodo(username: String, id: String, token: String) {
        request(Config.Routes.todos(username.urlEncoded()) + "/" + id, method = "DELETE", token = token)
    }

    // ── Klasse / Erinnerungen ───────────────────────────────────────────────

    suspend fun myClass(token: String): ApiClass? {
        val text = try {
            request(Config.Routes.classesMine, token = token)
        } catch (e: AppError) {
            return null
        }
        if (text.isBlank() || text == "null") return null
        return runCatching { decode<ApiClass>(text) }.getOrNull()
    }

    suspend fun reminders(classId: String, token: String): List<ApiReminder> =
        decode(request(Config.Routes.reminders(classId), token = token))

    suspend fun createReminder(classId: String, title: String, body: String, remindAt: String, token: String): ApiReminder {
        val payload = buildJsonObject {
            put("title", title)
            put("body", body)
            put("remindAt", remindAt)
        }
        return decode(
            request(Config.Routes.reminders(classId), method = "POST", token = token, jsonBody = payload.toString()),
        )
    }

    /** Changes a reminder (its creator or an admin); the whole class sees it at once (SSE). */
    suspend fun editReminder(classId: String, id: String, title: String, body: String, remindAt: String, token: String): ApiReminder =
        decode(
            request(
                Config.Routes.reminders(classId) + "/" + id,
                method = "PATCH",
                token = token,
                jsonBody = buildJsonObject { put("title", title); put("body", body); put("remindAt", remindAt) }.toString(),
            ),
        )

    suspend fun deleteReminder(classId: String, id: String, token: String) {
        request(Config.Routes.reminders(classId) + "/" + id, method = "DELETE", token = token)
    }

    // ── Erinnerungs-Kommentare ──────────────────────────────────────────────

    suspend fun reminderComments(classId: String, reminderId: String, token: String): List<ApiComment> =
        decode<List<ApiComment>>(request(Config.Routes.reminders(classId) + "/" + reminderId + "/comments", token = token)).also { reminderCommentsCache.set(reminderId, it) }

    /** A reminder's comments as they were read last, for the first frame of its page. */
    fun knownReminderComments(reminderId: String): List<ApiComment>? = reminderCommentsCache.stale(reminderId)

    /** Reads a reminder's comments before it is opened, unless that was done a moment ago. */
    suspend fun readReminderCommentsAhead(classId: String, reminderId: String, token: String) {
        if (reminderCommentsCache.get(reminderId) == null) reminderComments(classId, reminderId, token)
    }

    suspend fun createReminderComment(classId: String, reminderId: String, body: String, parentId: String?, token: String): ApiComment {
        val payload = buildJsonObject {
            put("body", body)
            if (parentId != null) put("parentId", parentId)
        }
        return decode(
            request(
                Config.Routes.reminders(classId) + "/" + reminderId + "/comments",
                method = "POST",
                token = token,
                jsonBody = payload.toString(),
            ),
        )
    }

    suspend fun updateReminderComment(classId: String, reminderId: String, commentId: String, body: String, token: String): ApiComment =
        decode(
            request(
                Config.Routes.reminders(classId) + "/" + reminderId + "/comments/" + commentId,
                method = "PATCH",
                token = token,
                jsonBody = buildJsonObject { put("body", body) }.toString(),
            ),
        )

    /** Gives a comment a heart, or takes it back. */
    suspend fun likeReminderComment(classId: String, reminderId: String, commentId: String, liked: Boolean, token: String) {
        request(
            Config.Routes.reminders(classId) + "/" + reminderId + "/comments/" + commentId + "/like",
            method = "PUT",
            token = token,
            jsonBody = buildJsonObject { put("liked", liked) }.toString(),
        )
    }

    /** Gives a comment a broken heart (instead of a heart), or takes it back. */
    suspend fun dislikeReminderComment(classId: String, reminderId: String, commentId: String, disliked: Boolean, token: String) {
        request(
            Config.Routes.reminders(classId) + "/" + reminderId + "/comments" + "/" + commentId + "/dislike",
            method = "PUT",
            token = token,
            jsonBody = buildJsonObject { put("disliked", disliked) }.toString(),
        )
    }

    /** Reacts to a comment with one emoji (instead of the one before); null takes it back. */
    suspend fun reactToReminderComment(classId: String, reminderId: String, commentId: String, emoji: String?, token: String) {
        request(
            Config.Routes.reminders(classId) + "/" + reminderId + "/comments" + "/" + commentId + "/reaction",
            method = "PUT",
            token = token,
            jsonBody = buildJsonObject { put("emoji", emoji) }.toString(),
        )
    }

    /** Reports a class reminder itself, or ([person]) whoever wrote it, to the school's moderators. */
    suspend fun reportReminder(classId: String, reminderId: String, category: String, reason: String, person: Boolean, token: String) {
        request(
            Config.Routes.reminders(classId) + "/" + reminderId + "/report",
            method = "POST",
            token = token,
            jsonBody = report(category, reason, person),
        )
    }

    private fun report(category: String, reason: String, person: Boolean): String =
        buildJsonObject { put("category", category); put("reason", reason); put("about", if (person) "person" else "content") }.toString()

    /** Reports a comment, or ([person]) whoever wrote it, to the school's moderators. */
    suspend fun reportReminderComment(classId: String, reminderId: String, commentId: String, category: String, reason: String, person: Boolean, token: String) {
        request(
            Config.Routes.reminders(classId) + "/" + reminderId + "/comments/" + commentId + "/report",
            method = "POST",
            token = token,
            jsonBody = report(category, reason, person),
        )
    }

    suspend fun deleteReminderComment(classId: String, reminderId: String, commentId: String, token: String) {
        request(
            Config.Routes.reminders(classId) + "/" + reminderId + "/comments/" + commentId,
            method = "DELETE",
            token = token,
        )
    }

    // ── Mensa-Kommentare ────────────────────────────────────────────────────

    suspend fun dishComments(dishId: String, token: String): List<ApiComment> =
        decode<List<ApiComment>>(request(Config.Routes.dishComments + "/" + dishId.urlEncoded(), token = token)).also { commentsCache.set(dishId, it) }

    /** The comments as they were read last, for the first frame of the dish's page. */
    fun knownComments(dishId: String): List<ApiComment>? = commentsCache.stale(dishId)

    suspend fun createDishComment(dishId: String, body: String, parentId: String?, token: String): ApiComment {
        val payload = buildJsonObject {
            put("body", body)
            if (parentId != null) put("parentId", parentId)
        }
        return decode(
            request(
                Config.Routes.dishComments + "/" + dishId.urlEncoded(),
                method = "POST",
                token = token,
                jsonBody = payload.toString(),
            ),
        )
    }

    suspend fun updateDishComment(dishId: String, commentId: String, body: String, token: String): ApiComment =
        decode(
            request(
                Config.Routes.dishComments + "/" + dishId.urlEncoded() + "/" + commentId,
                method = "PATCH",
                token = token,
                jsonBody = buildJsonObject { put("body", body) }.toString(),
            ),
        )

    /** Gives a comment a heart, or takes it back. */
    suspend fun likeDishComment(dishId: String, commentId: String, liked: Boolean, token: String) {
        request(
            Config.Routes.dishComments + "/" + dishId.urlEncoded() + "/" + commentId + "/like",
            method = "PUT",
            token = token,
            jsonBody = buildJsonObject { put("liked", liked) }.toString(),
        )
    }

    /** Gives a comment a broken heart (instead of a heart), or takes it back. */
    suspend fun dislikeDishComment(dishId: String, commentId: String, disliked: Boolean, token: String) {
        request(
            Config.Routes.dishComments + "/" + dishId.urlEncoded() + "/" + commentId + "/dislike",
            method = "PUT",
            token = token,
            jsonBody = buildJsonObject { put("disliked", disliked) }.toString(),
        )
    }

    /** Reacts to a comment with one emoji (instead of the one before); null takes it back. */
    suspend fun reactToDishComment(dishId: String, commentId: String, emoji: String?, token: String) {
        request(
            Config.Routes.dishComments + "/" + dishId.urlEncoded() + "/" + commentId + "/reaction",
            method = "PUT",
            token = token,
            jsonBody = buildJsonObject { put("emoji", emoji) }.toString(),
        )
    }

    /** Reports a comment, or ([person]) whoever wrote it, to the school's moderators. */
    suspend fun reportDishComment(dishId: String, commentId: String, category: String, reason: String, person: Boolean, token: String) {
        request(
            Config.Routes.dishComments + "/" + dishId.urlEncoded() + "/" + commentId + "/report",
            method = "POST",
            token = token,
            jsonBody = report(category, reason, person),
        )
    }

    suspend fun deleteDishComment(dishId: String, commentId: String, token: String) {
        request(Config.Routes.dishComments + "/" + dishId.urlEncoded() + "/" + commentId, method = "DELETE", token = token)
    }

    // ── Mensa ────────────────────────────────────────────────────────────────

    // ── Mensa-Cache ─────────────────────────────────────────────────────────
    //
    // Drei Ebenen, jede für einen anderen Fall:
    //
    //  1. [dishCache] — RAM, 5 Minuten. Deckt Tabwechsel ab: Home und Mensa zeigen denselben
    //     Speiseplan, und ohne das lädt jeder Wechsel neu.
    //  2. [dishMutex] — Request-Bündelung. Home und Mensa starten beim App-Start praktisch
    //     gleichzeitig; ohne Sperre gingen zwei identische Requests raus und der zweite
    //     überschrieb den ersten. Wer die Sperre bekommt, lädt; alle anderen finden danach den
    //     gefüllten RAM-Cache vor (deshalb die zweite Prüfung IM Lock).
    //  3. [DiskCache] — überlebt den App-Neustart. Beim Kaltstart steht der Speiseplan damit
    //     sofort da, statt erst nach der Netzantwort; das Netz aktualisiert ihn danach.
    //
    // Auf der Platte liegt der ROHE Antwort-Body, nicht die gemappten [Dish]-Objekte: so bleibt
    // [Dish] ein reines Domänenmodell ohne Serialisierungs-Annotationen, und Gelesenes läuft
    // durch exakt denselben Parser wie eine frische Antwort.
    private val dishCache = TtlCache<String, List<Dish>>(ttlMillis = 300_000L)
    private val commentsCache = TtlCache<String, List<ApiComment>>(ttlMillis = 300_000L)
    private val reminderCommentsCache = TtlCache<String, List<ApiComment>>(ttlMillis = 300_000L)

    /**
     * The menu is the signed-in account's school's (backend `menuContext`): the request carries
     * the account's token, and what is cached is kept per school. Without one, the default
     * school's, as every client got before schools existed. Set by AppState.
     */
    @Volatile private var menuToken: String? = null
    @Volatile private var menuSchool: String = ""

    fun setMenuAccount(token: String?, school: String) {
        if (school != menuSchool) {
            dishCache.removeAll()
            commentsCache.removeAll()
            reminderCommentsCache.removeAll()
            _menu.value = null
        }
        menuToken = token
        menuSchool = school
    }

    private val dishKey get() = "dishes-$menuSchool"
    private val dishMutex = Mutex()
    private val dishDiskKey get() = if (menuSchool.isEmpty()) "mensa-dishes-v1" else "mensa-dishes-v1-" + menuSchool.replace(Regex("[^A-Za-z0-9._-]"), "_")

    private val _mensaAvailable = kotlinx.coroutines.flow.MutableStateFlow<Boolean?>(null)

    /** Whether the account's school has a menu; null until the menu has been read once. */
    val mensaAvailable: kotlinx.coroutines.flow.StateFlow<Boolean?> = _mensaAvailable

    /** Leert alle In-Memory-Caches dieses Clients (z. B. „Cache leeren"). */
    fun clearCaches() {
        dishCache.removeAll()
        commentsCache.removeAll()
        reminderCommentsCache.removeAll()
        ratingsCache.removeAll()
        _ratingUpdates.value = emptyMap()
    }

    /**
     * Der Speiseplan. [force] überspringt nur den RAM-Cache — die Request-Bündelung gilt immer,
     * sonst würden zwei parallele Pull-to-Refresh-Gesten wieder zwei Requests auslösen.
     */
    suspend fun dishes(force: Boolean = false): List<Dish> {
        if (!force) dishCache.get(dishKey)?.let { return it }
        return dishMutex.withLock {
            // Zweite Prüfung: während des Wartens auf die Sperre hat ein anderer Aufrufer den
            // Cache womöglich schon gefüllt. Das ist der eigentliche Bündelungs-Effekt.
            if (!force) dishCache.get(dishKey)?.let { return@withLock it }
            fetchDishes()
        }
    }

    /**
     * Der Speiseplan samt Herkunft — für die „Stand …"-Anzeige.
     *
     * [dishes] wirft bei Netzproblemen nicht, sondern fällt still auf die Platte zurück, und
     * genau das macht den Unterschied unsichtbar: der Screen zeigt dann einen Plan von letzter
     * Woche, ohne es zu sagen. Diese Variante gibt zusätzlich zurück, ob der Plan vom Netz kam
     * und wann die Kopie geschrieben wurde.
     */
    suspend fun dishesWithFreshness(force: Boolean = false): DishesResult {
        val before = serviceHealth.states.value[PokyhService.BACKEND]?.lastOkAt ?: 0L
        val dishes = dishes(force)
        val after = serviceHealth.states.value[PokyhService.BACKEND]?.lastOkAt ?: 0L
        // Hat der Server während dieses Aufrufs geantwortet, ist der Plan frisch. Das ist
        // zuverlässiger als ein Flag im Client: die Antwort kann aus dem RAM-Cache eines
        // Aufrufs von vor zwei Minuten stammen, der sehr wohl frisch war.
        val fresh = after > before || (after > 0L && System.currentTimeMillis() - after < DishFreshWindowMs)
        return DishesResult(
            dishes = dishes,
            savedAt = if (fresh) System.currentTimeMillis() else (diskCache.savedAt(dishDiskKey) ?: 0L),
            stale = !fresh,
        )
    }

    data class DishesResult(val dishes: List<Dish>, val savedAt: Long, val stale: Boolean)

    /** Innerhalb dieser Spanne gilt eine Backend-Antwort als „gerade eben" — deckt den RAM-Cache
     * ab, dessen TTL fünf Minuten beträgt. */
    private val DishFreshWindowMs = 300_000L

    /**
     * Der zuletzt gespeicherte Speiseplan von der Platte, ohne Netz.
     *
     * Dafür gedacht, dass ein Screen beim Kaltstart sofort etwas anzeigen kann, während
     * [dishes] im Hintergrund läuft. Füllt den RAM-Cache NICHT — sonst würde der
     * TTL-Cache-Treffer den anschließenden Netz-Abruf überflüssig erscheinen lassen und der
     * Plan bliebe bis zum Ablauf der TTL alt.
     */
    suspend fun cachedDishesOrNull(): List<Dish>? {
        dishCache.stale(dishKey)?.let { return it }
        return readDishesFromDisk()
    }

    /** The same with its age; null when nothing is kept. */
    suspend fun cachedMenu(): DishesResult? =
        cachedDishesOrNull()?.let { DishesResult(it, savedAt = diskCache.savedAt(dishDiskKey) ?: 0L, stale = true) }

    /** A dish of the menu in memory, for the first frame of its page. */
    fun knownDish(id: String): Dish? = dishCache.stale(dishKey)?.firstOrNull { it.id == id }

    private suspend fun fetchDishes(): List<Dish> {
        val request = Request.Builder()
            .url(Config.backendURL + Config.Routes.dishes)
            .header("Accept", "application/json")
            .header("X-API-Key", BuildConfig.BACKEND_API_KEY)
            .apply { menuToken?.let { header("Authorization", "Bearer $it") } }
            .get()
            .build()
        val response = try {
            execute(request)
        } catch (e: IOException) {
            dishesFallback()?.let { return it }
            throw AppError.noConnection(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.mensaOffline)
        }
        return response.use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                dishesFallback()?.let { return@use it }
                val message = runCatching { json.decodeFromString<ApiErrorBody>(text).error }.getOrNull()
                throw AppError(message ?: dev.plattnericus.pokyh.core.i18n.I18n.s.errors.mensa(resp.code))
            }
            val dishes = Work.read { parseDishes(text) }
                ?: run {
                    dishesFallback()?.let { return@use it }
                    throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.mensaInvalid)
                }
            dishCache.set(dishKey, dishes)
            diskCache.write(dishDiskKey, text, String.serializer())
            dishes
        }
    }

    private fun parseDishes(rawJson: String): List<Dish>? =
        runCatching { json.decodeFromString<MenuResponse>(rawJson) }
            .getOrNull()
            ?.also {
                _mensaAvailable.value = it.available
                _mensaBreaks.value = it.breaks
            }
            ?.menu
            // The school days first, as the web's `planFrom`.
            ?.let { menu -> (menu.dishes + menu.offDishes).sortedBy { it.noSchool != null } }
            ?.map { it.toDomain(Config.backendURL) }
            ?.also { _menu.value = it }

    private val _menu = MutableStateFlow<List<Dish>?>(null)

    /** The menu as it was last read, from the server or from this phone: what the widgets follow. Null until then. */
    val menu: StateFlow<List<Dish>?> = _menu.asStateFlow()

    private val _mensaBreaks = MutableStateFlow<List<dev.plattnericus.pokyh.data.model.MenuBreak>>(emptyList())

    /** The breaks the menu last read waits out, as the backend sends them (none from an older backend). */
    val mensaBreaks: StateFlow<List<dev.plattnericus.pokyh.data.model.MenuBreak>> = _mensaBreaks.asStateFlow()

    /** The school got a menu since it was last asked for: the empty answer is no longer good. */
    fun menuAppeared() {
        dishCache.removeAll()
        _mensaAvailable.value = true
    }

    /** Abgelaufener RAM-Stand zuerst, sonst die Platte — beides besser als ein Fehler-Screen. */
    private suspend fun dishesFallback(): List<Dish>? =
        (dishCache.stale(dishKey) ?: readDishesFromDisk())?.also { Feedback.storedCopyStoodIn() }

    private suspend fun readDishesFromDisk(): List<Dish>? =
        diskCache.read(dishDiskKey, String.serializer())?.let { Work.read { parseDishes(it) } }

    // ── Bewertungen ─────────────────────────────────────────────────────────

    /**
     * Sternebewertungen, pro Gericht gecacht (1 Minute).
     *
     * Kürzere TTL als der Speiseplan: ein Menü ändert sich einmal am Tag, eine Bewertung kann
     * sich jederzeit ändern. Lang genug, damit ein Tabwechsel oder ein Zurück aus der Detailseite
     * nicht neu lädt, kurz genug, dass fremde Bewertungen zeitnah ankommen.
     */
    private val ratingsCache = TtlCache<String, DishRatingsData>(ttlMillis = 60_000L)

    suspend fun dishRatings(dishId: String, token: String, force: Boolean = false): DishRatingsData {
        if (!force) ratingsCache.get(dishId)?.let { return it }
        val dto = decode<DishRatingsResponse>(request(Config.Routes.dishRatings + "/" + dishId.urlEncoded(), token = token))
        return DishRatingsData(ratings = dto.ratings, myRating = dto.myRating).also {
            putRating(dishId, it)
            storeRatings(mapOf(dishId to it))
        }
    }

    private val ratingsDiskKey = "dish-ratings-v1"
    private val ratingsDiskSerializer = MapSerializer(String.serializer(), DishRatingsData.serializer())

    /**
     * Ratings as they were last fetched on this device, without the network — what an offline
     * session shows instead of "Noch keine Bewertung" for dishes that do have ratings.
     *
     * `myRating` is dropped on the way to disk: the file is not per account, and the average and
     * count are the same for everyone while your own vote is not.
     */
    suspend fun storedRatings(ids: List<String>): Map<String, DishRatingsData> {
        val stored = diskCache.read(ratingsDiskKey, ratingsDiskSerializer) ?: return emptyMap()
        return ids.mapNotNull { id -> stored[id]?.let { id to it } }.toMap()
    }

    private suspend fun storeRatings(fresh: Map<String, DishRatingsData>) {
        if (fresh.isEmpty()) return
        val stored = diskCache.read(ratingsDiskKey, ratingsDiskSerializer).orEmpty()
        diskCache.write(ratingsDiskKey, stored + fresh.mapValues { it.value.copy(myRating = null) }, ratingsDiskSerializer)
    }

    /**
     * Der zuletzt bekannte Stand für [ids], ohne Netz — für den Platzhalter, der die Sterne beim
     * Öffnen sofort füllt, statt sie nach der Antwort hereinspringen zu lassen.
     */
    fun cachedRatings(ids: List<String>): Map<String, DishRatingsData> =
        ids.mapNotNull { id -> ratingsCache.stale(id)?.let { id to it } }.toMap()

    suspend fun dishRatingsBatch(ids: List<String>, token: String): Map<String, DishRatingsData> {
        val payload = buildJsonObject { putJsonArray("dishIds") { ids.forEach { add(it) } } }
        val text = request(
            Config.Routes.dishRatings + "/batch",
            method = "POST",
            token = token,
            jsonBody = payload.toString(),
        )
        val map = decode<Map<String, DishRatingsResponse>>(text)
        return map.mapValues { (_, dto) -> DishRatingsData(ratings = dto.ratings, myRating = dto.myRating) }
            .also { fresh ->
                fresh.forEach { (id, data) -> putRating(id, data) }
                storeRatings(fresh)
            }
    }

    suspend fun rateDish(dishId: String, stars: Int, token: String) {
        val payload = buildJsonObject { put("stars", stars) }
        request(
            Config.Routes.dishRatings + "/" + dishId.urlEncoded(),
            method = "POST",
            token = token,
            jsonBody = payload.toString(),
        )
    }

    /**
     * Schreibt eine Bewertung in den Cache und in [ratingUpdates] — auch eine gerade getippte, noch
     * unbestätigte, oder deren Rücknahme —, damit jeder andere Screen sie sofort sieht.
     *
     * Ohne das zeigte die Mensa-Liste nach einer Bewertung im Detail so lange den alten
     * Schnitt, bis die TTL ablief — die UI war optimistisch, der Cache nicht.
     */
    fun publishRating(dishId: String, data: DishRatingsData) {
        putRating(dishId, data)
    }

    private val _ratingUpdates = MutableStateFlow<Map<String, DishRatingsData>>(emptyMap())

    /**
     * Every rating this client learns or is told about, as it happens — an optimistic vote, a
     * rollback, a fresh server answer.
     *
     * The Mensa list and Home read their stars once when they load, so a vote cast on the detail
     * page never reached them: going back showed the old count until the next reload. They
     * collect this instead and stay in step with the detail page.
     */
    val ratingUpdates: StateFlow<Map<String, DishRatingsData>> = _ratingUpdates.asStateFlow()

    private fun putRating(dishId: String, data: DishRatingsData) {
        ratingsCache.set(dishId, data)
        _ratingUpdates.update { it + (dishId to data) }
    }

    // ── Nutzungsstatistik ───────────────────────────────────────────────────

    /**
     * Ein Heartbeat für die Nutzungsstatistik im Admin-Panel (siehe
     * [dev.plattnericus.pokyh.core.usage.UsageReporter]): Vordergrund-Sekunden und geöffnete
     * Tabs seit dem letzten Ping. Best effort — ein Fehler wird verschluckt, er darf die App nie
     * stören.
     */
    suspend fun usagePing(sessionId: String, activeSeconds: Int, screens: Int, token: String) {
        val payload = buildJsonObject {
            put("sessionId", sessionId)
            put("device", "android")
            put("client", "app")
            // Das Backend nimmt nur [0-9A-Za-z.+_-] bis 32 Zeichen an.
            put("appVersion", BuildConfig.VERSION_NAME.filter { it.isLetterOrDigit() && it.code < 128 || it in ".+_-" }.take(32))
            put("activeSeconds", activeSeconds)
            put("screens", screens)
        }
        runCatching { request(Config.Routes.usagePing, method = "POST", token = token, jsonBody = payload.toString()) }
    }

    // ── Datenschutzerklärung (siehe AppState.checkPrivacyNotice) ─────────────

    data class PrivacyNotice(val version: String)

    /** Die aktuelle Version von der Website, die den Text hält. `null` ohne Netz. */
    suspend fun currentPrivacyNotice(): PrivacyNotice? = runCatching {
        execute(Request.Builder().url(Config.Site.privacyNotice).build()).use { resp ->
            if (!resp.isSuccessful) return@use null
            val body = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            val version = body["version"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() } ?: return@use null
            PrivacyNotice(version)
        }
    }.getOrNull()

    suspend fun acknowledgePrivacy(version: String, token: String): Boolean = runCatching {
        request(Config.Routes.privacyAcknowledge, method = "POST", token = token, jsonBody = buildJsonObject { put("version", version) }.toString())
    }.isSuccess

    // ── Popups (Admin-Mitteilungen) ─────────────────────────────────────────

    /** With a session the backend adds the ones meant for this account, its class or its school. */
    suspend fun activePopups(token: String?): List<ApiPopup> =
        decode<ApiPopupsResponse>(request(Config.Routes.popupsActive, token = token)).popups

    /**
     * After a sign-in WebUntis failed: the backend asks WebUntis itself and reads Untis' status
     * page; the popup says what is wrong, and is missing when it finds nothing wrong.
     */
    suspend fun outage(school: dev.plattnericus.pokyh.data.model.School): ApiOutage =
        decode<ApiOutage>(request("${Config.Routes.untisOutage}?school=${school.loginName.urlEncoded()}&server=${school.server.urlEncoded()}"))

    // ── Aktivität (Profil, Statistiken) ─────────────────────────────────────

    /** The account's own activity for the profile's grid and the statistics screen. */
    suspend fun accountActivity(token: String): ApiAccountActivity =
        decode(request(Config.Routes.myActivity, token = token))

    /** `GET /users/me/social`: comments, answers and hearts on the account's own posts, newest first. */
    suspend fun social(token: String): List<ApiSocialItem> =
        decode<ApiSocialFeed>(request(Config.Routes.social, token = token)).items

    /** POKYH's look as the admins set it: the style for everybody who never chose one, and the season's theme. */
    suspend fun siteLook(): ApiSiteLook = decode(request(Config.Routes.site))

    /** The account's own choices about it. */
    suspend fun ownLook(token: String): ApiSiteLook = decode(request(Config.Routes.mySite, token = token))

    suspend fun setArtStyle(style: ArtStyle, token: String) {
        request(Config.Routes.mySite, method = "PUT", token = token, jsonBody = buildJsonObject { put("artStyle", style.key) }.toString())
    }

    suspend fun setSeasonOff(off: Boolean, token: String) {
        request(Config.Routes.mySite, method = "PUT", token = token, jsonBody = buildJsonObject { put("seasonOff", off) }.toString())
    }

    /** What the account answered about the checks in the background, on any device; null if it wasn't asked yet. */
    suspend fun backgroundAnswer(token: String): BackgroundAnswer? =
        decode<ApiNotifyChoices>(request(Config.Routes.notifyChoices, token = token)).background

    /** Keeps the answer with the account; null from a server that can't yet. */
    suspend fun setBackgroundAnswer(answer: BackgroundAnswer, token: String): BackgroundAnswer? = decode<ApiNotifyChoices>(
        request(Config.Routes.notifyChoices, method = "PUT", jsonBody = json.encodeToString(ApiNotifyChoices(background = answer)), token = token),
    ).background

    /** Which kinds of notifications the account wants, on all its devices. */
    suspend fun notifyChoices(token: String): Map<String, Boolean> =
        decode<ApiNotifyChoices>(request(Config.Routes.notifyChoices, token = token)).kinds

    suspend fun setNotifyChoices(kinds: Map<String, Boolean>, token: String): Map<String, Boolean> =
        decode<ApiNotifyChoices>(request(Config.Routes.notifyChoices, method = "PUT", jsonBody = json.encodeToString(ApiNotifyChoices(kinds)), token = token)).kinds

    // ── Push (backend routes/push.ts, core/push/PushRegistrar.kt) ────────────

    /** The key this phone's address is made for; empty where the server can't push to this app (switched off, or older than it). */
    suspend fun webPushKey(): String = try {
        decode<ApiPushKey>(request(Config.Routes.pushKey)).takeIf { "android" in it.apps }?.publicKey.orEmpty()
    } catch (e: AppError) {
        if (e.httpCode == 404) "" else throw e
    }

    @Serializable
    private data class ApiPushKey(val publicKey: String = "", val apps: List<String> = emptyList())

    /**
     * [sessionId]: the WebUntis session the server may look with; null when it can't look there.
     * [renews]: the app can sign in again by itself once that has ended. [renewal]: it has just done
     * so, with nobody at the phone, so what came meanwhile still counts as new. [lang]: what the
     * server words itself comes in it.
     */
    suspend fun registerPush(address: PushAddress, sessionId: String?, bearer: String?, renews: Boolean, renewal: Boolean, lang: String, token: String) {
        val body = buildJsonObject {
            put("app", "android")
            put("endpoint", address.url)
            put("p256dh", address.p256dh)
            put("auth", address.auth)
            if (sessionId != null) put("jsessionid", sessionId)
            if (!bearer.isNullOrEmpty()) put("bearerToken", bearer)
            put("renews", renews)
            put("renewal", renewal)
            put("lang", lang)
        }
        request(Config.Routes.pushRegister, method = "POST", token = token, jsonBody = body.toString())
    }

    suspend fun unregisterPush(url: String, token: String) {
        request(Config.Routes.pushUnsubscribe, method = "DELETE", token = token, jsonBody = buildJsonObject { put("endpoint", url) }.toString())
    }

    /** Which of the bell's notifications the account has seen and cleared, on any device. */
    @Serializable
    data class BellMarks(val seen: List<String> = emptyList(), val cleared: List<String> = emptyList())

    suspend fun bellMarks(token: String): BellMarks = decode(request("/users/me/bell", token = token))

    /** Marks more of them (identifiers only, kept 30 days); nothing is unmarked. */
    suspend fun markBell(marks: BellMarks, token: String) {
        request("/users/me/bell", method = "POST", token = token, jsonBody = json.encodeToString(BellMarks.serializer(), marks))
    }

    // ── Schulsuche (GET /webuntis/schools) ──────────────────────────────────

    @Serializable
    private data class SchoolsAnswer(val schools: List<dev.plattnericus.pokyh.data.model.School>? = null, val reason: String? = null)

    /** What the school search answered: schools, or why not (the web's reasons). */
    sealed interface SchoolSearch {
        data class Done(val schools: List<dev.plattnericus.pokyh.data.model.School>) : SchoolSearch
        data object Short : SchoolSearch
        data object TooMany : SchoolSearch
        data object Rate : SchoolSearch
        data object Failed : SchoolSearch
    }

    /** Any school on WebUntis, by name, town or postcode (public, no account needed). */
    /** How the school's people sign in (read from its own WebUntis page): Office 365, a password, both. */
    @Serializable
    data class LoginOptions(val office365: Boolean = false, val password: Boolean = true)

    suspend fun loginOptions(school: dev.plattnericus.pokyh.data.model.School): LoginOptions? = runCatching {
        decode<LoginOptions>(request("/webuntis/login-options?school=${school.loginName.urlEncoded()}&server=${school.server.urlEncoded()}"))
    }.getOrNull()

    suspend fun searchSchools(query: String): SchoolSearch {
        val q = query.trim()
        if (q.length < 3) return SchoolSearch.Short
        return try {
            val answer = decode<SchoolsAnswer>(request("/webuntis/schools?q=${q.urlEncoded()}"))
            answer.schools?.let { SchoolSearch.Done(it) } ?: SchoolSearch.Failed
        } catch (e: AppError) {
            when (e.httpCode) {
                400 -> SchoolSearch.Short
                422 -> SchoolSearch.TooMany
                429 -> SchoolSearch.Rate
                else -> SchoolSearch.Failed
            }
        }
    }

    // ── Rückblicke (pokyh-backend /recaps) ──────────────────────────────────
    // An admin-made look back at a period, told as a story (ui/recap). The backend decides who
    // gets one and answers its POKYH figures; the WebUntis figures are worked out on the device.

    @Serializable
    data class Recap(
        val id: String,
        val title: String,
        /** The title per language ("de", "it", "en"); absent from an older server. */
        val titles: Map<String, String?>? = null,
        /** YYYY-MM-DD, both included. */
        val periodFrom: String,
        val periodTo: String,
        val endsAt: String? = null,
        val sections: List<String> = emptyList(),
        val openedAt: String? = null,
        val finishedAt: String? = null,
        /** Where the story was left and the guesses made, kept for the account (absent from an older server). */
        val progress: JsonElement? = null,
    ) {
        /** The kept place, read leniently: a malformed one is none. */
        val mark: RecapProgressMark? get() = RecapProgressMark.read(progress)

        /** The title in the app's language, else the German one. */
        fun titleIn(language: String): String = titles?.get(language)?.trim()?.takeIf { it.isNotEmpty() } ?: title
    }

    /**
     * A story's place: the page in place, and the answer picked per guess (page id to answer). The
     * server takes ids of `[a-z0-9-]{1,40}`, answers 0…9, at most 30 of them (PUT /recaps/:id/progress).
     */
    data class RecapProgressMark(val page: String, val answers: Map<String, Int>) {
        /** What the server keeps: valid ids only, at most 30 answers; null for a page it would refuse. */
        val sendable: RecapProgressMark?
            get() {
                if (!valid(page)) return null
                val kept = answers.filter { valid(it.key) && it.value in 0..9 }.toSortedMap().entries.take(30).associate { it.key to it.value }
                return RecapProgressMark(page, kept)
            }

        fun toJson(): String = buildJsonObject {
            put("page", page)
            putJsonObject("answers") { answers.forEach { (k, v) -> put(k, v) } }
        }.toString()

        companion object {
            private val ID = Regex("^[a-z0-9-]{1,40}$")
            fun valid(id: String) = ID.matches(id)

            fun read(raw: JsonElement?): RecapProgressMark? {
                val o = raw as? JsonObject ?: return null
                val page = (o["page"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
                val answers = (o["answers"] as? JsonObject).orEmpty().mapNotNull { (k, v) ->
                    (v as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull?.takeIf { it in 0..9 }?.let { k to it }
                }.toMap()
                return RecapProgressMark(page, answers)
            }
        }
    }

    /** How many got each school type in a recap, and whether the caller is among them (POST /recaps/:id/type). */
    data class RecapTypeTotals(val types: Map<String, Int>, val included: Boolean) {
        companion object {
            fun read(text: String): RecapTypeTotals {
                val o = Json.parseToJsonElement(text) as? JsonObject ?: return RecapTypeTotals(emptyMap(), false)
                val types = (o["types"] as? JsonObject).orEmpty().mapNotNull { (k, v) ->
                    (v as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() }
                        ?.let { k to it.roundToLong().coerceIn(0, 100_000_000).toInt() }
                }.toMap()
                return RecapTypeTotals(types, (o["included"] as? JsonPrimitive)?.booleanOrNull ?: false)
            }
        }
    }

    /** A recap whose school type the device has not sent yet: only what is needed to work it out. */

    /** How many use POKYH (GET /totals): the users rounded down, and the schools. */
    @Serializable data class PublicTotals(val users: Int = 0, val schools: Int = 0)

    @Serializable data class RecapList(val recaps: List<Recap> = emptyList())
    @Serializable data class RecapSpan(val from: String = "", val to: String = "")
    @Serializable data class RecapTotals(
        val activeDays: Int = 0, val logins: Int = 0, val activeSeconds: Long = 0, val visits: Int = 0, val screens: Int = 0, val longestStreak: Int = 0,
    )
    @Serializable data class RecapCreated(val todos: Int = 0, val todosDone: Int = 0, val reminders: Int = 0, val comments: Int = 0, val ratings: Int = 0)
    @Serializable data class RecapDishName(val de: String = "", val it: String = "", val en: String = "")
    @Serializable data class RecapDish(val name: RecapDishName = RecapDishName(), val stars: Double = 0.0)
    @Serializable data class RecapRank(val topPercent: Int = 100, val group: Int = 0)

    /** The account's POKYH figures for a recap's period (services/recaps.ts). */
    @Serializable
    data class RecapPokyh(
        val covered: RecapSpan? = null,
        val usageConsent: Boolean = false,
        val memberSince: String? = null,
        val totals: RecapTotals? = null,
        /** Active days per weekday, Monday first. */
        val weekdays: List<Int> = emptyList(),
        /** Foreground seconds by starting hour (with consent only). */
        val hours: List<Int>? = null,
        val created: RecapCreated? = null,
        val favouriteDish: RecapDish? = null,
        val rank: RecapRank? = null,
    )

    @Serializable data class RecapDetail(val recap: Recap, val pokyh: RecapPokyh? = null)
    @Serializable data class RecapView(val openedAt: String? = null, val finishedAt: String? = null)

    /** The recaps the account may open now, the newest period first. */
    suspend fun recaps(token: String): List<Recap> = decode<RecapList>(request("/recaps", token = token)).recaps

    /** One recap with the account's POKYH figures for its period. */
    suspend fun recap(id: String, token: String): RecapDetail = decode(request("/recaps/${id.urlEncoded()}", token = token))

    /** Notes that the story was opened (and, [finished], watched to its end) on every device. */
    suspend fun markRecapView(id: String, finished: Boolean, token: String): RecapView =
        decode(request("/recaps/${id.urlEncoded()}/view", method = "POST", token = token, jsonBody = """{"finished":$finished}"""))

    /** Keeps where the story is and the guesses made, so it goes on there on any device. */
    suspend fun saveRecapProgress(id: String, mark: RecapProgressMark, token: String) {
        val body = mark.sendable ?: return
        request("/recaps/${id.urlEncoded()}/progress", method = "PUT", token = token, jsonBody = body.toJson())
    }

    /**
     * Sends the school type this device worked out (and, when it is another than before, the one
     * sent then), counted in this week's totals (POST /recaps/types). Only the type's name goes out.
     */
    suspend fun sendSchoolType(type: String, previous: String?, token: String): RecapTypeTotals {
        val body = buildJsonObject {
            put("type", type)
            if (previous != null && previous != type) put("previous", previous)
            put("count", true)
        }
        return RecapTypeTotals.read(request("/recaps/types", method = "POST", token = token, jsonBody = body.toString()))
    }

    /** How many had each school type in the week of [at] (a recap's last day, YYYY-MM-DD), and whether this account is counted. */
    suspend fun schoolTypeTotals(at: String, token: String): RecapTypeTotals =
        RecapTypeTotals.read(request("/recaps/types?at=${at.urlEncoded()}", token = token))

    /** How many use POKYH, for the story's thank-you page. */
    suspend fun publicTotals(): PublicTotals = decode(request("/totals"))

    // ── Authentifizierte Requests ───────────────────────────────────────────

    /**
     * Set by AppState: a new access token after a 401, or null when there's none to be had (iOS
     * `tokenRenewal`). The access token lasts an hour; every call that passes the session's token
     * as it is (to-dos, reminders, comments, the privacy notice…) failed once the hour was up.
     */
    @Volatile
    var tokenRenewal: (suspend (expired: String) -> String?)? = null

    /** The access token lasts an hour, so a 401 gets one more try with a fresh one, as on iOS. */
    private suspend fun request(
        path: String,
        method: String = "GET",
        token: String? = null,
        jsonBody: String? = null,
    ): String = try {
        send(path, method, token, jsonBody)
    } catch (e: AppError) {
        if (e.httpCode != 401 || token == null) throw e
        val fresh = tokenRenewal?.invoke(token) ?: throw e
        send(path, method, fresh, jsonBody)
    }

    private suspend fun send(
        path: String,
        method: String,
        token: String?,
        jsonBody: String?,
    ): String {
        val builder = Request.Builder()
            .url(Config.backendURL + path)
            .header("Content-Type", "application/json")
            .header("X-API-Key", BuildConfig.BACKEND_API_KEY)
        if (token != null) builder.header("Authorization", "Bearer $token")
        val requestBody = when {
            jsonBody != null -> jsonBody.toRequestBody(jsonMediaType)
            method == "POST" || method == "PUT" || method == "PATCH" -> "{}".toRequestBody(jsonMediaType)
            else -> null
        }
        builder.method(method, requestBody)
        val response = try {
            execute(builder.build())
        } catch (e: IOException) {
            throw AppError.noConnection()
        }
        return response.use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                if (resp.code == 403) noteModerationRefusal(text)
                val body = runCatching { json.decodeFromString<ApiErrorBody>(text) }.getOrNull()
                throw AppError(body?.error ?: "HTTP ${resp.code}", httpCode = resp.code, code = body?.code)
            }
            text
        }
    }

    /** A moderator muted or banned the account: whatever tried to write, the account is told why. */
    private fun noteModerationRefusal(text: String) {
        dev.plattnericus.pokyh.state.ModerationState.noteRefusal(text)
    }

    // ── A canteen for a school without a menu, and the chat about it ─────────

    suspend fun mensaRequest(token: String): MensaRequestState = decode(request(Config.Routes.mensaRequestMine, token = token))

    suspend fun sendMensaRequest(fields: MensaRequestFields, token: String): MensaRequestState =
        decode(request(Config.Routes.mensaRequests, method = "POST", token = token, jsonBody = encodeAll.encodeToString(MensaRequestFields.serializer(), fields)))

    suspend fun withdrawMensaRequest(token: String) {
        request(Config.Routes.mensaRequestMine, method = "DELETE", token = token)
    }

    suspend fun registerChatDevice(id: String, publicKey: String, label: String, token: String) {
        val body = buildJsonObject {
            put("id", id)
            put("publicKey", publicKey)
            put("label", label)
        }
        request(Config.Routes.chatDevice, method = "PUT", token = token, jsonBody = body.toString())
    }

    suspend fun mensaChat(device: String, token: String): ChatWireState =
        decode(request("${Config.Routes.mensaChat}?device=${device.urlEncoded()}", token = token))

    private fun wraps(wraps: Map<String, ChatCrypto.WrappedKey>, device: String? = null): String = buildJsonObject {
        if (device != null) put("device", device)
        putJsonArray("wraps") {
            wraps.forEach { (id, wrapped) ->
                add(buildJsonObject {
                    put("device", id)
                    put("wrapped", encodeAll.encodeToJsonElement(ChatCrypto.WrappedKey.serializer(), wrapped))
                })
            }
        }
    }.toString()

    suspend fun setMensaChatKey(device: String, wraps: Map<String, ChatCrypto.WrappedKey>, token: String) {
        request("${Config.Routes.mensaChat}/key", method = "PUT", token = token, jsonBody = wraps(wraps, device))
    }

    suspend fun addMensaChatWraps(wraps: Map<String, ChatCrypto.WrappedKey>, token: String) {
        request("${Config.Routes.mensaChat}/wraps", method = "POST", token = token, jsonBody = wraps(wraps))
    }

    private fun sealed(sealed: ChatCrypto.Sealed, id: String? = null): String = buildJsonObject {
        if (id != null) put("id", id)
        put("cipher", encodeAll.encodeToJsonElement(ChatCrypto.Sealed.serializer(), sealed))
    }.toString()

    suspend fun sendMensaChatMessage(id: String, message: ChatCrypto.Sealed, token: String) {
        request("${Config.Routes.mensaChat}/messages", method = "POST", token = token, jsonBody = sealed(message, id))
    }

    suspend fun editMensaChatMessage(id: String, message: ChatCrypto.Sealed, token: String) {
        request("${Config.Routes.mensaChat}/messages/${id.urlEncoded()}", method = "PATCH", token = token, jsonBody = sealed(message))
    }

    suspend fun readMensaChat(token: String) {
        request("${Config.Routes.mensaChat}/read", method = "POST", token = token)
    }

    suspend fun typingMensaChat(token: String) {
        request("${Config.Routes.mensaChat}/typing", method = "POST", token = token)
    }

    // ── Moderation ───────────────────────────────────────────────────────────

    /** What moderators decided about the account: a mute or ban, notices to confirm, the history. */
    suspend fun standing(token: String): ApiStanding = decode(request(Config.Routes.moderationStanding, token = token))

    /** The account confirmed these notices (gone on every device); answers the new standing. */
    suspend fun confirmStanding(ids: List<String>, token: String): ApiStanding {
        val body = buildJsonObject { putJsonArray("ids") { ids.forEach { add(it) } } }
        return decode(request(Config.Routes.moderationSeen, method = "POST", token = token, jsonBody = body.toString()))
    }

    private suspend inline fun <reified T> decode(text: String): T = Work.read { json.decodeFromString<T>(text) }

    private suspend fun execute(request: Request): Response = suspendCancellableCoroutine { cont ->
        val call = okHttpClient.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!cont.isCancelled) cont.resumeWithException(e)
            }

            // The body is read here, on the network thread: whoever asked waits on the main thread,
            // and reading there would hold up the screen for as long as the answer takes to arrive.
            override fun onResponse(call: Call, response: Response) {
                val whole = try {
                    response.use { it.newBuilder().body(it.body.bytes().toResponseBody(it.body.contentType())).build() }
                } catch (e: IOException) {
                    if (!cont.isCancelled) cont.resumeWithException(e)
                    return
                }
                cont.resume(whole)
            }
        })
    }
}

private fun String.urlEncoded(): String = URLEncoder.encode(this, "UTF-8").replace("+", "%20")
