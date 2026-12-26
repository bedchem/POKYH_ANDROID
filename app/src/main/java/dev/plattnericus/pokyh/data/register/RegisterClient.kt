package dev.plattnericus.pokyh.data.register

import dev.plattnericus.pokyh.BuildConfig
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.data.json.JsonDyn
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.School
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.data.network.Config
import dev.plattnericus.pokyh.data.storage.SecureCredentialStore
import dev.plattnericus.pokyh.data.untis.TwoFactorRequiredException
import dev.plattnericus.pokyh.data.untis.UntisClient
import dev.plattnericus.pokyh.core.calm.Work
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Accounts of the Digitales Register, the school register many schools in South Tyrol use. The
 * app does not talk to the register itself: pokyh-backend signs in there and answers its
 * `/webuntis/…` routes in WebUntis' shapes for these accounts (backend docs/digitalesregister.md),
 * so [UntisClient] reads them with its own parsers.
 *
 * The sign-in (`POST /auth/login` with `provider: "digitalesregister"`) gives the POKYH tokens and
 * the register session, sealed by the backend: it is kept as the session's [UserSession.sessionId]
 * and goes along as `X-DR-Session` with the POKYH token. The password stays on the phone, as for
 * WebUntis: when the register session ends, the app signs in again with the saved one.
 */
@Singleton
class RegisterClient internal constructor(
    okHttpClient: OkHttpClient,
    /** The password saved on the phone for an account, for signing in again. */
    private val savedPassword: suspend (username: String) -> String?,
) {
    @Inject
    constructor(okHttpClient: OkHttpClient, credentialStore: SecureCredentialStore) :
        this(okHttpClient, { username -> credentialStore.getCredentials(username)?.second })

    /** This device was signed out elsewhere (website, an admin): the password has to be typed again. */
    class Revoked(message: String) : Exception(message)

    private val client = okHttpClient.newBuilder().callTimeout(45, TimeUnit.SECONDS).build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val renewing = Mutex()

    private class Answer(val code: Int, val type: String, val bytes: ByteArray) {
        val text: String get() = bytes.toString(Charsets.UTF_8)
        val json: JsonDyn get() = JsonDyn.parse(text.ifBlank { "{}" })
        val error: String? get() = json["error"].string?.takeIf { it.isNotBlank() }
        val reason: String? get() = json["code"].string
        /** Which step of an accepted sign-in failed ("user", "page", …) or "slow". */
        val step: String? get() = json["step"].string
    }

    // ── Sign-in ──────────────────────────────────────────────────────────────

    /**
     * Signs in at [school] with the register's own user name and password; [code]: the
     * authenticator app's code, when the register asks for it ([TwoFactorRequiredException]).
     * [renewal]: the app signing itself in again with the saved password, not the person.
     */
    suspend fun login(school: School, username: String, password: String, code: String? = null, renewal: Boolean = false): UserSession {
        val user = username.trim()
        if (user.isEmpty() || password.isEmpty()) throw AppError(I18n.s.errors.needCredentials)
        val body = buildJsonObject {
            put("provider", School.REGISTER)
            put("school", school.loginName)
            put("schoolServer", school.server)
            put("username", user)
            put("password", password)
            put("renewal", renewal)
            if (code != null) put("twoFactorCode", code)
        }
        val request = Request.Builder()
            .url(Config.backendURL + Config.Routes.authLogin)
            .header("X-Server-Key", BuildConfig.BACKEND_SERVER_KEY)
            .header("X-API-Key", BuildConfig.BACKEND_API_KEY)
            .post(body.toString().toRequestBody(jsonType))
            .build()
        val a = execute(request)
        if (a.code !in 200..299) throw loginError(a, code != null)
        val d = a.json
        val sealed = d["drSession"].string.orEmpty()
        val token = d["token"].string.orEmpty()
        if (sealed.isEmpty() || token.isEmpty()) throw AppError(I18n.s.errors.badAnswer)
        val u = d["user"]
        val dr = d["dr"]
        val parent = dr["role"].string == "parent" || u["role"].string == "parent"
        return UserSession(
            sessionId = sealed,
            bearerToken = "",
            // The register's id of the person: never 0, so the session counts as one with school data.
            studentId = dr["userId"].int?.takeIf { it > 0 } ?: 1,
            klasseId = u["webuntisKlasseId"].int ?: 0,
            klasseName = u["webuntisKlasseName"].string.orEmpty(),
            username = u["username"].string ?: user.lowercase(),
            personName = dr["name"].string?.takeIf { it.isNotBlank() },
            personType = if (parent) 12 else 5,
            isParent = parent,
            apiToken = token,
            apiRefresh = d["refreshToken"].string,
            stableUid = u["stableUid"].string,
            classId = u["classId"].string,
            imageUrl = null,
            school = school.copy(
                provider = School.REGISTER,
                name = school.name.ifBlank { dr["school"]["name"].string.orEmpty() },
            ),
        )
    }

    private fun loginError(a: Answer, codeSent: Boolean): Throwable {
        val e = I18n.s.errors
        return when (a.reason) {
            "two_factor_required" -> TwoFactorRequiredException(wrongCode = codeSent)
            "two_factor_invalid" -> TwoFactorRequiredException(wrongCode = true)
            "session_revoked" -> Revoked(a.error ?: I18n.s.common.sessionExpired)
            "bad_credentials" -> AppError(e.badCredentials, httpCode = a.code, refusal = AppError.Refusal.WrongCredentials)
            "not_student" -> AppError(e.registerNotStudent, httpCode = a.code)
            "password_expired" -> AppError(e.registerPasswordExpired, httpCode = a.code)
            "locked" -> AppError(a.error ?: e.registerLocked, httpCode = a.code)
            "unavailable" -> AppError(
                when (a.step) { "slow" -> e.registerSlow; "pokyh" -> e.pokyhDown; else -> e.registerDown },
                isNetwork = a.code == 503,
                httpCode = a.code,
            )
            "unexpected" -> AppError(if (a.step == "user") e.registerUnreadable else e.registerUnexpected, httpCode = a.code)
            "spid_required" -> AppError(e.registerSpid, httpCode = a.code)
            else -> AppError(a.error ?: e.loginFailed, httpCode = a.code)
        }
    }

    /** The register e-mails a reset link to the address stored for the account (no session needed). */
    suspend fun requestPasswordReset(school: School, username: String, email: String) {
        val body = buildJsonObject {
            put("username", username.trim())
            put("email", email.trim())
            putJsonObject("school") {
                put("loginName", school.loginName)
                put("server", school.server)
            }
        }
        val a = execute(
            Request.Builder()
                .url(Config.backendURL + "/webuntis/password-reset")
                .header("X-API-Key", BuildConfig.BACKEND_API_KEY)
                .post(body.toString().toRequestBody(jsonType))
                .build(),
        )
        if (a.code !in 200..299) throw AppError(a.error ?: I18n.s.errors.resetFailed, httpCode = a.code)
    }

    // ── Reading and writing with the session ────────────────────────────────

    /** A JSON answer of `/webuntis[path]` for [s]; renews the token or the register session once when they ran out. */
    suspend fun json(s: UserSession, path: String, method: String = "GET", body: JsonObject? = null): JsonDyn {
        val a = call(s, path, method, body)
        if (a.code in 200..299) return a.json
        throw failure(a)
    }

    /** A file of `/webuntis[path]` (an attachment); null when the answer is no file. */
    suspend fun file(s: UserSession, path: String, name: String): UntisClient.DownloadedAttachment? {
        val a = call(s, path, "GET", null)
        if (a.code == 204 || a.code == 404) return null
        if (a.code !in 200..299) throw failure(a)
        if (a.bytes.isEmpty() || a.type.contains("json") || a.type.contains("html")) return null
        return UntisClient.DownloadedAttachment(name, a.type.substringBefore(';').trim().ifEmpty { "application/octet-stream" }, a.bytes)
    }

    /** As [UntisClient.signedIn]. */
    @Volatile
    var signedIn: (suspend (UserSession) -> UserSession?)? = null

    private suspend fun call(asked: UserSession, path: String, method: String, body: JsonObject?): Answer {
        // A stored copy has no register session: the sign-in behind it is waited for. Offline there
        // is none, and nothing can be read.
        val s = if (asked.isStored) signedIn?.invoke(asked) ?: asked else asked
        if (s.sessionId.isBlank() || s.apiToken.isNullOrBlank()) throw AppError.offlineNotSaved
        val sealed = s.sessionId
        val token = s.apiToken
        val first = send(s, path, method, body)
        if (!needsRenewal(first)) return first
        renew(s, first, sealed, token)
        return send(s, path, method, body)
    }

    private suspend fun send(s: UserSession, path: String, method: String, body: JsonObject?): Answer {
        val builder = Request.Builder()
            .url(Config.backendURL + "/webuntis" + path)
            .header("X-API-Key", BuildConfig.BACKEND_API_KEY)
            .header("Authorization", "Bearer ${s.apiToken.orEmpty()}")
            .header("X-DR-Session", s.sessionId)
            .header("Accept", "application/json")
        val payload = when {
            body != null -> body.toString().toRequestBody(jsonType)
            method == "POST" || method == "PUT" -> "{}".toRequestBody(jsonType)
            else -> null
        }
        builder.method(method, payload)
        return execute(builder.build())
    }

    /**
     * 401: the POKYH token ran out (no `session_expired`), or the register session did
     * (`session_expired`, `dr_session_invalid`). 403 `account_mismatch`/`school_mismatch`: the
     * register session belongs to an older sign-in. All are cured by a fresh sign-in.
     */
    private fun needsRenewal(a: Answer): Boolean =
        a.code == 401 || (a.code == 403 && (a.reason == "account_mismatch" || a.reason == "school_mismatch"))

    private suspend fun renew(s: UserSession, failed: Answer, sealed: String, token: String?) = renewing.withLock {
        // Another request renewed the session meanwhile.
        if (s.sessionId != sealed || s.apiToken != token) return@withLock
        val registerEnded = failed.code == 403 || failed.error == "session_expired"
        if (!registerEnded) {
            refreshedTokens(s.apiRefresh)?.let { (fresh, refresh) ->
                s.apiToken = fresh
                s.apiRefresh = refresh
                return@withLock
            }
        }
        val password = savedPassword(s.username) ?: throw AppError.sessionExpired
        val again = try {
            login(s.schoolRef, s.username, password, renewal = true)
        } catch (e: TwoFactorRequiredException) {
            // A code from the authenticator app can't be asked for here.
            throw AppError.sessionExpired
        } catch (e: Revoked) {
            throw AppError.sessionExpired
        } catch (e: AppError) {
            if (e.isNetwork || (e.httpCode ?: 0) >= 500) throw e
            throw AppError.sessionExpired
        }
        s.sessionId = again.sessionId
        s.apiToken = again.apiToken
        s.apiRefresh = again.apiRefresh
    }

    private suspend fun refreshedTokens(refresh: String?): Pair<String, String>? {
        if (refresh.isNullOrBlank()) return null
        val a = runCatching {
            execute(
                Request.Builder()
                    .url(Config.backendURL + "/auth/refresh")
                    .header("X-API-Key", BuildConfig.BACKEND_API_KEY)
                    .post(buildJsonObject { put("refreshToken", refresh) }.toString().toRequestBody(jsonType))
                    .build(),
            )
        }.getOrNull() ?: return null
        if (a.code !in 200..299) return null
        val token = a.json["token"].string ?: return null
        return token to (a.json["refreshToken"].string ?: refresh)
    }

    private fun failure(a: Answer): AppError {
        val e = I18n.s.errors
        return when {
            a.code == 401 -> AppError.sessionExpired
            a.code == 403 && a.reason == "not_allowed" -> AppError(e.registerNotAvailable, httpCode = 403)
            a.code == 503 -> AppError(a.error ?: e.registerDown, httpCode = 503)
            else -> AppError(a.error ?: e.badAnswer, httpCode = a.code)
        }
    }

    private suspend fun execute(request: Request): Answer = withContext(Work.waiting) {
        try {
            client.newCall(request).execute().use { r ->
                Answer(r.code, r.header("Content-Type").orEmpty(), r.body?.bytes() ?: ByteArray(0))
            }
        } catch (e: IOException) {
            throw AppError.noConnection()
        }
    }
}
