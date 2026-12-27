package dev.plattnericus.pokyh.data.untis

import dev.plattnericus.pokyh.data.model.ParentDay
import dev.plattnericus.pokyh.core.util.weighted
import dev.plattnericus.pokyh.core.calm.Work
import dev.plattnericus.pokyh.data.json.JsonDyn
import dev.plattnericus.pokyh.data.model.AbsenceEntry
import dev.plattnericus.pokyh.data.model.AbsenceMeta
import dev.plattnericus.pokyh.data.model.AbsenceReason
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.ClassService
import dev.plattnericus.pokyh.data.model.ClassregEvent
import dev.plattnericus.pokyh.data.model.GradeEntry
import dev.plattnericus.pokyh.data.model.HomeworkItem
import dev.plattnericus.pokyh.data.model.LessonDetail
import dev.plattnericus.pokyh.data.model.MessageAttachment
import dev.plattnericus.pokyh.data.model.MessageDetail
import dev.plattnericus.pokyh.data.model.MessageFolder
import dev.plattnericus.pokyh.data.model.MessagePreview
import dev.plattnericus.pokyh.data.model.MessageRecipient
import dev.plattnericus.pokyh.data.model.OutgoingAttachment
import dev.plattnericus.pokyh.data.model.ReplyForm
import dev.plattnericus.pokyh.data.model.SubjectGrades
import dev.plattnericus.pokyh.data.model.TimetableEntry
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.data.network.Config
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.todayIn
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import dev.plattnericus.pokyh.data.model.School
import dev.plattnericus.pokyh.data.model.ReadConfirmation
import dev.plattnericus.pokyh.data.model.RegisterAsk
import dev.plattnericus.pokyh.data.model.ReadStatusRecipient

/**
 * WebUntis client — replicates the frontend's server-proxy routes natively: JSON-RPC
 * `authenticate`, bearer token, timetable/grades/absences/messages. Ported 1:1 from the iOS
 * `UntisClient.swift`.
 *
 * Cookie handling is entirely manual (no [OkHttpClient] cookie jar): every request carries an
 * explicit `Cookie: JSESSIONID=...; schoolname="..."` header, and `Authorization: Bearer <token>`
 * once a token has been obtained. Every public function additionally takes the [UserSession] it
 * authenticates as, since — unlike the singleton-session iOS app — one client instance may serve
 * more than one signed-in account.
 */
/**
 * WebUntis wants the 6-digit code of the authenticator app (two-factor sign-in): the password
 * was right. [wrongCode]: a code was sent and it was wrong or expired.
 */
class TwoFactorRequiredException(val wrongCode: Boolean) : Exception("two_factor_required")

/**
 * What an answer that wasn't data means. An error page (5xx) is WebUntis being down: the
 * session stays and the stored copy with it. Otherwise it is the end of the session.
 */
internal fun turnedAway(code: Int): AppError =
    if (code >= 500) AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.untisDown, httpCode = code, untisFault = true) else AppError.sessionExpired

@Singleton
class UntisClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
    /** Accounts of the Digitales Register: the same calls, answered by pokyh-backend (data/register). */
    private val register: dev.plattnericus.pokyh.data.register.RegisterClient,
) {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    /**
     * Set by AppState: the real session of an account that was opened from its stored copy, once the
     * sign-in behind it is through; null when there is none to wait for.
     */
    @Volatile
    var signedIn: (suspend (UserSession) -> UserSession?)? = null

    /** Set by AppState: signs the open account in again when its session has ended. */
    @Volatile
    var renewal: SessionRenewal? = null

    /** The session to ask with: a stored copy has none of its own, so a page opened with it waits here. */
    private suspend fun live(s: UserSession): UserSession {
        if (s.sessionId.isNotEmpty()) return newest(s)
        return signedIn?.invoke(s)?.takeIf { it.sessionId.isNotEmpty() } ?: throw AppError.offlineNotSaved
    }

    /** [s], or the session that took its place since a page got hold of it. */
    fun newest(s: UserSession): UserSession = renewal?.newest(s) ?: s

    /** The session to ask once more with after WebUntis turned [s] away; null when it has really ended. */
    private suspend fun renewed(s: UserSession): UserSession? = when (val outcome = renewal?.renew(s)) {
        is SessionRenewal.Outcome.Renewed -> outcome.session
        // Nothing is wrong with the account: pages keep what they have, as without a connection.
        is SessionRenewal.Outcome.Away -> throw (outcome.why as? AppError)?.takeIf { it.isNetwork || it.untisFault }
            ?: if (outcome.why is IOException) AppError.noConnection() else AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.untisDown, untisFault = true)
        else -> null
    }

    /** The session WebUntis last answered to, and when. */
    @Volatile
    private var heard: Pair<String, Long> = "" to 0L

    /**
     * Before something is written: after a pause a request that changes nothing goes first, and with
     * it the session is renewed if it has ended. A write itself is never sent twice.
     */
    private suspend fun awake(s: UserSession): UserSession {
        val (id, at) = heard
        val current = live(s)
        if (renewal != null && !s.isRegister && (id != current.sessionId || System.currentTimeMillis() - at > PAUSE_MS)) {
            get("${s.schoolRef.base}${Config.Routes.token}", current)
        }
        return newest(current)
    }

    /** Never sends/accepts cookies automatically — cookies are set by hand on every call. */
    private val noCookieClient: OkHttpClient by lazy {
        BearerRenewal.client(okHttpClient.newBuilder().cookieJar(CookieJar.NO_COOKIES).build()).newBuilder()
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private fun cookieHeader(sessionId: String, school: School): String =
        "JSESSIONID=$sessionId; schoolname=\"${school.cookie}\""

    private fun Request.Builder.withAuth(session: UserSession): Request.Builder {
        val s = newest(session)
        header("Cookie", cookieHeader(s.sessionId, s.schoolRef))
        header("Accept", "application/json")
        if (s.bearerToken.isNotEmpty()) header("Authorization", "Bearer ${s.bearerToken}")
        return this
    }

    private suspend fun get(urlString: String, asked: UserSession, timeoutMs: Long? = null): Pair<String, Response> =
        withContext(Work.waiting) {
            val s = live(asked)
            val client = if (timeoutMs != null) {
                noCookieClient.newBuilder().callTimeout(timeoutMs, TimeUnit.MILLISECONDS).build()
            } else noCookieClient
            fun ask(): Pair<String, Response> {
                val response = client.newCall(Request.Builder().url(urlString).withAuth(s).build()).execute()
                val body = response.use { it.body?.string().orEmpty() }
                return body to response
            }
            val first = ask()
            if (!signedOut(first.first, first.second.code)) {
                if (first.second.isSuccessful) heard = newest(s).sessionId to System.currentTimeMillis()
                return@withContext first
            }
            // [ask] takes the newest session by itself.
            if (renewed(s) != null) ask() else first
        }

    /** The session is gone: a 401 or the login page, not an error page. */
    private fun signedOut(body: String, code: Int): Boolean = code == 401 || (code < 400 && body.firstOrNull() == '<')

    /**
     * Signed out: a 401 or the login page. A 403 is a right the school switched off (grades,
     * messages, …), not the end of the session.
     */
    private fun isHtmlOrAuthError(body: String, response: Response): Boolean {
        if (response.code == 401) return true
        return body.firstOrNull() == '<'
    }

    /** The school's breaks from a month ago on (JSON-RPC getHolidays), merged and named. */
    suspend fun holidays(s: UserSession): List<dev.plattnericus.pokyh.core.util.SchoolHoliday> = Work.read {
        // The register's schools: South Tyrol's school calendar, as the backend reckons it.
        if (s.isRegister) return@read register.json(s, "/holidays")["holidays"].array.mapNotNull { h ->
            val start = h["start"].string ?: return@mapNotNull null
            dev.plattnericus.pokyh.core.util.SchoolHoliday(start, h["end"].string ?: start, h["names"].array.mapNotNull { it.string })
        }
        val from = java.time.LocalDate.now().minusDays(31).toString()
        return@read dev.plattnericus.pokyh.core.util.SchoolHolidays.read(rpc("getHolidays", s, "holidays"), from)
    }

    // ── JSON-RPC ─────────────────────────────────────────────────────────────

    private suspend fun rpcFull(method: String, asked: UserSession, id: String, params: JSONObject = JSONObject()): JsonDyn =
        withContext(Work.waiting) {
            val s = live(asked)
            val answer = rpcOnce(method, s, id, params)
            if (answer["error"]["code"].int != NOT_AUTHENTICATED) return@withContext answer
            renewed(s)?.let { rpcOnce(method, it, id, params) } ?: answer
        }

    private suspend fun rpcOnce(method: String, s: UserSession, id: String, params: JSONObject = JSONObject()): JsonDyn =
        withContext(Work.waiting) {
            val url = "${s.schoolRef.base}${Config.Routes.jsonRpc}?school=${s.schoolRef.query}"
            val bodyJson = JSONObject().apply {
                put("id", id)
                put("method", method)
                put("params", params)
                put("jsonrpc", "2.0")
            }
            val request = Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .header("Cookie", cookieHeader(s.sessionId, s.schoolRef))
                .post(bodyJson.toString().toRequestBody(jsonMediaType))
                .build()
            val response = noCookieClient.newCall(request).execute()
            val text = response.use { it.body?.string().orEmpty() }
            JsonDyn.parse(text)
        }

    private suspend fun rpc(method: String, s: UserSession, id: String): JsonDyn = rpcFull(method, s, id)["result"]

    /** Ends a session made for one look in the background, at WebUntis or the register. */
    suspend fun signOut(s: UserSession) {
        if (s.sessionId.isBlank()) return
        if (s.isRegister) register.json(s, "/digitalesregister/logout", method = "POST") else rpcOnce("logout", s, id = "pokyh-app")
    }

    // ── Login ────────────────────────────────────────────────────────────────

    /**
     * [token]: the 6-digit code of the authenticator app, for an account with two-factor
     * sign-in — asked for after a [TwoFactorRequiredException].
     */
    suspend fun login(username: String, password: String, token: String? = null, school: School = School.Default): UserSession =
        // What signing in asks for on its way never waits for another signing in.
        withContext(SessionRenewal.Signing) { signIn(username, password, token, school) }

    private suspend fun signIn(username: String, password: String, token: String?, school: School): UserSession {
        // A school of the Digitales Register: through pokyh-backend. Called here only by the app
        // signing itself in again (background sync, refreshing a saved account).
        if (school.isRegister) return register.login(school, username, password, token, renewal = true)
        val user = username.trim().lowercase()
        if (user.isEmpty() || password.isEmpty()) {
            throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.needCredentials)
        }

        // An Office 365 account: the app key instead of a password.
        if (AppKey.isKey(password)) return loginWithKey(user, password.removePrefix(AppKey.PREFIX), school)

        // With the code: only WebUntis' own sign-in form takes it.
        if (token != null) return loginWithForm(user, password, token, school)

        // 1. JSON-RPC authenticate
        val rpcUrl = "${school.base}${Config.Routes.jsonRpc}?school=${school.query}"
        val rpcBody = JSONObject().apply {
            put("id", "pockyh-web")
            put("method", "authenticate")
            put(
                "params",
                JSONObject().apply {
                    put("user", user)
                    put("password", password)
                    put("client", Config.untisClient)
                },
            )
            put("jsonrpc", "2.0")
        }
        val authRequest = Request.Builder()
            .url(rpcUrl)
            .header("Content-Type", "application/json")
            .post(rpcBody.toString().toRequestBody(jsonMediaType))
            .build()
        val authResponse = withContext(Work.waiting) { noCookieClient.newCall(authRequest).execute() }
        val authBody = authResponse.use { it.body?.string().orEmpty() }

        // Set-Cookie → JSESSIONID (search every Set-Cookie header line, not just the first).
        val sessionId = authResponse.headers("Set-Cookie")
            .firstNotNullOfOrNull { Regex("JSESSIONID=([^;]+)").find(it)?.groupValues?.get(1) }
            ?: ""

        val json = JsonDyn.parse(authBody)
        if (json["error"].exists) {
            // An account with two-factor sign-in cannot sign in through JSON-RPC; WebUntis'
            // sign-in form tells whether that is why (and then the code is asked for). Not
            // after a plain wrong password (-8504): that would count every typo twice
            // towards WebUntis' lock-out.
            if (json["error"]["code"].int != -8504) {
                when (val form = formLogin(user, password, null, school)) {
                    is FormLogin.Ok -> return completeFormLogin(user, form.sessionId, school)
                    FormLogin.CodeRequired -> throw TwoFactorRequiredException(wrongCode = false)
                    else -> Unit
                }
            }
            if (json["error"]["code"].int == -8504) {
                throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.badCredentials, refusal = AppError.Refusal.WrongCredentials)
            }
            throw AppError(json["error"]["message"].string ?: dev.plattnericus.pokyh.core.i18n.I18n.s.errors.loginFailed)
        }
        // An error page instead of an answer: WebUntis is down, whatever the password.
        if (!json["result"].exists) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.untisDown, untisFault = true)
        val studentId = json["result"]["personId"].int ?: throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.loginFailed)
        val klasseId0 = json["result"]["klasseId"].int ?: 0
        val personType = json["result"]["personType"].int
        return completeLogin(user, sessionId, studentId, klasseId0, personType, school)
    }

    /**
     * Signs in with the account's app key: the one-time code of the moment through WebUntis'
     * mobile interface (`jsonrpc_intern.do?m=getUserData2017`), as the official app and the web
     * backend do. The same WebUntis session comes back as for a password.
     */
    private suspend fun loginWithKey(user: String, key: String, school: School): UserSession {
        val now = System.currentTimeMillis()
        val body = JSONObject()
            .put("id", "pokyh-app")
            .put("method", "getUserData2017")
            .put("params", JSONArray().put(JSONObject().put("auth", JSONObject().put("clientTime", now).put("user", user).put("otp", AppKey.totp(key, now)))))
            .put("jsonrpc", "2.0")
        val request = Request.Builder()
            .url("${school.base}/jsonrpc_intern.do?m=getUserData2017&school=${school.query}&v=i2.2")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(jsonMediaType))
            .build()
        val response = withContext(Work.waiting) { noCookieClient.newCall(request).execute() }
        val text = response.use { it.body?.string().orEmpty() }
        if (!response.isSuccessful) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.untisDown, untisFault = true)
        val sessionId = response.headers("Set-Cookie").firstNotNullOfOrNull { Regex("JSESSIONID=([^;]+)").find(it)?.groupValues?.get(1) }.orEmpty()
        val json = JsonDyn.parse(text)
        if (json["error"].exists || !json["result"].exists) {
            if (json["error"]["code"].int == -8504) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.login.badKey, refusal = AppError.Refusal.WrongCredentials)
            throw AppError(json["error"]["message"].string ?: dev.plattnericus.pokyh.core.i18n.I18n.s.errors.loginFailed)
        }
        if (sessionId.isEmpty()) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.loginFailed)
        val u = json["result"]["userData"]
        val personId = u["elemId"].int?.takeIf { it > 0 } ?: 0
        val personType = when (u["elemType"].string?.uppercase()) {
            "TEACHER" -> 2
            "STUDENT" -> 5
            "PARENT", "LEGAL_GUARDIAN" -> 12
            else -> null
        }
        val klassen = u["klassenIds"].array.mapNotNull { it.int }.filter { it > 0 }
        if (personId == 0) return completeFormLogin(user, sessionId, school)
        return completeLogin(user, sessionId, personId, if (klassen.size == 1) klassen[0] else 0, personType, school)
    }

    /** What WebUntis' sign-in form (POST /j_spring_security_check) answered. */
    private sealed interface FormLogin {
        data class Ok(val sessionId: String) : FormLogin
        data object CodeRequired : FormLogin
        data object CodeWrong : FormLogin
        data object BadCredentials : FormLogin
        data object Refused : FormLogin
        data object Unavailable : FormLogin
    }

    /**
     * Signs in through WebUntis' own sign-in form, as its website does — the way that knows the
     * second factor. It wants an anonymous session and its CSRF token first, which the school's
     * sign-in page hands out.
     */
    private suspend fun formLogin(user: String, password: String, token: String?, school: School): FormLogin = withContext(Work.waiting) {
        try {
            val page = Request.Builder()
                .url("${school.base}/?school=${school.query}")
                .header("Accept", "text/html")
                .build()
            val pageResponse = noCookieClient.newCall(page).execute()
            val pageBody = pageResponse.use { it.body?.string().orEmpty() }
            val anonymous = pageResponse.headers("Set-Cookie")
                .firstNotNullOfOrNull { Regex("JSESSIONID=([^;]+)").find(it)?.groupValues?.get(1) }
                ?: return@withContext FormLogin.Unavailable
            val csrf = Regex("\"csrfToken\"\\s*:\\s*\"([^\"]+)\"").find(pageBody)?.groupValues?.get(1)
            val tenant = Regex("\"tenantId\"\\s*:\\s*\"?([0-9A-Za-z-]+)\"?").find(pageBody)?.groupValues?.get(1)

            val form = FormBody.Builder()
                .add("school", school.loginName)
                .add("j_username", user)
                .add("j_password", password)
                .apply { if (token != null) add("token", token) }
                .build()
            val request = Request.Builder()
                .url("${school.base}/j_spring_security_check")
                .header("Cookie", cookieHeader(anonymous, school))
                .header("Accept", "application/json")
                .apply {
                    if (csrf != null) header("X-CSRF-TOKEN", csrf)
                    if (tenant != null) header("Tenant-Id", tenant)
                }
                .post(form)
                .build()
            val response = noCookieClient.newBuilder().followRedirects(false).build().newCall(request).execute()
            val body = response.use { it.body?.string().orEmpty() }
            val answer = runCatching { JSONObject(body) }.getOrNull()
                ?: return@withContext if (response.code >= 500) FormLogin.Unavailable else FormLogin.Refused
            when (answer.optString("state")) {
                "SUCCESS" -> FormLogin.Ok(
                    response.headers("Set-Cookie")
                        .firstNotNullOfOrNull { Regex("JSESSIONID=([^;]+)").find(it)?.groupValues?.get(1) }
                        ?: anonymous,
                )
                "TOKEN_REQUIRED" ->
                    if (token != null || answer.optBoolean("invalidToken")) FormLogin.CodeWrong else FormLogin.CodeRequired
                "LOGIN_ERROR" -> FormLogin.BadCredentials
                else -> FormLogin.Refused
            }
        } catch (e: IOException) {
            FormLogin.Unavailable
        }
    }

    private suspend fun loginWithForm(user: String, password: String, token: String, school: School): UserSession =
        when (val form = formLogin(user, password, token, school)) {
            is FormLogin.Ok -> completeFormLogin(user, form.sessionId, school)
            FormLogin.CodeRequired, FormLogin.CodeWrong -> throw TwoFactorRequiredException(wrongCode = true)
            FormLogin.BadCredentials -> throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.badCredentials, refusal = AppError.Refusal.WrongCredentials)
            FormLogin.Refused -> throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.refused)
            FormLogin.Unavailable -> throw AppError.noConnection()
        }

    /** The sign-in form names no person: the app data does (`user.person.id`). */
    private suspend fun completeFormLogin(user: String, sessionId: String, school: School): UserSession {
        val bare = UserSession(
            sessionId = sessionId, bearerToken = "", studentId = 0, klasseId = 0,
            klasseName = "", username = user, personName = null, personType = null, isParent = false,
            apiToken = null, apiRefresh = null, stableUid = null, classId = null, imageUrl = null, school = school,
        )
        val bearer = runCatching { fetchToken(bare) }.getOrDefault("")
        val appData = runCatching { fetchAppData(bare.copy(bearerToken = bearer)) }.getOrNull()
        val personId = appData?.let { personIdRaw(it.raw) } ?: 0
        if (personId <= 0) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.loginFailed)
        return completeLogin(user, sessionId, personId, 0, null, school)
    }

    private fun personIdRaw(raw: Any?): Int? {
        val root = raw as? JSONObject ?: return null
        val userNode = (root.optJSONObject("data") ?: root).optJSONObject("user") ?: root.optJSONObject("user")
        return rawInt(userNode?.optJSONObject("person")?.opt("id")) ?: rawInt(userNode?.opt("personId"))
    }

    /** Everything after WebUntis signed the account in: bearer token, class, student list, app data. */
    private suspend fun completeLogin(user: String, sessionId: String, studentId: Int, klasseId0: Int, personType: Int?, school: School): UserSession = Work.read {

        var bearerToken = ""
        var klasseName = ""
        var resolvedStudentId = studentId
        var resolvedKlasseId = klasseId0
        var personName: String? = null
        var isParent = false
        var imageUrl: String? = null

        // 2.–4. Bearer token, class name and student list — in parallel. None of the three
        // needs the bearer token: the token endpoint and getKlassen/getStudents (JSON-RPC)
        // authenticate via the JSESSIONID cookie alone. Immutable snapshot for the concurrent
        // tasks (no data race — the mutable locals above are only touched after the await).
        val snapshot = UserSession(
            sessionId = sessionId, bearerToken = "", studentId = studentId, klasseId = klasseId0,
            klasseName = "", username = user, personName = null, personType = personType, isParent = false,
            apiToken = null, apiRefresh = null, stableUid = null, classId = null, imageUrl = null, school = school,
        )
        coroutineScope {
            val tokenDeferred = async { runCatching { fetchToken(snapshot) }.getOrDefault("") }
            val klassenDeferred = async { runCatching { fetchKlassen(snapshot, klasseId0) }.getOrDefault("") }
            val studentsDeferred = async { runCatching { fetchStudents(snapshot) }.getOrDefault(emptyList()) }
            bearerToken = tokenDeferred.await()
            klasseName = klassenDeferred.await()
            val studentList = studentsDeferred.await()

            // Resolve the effective student/parent + name + klasseId. personType 5 = student
            // (WebUntis) — so a student is never mistakenly treated as a parent, even when
            // `getStudents` comes back empty.
            val isStudentType = personType == 5
            val isStudentSelf = studentList.any { it.id == studentId }
            val isParentCandidate = !isStudentType && !isStudentSelf

            if (isStudentType || isStudentSelf) {
                val me = studentList.firstOrNull { it.id == studentId }
                personName = me?.name
                val kid = me?.klasseId
                if (resolvedKlasseId <= 0 && kid != null && kid > 0) resolvedKlasseId = kid
            } else if (studentList.isNotEmpty()) {
                val first = studentList[0]
                resolvedStudentId = first.id
                val kid = first.klasseId
                if (kid != null && kid > 0) resolvedKlasseId = kid
                personName = first.name
                isParent = true
            }

            // App data AT MOST once (expensive: several endpoints) — only when something is
            // still missing: klasseId unknown, a real parent account without a student list, or
            // the person's own name (schools that lock getStudents for students: the greeting
            // and the profile then showed the login name, "pfei-eman", instead of the real one).
            val needsParentResolve = isParentCandidate && studentList.isEmpty()
            if (resolvedKlasseId <= 0 || needsParentResolve || personName.isNullOrBlank()) {
                val appDataSnapshot = snapshot.copy(
                    bearerToken = bearerToken, studentId = resolvedStudentId, klasseId = resolvedKlasseId,
                )
                val appData = runCatching { fetchAppData(appDataSnapshot) }.getOrNull()
                if (appData != null) {
                    if (needsParentResolve) {
                        isParent = detectParentRaw(appData.raw)
                        extractChildStudentIdRaw(appData.raw, studentId)?.let { resolvedStudentId = it }
                        if (personName == null) personName = extractChildName(appData.json)
                    }
                    // The web's name (pokyh-backend extractAbsenceSubjectName): a guardian's child,
                    // else the signed-in person's own display name.
                    if (personName.isNullOrBlank()) personName = extractChildName(appData.json) ?: extractPersonName(appData.json)
                    if (resolvedKlasseId <= 0) {
                        extractKlasseIdRaw(appData.raw, resolvedStudentId)?.let { if (it > 0) resolvedKlasseId = it }
                    }
                    imageUrl = extractImageUrl(appData.json, isParent)
                }
            }

            // Last resort: the class only appears in the timetable (block-teaching schools:
            // authenticate=0, getStudents locked, app/data has no class). Pull the class name
            // out of the timetable, map it to the numeric id via getKlassen. Cached. Also
            // applies to parents: resolvedStudentId is then the child, whose timetable carries
            // the class — otherwise parent accounts end up with no resolvable klasseId.
            if (resolvedKlasseId <= 0 && (isStudentType || isParent) && resolvedStudentId > 0) {
                val cacheKey = classCacheKey(user)
                val cached = classCache[cacheKey]
                if (cached != null) {
                    resolvedKlasseId = cached.id
                    if (klasseName.isEmpty()) klasseName = cached.name
                } else {
                    val classSnapshot = snapshot.copy(
                        bearerToken = bearerToken, studentId = resolvedStudentId, klasseId = resolvedKlasseId,
                    )
                    val resolved = resolveStudentClass(classSnapshot)
                    if (resolved != null) {
                        resolvedKlasseId = resolved.first
                        if (klasseName.isEmpty()) klasseName = resolved.second
                        classCache[cacheKey] = KlasseCacheEntry(resolved.first, resolved.second)
                    }
                }
            }
        }

        if (personName?.isEmpty() == true) personName = null

        return@read UserSession(
            sessionId = sessionId, bearerToken = bearerToken, studentId = resolvedStudentId,
            klasseId = resolvedKlasseId, klasseName = klasseName, username = user, personName = personName,
            personType = personType, isParent = isParent, apiToken = null, apiRefresh = null,
            stableUid = null, classId = null, imageUrl = imageUrl, school = school,
        )
    }

    private suspend fun fetchToken(s: UserSession): String {
        val (body, resp) = get("${s.schoolRef.base}${Config.Routes.token}", s)
        if (resp.code != 200) return ""
        val tok = body.trim()
        return if (tok.count { it == '.' } == 2) tok else ""
    }

    private suspend fun fetchKlassen(s: UserSession, klasseId: Int): String {
        val result = rpc("getKlassen", s, "pockyh-klassen")
        for (k in result.array) {
            if (k["id"].int == klasseId) return k["name"].string ?: ""
        }
        return ""
    }

    // ── Class resolution via the timetable (students) ──────────────────────────
    // The class shows up per lesson as an element with `type == "CLASS"` (no numeric id).
    // Extract the name → map it to the numeric klasseId via getKlassen.

    private data class StudentInfo(val id: Int, val klasseId: Int?, val name: String)

    private suspend fun fetchStudents(s: UserSession): List<StudentInfo> {
        val result = rpc("getStudents", s, "pockyh-students")
        return result.array.mapNotNull { st ->
            val id = st["id"].int ?: return@mapNotNull null
            val fore = st["foreName"].string ?: st["firstName"].string ?: ""
            val long = st["longName"].string ?: st["lastName"].string ?: ""
            val full = listOf(fore, long).filter { it.isNotEmpty() }.joinToString(" ")
            val kid = st["klasseId"].int ?: st["klasse"]["id"].int
            StudentInfo(id, kid, full.ifEmpty { st["name"].string ?: "" })
        }
    }

    /** Combined: class name from the timetable, mapped to the numeric klasseId. */
    private suspend fun resolveStudentClass(s: UserSession): Pair<Int, String>? {
        val cls = classNameFromTimetable(s) ?: return null
        val id = klasseIdForName(cls.first, cls.second, s) ?: return null
        if (id <= 0) return null
        return id to cls.first
    }

    /**
     * Finds a week WITH lessons and returns (shortName, longName) of the class. Vocational
     * schools run block teaching, so whole weeks can be empty — sample across the school year
     * (current week first).
     */
    private suspend fun classNameFromTimetable(s: UserSession): Pair<String, String>? {
        val sy = currentSchoolYear()
        val days = mutableListOf<LocalDate>()
        days.add(Clock.System.todayIn(TimeZone.currentSystemDefault()))
        for (m in listOf(9, 10, 11, 12)) days.add(LocalDate(sy, m, 15))
        for (m in listOf(1, 2, 3, 4, 5, 6)) days.add(LocalDate(sy + 1, m, 15))
        for (day in days) {
            val start = day.toString()
            val end = day.plus(DatePeriod(days = 5)).toString()
            val url = "${s.schoolRef.base}${Config.Routes.timetable}?start=$start&end=$end&format=1" +
                "&resourceType=STUDENT&resources=${s.studentId}&periodTypes=&timetableType=MY_TIMETABLE&layout=START_TIME"
            val (body, resp) = runCatching { get(url, s, timeoutMs = 8000) }.getOrNull() ?: continue
            if (resp.code != 200) continue
            extractClassName(JsonDyn.parse(body))?.let { return it }
        }
        return null
    }

    /** Class element (`type == "CLASS"`) out of the timetable's grid positions. */
    private fun extractClassName(json: JsonDyn): Pair<String, String>? {
        for (day in json["days"].array) {
            for (ge in day["gridEntries"].array) {
                for (posKey in listOf("position1", "position2", "position3", "position4", "position5", "position6", "position7")) {
                    for (el in ge[posKey].array) {
                        if (el["current"]["type"].string == "CLASS") {
                            val short = el["current"]["shortName"].string ?: el["current"]["displayName"].string ?: ""
                            if (short.isEmpty()) continue
                            return short to (el["current"]["longName"].string ?: short)
                        }
                    }
                }
            }
        }
        return null
    }

    private suspend fun getKlassenFull(schoolyearId: Int?, s: UserSession): JsonDyn {
        val params = JSONObject()
        if (schoolyearId != null) params.put("schoolyearId", schoolyearId)
        return rpcFull("getKlassen", s, "pockyh-klassen", params)
    }

    /** Schoolyear id for the current school year (via getSchoolyears, robust to a null "current"). */
    private suspend fun resolvedSchoolyearId(s: UserSession): Int? {
        val id = runCatching { schoolyearId(currentSchoolYear(), s) }.getOrNull()
        return if (id != null && id > 0) id else null
    }

    /** Numeric klasseId by name match via getKlassen (with schoolyear context). */
    private suspend fun klasseIdForName(short: String, long: String, s: UserSession): Int? {
        val syId = resolvedSchoolyearId(s)
        val j = runCatching { getKlassenFull(syId, s) }.getOrNull() ?: return null
        val arr = j["result"].array
        val shortLower = short.lowercase()
        for (k in arr) {
            if ((k["name"].string ?: "").lowercase() == shortLower) {
                val id = k["id"].int
                if (id != null && id > 0) return id
            }
        }
        val longLower = long.lowercase()
        for (k in arr) {
            val ln = (k["longName"].string ?: "").lowercase()
            if (ln.isNotEmpty() && (longLower.contains(ln) || ln.contains(shortLower))) {
                val id = k["id"].int
                if (id != null && id > 0) return id
            }
        }
        return null
    }

    // ── Class cache (per user + school year) — avoids re-hitting the timetable/getKlassen ──
    // TODO: this is in-memory only for now (dies with the process); wire it into a persistent
    // PreferencesStore-backed cache (keyed the same way) once that component exists, mirroring
    // the UserDefaults-backed `cachedKlasse`/`cacheKlasse` on iOS.
    private data class KlasseCacheEntry(val id: Int, val name: String)
    private val classCache = ConcurrentHashMap<String, KlasseCacheEntry>()
    private fun classCacheKey(username: String): String = "pokyh_klasse_${username.lowercase()}_${currentSchoolYear()}"

    // ── App data (parent/guardian resolution) ───────────────────────────────

    private data class AppDataResult(val json: JsonDyn, val raw: Any?)

    private suspend fun fetchAppData(s: UserSession): AppDataResult? {
        // Each endpoint independent + time-boxed → one slow endpoint doesn't block the whole login.
        for (path in Config.Routes.appDataCandidates) {
            val (body, resp) = runCatching { get("${s.schoolRef.base}$path", s, timeoutMs = 6000) }.getOrNull() ?: continue
            if (isHtmlOrAuthError(body, resp) || resp.code != 200) continue
            val raw = runCatching { JSONTokener(body).nextValue() }.getOrNull()
            if (raw is JSONObject) return AppDataResult(JsonDyn.parse(body), raw)
        }
        return null
    }

    // The four heuristics below walk the RAW parsed app-data tree (org.json, not JsonDyn) —
    // exactly like the iOS source, which also bypasses its JSON wrapper here and walks
    // `json.raw` (`[String: Any]`/`[Any]`) directly, since the shape is unknown ahead of time.

    private val parentRoles = setOf(
        "PARENT", "GUARDIAN", "LEGAL_GUARDIAN", "LEGALGUARDIAN", "ERZIEHUNGSBERECHTIGT", "PARENT_ROLE", "PERSONTYPE_PARENT",
    )

    private fun detectParentRaw(root: Any?): Boolean {
        var found = false
        fun collect(node: Any?, depth: Int) {
            if (depth > 8) return
            when (node) {
                is String -> if (node.uppercase() in parentRoles) found = true
                is JSONArray -> for (i in 0 until node.length()) collect(node.opt(i), depth + 1)
                is JSONObject -> for (key in node.keys()) collect(node.opt(key), depth + 1)
            }
        }
        collect(root, 0)
        return found
    }

    private fun rawInt(value: Any?): Int? = when (value) {
        is Number -> value.toInt()
        is String -> value.toIntOrNull()
        else -> null
    }

    /** Child student id from the app data (`user.students[0].id`) — mirrors the frontend. */
    private fun extractChildStudentIdRaw(root: Any?, exclude: Int): Int? {
        val fromArrays = mutableListOf<Int>()
        val heuristic = mutableListOf<Int>()
        fun walk(node: Any?, depth: Int) {
            if (depth > 8) return
            if (node is JSONArray) {
                for (i in 0 until node.length()) walk(node.opt(i), depth + 1)
                return
            }
            val o = node as? JSONObject ?: return
            for (key in listOf("students", "children")) {
                val arr = o.opt(key) as? JSONArray ?: continue
                for (i in 0 until arr.length()) {
                    val c = arr.opt(i) as? JSONObject ?: continue
                    val id = rawInt(c.opt("id")) ?: rawInt(c.opt("studentId")) ?: rawInt(c.opt("personId"))
                    if (id != null && id > 0 && id != exclude) fromArrays.add(id)
                }
            }
            val hasKlasse = o.has("klasseId") || o.has("klasse") || o.has("className") || o.has("klasseName")
            val typeStr = (o.opt("type") ?: o.opt("role") ?: o.opt("personType"))?.toString()?.uppercase() ?: ""
            if (hasKlasse || typeStr.contains("STUDENT") || typeStr == "5") {
                val id = rawInt(o.opt("id")) ?: rawInt(o.opt("personId")) ?: rawInt(o.opt("studentId"))
                if (id != null && id > 0 && id != exclude) heuristic.add(id)
            }
            for (key in o.keys()) walk(o.opt(key), depth + 1)
        }
        walk(root, 0)
        return fromArrays.firstOrNull() ?: heuristic.firstOrNull()
    }

    /**
     * Class id from the app data (for students whose `authenticate`/`getStudents` doesn't carry
     * a klasseId). Priority: the signed-in student's own class, then `students[].klasseId`, then
     * any `klasse.id`/`klasseId`.
     */
    private fun extractKlasseIdRaw(root: Any?, personId: Int): Int? {
        val matched = mutableListOf<Int>()
        val fromStudents = mutableListOf<Int>()
        val fromKlassenArr = mutableListOf<Int>()
        val fromKlasseObj = mutableListOf<Int>()
        val fromField = mutableListOf<Int>()

        fun klasseIdOf(o: JSONObject): Int? {
            (o.opt("klasse") as? JSONObject)?.let { k -> rawInt(k.opt("id"))?.let { if (it > 0) return it } }
            rawInt(o.opt("klasseId"))?.let { if (it > 0) return it }
            return null
        }

        fun walk(node: Any?, depth: Int) {
            if (depth > 8) return
            if (node is JSONArray) {
                for (i in 0 until node.length()) walk(node.opt(i), depth + 1)
                return
            }
            val o = node as? JSONObject ?: return
            val oid = rawInt(o.opt("id")) ?: rawInt(o.opt("personId")) ?: rawInt(o.opt("studentId"))
            if (oid != null && oid == personId) klasseIdOf(o)?.let { matched.add(it) }
            (o.opt("students") as? JSONArray)?.let { arr ->
                for (i in 0 until arr.length()) (arr.opt(i) as? JSONObject)?.let { c -> klasseIdOf(c)?.let { fromStudents.add(it) } }
            }
            (o.opt("children") as? JSONArray)?.let { arr ->
                for (i in 0 until arr.length()) (arr.opt(i) as? JSONObject)?.let { c -> klasseIdOf(c)?.let { fromStudents.add(it) } }
            }
            (o.opt("klassen") as? JSONArray)?.let { arr ->
                for (i in 0 until arr.length()) (arr.opt(i) as? JSONObject)?.let { k -> rawInt(k.opt("id"))?.let { if (it > 0) fromKlassenArr.add(it) } }
            }
            (o.opt("klasse") as? JSONObject)?.let { k -> rawInt(k.opt("id"))?.let { if (it > 0) fromKlasseObj.add(it) } }
            rawInt(o.opt("klasseId"))?.let { if (it > 0) fromField.add(it) }
            for (key in o.keys()) walk(o.opt(key), depth + 1)
        }
        walk(root, 0)
        return matched.firstOrNull() ?: fromStudents.firstOrNull() ?: fromKlassenArr.firstOrNull()
            ?: fromKlasseObj.firstOrNull() ?: fromField.firstOrNull()
    }

    /**
     * The profile picture URL out of app-data.
     *
     * WebUntis puts it in one of several places depending on the endpoint that answered and the
     * account type, so this walks the same candidate list the web frontend's `extractImageUrl`
     * does (`lib/untis-permissions.ts`) rather than checking only `user.person.imageUrl` —
     * which is what it used to do, and why guardian accounts and the `v2/app/data` shape never
     * produced a picture. For a guardian the child's image comes first: that's whose data the
     * app is showing.
     */
    private fun extractImageUrl(appData: JsonDyn, isParent: Boolean): String? {
        val roots = listOf(appData["data"]["user"], appData["user"], appData["data"], appData)
        val candidates = buildList {
            if (isParent) {
                roots.forEach { root -> add(root["students"].array.firstOrNull()?.get("imageUrl")?.string) }
            }
            roots.forEach { root ->
                add(root["person"]["imageUrl"].string)
                add(root["imageUrl"].string)
            }
        }
        return candidates.firstNotNullOfOrNull { it?.trim()?.takeIf(String::isNotEmpty) }
    }

    /**
     * Fetches app-data purely to resolve the signed-in user's profile picture, for sessions that
     * never needed app-data during login (a student whose class resolved from `getStudents`
     * doesn't, which is the common case — so the picture was simply never looked up).
     *
     * Deliberately lazy and on-demand rather than folded into login: app-data is several
     * endpoints, and most of the time nothing needs it. The web frontend takes the same approach
     * in its `profile-image` route, which falls back to a live app-data lookup when the value
     * captured at login is missing.
     */
    suspend fun fetchProfileImageUrl(session: UserSession): String? = Work.read {
        // The register's picture needs the session to be fetched: no address to hand out.
        if (session.isRegister) return@read null
        val appData = runCatching { fetchAppData(session) }.getOrNull() ?: return@read null
        return@read extractImageUrl(appData.json, session.isParent)
    }

    private fun extractChildName(appData: JsonDyn): String? {
        val lists = listOf(
            appData["data"]["user"]["students"].array,
            appData["user"]["students"].array,
            appData["students"].array,
        )
        val first = lists.firstOrNull { it.isNotEmpty() }?.first() ?: return null
        val name = first["displayName"].string ?: return null
        return name.trim().takeIf { it.isNotEmpty() }
    }

    /**
     * The signed-in person's own name in the app data — `user.person.displayName`, else its fore-
     * and long name — as pokyh-backend's `extractPersonName` reads it ("Pfeifer Emanuel").
     */
    private fun extractPersonName(appData: JsonDyn): String? {
        val user = appData["data"]["user"].takeIf { it.dictionary.isNotEmpty() } ?: appData["user"]
        val ownPerson = user["person"].takeIf { it.dictionary.isNotEmpty() }
        val person = ownPerson ?: user
        // `name` only on the person: the user's own `name` is the login name.
        listOf(person["displayName"].string, user["displayName"].string, ownPerson?.get("name")?.string)
            .firstOrNull { !it.isNullOrBlank() }
            ?.let { return it.trim() }
        val fore = person["foreName"].string ?: person["firstName"].string ?: person["firstname"].string
        val long = person["longName"].string ?: person["lastName"].string ?: person["lastname"].string
        return listOfNotNull(fore, long).joinToString(" ").trim().takeIf { it.isNotEmpty() }
    }

    // ── School years / dates ─────────────────────────────────────────────────

    private fun currentSchoolYear(): Int {
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        return if (today.month.number >= 9) today.year else today.year - 1
    }

    private fun todayCompactInt(): Int {
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        return today.year * 10000 + today.month.number * 100 + today.day
    }

    /** Schoolyear id; -1 = session expired, null = not found. `year` null = the current one. */
    private suspend fun schoolyearId(year: Int?, s: UserSession): Int? {
        fun isAuthErr(j: JsonDyn): Boolean {
            val code = j["error"]["code"].int
            return code == -8500 || code == -8501 || code == -8520
        }
        if (year != null) {
            val j = rpcFull("getSchoolyears", s, "sy2")
            if (isAuthErr(j)) return -1
            for (y in j["result"].array) {
                if ((y["startDate"].int ?: 0) / 10000 == year) y["id"].int?.let { return it }
            }
            return null
        }
        val cur = rpcFull("getCurrentSchoolyear", s, "sy")
        if (isAuthErr(cur)) return -1
        cur["result"]["id"].int?.let { return it }
        val all = rpcFull("getSchoolyears", s, "sy2")
        if (isAuthErr(all)) return -1
        val years = all["result"].array
        val now = todayCompactInt()
        val current = years.firstOrNull { (it["startDate"].int ?: 0) <= now && (it["endDate"].int ?: 0) >= now }
        if (current != null) return current["id"].int
        return years.sortedByDescending { it["startDate"].int ?: 0 }.firstOrNull()?.get("id")?.int
    }

    /**
     * Which of the school years beginning in [years] hold nothing of the pupil ([SchoolYearData]);
     * null when WebUntis gave no list of its years.
     */
    suspend fun emptySchoolYears(session: UserSession, years: List<Int>): SchoolYearData.Result? = Work.read {
        if (session.isRegister) return@read null
        val listed = rpcFull("getSchoolyears", session, "sy2")
        if (!listed["result"].exists) return@read null
        val base = session.schoolRef.base
        val id = session.studentId

        /** One quiet read: what it holds, NONE for a status that says there is nothing, else UNKNOWN. */
        suspend fun look(url: String, nothing: Set<Int>, find: (JsonDyn) -> SchoolYearData.Finding): SchoolYearData.Finding {
            val (body, resp) = get(url, session, timeoutMs = 10_000)
            return when {
                isHtmlOrAuthError(body, resp) -> SchoolYearData.Finding.UNKNOWN
                resp.code == 200 -> find(JsonDyn.parse(body))
                resp.code in nothing -> SchoolYearData.Finding.NONE
                else -> SchoolYearData.Finding.UNKNOWN
            }
        }
        return@read SchoolYearData.yearsWithoutData(SchoolYearData.rows(listed["result"]).filter { it.year in years }, object : SchoolYearData.Reads {
            // One page is enough: a year missing from it is looked at on its own.
            override suspend fun absenceDays(from: Int, to: Int): List<Int> {
                val (body, resp) = get("$base${Config.Routes.absences}?studentId=$id&startDate=$from&endDate=$to&excuseStatusId=-1", session)
                if (isHtmlOrAuthError(body, resp)) throw turnedAway(resp.code)
                if (resp.code == 403) return emptyList()
                val json = JsonDyn.parse(body)
                if (resp.code != 200 || !json["data"].exists) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.absences(resp.code))
                return json["data"]["absences"].array.mapNotNull { it["startDate"].int }
            }

            override suspend fun lessons(yearId: Int) =
                look("$base${Config.Routes.gradeList}?studentId=$id&schoolyearId=$yearId", setOf(400, 403, 404, 422), SchoolYearData::lessonsIn)

            override suspend fun timetable(from: java.time.LocalDate, to: java.time.LocalDate) = look(
                "$base${Config.Routes.timetable}?start=$from&end=$to&format=1&resourceType=STUDENT&resources=$id&periodTypes=&timetableType=MY_TIMETABLE&layout=START_TIME",
                setOf(403, 404), SchoolYearData::entriesIn,
            )
        })
    }

    // ── Stundenplan / Timetable ──────────────────────────────────────────────

    /**
     * Week of entries starting [weekStartYyyyMMdd] (ISO `yyyy-MM-dd`); end = start + 5 days,
     * matching the frontend/iOS week window (Mon–Sat).
     */
    suspend fun timetable(
        session: UserSession,
        studentId: Int,
        weekStartYyyyMMdd: String,
        /** Another timetable, as far as the school shows it to this account (WebUntis refuses the rest). */
        source: dev.plattnericus.pokyh.data.model.TimetableSource? = null,
    ): List<TimetableEntry> = Work.read {
        if (session.isRegister) {
            // The register shows pupils and parents their own timetable only.
            if (source != null) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.registerNotAvailable, httpCode = 403)
            return@read parseTimetable(register.json(session, "/timetable?date=$weekStartYyyyMMdd"))
        }
        if (!session.isStored && session.bearerToken.isEmpty()) throw AppError.offlineNotSaved
        val start = LocalDate.parse(weekStartYyyyMMdd)
        val end = start.plus(DatePeriod(days = 5)).toString()
        val resource = if (source != null) {
            "resourceType=${source.type}&resources=${source.id}&periodTypes=&timetableType=STANDARD"
        } else {
            "resourceType=STUDENT&resources=$studentId&periodTypes=&timetableType=MY_TIMETABLE"
        }
        val url = "${session.schoolRef.base}${Config.Routes.timetable}?start=$weekStartYyyyMMdd&end=$end&format=1&$resource&layout=START_TIME"
        val (body, resp) = get(url, session)
        if (isHtmlOrAuthError(body, resp)) throw turnedAway(resp.code)
        if (resp.code != 200) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.timetable(resp.code))
        return@read parseTimetable(JsonDyn.parse(body))
    }

    /**
     * Which classes (teachers, rooms) the school shows this account, as WebUntis' own picker lists
     * them (`timetable/filter`; backend webuntis/timetableFilter.ts). Often only the own class.
     */
    suspend fun timetableFilters(session: UserSession, type: String): List<dev.plattnericus.pokyh.data.model.TimetableResource> = Work.read {
        if (session.isRegister) return@read emptyList()
        val monday = java.time.LocalDate.now().with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        val url = "${session.schoolRef.base}/api/rest/view/v1/timetable/filter?resourceType=$type&timetableType=STANDARD&start=$monday&end=${monday.plusDays(5)}"
        val (body, resp) = get(url, session, timeoutMs = 12_000)
        if (isHtmlOrAuthError(body, resp)) throw turnedAway(resp.code)
        if (resp.code == 403) return@read emptyList()
        if (resp.code != 200) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.timetable.otherFailed)
        return@read TimetableFilter.read(JsonDyn.parse(body), type)
    }

    private fun parseTimetable(json: JsonDyn): List<TimetableEntry> {
        val entries = mutableListOf<TimetableEntry>()
        for (day in json["days"].array) {
            val dateStr = day["date"].string ?: continue
            val dateNum = dateStr.replace("-", "").toIntOrNull() ?: 0
            for (ge in day["gridEntries"].array) {
                val startStr = ge["duration"]["start"].string ?: continue
                val endStr = ge["duration"]["end"].string ?: continue
                fun hm(iso: String): Int {
                    val parts = iso.split("T")
                    if (parts.size != 2) return 0
                    val t = parts[1].split(":")
                    val h = t.getOrNull(0)?.toIntOrNull() ?: 0
                    val m = t.getOrNull(1)?.toIntOrNull() ?: 0
                    return h * 100 + m
                }
                val startTime = hm(startStr)
                val endTime = hm(endStr)

                val pos1 = ge["position1"].array
                val pos2 = ge["position2"].array
                val pos3 = ge["position3"].array
                // WebUntis flags a changed field on the *current* value ("status":"ADDED") and
                // leaves "removed" null; only an outright swap fills `removed` in. Both have to
                // be read or the common case — a room added to a lesson — looks regular.
                fun added(positions: List<JsonDyn>) = positions
                    .filter { it["current"]["status"].string?.let { s -> s != "REGULAR" } == true }
                    .mapNotNull { it["current"]["displayName"].string }
                    .filter { it.isNotEmpty() }
                    .distinct()
                // Each name once: a teacher who is in the lesson anyway and also stands in for the
                // absent one comes twice in WebUntis' list ("Kasseroler Katrin, Kasseroler Katrin").
                val addedTeachers = added(pos1)
                val addedSubjects = added(pos2)
                val addedRooms = added(pos3)
                val activeTeachers = pos1.mapNotNull { it["current"]["displayName"].string }.filter { it.isNotEmpty() }.distinct()
                val activeTeachersLong = pos1.mapNotNull { it["current"]["longName"].string ?: it["current"]["displayName"].string }
                    .filter { it.isNotEmpty() }.distinct()
                val removedTeachers = pos1.mapNotNull { it["removed"]["displayName"].string }.filter { it.isNotEmpty() }.distinct()
                val removedTeachersLong = pos1.mapNotNull { it["removed"]["longName"].string ?: it["removed"]["displayName"].string }
                    .filter { it.isNotEmpty() }.distinct()
                val activeSub = pos2.firstOrNull { it["current"].exists }?.get("current")
                val removedSub = pos2.firstOrNull { it["removed"].exists }?.get("removed")
                val activeRooms = pos3.mapNotNull { it["current"]["displayName"].string }.filter { it.isNotEmpty() }.distinct()
                val removedRooms = pos3.mapNotNull { it["removed"]["displayName"].string }.filter { it.isNotEmpty() }.distinct()

                val type = ge["type"].string ?: ""
                val status = ge["status"].string ?: ""
                val icons = ge["icons"].array.mapNotNull { it.string }.filter { it.isNotEmpty() }
                // `texts` is the structured form of lessonInfo/lessonText/substitutionText and
                // carries entries the flat fields sometimes don't. Reading both and preferring
                // whichever is non-blank means a note is never lost to whichever shape this
                // server happens to use.
                fun text(kind: String) = ge["texts"].array
                    .firstOrNull { it["type"].string == kind }?.get("text")?.string
                    ?.takeIf { it.isNotBlank() }
                val lessonInfo = text("LESSON_INFO") ?: ge["lessonInfo"].string?.takeIf { it.isNotBlank() }
                val lessonText = text("LESSON_TEXT") ?: ge["lessonText"].string?.takeIf { it.isNotBlank() }
                val substitutionText = text("SUBSTITUTION")
                    ?: ge["substitutionText"].string?.takeIf { it.isNotBlank() }
                val isExam = type == "EXAM"
                val isCancelled = status == "CANCELLED"
                val isChanged = status == "CHANGED"
                val isSubstitution = isChanged && (removedTeachers.isNotEmpty() || addedTeachers.isNotEmpty())

                entries.add(
                    TimetableEntry(
                        id = ge["ids"][0].int ?: 0,
                        lessonId = ge["ids"][0].int ?: 0,
                        date = dateNum, startTime = startTime, endTime = endTime,
                        subjectName = activeSub?.get("shortName")?.string ?: removedSub?.get("shortName")?.string ?: "",
                        subjectLong = activeSub?.get("longName")?.string ?: removedSub?.get("longName")?.string ?: "",
                        teacherName = activeTeachers.joinToString(", "),
                        teacherLongName = activeTeachersLong.takeIf { it.isNotEmpty() }?.joinToString(", "),
                        roomName = activeRooms.joinToString(", "),
                        isExam = isExam, isCancelled = isCancelled, isSubstitution = isSubstitution,
                        isAdditional = type == "ADDITIONAL",
                        originalSubject = removedSub?.get("shortName")?.string ?: "",
                        originalSubjectLong = removedSub?.get("longName")?.string ?: "",
                        originalTeacher = removedTeachers.joinToString(", "),
                        originalTeacherLong = removedTeachersLong.takeIf { it.isNotEmpty() }?.joinToString(", "),
                        originalRoom = removedRooms.joinToString(", "),
                        note = lessonInfo ?: lessonText,
                        examDescription = ge["exam"]["description"].string,
                        addedTeachers = addedTeachers,
                        addedSubjects = addedSubjects,
                        addedRooms = addedRooms,
                        icons = icons,
                        substitutionText = substitutionText,
                        lessonText = lessonText,
                        texts = ge["texts"].array.mapNotNull { x ->
                            x["text"].string?.trim()?.takeIf { it.isNotEmpty() }?.let { dev.plattnericus.pokyh.data.model.PeriodText(x["type"].string.orEmpty(), it) }
                        },
                    ),
                )
            }
        }
        return entries.sortedWith(compareBy({ it.date }, { it.startTime }))
    }

    // ── Noten / Grades ────────────────────────────────────────────────────────

    /**
     * The last day (YYYYMMDD) of the school year starting in [schoolYear] (null: the current one),
     * as WebUntis dates it; null when it can't be read. The grade scale reads the country from it
     * (an Italian school year ends by 20 June, core/util/GradeScale.kt).
     */
    suspend fun schoolYearEnd(session: UserSession, schoolYear: Int?): Int? = if (session.isRegister) null else runCatching {
        if (schoolYear == null) {
            rpcFull("getCurrentSchoolyear", session, "sy")["result"]["endDate"].int?.let { return@runCatching it }
        }
        val year = schoolYear ?: dev.plattnericus.pokyh.core.util.SchoolDates.currentSchoolYear
        rpcFull("getSchoolyears", session, "sy2")["result"].array
            .firstOrNull { (it["startDate"].int ?: 0) / 10000 == year }
            ?.get("endDate")?.int
    }.getOrNull()

    /** `schoolYear` null = the current school year (resolved via getCurrentSchoolyear). */
    suspend fun grades(session: UserSession, studentId: Int, schoolYear: Int? = null): List<SubjectGrades> = Work.read {
        if (session.isRegister) return@read registerGrades(register.json(session, "/grades" + (schoolYear?.let { "?year=$it" } ?: "")))
        if (!session.isStored && session.bearerToken.isEmpty()) throw AppError.offlineNotSaved
        val syId = schoolyearId(schoolYear, session) ?: throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.noSchoolYear)
        if (syId == -1) throw AppError.sessionExpired

        val listUrl = "${session.schoolRef.base}${Config.Routes.gradeList}?studentId=$studentId&schoolyearId=$syId"
        val (body, resp) = get(listUrl, session)
        if (isHtmlOrAuthError(body, resp)) throw turnedAway(resp.code)
        if (resp.code != 200) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.grades(resp.code))

        val listJson = JsonDyn.parse(body)
        var lessons = listJson["data"]["lessons"].array
        if (lessons.isEmpty()) lessons = listJson["data"]["lesson"].array
        if (lessons.isEmpty()) return@read emptyList()

        val subjects = coroutineScope {
            lessons.map { lesson ->
                async {
                    val lessonId = lesson["id"].int ?: 0
                    val subjectName = lesson["subjects"].string ?: lesson["subject"].string ?: ""
                    val teacherName = lesson["teachers"].string ?: lesson["teacher"].string ?: ""
                    // Turned away or cut off halfway is no answer at all: leaving those subjects out
                    // stored a year with holes in it over the good copy. One subject refused is left out.
                    gradesForLesson(session, studentId, lessonId, subjectName, teacherName)
                }
            }.awaitAll()
        }.filterNotNull()

        // Subjects with NO grades yet are kept on purpose. `grade/grading/list` returns every
        // lesson the student is enrolled in for the year, so they're all known from the start of
        // the school year — dropping the gradeless ones (which the web frontend's `parseGrades`
        // does) means the Noten screen looks empty in September even though the subject list is
        // right there. A deliberate divergence from the web: the screen shows every subject and
        // marks the ones without grades as "–".
        return@read subjects.filter { it.subjectName.isNotEmpty() }
            .sortedBy { it.subjectName.lowercase() }
    }

    /**
     * The register's grades as the backend lists them (one subject with the grades of both
     * semesters, marks 1 to 10). The register weighs each grade (`weight`, 100 = full): the
     * subject's average does too, as in the register.
     */
    private fun registerGrades(json: JsonDyn): List<SubjectGrades> = json["subjects"].array.mapNotNull { subject ->
        val name = subject["subjectName"].string?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val entries = subject["grades"].array.mapNotNull { g ->
            val value = g["markDisplayValue"].double ?: g["markValue"].double ?: return@mapNotNull null
            val date = g["date"].int ?: 0
            if (value <= 0 || date <= 0) return@mapNotNull null
            GradeEntry(
                id = g["id"].long ?: 0L,
                text = g["text"].string.orEmpty(),
                date = date,
                markName = g["markName"].string.orEmpty(),
                markValue = g["markValue"].double ?: value,
                markDisplayValue = value,
                examType = g["examType"].string.orEmpty(),
                enteredAt = g["enteredAt"].long,
                weight = (g["weight"].double?.takeIf { it > 0 } ?: 100.0) / 100,
            )
        }
        val vals = entries.map { it.markDisplayValue }
        SubjectGrades(
            lessonId = subject["lessonId"].int ?: 0,
            subjectName = name,
            teacherName = subject["teacherName"].string.orEmpty(),
            grades = entries,
            average = dev.plattnericus.pokyh.core.util.GradeMath.mean(entries.weighted()),
            positiveCount = vals.count { it >= 6 },
            negativeCount = vals.count { it < 6 },
        )
    }.sortedBy { it.subjectName.lowercase() }

    private suspend fun gradesForLesson(
        session: UserSession,
        studentId: Int,
        lessonId: Int,
        subjectName: String,
        teacherName: String,
    ): SubjectGrades? {
        val url = "${session.schoolRef.base}${Config.Routes.gradeLesson}?studentId=$studentId&lessonId=$lessonId"
        val (body, resp) = get(url, session)
        if (isHtmlOrAuthError(body, resp)) throw turnedAway(resp.code)
        if (resp.code != 200) return null
        val json = JsonDyn.parse(body)
        val entries = json["data"]["grades"].array.mapNotNull { g ->
            val markValue = g["mark"]["markValue"].double ?: 0.0
            if (markValue <= 0 || (g["date"].int ?: 0) <= 0) return@mapNotNull null
            GradeEntry(
                id = g["id"].long ?: 0L,
                text = g["text"].string ?: "",
                date = g["date"].int ?: 0,
                markName = g["mark"]["name"].string ?: "",
                markValue = markValue,
                markDisplayValue = g["mark"]["markDisplayValue"].double ?: markValue,
                examType = g["examType"]["longname"].string ?: g["examType"]["name"].string ?: "",
                enteredAt = enteredAtOf(g),
            )
        }
        val vals = entries.map { it.markDisplayValue }.filter { it > 0 }
        val average = if (vals.isEmpty()) 0.0 else vals.sum() / vals.size
        return SubjectGrades(
            lessonId = lessonId, subjectName = subjectName, teacherName = teacherName,
            grades = entries, average = average,
            positiveCount = vals.count { it >= 6 },
            negativeCount = vals.count { it < 6 },
        )
    }

    /**
     * When the grade was entered or last changed, as epoch ms — WebUntis names it differently
     * between versions (and not every version sends it), so the usual names are tried in turn.
     * Accepts epoch seconds or milliseconds, YYYYMMDD, YYYYMMDDHHMM(SS) and ISO date-times.
     */
    private fun enteredAtOf(g: JsonDyn): Long? {
        logGradeFields(g)
        for (key in ENTERED_KEYS) {
            val v = g[key]
            if (!v.exists) continue
            parseInstant(v.long?.toString() ?: v.string)?.let { return it }
        }
        return null
    }

    private fun parseInstant(raw: String?): Long? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        if (s.all { it.isDigit() }) {
            val n = s.toLongOrNull() ?: return null
            val zone = java.time.ZoneId.of("Europe/Rome")
            return when (s.length) {
                8 -> runCatching { java.time.LocalDate.of((n / 10000).toInt(), ((n / 100) % 100).toInt(), (n % 100).toInt()).atStartOfDay(zone).toInstant().toEpochMilli() }.getOrNull()
                12, 14 -> runCatching {
                    java.time.LocalDateTime.parse(s.padEnd(14, '0'), java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss")).atZone(zone).toInstant().toEpochMilli()
                }.getOrNull()
                10 -> n * 1000
                13 -> n
                else -> null
            }
        }
        return runCatching { java.time.OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { java.time.Instant.parse(s).toEpochMilli() }.getOrNull()
            ?: runCatching { java.time.LocalDateTime.parse(s).atZone(java.time.ZoneId.of("Europe/Rome")).toInstant().toEpochMilli() }.getOrNull()
    }

    @Volatile private var gradeFieldsLogged = false

    /** Debug builds only: the *names* of a grade's fields (never their values), once per run. */
    private fun logGradeFields(g: JsonDyn) {
        if (!dev.plattnericus.pokyh.BuildConfig.DEBUG || gradeFieldsLogged) return
        gradeFieldsLogged = true
        val fields = g.dictionary.keys.sorted()
        android.util.Log.d("PokyhGrades", "grade fields: ${fields.joinToString(", ")}")
        // The form of the entry time (type and length only, never the value), and whether it reads.
        val raw = g["lastUpdate"].long?.toString() ?: g["lastUpdate"].string
        val form = when {
            raw == null -> "absent"
            raw.all { it.isDigit() } -> "number, ${raw.length} digits"
            else -> "text, ${raw.length} chars, pattern ${raw.map { if (it.isDigit()) '9' else if (it.isLetter()) 'a' else it }.joinToString("")}"
        }
        android.util.Log.d("PokyhGrades", "lastUpdate: $form, readable=${parseInstant(raw) != null}")
    }

    private val ENTERED_KEYS = listOf(
            "createDate", "creationDate", "createdAt", "created", "insertDate", "entryDate",
            "lastUpdate", "lastUpdated", "lastModified", "modifiedAt", "lastChange", "timestamp",
    )

    // ── Abwesenheiten / Absences ─────────────────────────────────────────────

    /**
     * The missed lessons as the school counts them (WebUntis "Fehlzeiten",
     * `/api/classreg/absencetimes/student`): the minutes each absence cost, lesson by lesson —
     * what pokyh-backend's `/webuntis/absences/times` reads for the website.
     */
    suspend fun absenceTimes(session: UserSession, studentId: Int, startDateYyyyMMdd: String, endDateYyyyMMdd: String): List<dev.plattnericus.pokyh.ui.absences.AbsenceCalc.OfficialMinute> = Work.read {
        // The register's own minutes per lesson hour, as the backend reads them.
        if (session.isRegister) {
            val root = register.json(session, "/absences/times?startDate=$startDateYyyyMMdd&endDate=$endDateYyyyMMdd")
            return@read root["lessons"].array.map { r ->
                dev.plattnericus.pokyh.ui.absences.AbsenceCalc.OfficialMinute(
                    absenceId = r["absenceId"].int ?: 0,
                    minutes = maxOf(0, r["minutes"].int ?: 0),
                    date = r["date"].int ?: 0,
                    subject = r["subject"].string?.trim().orEmpty(),
                    excused = r["excused"].bool == true,
                )
            }
        }
        if (!session.isStored && session.bearerToken.isEmpty()) throw AppError.offlineNotSaved
        val url = "${session.schoolRef.base}/api/classreg/absencetimes/student?startDate=$startDateYyyyMMdd&endDate=$endDateYyyyMMdd" +
            "&studentId=$studentId&excuseStatusId=-1&excludeAbsences=false&excludeLateness=false"
        val (body, resp) = get(url, session, timeoutMs = 15_000)
        if (isHtmlOrAuthError(body, resp)) throw turnedAway(resp.code)
        if (resp.code != 200) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.absenceTimes(resp.code))
        val root = JsonDyn.parse(body)
        val list = if (root["data"]["absenceTimes"].exists) root["data"]["absenceTimes"] else root["absenceTimes"]
        if (!list.exists) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.absenceTimesPlain)
        return@read list.array.map { r ->
            dev.plattnericus.pokyh.ui.absences.AbsenceCalc.OfficialMinute(
                absenceId = r["absenceId"].int ?: 0,
                minutes = maxOf(0, r["missedMins"].int ?: r["missedMins"].double?.toInt() ?: 0),
                date = r["date"].int ?: 0,
                subject = r["subjectName"].string?.trim().orEmpty(),
                excused = r["excused"].bool == true,
            )
        }
    }

    suspend fun absences(session: UserSession, studentId: Int, startDateYyyyMMdd: String, endDateYyyyMMdd: String): List<AbsenceEntry> = Work.read {
        if (session.isRegister) {
            return@read register.json(session, "/absences?startDate=$startDateYyyyMMdd&endDate=$endDateYyyyMMdd")["data"]["absences"].array.map(::parseAbsence)
        }
        if (!session.isStored && session.bearerToken.isEmpty()) throw AppError.offlineNotSaved
        val pageSize = 100
        val baseUrl = "${session.schoolRef.base}${Config.Routes.absences}?studentId=$studentId&startDate=$startDateYyyyMMdd" +
            "&endDate=$endDateYyyyMMdd&excuseStatusId=-1&limit=$pageSize&pageSize=$pageSize"
        val all = mutableListOf<JsonDyn>()
        var page = 0
        var totalCount: Int? = null
        while (page < 50) {
            val url = if (page == 0) baseUrl else "$baseUrl&page=$page"
            val (body, resp) = get(url, session)
            if (isHtmlOrAuthError(body, resp)) {
                if (page == 0) throw turnedAway(resp.code)
                break
            }
            if (resp.code != 200) {
                if (page == 0) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.absences(resp.code))
                break
            }
            val parsed = JsonDyn.parse(body)
            val inner = if (parsed["data"].exists) parsed["data"] else parsed
            val pageItems = inner["absences"].array
            if (totalCount == null) totalCount = inner["count"].int ?: inner["totalCount"].int ?: inner["totalElements"].int
            if (pageItems.isEmpty()) break
            val firstId = pageItems.firstOrNull()?.get("id")?.int
            if (page > 0 && all.any { it["id"].int == firstId }) break
            all.addAll(pageItems)
            val tc = totalCount
            if (pageItems.size < pageSize || (tc != null && all.size >= tc)) break
            page++
        }
        return@read all.map(::parseAbsence)
    }

    private fun parseAbsence(item: JsonDyn): AbsenceEntry {
        val startTime = item["startTime"].int ?: 0
        val endTime = item["endTime"].int ?: 0
        val rawHours = item["hours"].int ?: item["lessonHours"].int
        val hours = if (rawHours != null && rawHours > 0) {
            rawHours
        } else {
            val s = minutesOfDayTime(startTime)
            val e = minutesOfDayTime(endTime)
            if (e > s) maxOf(1, Math.round((e - s) / 50.0).toInt()) else 1
        }
        var teacher = item["teacherName"].string ?: item["teacher"].string
        if (teacher == null) {
            val fn = item["teacherFirstname"].string
            if (fn != null) teacher = "$fn ${item["teacherLastname"].string ?: ""}"
        }
        return AbsenceEntry(
            id = item["id"].int ?: 0,
            startDate = item["startDate"].int ?: 0,
            endDate = item["endDate"].int ?: 0,
            startTime = startTime, endTime = endTime,
            isExcused = item["isExcused"].bool ?: false,
            reasonName = item["reasonName"].string ?: item["reason"].string,
            absenceType = item["absenceType"].string,
            hours = hours,
            note = item["text"].string ?: item["note"].string,
            excuseNote = item["excuseNote"].string,
            teacherName = teacher,
            subjectName = item["subject"].string ?: item["subjectName"].string ?: item["subjectShortName"].string,
            isAnnounced = item["future"].bool == true,
        )
    }

    private fun minutesOfDayTime(t: Int): Int {
        val s = t.toString().padStart(4, '0')
        return (s.substring(0, 2).toIntOrNull() ?: 0) * 60 + (s.substring(2, 4).toIntOrNull() ?: 0)
    }

    // ── Nachrichten / Messages ────────────────────────────────────────────────

    suspend fun messages(session: UserSession, folder: MessageFolder, query: String? = null): List<MessagePreview> = Work.read {
        if (session.isRegister) {
            // The register: received and sent messages; it keeps no drafts.
            if (folder == MessageFolder.Drafts) return@read emptyList()
            val q = query?.trim()?.take(80)?.takeIf { it.isNotEmpty() }?.let { "&q=" + java.net.URLEncoder.encode(it, "UTF-8") }.orEmpty()
            val name = if (folder == MessageFolder.Sent) "sent" else "inbox"
            return@read parseMessages(register.json(session, "/messages?folder=$name$q"))
        }
        if (!session.isStored && session.bearerToken.isEmpty()) throw AppError.offlineNotSaved
        val path = when (folder) {
            MessageFolder.Inbox -> Config.Routes.messages
            MessageFolder.Sent -> Config.Routes.messagesSent
            MessageFolder.Drafts -> Config.Routes.messagesDrafts
        }
        // WebUntis' own search over subject, text and people (inbox and sent), as on the web.
        val search = query?.trim()?.take(80)?.takeIf { it.isNotEmpty() && folder != MessageFolder.Drafts }
            ?.let { "&searchText=" + java.net.URLEncoder.encode(it, "UTF-8") }.orEmpty()
        val url = "${session.schoolRef.base}$path?pageSize=100&start=0$search"
        val (body, resp) = get(url, session)
        if (isHtmlOrAuthError(body, resp)) throw turnedAway(resp.code)
        if (resp.code != 200) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.messages(resp.code))
        return@read parseMessages(JsonDyn.parse(body))
    }

    private fun parseMessages(json: JsonDyn): List<MessagePreview> {
        val data = json["data"]
        var arr = json["incomingMessages"].array
        if (arr.isEmpty()) arr = json["sentMessages"].array
        if (arr.isEmpty()) arr = json["draftMessages"].array
        if (arr.isEmpty()) arr = json["messages"].array
        if (arr.isEmpty()) arr = data["incomingMessages"].array
        if (arr.isEmpty()) arr = data["sentMessages"].array
        if (arr.isEmpty()) arr = data["draftMessages"].array
        if (arr.isEmpty() && data.isArray) arr = data.array

        return arr.map { m ->
            val sender = m["sender"]
            val recipientLabel = recipientNames(m)
            val senderName = sender["displayName"].string
                ?: sender["name"].string
                ?: m["senderName"].string
                ?: (if (recipientLabel.isEmpty()) dev.plattnericus.pokyh.core.i18n.I18n.s.messages.unknown else dev.plattnericus.pokyh.core.i18n.I18n.s.messages.toNames(recipientLabel))
            val sentDate = m["sentDateTime"].string ?: m["sentDate"].string ?: m["date"].string ?: ""
            val isRead = messageIsRead(m)
            MessagePreview(
                id = m["id"].int ?: 0,
                subject = m["subject"].string?.takeIf { it.isNotBlank() } ?: dev.plattnericus.pokyh.core.i18n.I18n.s.messages.noSubject,
                contentPreview = m["contentPreview"].string ?: "",
                senderName = senderName,
                senderId = sender["userId"].int ?: 0,
                sentDate = sentDate,
                isRead = isRead,
                hasAttachments = m["hasAttachments"].bool ?: false,
                needsConfirmation = (m["requestConfirmation"]["allowSendRequestConfirmation"].bool == true && m["requestConfirmation"]["confirmationDate"].string.isNullOrBlank())
                    || registerAskOf(m["registerAsk"])?.pending == true,
                readConfirmed = m["requestConfirmationStatus"]["confirmedRequestCount"].int,
                readTotal = m["requestConfirmationStatus"]["totalRequestCount"].int,
            )
        }
    }

    /**
     * Whether a message counts as read (web lib/untis-parse.ts `messageIsRead`): WebUntis sends
     * `isMessageRead`; the other names cover older response shapes — as a boolean, 1 or "true".
     */
    private fun messageIsRead(m: JsonDyn): Boolean {
        val raw = listOf("isMessageRead", "isRead", "read", "isread", "readFlag", "readStatus").map { m[it] }.firstOrNull { it.exists }
            ?: return true
        raw.bool?.let { return it }
        return raw.int == 1
    }

    /**
     * Names a sent message went to, comma-joined. WebUntis lists them as `recipientPersons` /
     * `recipientGroups` (as in drafts); `recipients` / `recipient` cover older response shapes.
     */
    private fun recipientNames(m: JsonDyn): String = recipientNameList(m).joinToString(", ")

    private fun recipientNameList(m: JsonDyn): List<String> =
        (m["recipientPersons"].array + m["recipientGroups"].array + m["recipients"].array +
            listOfNotNull(m["recipient"].takeIf { it.exists }))
            .mapNotNull { r ->
                r.string ?: r["displayName"].string ?: r["name"].string ?: r["longName"].string ?: r["fullName"].string
            }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

    suspend fun messageDetail(session: UserSession, id: Int, outgoing: Boolean = false): MessageDetail = Work.read {
        val m = if (session.isRegister) register.json(session, "/messages?id=$id") else {
            // A sent message has its own page (with the read status and whether it can be taken back).
            val sentUrl = "${session.schoolRef.base}${Config.Routes.messagesSent}/$id"
            val url = "${session.schoolRef.base}${Config.Routes.messageDetail(id)}"
            val (body, resp) = if (outgoing) {
                get(sentUrl, session).takeIf { it.second.code == 200 } ?: get(url, session)
            } else {
                get(url, session)
            }
            if (isHtmlOrAuthError(body, resp)) throw turnedAway(resp.code)
            if (resp.code != 200) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.message(resp.code))
            JsonDyn.parse(body)
        }
        val sender = m["sender"]
        val senderName = sender["displayName"].string ?: sender["name"].string ?: m["senderName"].string
            ?: recipientNames(m).takeIf { it.isNotEmpty() }?.let { dev.plattnericus.pokyh.core.i18n.I18n.s.messages.toNames(it) }
            ?: dev.plattnericus.pokyh.core.i18n.I18n.s.messages.unknown
        val attachments = parseAttachments(m)
        return@read MessageDetail(
            id = m["id"].int ?: id,
            subject = m["subject"].string?.takeIf { it.isNotBlank() } ?: dev.plattnericus.pokyh.core.i18n.I18n.s.messages.noSubject,
            senderName = senderName,
            sentDate = m["sentDateTime"].string ?: m["sentDate"].string ?: "",
            body = m["body"].string ?: m["content"].string ?: "",
            attachments = attachments,
            hasAttachments = attachments.isNotEmpty() || m["hasAttachments"].bool == true || (m["attachmentCount"].int ?: 0) > 0,
            confirmation = m["requestConfirmation"].takeIf { it.exists && it.dictionary.isNotEmpty() }?.let { rc ->
                ReadConfirmation(
                    canConfirm = rc["allowSendRequestConfirmation"].bool == true && rc["confirmationDate"].string.isNullOrBlank(),
                    confirmedAt = rc["confirmationDate"].string?.takeIf { it.isNotBlank() },
                    confirmedBy = rc["confirmerUserDisplayName"].string?.takeIf { it.isNotBlank() },
                )
            },
            readConfirmed = m["requestConfirmationStatus"]["confirmedRequestCount"].int,
            readTotal = m["requestConfirmationStatus"]["totalRequestCount"].int,
            canRevoke = outgoing && m["allowMessageDeletion"].bool == true && m["isRevoked"].bool != true,
            isRevoked = m["isRevoked"].bool == true,
            outgoing = outgoing,
            registerAsk = if (session.isRegister && !outgoing) registerAskOf(m["registerAsk"]) else null,
            replyRefused = session.isRegister && m["isReplyAllowed"].bool == false,
        )
    }

    // ── Digitales Register: its own places (notebook, documents) ────────────────

    /** The register's notebook, coming days ([future]) or past ones. */
    suspend fun registerNotebook(session: UserSession, future: Boolean): List<dev.plattnericus.pokyh.data.model.NotebookDay> =
        register.json(session, "/digitalesregister/dashboard?future=${if (future) 1 else 0}").array.mapNotNull { d ->
            val date = d["date"].string?.takeIf { IsoDay.matches(it) } ?: return@mapNotNull null
            dev.plattnericus.pokyh.data.model.NotebookDay(date, d["items"].array.mapNotNull { i ->
                val id = i["id"].int ?: return@mapNotNull null
                dev.plattnericus.pokyh.data.model.NotebookItem(
                    id = id,
                    type = i["type"].string.orEmpty(),
                    title = i["title"].string.orEmpty().trim(),
                    subtitle = i["subtitle"].string.orEmpty().trim(),
                    label = i["label"].string.orEmpty().trim(),
                    checkable = i["checkable"].bool == true,
                    checked = i["checked"].bool == true,
                    deleteable = i["deleteable"].bool == true,
                    homework = i["homework"].int,
                    grade = i["grade"].string?.toDoubleOrNull()?.takeIf { it > 0 },
                    warning = i["warning"].bool == true,
                    files = i["gradeGroupSubmissions"].array.mapNotNull { f ->
                        val fid = f["id"].int ?: return@mapNotNull null
                        val parent = f["gradeGroupId"].int ?: return@mapNotNull null
                        if (f["isDownloadable"].bool == false) return@mapNotNull null
                        dev.plattnericus.pokyh.data.model.NotebookFile(fid, parent, f["originalName"].string ?: f["typeName"].string ?: "Datei")
                    },
                )
            })
        }

    /** A reminder of one's own in the notebook (YYYY-MM-DD). */
    suspend fun addRegisterReminder(session: UserSession, date: String, text: String) {
        register.json(session, "/digitalesregister/dashboard/reminders", "POST", kotlinx.serialization.json.buildJsonObject {
            put("date", kotlinx.serialization.json.JsonPrimitive(date))
            put("text", kotlinx.serialization.json.JsonPrimitive(text))
        })
    }

    suspend fun deleteRegisterReminder(session: UserSession, id: Int) {
        register.json(session, "/digitalesregister/dashboard/reminders/$id", "DELETE")
    }

    /** Ticks an entry off (or on again), where the register lets one. */
    suspend fun checkRegisterItem(session: UserSession, item: dev.plattnericus.pokyh.data.model.NotebookItem, value: Boolean) {
        register.json(session, "/digitalesregister/dashboard/check", "POST", kotlinx.serialization.json.buildJsonObject {
            put("id", kotlinx.serialization.json.JsonPrimitive(item.id))
            put("type", kotlinx.serialization.json.JsonPrimitive(item.type))
            put("value", kotlinx.serialization.json.JsonPrimitive(value))
        })
    }

    /** A teacher's file on a test or homework of the notebook. */
    suspend fun registerTeacherFile(session: UserSession, file: dev.plattnericus.pokyh.data.model.NotebookFile): DownloadedAttachment? =
        register.file(session, "/digitalesregister/files/grade-group?parentId=${file.parentId}&submissionId=${file.id}&name=${java.net.URLEncoder.encode(file.name, "UTF-8")}", file.name)

    /** What the school publishes for pupils and parents (only topics with visible entries). */
    suspend fun registerDocuments(session: UserSession): dev.plattnericus.pokyh.data.model.RegisterDocuments = Work.read {
        val a = register.json(session, "/digitalesregister/school-documents")
        return@read dev.plattnericus.pokyh.data.model.RegisterDocuments(
            course = a["course"].int ?: 0,
            topics = a["topics"].array.map { t ->
                dev.plattnericus.pokyh.data.model.RegisterDocumentTopic(
                    id = t["id"].int ?: 0,
                    title = t["title"].string.orEmpty(),
                    entries = t["entries"].array.mapNotNull { e ->
                        val id = e["id"].int ?: return@mapNotNull null
                        val type = e["type"].string?.takeIf { it == "file" || it == "link" || it == "text" } ?: return@mapNotNull null
                        dev.plattnericus.pokyh.data.model.RegisterDocumentEntry(id, type, e["title"].string.orEmpty(), e["typeName"].string.orEmpty(), e["changed"].string.orEmpty(), e["text"].string)
                    },
                )
            }.filter { it.entries.isNotEmpty() },
        )
    }

    suspend fun registerDocumentFile(session: UserSession, course: Int, entry: dev.plattnericus.pokyh.data.model.RegisterDocumentEntry): DownloadedAttachment? =
        register.file(session, "/digitalesregister/school-documents/file?course=$course&entry=${entry.id}&name=${java.net.URLEncoder.encode(entry.title, "UTF-8")}", entry.title)

    /** Where a link entry of the school documents leads (http and https only). */
    suspend fun registerDocumentLink(session: UserSession, course: Int, entry: Int): String? =
        register.json(session, "/digitalesregister/school-documents/file?course=$course&entry=$entry&link=1")["url"].string?.takeIf { it.startsWith("https://") || it.startsWith("http://") }

    /** The report card as the register shows it (cleaned HTML), or null before the school publishes one. */
    suspend fun registerCertificate(session: UserSession): String? {
        val a = register.json(session, "/digitalesregister/certificate")
        return if (a["available"].bool == true) a["html"].string else null
    }

    /** All grades of the year as the register's PDF. */
    suspend fun registerGradesReport(session: UserSession, name: String): DownloadedAttachment? =
        register.file(session, "/digitalesregister/grades-report", name)

    /** Teachers' observations of a subject, both semesters, newest first; cancelled ones left out. */
    suspend fun registerObservations(session: UserSession, subjectId: Int): List<dev.plattnericus.pokyh.data.model.RegisterObservation> = Work.read {
        val found = linkedMapOf<Int, dev.plattnericus.pokyh.data.model.RegisterObservation>()
        // One semester after the other: the register switches its session between them.
        for (semester in 1..2) {
            val d = runCatching { register.json(session, "/digitalesregister/subjects/$subjectId?semester=$semester") }.getOrNull() ?: continue
            for (o in d["observations"].array) {
                val id = o["id"].int ?: continue
                val note = o["note"].string?.trim().orEmpty()
                if (note.isEmpty() || (o["cancelled"].int ?: 0) != 0 || id in found) continue
                found[id] = dev.plattnericus.pokyh.data.model.RegisterObservation(id, note, o["date"].string.orEmpty().take(10), o["typeName"].string.orEmpty())
            }
        }
        return@read found.values.sortedByDescending { it.date }
    }

    /** The register's ask of a message (backend docs/digitalesregister.md), when it carries one. */
    private fun registerAskOf(a: JsonDyn): RegisterAsk? {
        val kind = a["kind"].string?.takeIf { it == "read" || it == "agree" } ?: return null
        return RegisterAsk(
            kind = kind,
            done = a["done"].bool == true,
            answer = a["answer"].string?.takeIf { it == "agree" || it == "not_agree" },
            byParent = a["byParent"].bool == true,
            signer = a["signer"].string?.takeIf { it.isNotBlank() },
        )
    }

    /**
     * Gives what a register message asks for: a confirmation signed with the account's name, or
     * [answer] ("agree" / "not_agree") where it asks that.
     */
    suspend fun answerRegisterMessage(session: UserSession, id: Int, answer: String?) {
        register.json(
            session, "/messages/confirm-read?id=$id", "POST",
            kotlinx.serialization.json.buildJsonObject { if (answer != null) put("answer", kotlinx.serialization.json.JsonPrimitive(answer)) },
        )
    }

    /** Confirms reading a message whose sender asked for it. */
    suspend fun confirmMessageRead(session: UserSession, id: Int) {
        // The register asks for no read confirmations: reading it is marking it read.
        if (session.isRegister) {
            register.json(session, "/messages?id=$id", "POST")
            return
        }
        awake(session)
        val code = withContext(Work.waiting) {
            noCookieClient.newCall(
                Request.Builder().url("${session.schoolRef.base}${Config.Routes.messages}/$id/read-confirmation").withAuth(session).post("".toRequestBody()).build(),
            ).execute().use { it.code }
        }
        if (code == 401) throw AppError.sessionExpired
        if (code !in 200..299) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.messages.confirmFailed)
    }

    /** Who of a sent message's recipients confirmed reading (a class: per person). */
    suspend fun messageReadStatus(session: UserSession, id: Int): List<ReadStatusRecipient> {
        if (session.isRegister) return emptyList()
        val (body, resp) = get("${session.schoolRef.base}${Config.Routes.messagesSent}/$id/request-confirmation-status", session, timeoutMs = 12_000)
        if (isHtmlOrAuthError(body, resp)) throw turnedAway(resp.code)
        if (resp.code != 200) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.messages.readStatusFailed)
        val root = JsonDyn.parse(body)
        val list = if (root.isArray) root.array else root["data"].array
        return list.map { item ->
            val people = item["confirmationStates"].array.map { st -> st["userDisplayName"].string.orEmpty() to st["date"].string?.takeIf { it.isNotBlank() } }
            ReadStatusRecipient(
                name = item["recipientDisplayName"].string.orEmpty(),
                className = item["recipientClassName"].string.orEmpty(),
                confirmedAt = people.firstNotNullOfOrNull { it.second },
                people = people,
            )
        }
    }

    /** Takes a sent message back: the recipients no longer see it. */
    suspend fun revokeMessage(session: UserSession, id: Int) {
        if (session.isRegister) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.registerNotAvailable, httpCode = 403)
        awake(session)
        val code = withContext(Work.waiting) {
            noCookieClient.newCall(
                Request.Builder().url("${session.schoolRef.base}${Config.Routes.messages}/$id/revoke").withAuth(session).post("".toRequestBody()).build(),
            ).execute().use { it.code }
        }
        if (code == 401) throw AppError.sessionExpired
        if (code !in 200..299) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.messages.revokeFailed)
    }

    /** Deletes messages (or a draft): all in one call, else one by one. Returns the ids deleted. */
    suspend fun deleteMessages(session: UserSession, ids: List<Int>): List<Int> = if (session.isRegister) {
        if (ids.isEmpty()) emptyList() else register.json(session, "/messages?ids=${ids.take(100).joinToString(",")}", "DELETE")["deleted"].array
            .mapNotNull { it.int ?: it.string?.toIntOrNull() }
    } else withContext(Work.waiting) {
        awake(session)
        fun delete(url: String): Int = noCookieClient.newCall(Request.Builder().url(url).withAuth(session).delete().build()).execute().use { it.code }
        val base = "${session.schoolRef.base}${Config.Routes.messages}"
        val all = delete("$base?ids=${ids.joinToString(",")}")
        if (all == 401) throw AppError.sessionExpired
        if (all in 200..299) return@withContext ids
        ids.filter { delete("$base/$it") in 200..299 }
    }

    /** A draft to go on with: its subject, text and recipients (web backend `parseDraft`). */
    class Draft(val id: Int, val subject: String, val content: String, val recipients: List<MessageRecipient>)

    suspend fun draft(session: UserSession, id: Int): Draft {
        if (session.isRegister) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.registerNotAvailable, httpCode = 403)
        val (body, resp) = get("${session.schoolRef.base}${Config.Routes.messagesDrafts}/$id", session, timeoutMs = 12_000)
        if (isHtmlOrAuthError(body, resp)) throw turnedAway(resp.code)
        if (resp.code != 200) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.message(resp.code))
        val root = JsonDyn.parse(body)
        val d = if (root["data"].exists) root["data"] else root
        val raw = d["content"].string ?: d["contentHtml"].string ?: d["body"].string ?: ""
        val people = d["recipientPersons"].array.ifEmpty { d["recipients"].array }
        return Draft(
            id = d["id"].int ?: id,
            subject = d["subject"].string.orEmpty(),
            content = if (AnyTag.containsMatchIn(raw)) plainText(raw) else raw,
            recipients = people.mapNotNull { r ->
                val rid = r["id"].int ?: r["userId"].int ?: return@mapNotNull null
                if (rid <= 0) return@mapNotNull null
                MessageRecipient(id = rid, type = (r["type"].string ?: "TEACHER").uppercase(), name = r["displayName"].string ?: r["name"].string ?: "")
            },
        )
    }

    suspend fun markMessageRead(session: UserSession, id: Int): Boolean = try {
        if (session.isRegister) {
            register.json(session, "/messages?id=$id", "POST")
            true
        } else {
            // WebUntis has no "mark read" call: its own client marks a message read by opening it.
            val (body, resp) = get("${session.schoolRef.base}${Config.Routes.messageDetail(id)}", session, timeoutMs = 12_000)
            resp.code == 200 && !isHtmlOrAuthError(body, resp)
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    // ── Message attachments ──────────────────────────────────────────────────

    /** A downloaded attachment: the raw bytes plus the type the server labelled them with. */
    class DownloadedAttachment(val name: String, val mimeType: String, val bytes: ByteArray)

    /**
     * Attachments in any of the shapes the MessageCenter reports them: an `attachments` array
     * (or one of its aliases), an object wrapping one, or `storageAttachments` — whose `id` is
     * the storage UUID and which carries no numeric id at all. Same candidate order as the web
     * frontend, because which shape arrives depends on the WebUntis version.
     */
    private fun parseAttachments(node: JsonDyn): List<MessageAttachment> {
        val direct = listOf("attachments", "messageFile", "files", "fileAttachments", "attachment", "items", "content", "data")
            .map { node[it] }.firstOrNull { it.isArray }
            ?: if (node.isArray) node else JsonDyn.empty
        val list = direct.array.map { a ->
            val rawId = a["id"]
            MessageAttachment(
                id = rawId.int ?: a["fileId"].int ?: 0,
                // A non-numeric `id` IS the storage UUID on instances that omit `storageId`.
                storageId = a["storageId"].string
                    ?: rawId.string?.takeIf { it.toIntOrNull() == null }
                    ?: "",
                name = a["name"].string ?: a["fileName"].string ?: a["originalName"].string
                    ?: a["src"].string ?: dev.plattnericus.pokyh.core.i18n.I18n.s.messages.attachment,
                size = a["size"].int ?: a["fileSize"].int ?: 0,
            )
        }
        if (list.isNotEmpty()) return list
        val storage = node["storageAttachments"].array.map { a ->
            MessageAttachment(id = 0, storageId = a["id"].string ?: "", name = a["name"].string ?: dev.plattnericus.pokyh.core.i18n.I18n.s.messages.attachment, size = 0)
        }
        if (storage.isNotEmpty()) return storage
        // A single file sent with the message itself (WebUntis "blobAttachment").
        val blob = node["blobAttachment"]
        if (blob["id"].exists || blob["name"].exists) {
            val rawId = blob["id"]
            return listOf(
                MessageAttachment(
                    id = rawId.int ?: 0,
                    storageId = blob["storageId"].string ?: rawId.string?.takeIf { it.toIntOrNull() == null } ?: "",
                    name = blob["name"].string ?: blob["fileName"].string ?: dev.plattnericus.pokyh.core.i18n.I18n.s.messages.attachment,
                    size = blob["size"].int ?: 0,
                ),
            )
        }
        return emptyList()
    }

    /**
     * Re-asks for a message's attachments when the detail body came back without them (some
     * instances only fill the list on the dedicated endpoint). Best-effort: an empty list means
     * "none found", never an error.
     */
    suspend fun messageAttachments(session: UserSession, id: Int): List<MessageAttachment> = Work.read {
        if (session.isRegister) return@read runCatching { parseAttachments(register.json(session, "/messages?id=$id&attachments=1")) }.getOrDefault(emptyList())
        for (path in listOf(Config.Routes.messageAttachments(id), Config.Routes.messageDetail(id))) {
            val (body, resp) = runCatching { get("${session.schoolRef.base}$path", session) }.getOrNull() ?: continue
            if (resp.code != 200 || body.firstOrNull() == '<') continue
            val found = parseAttachments(JsonDyn.parse(body))
            if (found.isNotEmpty()) return@read found
        }
        return@read emptyList()
    }

    /**
     * Downloads one attachment, mirroring the web frontend's two strategies in order:
     *  1. ask the MessageCenter for a pre-signed storage URL (`attachmentstorageurl`, keyed on
     *     the storage UUID) and fetch that with the extra headers it hands back, then
     *  2. fall back to the direct `/messages/{id}/attachments/...` candidates.
     *
     * Returns null when every candidate fails or only ever answers with HTML/JSON — that is an
     * error page, not a file.
     */
    suspend fun downloadAttachment(
        session: UserSession,
        messageId: Int,
        attachment: MessageAttachment,
    ): DownloadedAttachment? {
        if (session.isRegister) {
            val name = java.net.URLEncoder.encode(attachment.name, "UTF-8")
            return register.file(session, "/attachment?messageId=$messageId&attachmentId=${attachment.id}&name=$name", attachment.name)
        }
        storageDownload(session, attachment)?.let { return it }
        for (path in Config.Routes.attachmentCandidates(messageId, attachment.storageId, attachment.id)) {
            fetchFile("${session.schoolRef.base}$path", attachment.name, session = session)?.let { return it }
        }
        return null
    }

    private suspend fun storageDownload(session: UserSession, attachment: MessageAttachment): DownloadedAttachment? {
        if (attachment.storageId.isEmpty()) return null
        val (body, resp) = runCatching {
            get("${session.schoolRef.base}${Config.Routes.attachmentStorageUrl(attachment.storageId)}", session)
        }.getOrNull() ?: return null
        if (resp.code != 200 || body.firstOrNull() == '<') return null
        val info = JsonDyn.parse(body)
        val downloadUrl = info["downloadUrl"].string ?: return null
        // The storage's own headers come back as {key|value} pairs — some deployments say
        // {name|value}. `host` is skipped: OkHttp sets it from the URL.
        val extra = info["additionalHeaders"].array.mapNotNull { h ->
            val key = h["key"].string ?: h["name"].string ?: return@mapNotNull null
            val value = h["value"].string ?: return@mapNotNull null
            if (key.equals("host", ignoreCase = true)) null else key to value
        }
        return fetchFile(downloadUrl, attachment.name, headers = extra)
    }

    /** GETs a URL expecting a *file* back: an HTML or JSON answer is an error page, not content. */
    private suspend fun fetchFile(
        url: String,
        name: String,
        session: UserSession? = null,
        headers: List<Pair<String, String>> = emptyList(),
    ): DownloadedAttachment? = withContext(Work.waiting) {
        runCatching {
            val builder = Request.Builder().url(url)
            session?.let { builder.withAuth(it) }
            headers.forEach { (key, value) -> builder.header(key, value) }
            val client = noCookieClient.newBuilder().callTimeout(60, TimeUnit.SECONDS).build()
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val type = response.header("Content-Type").orEmpty()
                if (type.contains("text/html") || type.contains("application/json")) return@use null
                val bytes = response.body?.bytes() ?: return@use null
                if (bytes.isEmpty()) return@use null
                DownloadedAttachment(
                    name = name,
                    mimeType = type.substringBefore(';').trim().ifEmpty { "application/octet-stream" },
                    bytes = bytes,
                )
            }
        }.getOrNull()
    }

    /** Marks every id read in parallel, each failing on its own (the web's `Promise.allSettled`): the ones that are read now. */
    suspend fun markAllMessagesRead(session: UserSession, ids: List<Int>): List<Int> =
        coroutineScope { ids.map { id -> async { id.takeIf { markMessageRead(session, it) } } }.awaitAll().filterNotNull() }

    // ── Message writing (MessageCenter) ──────────────────────────────────────

    /** The people this account may write to, grouped by the API into class teachers / others. */
    /** Whom a register account may write to: the register's search (from two letters on). */
    suspend fun registerRecipients(session: UserSession, query: String): List<MessageRecipient> = Work.read {
        val q = query.trim().take(60)
        if (q.length < 2) return@read emptyList()
        return@read register.json(session, "/messages/recipients?q=" + java.net.URLEncoder.encode(q, "UTF-8"))["recipients"].array.mapNotNull { r ->
            val id = r["id"].int ?: return@mapNotNull null
            val type = r["type"].string ?: return@mapNotNull null
            MessageRecipient(
                id = id, type = type, name = r["name"].string.orEmpty(),
                role = r["role"].string?.takeIf { it.isNotBlank() },
                isClassTeacher = r["category"].string == "classTeacher",
                isGroup = r["group"].bool == true,
            )
        }
    }

    suspend fun messageRecipients(session: UserSession): List<MessageRecipient> = Work.read {
        if (session.isRegister) return@read emptyList()
        val (body, resp) = get("${session.schoolRef.base}${Config.Routes.messageRecipients}", session)
        val t = dev.plattnericus.pokyh.core.i18n.I18n.s.messages
        if (MessageCenter.refusedAsSignedOut(resp.code, body)) throw turnedAway(resp.code)
        if (resp.code == 403) throw AppError(t.notAllowed, httpCode = 403)
        if (resp.code != 200) throw AppError(t.recipientsFailedLater, httpCode = resp.code)
        return@read MessageCenter.people(body)
    }

    /**
     * Sends a message, or saves it as a draft.
     *
     * Unlike every read endpoint, MessageCenter writes are `multipart/form-data`: a JSON
     * `request` part plus one `attachments` part per file. They also run as a separate service,
     * so they need the `Tenant-Id` (a claim inside the bearer token) and the school-year header
     * the browser sends — without them the service rejects the request. Nothing here is
     * instance-specific; both are derived from the session. Ported from the web frontend's
     * `/api/webuntis/messages/send` route.
     */
    suspend fun sendMessage(
        session: UserSession,
        subject: String,
        content: String,
        recipients: List<MessageRecipient>,
        attachments: List<OutgoingAttachment> = emptyList(),
        asDraft: Boolean = false,
        /** The draft this is: saved in its place, or sent from it (and so leaves the drafts). */
        draftId: Int? = null,
    ) {
        if (session.isRegister) {
            // The register: text only, no drafts; people and groups its search found.
            if (asDraft || attachments.isNotEmpty()) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.registerNotAvailable, httpCode = 403)
            register.json(session, "/messages/send", "POST", kotlinx.serialization.json.buildJsonObject {
                put("subject", kotlinx.serialization.json.JsonPrimitive(subject.take(MessageCenter.SUBJECT_LIMIT)))
                put("content", kotlinx.serialization.json.JsonPrimitive(content.take(MessageCenter.TEXT_LIMIT)))
                put("recipients", kotlinx.serialization.json.buildJsonArray {
                    recipients.forEach { r ->
                        add(kotlinx.serialization.json.buildJsonObject {
                            put("id", kotlinx.serialization.json.JsonPrimitive(r.id))
                            put("type", kotlinx.serialization.json.JsonPrimitive(r.type))
                            put("name", kotlinx.serialization.json.JsonPrimitive(r.name))
                        })
                    }
                })
            })
            return
        }
        val t = dev.plattnericus.pokyh.core.i18n.I18n.s
        val headers = messageHeaders(session)
        val rules = messagePermissions(session, headers)
        check(attachments, rules)
        val write = if (asDraft) {
            MessageCenter.draft(rules, subject, content, draftId)
        } else {
            val ids = recipients.map { it.id }
            if (ids.isEmpty()) throw AppError(t.messages.pickTeacher)
            if (rules.singleRecipient && ids.size != 1) throw AppError(t.messages.oneTeacher)
            MessageCenter.send(rules, subject, content, ids)
        }
        deliver(session, write, attachments, headers, failure = if (asDraft) t.errors.draftFailed else t.errors.sendFailed)
    }

    private fun check(attachments: List<OutgoingAttachment>, rules: MessageCenter.Permissions) {
        val t = dev.plattnericus.pokyh.core.i18n.I18n.s.errors
        if (attachments.size > rules.maxFileCount) throw AppError(t.maxFiles(rules.maxFileCount))
        attachments.firstOrNull { it.bytes.size > rules.maxFileSize }?.let {
            throw AppError(t.fileTooBig(it.name, (rules.maxFileSize / 1_000_000).toInt().coerceAtLeast(1)))
        }
    }

    /**
     * One MessageCenter write, sent once. A 401 or the login page means WebUntis turned it away
     * before doing anything; a broken connection may mean that it arrived, and says so instead of
     * offering to send it twice.
     */
    private suspend fun deliver(session: UserSession, write: MessageCenter.Write, attachments: List<OutgoingAttachment>, headers: Headers, failure: String) {
        val t = dev.plattnericus.pokyh.core.i18n.I18n.s.messages
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("request", "blob", write.request.toString().toRequestBody("application/json".toMediaType()))
            .apply { attachments.forEach { addFormDataPart("attachments", it.name, it.bytes.toRequestBody(it.mimeType.toMediaTypeOrNull())) } }
            .build()
        val request = Request.Builder().url("${session.schoolRef.base}${write.path}").headers(headers).method(write.method, form).build()
        val client = noCookieClient.newBuilder().callTimeout(60, TimeUnit.SECONDS).retryOnConnectionFailure(false).build()
        val (text, code) = withContext(Work.waiting) {
            try {
                client.newCall(request).execute().use { it.body?.string().orEmpty() to it.code }
            } catch (e: IOException) {
                val neverLeft = e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.NoRouteToHostException || e is javax.net.ssl.SSLHandshakeException
                throw AppError(if (neverLeft) t.offlineSend else t.unsureSent, isNetwork = neverLeft)
            }
        }
        if (MessageCenter.refusedAsSignedOut(code, text)) throw turnedAway(code)
        when (code) {
            in 200..299 -> return
            403 -> throw AppError(MessageCenter.reason(text) ?: t.notAllowed, httpCode = code)
            413 -> throw AppError(t.filesTooBig, httpCode = code)
            // A gateway gave up waiting: WebUntis may have taken it all the same.
            502, 504 -> throw AppError(t.unsureSent, httpCode = code)
            else -> throw AppError(MessageCenter.reason(text) ?: failure, httpCode = code)
        }
    }

    /** The MessageCenter's rules for this account; WebUntis' defaults when they can't be read. */
    private suspend fun messagePermissions(session: UserSession, headers: Headers): MessageCenter.Permissions {
        val (body, code) = runCatching {
            withContext(Work.waiting) {
                noCookieClient.newCall(Request.Builder().url("${session.schoolRef.base}${Config.Routes.messagePermissions}").headers(headers).build())
                    .execute().use { it.body?.string().orEmpty() to it.code }
            }
        }.getOrNull() ?: return MessageCenter.Permissions.Fallback
        return if (code != 200 || MessageCenter.refusedAsSignedOut(code, body)) MessageCenter.Permissions.Fallback else MessageCenter.Permissions.read(body)
    }

    private suspend fun messageHeaders(session: UserSession): Headers = coroutineScope {
        val token = async { freshMessageToken(session) }
        val schoolYear = async { runCatching { rpc("getCurrentSchoolyear", session, "sy")["id"].int }.getOrNull() }
        messageWriteHeaders(session, token.await(), schoolYear.await())
    }

    /** Headers for a MessageCenter write — deliberately without `Content-Type`, so OkHttp can
     * set the multipart boundary itself. */
    private fun messageWriteHeaders(session: UserSession, token: String, schoolYearId: Int?): Headers =
        Headers.Builder().apply {
            // The token was read just before, which renews a session that has ended.
            add("Cookie", cookieHeader(newest(session).sessionId, session.schoolRef))
            add("Accept", "application/json")
            if (token.isNotEmpty()) add("Authorization", "Bearer $token")
            tenantIdOf(token, session.bearerToken)?.let { add("Tenant-Id", it) }
            schoolYearId?.let { add("X-Webuntis-Api-School-Year-Id", it.toString()) }
        }.build()

    /** WebUntis issues short-lived JWTs and the web client refreshes before every write; falls
     * back to the token stored at login when the refresh is unavailable. */
    private suspend fun freshMessageToken(session: UserSession): String {
        val (body, resp) = runCatching { get("${session.schoolRef.base}${Config.Routes.token}", session) }.getOrNull()
            ?: return session.bearerToken
        return (if (resp.code == 200) mintedToken(body) else null) ?: session.bearerToken
    }

    /** The `Tenant-Id` a write needs, read from the bearer token's own `tenant_id` claim (no
     * verification — this only reads a claim the session already carries). */
    private fun tenantIdOf(vararg tokens: String): String? {
        for (token in tokens) {
            val claim = JwtClaims.of(token)?.get("tenant_id") ?: continue
            val value = claim.string ?: claim.int?.toString()
            if (!value.isNullOrBlank()) return value
        }
        return null
    }

    // ── Klassenbuch / Classreg events ────────────────────────────────────────

    /** `year` null = the current school year. */
    suspend fun classregEvents(session: UserSession, studentId: Int, year: Int? = null): List<ClassregEvent> = Work.read {
        if (session.isRegister) return@read emptyList()
        if (!session.isStored && session.bearerToken.isEmpty()) throw AppError.offlineNotSaved
        val y = year ?: currentSchoolYear()
        val url = "${session.schoolRef.base}${Config.Routes.classregEvents}?startDate=${y}0908&endDate=${y + 1}0612&studentId=$studentId"
        val (body, resp) = get(url, session)
        if (isHtmlOrAuthError(body, resp)) throw turnedAway(resp.code)
        if (resp.code != 200) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.classreg(resp.code))
        val json = JsonDyn.parse(body)
        return@read json["data"]["rows"].array.map { r ->
            ClassregEvent(
                id = r["id"].int ?: 0,
                subjectName = r["subjectName"].string ?: "",
                creatorName = r["creatorName"].string ?: "",
                createDate = r["createDate"].int ?: 0,
                eventReasonName = r["eventReasonName"].string ?: "",
                categoryName = r["categoryName"].string ?: "",
                text = r["text"].string ?: "",
                createTime = r["createTime"].int ?: 0,
                elementName = r["elementName"].string ?: "",
            )
        }
    }

    // ── Sprechtage / Parent-teacher days ─────────────────────────────────────

    /** The school's parent-teacher days as WebUntis shows them to this account ([ParentDaysReader]). Only read. */
    suspend fun parentDays(session: UserSession): List<ParentDay> = Work.read {
        if (session.isRegister) return@read emptyList()
        if (!session.isStored && session.bearerToken.isEmpty()) throw AppError.offlineNotSaved
        val school = session.schoolRef
        // The Today page says the same to someone signed out, only without the days: the session is
        // looked after first.
        val s = awake(session)
        suspend fun ask(what: String, request: Request): String? = withContext(Work.waiting) {
            noCookieClient.newCall(request).execute().use { r ->
                val body = r.body?.string().orEmpty()
                logParentDays(what, r, body)
                if (r.isSuccessful) body else null
            }
        }
        // An error as long as no registration has started; the page has the day then.
        val listed = ask("dashboard", Request.Builder().url("${school.base}${Config.Routes.parentDays}").withAuth(s).build())
            ?.takeIf { it.trimStart().startsWith("{") }
            ?.let { ParentDaysReader.listed(JsonDyn.parse(it)) }
        val today = Request.Builder()
            .url("${school.base}${Config.Routes.todayPage}")
            .header("Cookie", cookieHeader(newest(s).sessionId, school))
            .header("Accept", "text/html")
            .build()
        val announced = ask("today", today)?.let(ParentDaysReader::onPage)
        // Neither said anything: unknown, not "none".
        if (announced == null && listed.isNullOrEmpty()) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.untisDown, untisFault = true)
        return@read ParentDaysReader.joined(listed.orEmpty(), announced.orEmpty())
            .map { it.copy(url = ParentDaysReader.address(school.base, school.query, it.id)) }
    }

    /** Test builds only: what kind of answer came (status, size, which page), never what it says. */
    private fun logParentDays(what: String, r: Response, body: String) {
        if (!dev.plattnericus.pokyh.BuildConfig.APPLICATION_ID.endsWith(".debug")) return
        val said = ParentDaysReader.onPage(body)?.let { "${it.size} days on the page, linked=${it.count { d -> d.id != null }}" }
            ?: "listed=${body.contains("parentTeacherDayDashboardDtos")}"
        android.util.Log.d("PokyhParentDays", "$what: ${r.code}, ${body.length} chars, $said")
    }

    // ── Klassendienste / Class services ──────────────────────────────────────

    /** The class duties of the current school year and who holds them, each person-duty once. */
    suspend fun classServices(session: UserSession): List<ClassService> = Work.read {
        if (session.isRegister) return@read emptyList()
        if (!session.isStored && session.bearerToken.isEmpty()) throw AppError.offlineNotSaved
        val y = currentSchoolYear()
        val url = "${session.schoolRef.base}${Config.Routes.classServices}?startDate=${y}0901&endDate=${y + 1}0630"
        val (body, resp) = get(url, session, timeoutMs = 15_000)
        if (resp.code == 401 || body.firstOrNull() == '<') throw turnedAway(resp.code)
        if (resp.code != 200) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.services)
        val root = JsonDyn.parse(body)
        val data = if (root["data"].exists) root["data"] else root
        val seen = mutableSetOf<String>()
        return@read data["classRoles"].array.mapNotNull { role ->
            if (!seen.add("${role["personId"].int}-${role["duty"]["id"].int}")) return@mapNotNull null
            ClassService(
                id = role["id"].int ?: 0,
                personName = listOfNotNull(role["foreName"].string, role["longName"].string).joinToString(" ").trim(),
                duty = role["duty"]["label"].string.orEmpty(),
            )
        }
    }

    // ── Hausaufgaben / Homework ──────────────────────────────────────────────

    /** Homework due between the two dates (YYYYMMDD), with the subject of the lesson it belongs to. */
    /**
     * WebUntis' exam list (`/api/exams`, as the web backend's /webuntis/exams): exams the
     * timetable doesn't always carry. As timetable entries, so Home can take them as they are.
     */
    suspend fun exams(session: UserSession, startDate: Int, endDate: Int): List<TimetableEntry> = Work.read {
        val root = if (session.isRegister) register.json(session, "/exams?startDate=$startDate&endDate=$endDate") else {
            if (!session.isStored && session.bearerToken.isEmpty()) throw AppError.offlineNotSaved
            val url = "${session.schoolRef.base}/api/exams?studentId=${session.studentId}&klasseId=-1&startDate=$startDate&endDate=$endDate"
            val (body, resp) = get(url, session, timeoutMs = 12_000)
            if (resp.code == 401 || body.firstOrNull() == '<') throw turnedAway(resp.code)
            if (resp.code != 200) return@read emptyList()
            JsonDyn.parse(body)
        }
        val data = if (root["data"].exists) root["data"] else root
        return@read data["exams"].array.mapIndexedNotNull { index, exam ->
            val date = exam["examDate"].int ?: return@mapIndexedNotNull null
            val subject = exam["subject"].string.orEmpty()
            if (date <= 0 || subject.isEmpty()) return@mapIndexedNotNull null
            val start = exam["startTime"].int ?: 0
            val end = exam["endTime"].int?.takeIf { it > 0 } ?: if (start > 0) start else 2359
            val id = exam["id"].int ?: -(index + 1)
            TimetableEntry(
                id = id, lessonId = id, date = date, startTime = start, endTime = end,
                subjectName = subject, subjectLong = subject, teacherName = "",
                roomName = exam["rooms"].array.firstNotNullOfOrNull { it.string }.orEmpty(),
                isExam = true, isCancelled = false, isSubstitution = false, isAdditional = false,
                examDescription = exam["text"].string?.takeIf { it.isNotBlank() },
            )
        }
    }

    suspend fun homeworks(session: UserSession, startDate: Int, endDate: Int): List<HomeworkItem> = Work.read {
        val root = if (session.isRegister) register.json(session, "/homework?startDate=$startDate&endDate=$endDate") else {
            if (!session.isStored && session.bearerToken.isEmpty()) throw AppError.offlineNotSaved
            val url = "${session.schoolRef.base}${Config.Routes.homeworks}?startDate=$startDate&endDate=$endDate"
            val (body, resp) = get(url, session, timeoutMs = 15_000)
            if (resp.code == 401 || body.firstOrNull() == '<') throw turnedAway(resp.code)
            if (resp.code != 200) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.homework(resp.code))
            JsonDyn.parse(body)
        }
        val data = if (root["data"].exists) root["data"] else root
        // "Mathematik (4BFS_M)" → "Mathematik", as on the web.
        val subjects = data["lessons"].array.mapNotNull { lesson ->
            lesson["id"].int?.let { it to lesson["subject"].string.orEmpty().substringBefore(" (") }
        }.toMap()
        return@read (data["homeworks"].array + data["records"].array).mapNotNull { hw ->
            val id = hw["id"].int ?: return@mapNotNull null
            HomeworkItem(
                id = id,
                subject = subjects[hw["lessonId"].int].orEmpty(),
                dueDate = hw["dueDate"].int ?: 0,
                text = plainText(hw["text"].string),
                completed = hw["completed"].bool ?: false,
            )
        }.distinctBy { it.id }
    }

    // ── Stundenplan: Details einer Stunde ────────────────────────────────────

    /**
     * What the lesson's detail adds to the timetable's fields: lesson content, the teacher's note
     * for everyone, the lesson info and the substitution text, the classes, the group, the exam
     * and the homework due. Ported from the web frontend's `/api/webuntis/lesson-detail`.
     */
    suspend fun lessonDetail(session: UserSession, entry: TimetableEntry): LessonDetail = Work.read {
        fun iso(time: Int): String {
            val d = entry.date.toString().padStart(8, '0')
            val t = time.toString().padStart(4, '0')
            return "${d.substring(0, 4)}-${d.substring(4, 6)}-${d.substring(6, 8)}T${t.substring(0, 2)}:${t.substring(2, 4)}:00"
        }
        val answer = if (session.isRegister) {
            register.json(session, "/lesson-detail?date=${entry.date}&startTime=${entry.startTime}&endTime=${entry.endTime}")
        } else {
            val url = "${session.schoolRef.base}${Config.Routes.lessonDetail}?elementId=${session.studentId}&elementType=5" +
                "&startDateTime=${URLEncoder.encode(iso(entry.startTime), "UTF-8")}" +
                "&endDateTime=${URLEncoder.encode(iso(entry.endTime), "UTF-8")}&homeworkOption=DUE"
            val (body, resp) = get(url, session, timeoutMs = 10_000)
            if (resp.code == 401 || body.firstOrNull() == '<') throw turnedAway(resp.code)
            if (resp.code != 200) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.details)
            JsonDyn.parse(body)
        }
        val texts = mutableListOf<Pair<String, String>>()
        val classes = linkedSetOf<String>()
        val homeworks = mutableListOf<String>()
        var group = ""
        var examName = ""
        var examDescription = ""
        for (e in answer["calendarEntries"].array) {
            for ((label, key) in DetailTextFields) {
                plainText(e[key].string).takeIf { it.isNotEmpty() }?.let { texts.add(label to it) }
            }
            e["klasses"].array.forEach { k ->
                plainText(k["displayName"].string ?: k["name"].string ?: k["shortName"].string)
                    .takeIf { it.isNotEmpty() }?.let(classes::add)
            }
            if (group.isEmpty()) group = plainText(e["mainStudentGroup"]["name"].string ?: e["mainStudentGroup"]["displayName"].string)
            if (examName.isEmpty()) examName = plainText(e["exam"]["name"].string)
            if (examDescription.isEmpty()) examDescription = plainText(e["exam"]["description"].string)
            e["homeworks"].array.forEach { hw -> plainText(hw["text"].string).takeIf { it.isNotEmpty() }?.let(homeworks::add) }
        }
        return@read LessonDetail(
            texts = texts,
            classes = classes.toList(),
            group = group,
            examName = examName,
            examDescription = examDescription,
            homeworks = homeworks,
        )
    }

    // ── Abwesenheit melden und entschuldigen ─────────────────────────────────

    /** Reasons and the preset range of WebUntis' own report dialog. */
    /** The reasons alone, when the report dialog's meta can't be read (web backend /absence-reasons). */
    suspend fun absenceReasons(session: UserSession): List<AbsenceReason> = Work.read {
        if (session.isRegister) return@read emptyList()
        val d = java.time.LocalDate.now().let { it.year * 10000 + it.monthValue * 100 + it.dayOfMonth }
        val (body, resp) = get("${session.schoolRef.base}${Config.Routes.absences}?studentId=${session.studentId}&startDate=$d&endDate=$d&excuseStatusId=-1", session, timeoutMs = 12_000)
        if (resp.code != 200 || body.firstOrNull() == '<') return@read emptyList()
        val root = JsonDyn.parse(body)
        val data = if (root["data"].exists) root["data"] else root
        return@read data["absenceReasons"].array.mapNotNull { r ->
            val id = r["id"].int ?: return@mapNotNull null
            val name = (r["name"].string ?: r["longName"].string ?: r["displayName"].string).orEmpty().trim()
            if (name.isEmpty() || name == "---") null else AbsenceReason(id, name)
        }
    }

    suspend fun absenceMeta(session: UserSession): AbsenceMeta = Work.read {
        if (session.isRegister) {
            // The register: the school's self-declarations, the first and last lesson of today.
            val m = register.json(session, "/absences/meta")
            return@read AbsenceMeta(
                reasons = m["reasons"].array.mapNotNull { r ->
                    val id = r["id"].int ?: return@mapNotNull null
                    AbsenceReason(id, r["name"].string.orEmpty(), r["text"].string?.takeIf { it.isNotBlank() }, r["inputRequired"].bool == true)
                },
                defaultDate = m["defaultDate"].int,
                defaultStartTime = m["defaultStartTime"].int,
                defaultEndTime = m["defaultEndTime"].int,
                reasonRequired = m["reasonRequired"].bool == true,
            )
        }
        val (body, resp) = get("${session.schoolRef.base}${Config.Routes.absenceMeta}", session, timeoutMs = 12_000)
        if (resp.code == 401 || body.firstOrNull() == '<') throw turnedAway(resp.code)
        if (resp.code != 200) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.reasons)
        val root = JsonDyn.parse(body)
        val data = if (root["data"].exists) root["data"] else root
        val list = data["absenceReasons"].array.ifEmpty { data["reasons"].array }
        val reasons = list.mapNotNull { r ->
            val id = r["id"].int ?: return@mapNotNull null
            val name = (r["name"].string ?: r["longName"].string ?: r["displayName"].string).orEmpty().trim()
            if (name.isEmpty() || name == "---") null else AbsenceReason(id, name)
        }
        return@read AbsenceMeta(
            reasons = reasons,
            defaultReasonId = data["defaultAbsenceReason"]["id"].int,
            defaultDate = data["defaultDate"].int,
            defaultStartTime = data["defaultStartTime"].int?.let(::hhmmOf),
            defaultEndTime = data["defaultEndTime"].int?.let(::hhmmOf),
        )
    }

    /**
     * Whether WebUntis lets this account report (and so excuse) absences itself: only its own
     * age-aware flag `showCreateAbsence` on the absence list (true for guardians and students
     * of age), closed when it can't be read — as the backend's /permissions decides it for the
     * web. The write rights in the app data are no stand-in: minors hold them too.
     */
    suspend fun canReportAbsence(session: UserSession): Boolean = askMayReport(session) == true

    /** As [canReportAbsence]; null: no answer. */
    suspend fun askMayReport(session: UserSession): Boolean? = Work.read {
        // The register: a parent, or a pupil of age (its canEdit).
        if (session.isRegister) return@read runCatching { register.json(session, "/permissions")["canReportAbsence"].bool == true }.getOrNull()
        if (!session.isStored && session.bearerToken.isEmpty()) return@read null
        val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
        val day = today.year * 10000 + today.month.number * 100 + today.day
        val url = "${session.schoolRef.base}${Config.Routes.absences}?studentId=${session.studentId}" +
            "&startDate=$day&endDate=$day&excuseStatusId=-1"
        return@read runCatching {
            val (body, resp) = get(url, session, timeoutMs = 12_000)
            if (resp.code != 200 || body.firstOrNull() == '<') null
            else JsonDyn.parse(body)["data"]["showCreateAbsence"].bool == true
        }.getOrNull()
    }

    /**
     * "Abwesenheit melden", as the official client does it: the student comes from the session,
     * dates are YYYYMMDD, times HHMM. WebUntis saves it only when there are no conflicts.
     */
    suspend fun reportAbsence(
        session: UserSession,
        startDate: Int,
        startTime: Int,
        endDate: Int,
        endTime: Int,
        reasonId: Int,
        text: String,
    ) {
        if (session.isRegister) {
            // The register notes whole lesson hours; its reason is the text, signed with the account's name.
            register.json(session, "/absences/create", "POST", kotlinx.serialization.json.buildJsonObject {
                put("startDate", kotlinx.serialization.json.JsonPrimitive(startDate.toString()))
                put("startTime", kotlinx.serialization.json.JsonPrimitive(startTime))
                put("endDate", kotlinx.serialization.json.JsonPrimitive(endDate.toString()))
                put("endTime", kotlinx.serialization.json.JsonPrimitive(endTime))
                put("text", kotlinx.serialization.json.JsonPrimitive(text.take(1000)))
                put("reasonId", kotlinx.serialization.json.JsonPrimitive(reasonId))
            })
            return
        }
        if (endDate.toLong() * 10_000 + endTime <= startDate.toLong() * 10_000 + startTime) {
            throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.endAfterStart)
        }
        if (!canReportAbsence(session)) {
            throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.reportNotAllowed)
        }
        val reply = classicWrite(
            session,
            Config.Routes.absenceReport,
            "POST",
            JSONObject().apply {
                put("studentId", session.studentId)
                put("startDate", startDate)
                put("startTime", startTime)
                put("endDate", endDate)
                put("endTime", endTime)
                put("text", text.take(1000))
                put("reasonId", reasonId)
            },
        )
        checkAbsenceWrite(reply, dev.plattnericus.pokyh.core.i18n.I18n.s.errors.reportFailed)
    }

    /**
     * A reason and a note for existing absences, what "entschuldigen" is for a student; the
     * excuse status itself is set by the school. As the official edit dialog does it: read the
     * absence (only when WebUntis says it may be edited), then save it with its own dates.
     */
    suspend fun excuseAbsences(session: UserSession, absenceIds: List<Int>, reasonId: Int, text: String) {
        if (session.isRegister) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.registerNotAvailable, httpCode = 403)
        var failure: String? = null
        for (id in absenceIds.take(20)) {
            val (body, resp) = get("${session.schoolRef.base}${Config.Routes.absenceSingle}?absenceId=$id", session, timeoutMs = 12_000)
            if (resp.code == 401 || body.firstOrNull() == '<') throw turnedAway(resp.code)
            val absence = JsonDyn.parse(body)["data"]["absence"]
            if (resp.code != 200 || !absence.exists) {
                failure = failure ?: dev.plattnericus.pokyh.core.i18n.I18n.s.errors.absenceNotFound
                continue
            }
            if (absence["canEdit"].bool != true) {
                failure = failure ?: dev.plattnericus.pokyh.core.i18n.I18n.s.errors.absenceLocked
                continue
            }
            val reply = classicWrite(
                session,
                Config.Routes.absenceEdit,
                "POST",
                JSONObject().apply {
                    put("absenceId", id)
                    absence["startDate"].int?.let { put("startDate", it) }
                    absence["startTime"].int?.let { put("startTime", it) }
                    absence["endDate"].int?.let { put("endDate", it) }
                    absence["endTime"].int?.let { put("endTime", it) }
                    put("text", text.take(1000))
                    put("reasonId", reasonId)
                },
            )
            try {
                checkAbsenceWrite(reply, dev.plattnericus.pokyh.core.i18n.I18n.s.errors.absenceSaveFailed)
            } catch (e: AppError) {
                if (e.isSessionExpired) throw e
                failure = failure ?: e.message
            }
        }
        failure?.let { throw AppError(it) }
    }

    /**
     * "Löschen" for absences the account reported by mistake, as the official absence list does it
     * (deleteStudentAbsence): DELETE /api/classreg/absences/students with their ids. The screen
     * offers it only for upcoming absences that are not excused; WebUntis decides as well.
     */
    /**
     * A reason for absences in the register, signed with the account's name; a self-declaration
     * (and its detail) where the school uses them. The names of what could not be saved.
     */
    suspend fun excuseRegisterAbsences(session: UserSession, absenceIds: List<Int>, declarationId: Int?, reason: String, declarationInput: String): List<String> {
        val a = register.json(session, "/absences/excuse", "POST", kotlinx.serialization.json.buildJsonObject {
            put("absenceIds", kotlinx.serialization.json.buildJsonArray { absenceIds.take(20).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
            put("reasonId", kotlinx.serialization.json.JsonPrimitive(declarationId ?: -1))
            put("text", kotlinx.serialization.json.JsonPrimitive(reason.take(1000)))
            put("declarationInput", kotlinx.serialization.json.JsonPrimitive(declarationInput.take(500)))
        })
        return a["failed"].array.mapNotNull { it.string ?: it.int?.toString() }
    }

    suspend fun deleteAbsences(session: UserSession, absenceIds: List<Int>) {
        if (session.isRegister) {
            // Only absences announced ahead can be taken back in the register.
            register.json(session, "/absences/delete", "POST", kotlinx.serialization.json.buildJsonObject {
                put("absenceIds", kotlinx.serialization.json.buildJsonArray { absenceIds.take(50).forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
            })
            return
        }
        val reply = classicWrite(
            session,
            Config.Routes.absences,
            "DELETE",
            JSONObject().put("absenceIds", JSONArray(absenceIds.take(50))),
        )
        if (reply.expired) throw AppError.sessionExpired
        if (!reply.ok || reply.json["errors"].array.isNotEmpty()) {
            throw AppError(untisError(reply.json) ?: dev.plattnericus.pokyh.core.i18n.I18n.s.absences.delFailed)
        }
    }

    // ── Entschuldigen per Nachricht an die Klassenlehrer ─────────────────────

    /** An excuse sent to the class teachers, found again in "Gesendet". Times are YYYYMMDDHHMM. */
    @kotlinx.serialization.Serializable
    data class SentExcuse(
        val start: Long,
        val end: Long,
        /** The date-time WebUntis gives the message (ISO). */
        val sentAt: String,
        val recipients: List<String>,
        /** The sent message, to open it; null until "Gesendet" has it. */
        val messageId: Int?,
    )

    /**
     * What an excuse did: written to the class teachers ([viaMessage]), or — when the account may
     * write to no teacher (a guardian, say) — saved on the absence in WebUntis instead.
     */
    data class ExcuseResult(
        val viaMessage: Boolean,
        val sentTo: List<String>,
        val failed: List<String>,
        val excuse: SentExcuse?,
    )

    /**
     * The class teacher an excuse goes to, among the class teachers the account may write to: never
     * the deputy, whom WebUntis lists beside them ([ClassTeacher]). Null when it can't be told.
     */
    suspend fun mainClassTeacher(session: UserSession, classTeachers: List<MessageRecipient>): MessageRecipient? {
        if (session.isRegister) return null
        val monday = java.time.LocalDate.now().with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        val url = "${session.schoolRef.base}/api/rest/view/v1/timetable/filter?resourceType=CLASS&timetableType=STANDARD&start=$monday&end=${monday.plusDays(5)}"
        val teachers = runCatching {
            val (body, resp) = get(url, session, timeoutMs = 12_000)
            if (resp.code == 200) ClassTeacher.read(JsonDyn.parse(body)) else null
        }.getOrNull()
        return ClassTeacher.pick(classTeachers, teachers) { it.name }
    }

    /**
     * "Entschuldigen" for absences that are over, as pokyh-backend's `/absences/excuse` does it for
     * the web: WebUntis refuses the edit that would add a reason to a past absence, so the excuse
     * goes to the class teacher as one WebUntis message ([ExcuseMessage]), never to the deputy
     * ([mainClassTeacher]). Only absences not yet excused are named. Whether the school then counts
     * them as excused is the class teacher's call. Throws an [AppError] with the reason in the
     * app's language.
     */
    suspend fun excuseByMessage(
        session: UserSession,
        absences: List<AbsenceEntry>,
        reason: AbsenceReason,
        note: String,
        lang: dev.plattnericus.pokyh.core.i18n.Lang,
    ): ExcuseResult {
        if (session.isRegister) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.registerNotAvailable, httpCode = 403)
        val t = dev.plattnericus.pokyh.core.i18n.I18n.s.absences
        if (!canReportAbsence(session)) throw AppError(t.exNotAllowed)
        val open = absences.filter { !it.isExcused }
        if (open.isEmpty()) throw AppError(t.exAlready)

        val (body, resp) = get("${session.schoolRef.base}${Config.Routes.messageRecipients}", session, timeoutMs = 12_000)
        if (resp.code == 401 || body.firstOrNull() == '<') throw turnedAway(resp.code)
        if (resp.code == 403) {
            // WebUntis lets this account write to no teacher. Its own excuse is left: reason and
            // note on the absence, where the school allows it.
            runCatching { excuseAbsences(session, open.map { it.id }, reason.id, note) }
                .onFailure { if (it is AppError && it.isSessionExpired) throw it else throw AppError(t.exForbidden) }
            return ExcuseResult(viaMessage = false, sentTo = emptyList(), failed = emptyList(), excuse = null)
        }
        if (resp.code != 200) throw AppError(t.exSendFailed)
        // One entry per person: a class teacher also appears under TEACHERS.
        val people = JsonDyn.parse(body).array.flatMap { group ->
            val type = (group["type"].string ?: "").uppercase()
            group["persons"].array.mapNotNull { p ->
                val id = p["userId"].int ?: p["id"].int ?: return@mapNotNull null
                val name = (p["displayName"].string ?: p["name"].string ?: "").trim()
                if (name.isEmpty()) null else Triple(id, name, type)
            }
        }
        val classTeacherIds = people.filter { it.third == "CLASS_TEACHERS" }.map { it.first }.toSet()
        val teachers = people.distinctBy { it.first }.filter { it.first in classTeacherIds }
            .map { MessageRecipient(id = it.first, type = "CLASS_TEACHERS", name = it.second, isClassTeacher = true) }
        if (teachers.isEmpty()) throw AppError(t.exNoTeacher)
        val teacher = mainClassTeacher(session, teachers) ?: throw AppError(t.exTeacherUnclear)

        val childName = if (session.isParent) {
            runCatching { fetchAppData(session)?.json?.let { j -> j["data"]["user"]["students"].array.firstOrNull()?.get("displayName")?.string } }.getOrNull()
        } else {
            null
        }
        val (subject, text) = ExcuseMessage.compose(
            absences = open,
            lang = lang,
            reasonName = reason.name,
            note = note,
            childName = childName,
            signature = if (session.isParent) null else session.personName,
        )
        try {
            sendMessage(session, subject, text, listOf(teacher))
        } catch (e: AppError) {
            if (e.isSessionExpired) throw e
            throw AppError(t.exSendFailed)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            throw AppError(t.exSendFailed)
        }
        val sentTo = listOf(teacher.name)
        val span = ExcuseMessage.spanOf(open)
        return ExcuseResult(
            viaMessage = true,
            sentTo = sentTo,
            failed = emptyList(),
            excuse = SentExcuse(span.start, span.end, java.time.Instant.now().toString(), sentTo, null),
        )
    }

    /**
     * The excuses sent so far, found again in "Gesendet" by their subject: the absences list shows
     * "Nachricht gesendet" on the absences they cover until the school marks them excused. Class
     * teachers who got the same excuse are one entry, the newest sending wins. Read-only.
     */
    suspend fun sentExcuses(session: UserSession): List<SentExcuse> = Work.read {
        if (session.isRegister) return@read emptyList()
        if (!session.isStored && session.bearerToken.isEmpty()) return@read emptyList()
        val (body, resp) = get("${session.schoolRef.base}${Config.Routes.messagesSent}?pageSize=100&start=0", session, timeoutMs = 12_000)
        if (isHtmlOrAuthError(body, resp)) throw turnedAway(resp.code)
        if (resp.code != 200) return@read emptyList()
        val root = JsonDyn.parse(body)
        val list = root["sentMessages"].array.ifEmpty { root["data"]["sentMessages"].array }.ifEmpty { root["messages"].array }
        val bySpan = LinkedHashMap<String, SentExcuse>()
        for (m in list) {
            val span = ExcuseMessage.parseSubject(m["subject"].string) ?: continue
            val key = "${span.start}-${span.end}"
            val sentAt = m["sentDateTime"].string ?: m["sentDate"].string ?: m["date"].string ?: ""
            val id = m["id"].int?.takeIf { it > 0 }
            val names = recipientNameList(m)
            val old = bySpan[key]
            bySpan[key] = if (old == null) {
                SentExcuse(span.start, span.end, sentAt, names, id)
            } else {
                val newer = sentAt > old.sentAt
                old.copy(
                    sentAt = if (newer) sentAt else old.sentAt,
                    messageId = if (newer && id != null) id else old.messageId,
                    recipients = (old.recipients + names).distinct(),
                )
            }
        }
        return@read bySpan.values.toList()
    }

    /**
     * "Entschuldigungsschreiben": the excuse letter WebUntis generates as a PDF for the absences
     * given (the same report the official absence list prints). Read-only.
     */
    suspend fun excuseLetter(session: UserSession, startDate: Int, endDate: Int, absenceIds: List<Int>): DownloadedAttachment {
        if (session.isRegister) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.registerNotAvailable, httpCode = 403)
        val params = buildString {
            append("name=Excuse&format=pdf&rpt_sd=$startDate&rpt_ed=$endDate&excuseStatusId=1")
            append("&withLateness=true&withAbsences=true&excuseGroup=1")
            absenceIds.take(100).forEach { append("&id=$it") }
        }
        val (body, resp) = get("${session.schoolRef.base}${Config.Routes.reports}?$params", session, timeoutMs = 20_000)
        if (resp.code == 401 || body.firstOrNull() == '<') throw turnedAway(resp.code)
        val data = JsonDyn.parse(body)["data"]
        if (resp.code != 200 || !data.exists) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.letterFailed)
        if (data["finished"].bool != true) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.letterBusy)
        val msgId = URLEncoder.encode(data["messageId"].string.orEmpty(), "UTF-8")
        val url = "${session.schoolRef.base}${Config.Routes.reports}?msgId=$msgId&${data["reportParams"].string.orEmpty()}"
        val year = dev.plattnericus.pokyh.core.util.SchoolDates.schoolYearOf(startDate.toString().filter { it.isDigit() }.take(8).toIntOrNull() ?: 0)
        return fetchFile(url, "${dev.plattnericus.pokyh.core.i18n.I18n.s.absences.letter} $year-${"%02d".format((year + 1) % 100)}.pdf", session = session)
            ?: throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.letterLoadFailed)
    }

    /** Saved only when WebUntis reports neither errors nor conflicts (the official client's rule). */
    private fun checkAbsenceWrite(reply: UntisReply, failure: String) {
        if (reply.expired) throw AppError.sessionExpired
        val json = reply.json
        if (json["errors"].array.isNotEmpty() || !reply.ok) throw AppError(untisError(json) ?: failure)
        val conflicts = json["data"]["conflicts"].array
        if (conflicts.isNotEmpty()) {
            val details = conflicts.mapNotNull { c ->
                c.string ?: listOf("text", "message", "title", "description", "name").firstNotNullOfOrNull { c[it].string }
            }.filter { it.isNotBlank() }.take(3)
            throw AppError((listOf(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.absenceExists) + details).joinToString(" "))
        }
    }

    // ── Passwort ─────────────────────────────────────────────────────────────

    /**
     * Changes the WebUntis password exactly as the official profile page does. WebUntis checks
     * the old password and its own rules; its reason is shown as it is. Nothing is logged.
     */
    suspend fun changePassword(session: UserSession, oldPassword: String, newPassword: String) {
        if (oldPassword.isEmpty() || newPassword.isEmpty()) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.bothPasswords)
        if (oldPassword.length > 200 || newPassword.length > 200) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.tooLong)
        if (oldPassword == newPassword) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.samePassword)
        if (session.isRegister) {
            register.json(
                session, "/password", "POST",
                kotlinx.serialization.json.buildJsonObject {
                    put("oldPassword", kotlinx.serialization.json.JsonPrimitive(oldPassword))
                    put("newPassword", kotlinx.serialization.json.JsonPrimitive(newPassword))
                },
            )
            return
        }
        val reply = classicWrite(
            session,
            Config.Routes.profilePassword,
            "POST",
            JSONObject().put("oldPassword", oldPassword).put("newPassword", newPassword),
        )
        if (reply.expired) throw AppError.sessionExpired
        if (reply.ok && reply.json["errors"].array.isEmpty()) return
        throw AppError(untisError(reply.json) ?: dev.plattnericus.pokyh.core.i18n.I18n.s.errors.passwordFailed)
    }

    /**
     * "Passwort vergessen": WebUntis' own reset request. WebUntis e-mails a reset link to the
     * address stored for the account; POKYH never sees a password. It needs an anonymous
     * session: the login page sets the cookie and carries the CSRF token and tenant for it.
     */
    suspend fun requestPasswordReset(username: String, email: String, school: School = School.Default) {
        if (school.isRegister) return register.requestPasswordReset(school, username, email)
        val user = username.trim()
        val mail = email.trim()
        if (user.isEmpty() || mail.isEmpty()) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.userAndMail)
        if (user.length > 100 || mail.length > 200 || !EmailPattern.matches(mail)) {
            throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.validMail)
        }
        val unavailable = dev.plattnericus.pokyh.core.i18n.I18n.s.errors.untisDown
        withContext(Work.waiting) {
            val pageRequest = Request.Builder()
                .url("${school.base}/?school=${school.query}")
                .header("Accept", "text/html")
                .build()
            val (sessionId, config) = runCatching {
                noCookieClient.newCall(pageRequest).execute().use { resp ->
                    val id = resp.headers("Set-Cookie")
                        .firstNotNullOfOrNull { Regex("JSESSIONID=([^;]+)").find(it)?.groupValues?.get(1) }
                    id to readPageConfig(resp.body?.string().orEmpty())
                }
            }.getOrElse { throw AppError.noConnection(unavailable) }
            val csrf = config.csrf
            if (sessionId == null || csrf == null) throw AppError(unavailable)

            val request = Request.Builder()
                .url("${school.base}${Config.Routes.passwordReset}")
                .header("Cookie", cookieHeader(sessionId, school))
                .header("Accept", "application/json")
                .header("X-CSRF-TOKEN", csrf)
                .apply { config.tenant?.let { header("Tenant-Id", it) } }
                .post(JSONObject().put("username", user).put("email", mail).toString().toRequestBody(jsonMediaType))
                .build()
            val (code, text) = runCatching {
                noCookieClient.newCall(request).execute().use { it.code to it.body?.string().orEmpty() }
            }.getOrElse { throw AppError.noConnection(unavailable) }
            val isJson = text.isBlank() || text.trimStart().startsWith("{")
            val errorCode = if (isJson) JsonDyn.parse(text.ifBlank { "{}" })["errors"][0]["code"].string else null
            if (code in 200..299 && isJson && errorCode == null) return@withContext
            throw AppError(
                when (errorCode) {
                    "INVALID_USER_DATA" -> dev.plattnericus.pokyh.core.i18n.I18n.s.errors.resetNoMatch
                    "SEND_EMAIL_FAILURE" -> dev.plattnericus.pokyh.core.i18n.I18n.s.errors.resetMailFailed
                    "PW_RESET_NOT_ALLOWED" -> dev.plattnericus.pokyh.core.i18n.I18n.s.errors.resetNotAllowed
                    "INTERNAL_ERROR" -> dev.plattnericus.pokyh.core.i18n.I18n.s.errors.resetInternal
                    else -> dev.plattnericus.pokyh.core.i18n.I18n.s.errors.resetFailed
                },
            )
        }
    }

    // ── Nachrichten: Antworten ───────────────────────────────────────────────

    /** The reply form: subject and recipient prefilled by WebUntis. Fails when the sender forbade replies. */
    suspend fun replyForm(session: UserSession, messageId: Int): ReplyForm {
        if (session.isRegister) {
            // The register's reply goes to the sender, with the message's subject.
            val m = register.json(session, "/messages?id=$messageId")
            val subject = m["subject"].string.orEmpty()
            return ReplyForm(
                subject = if (subject.isBlank() || subject.startsWith("Re:", ignoreCase = true)) subject else "Re: $subject",
                recipientName = m["sender"]["displayName"].string.orEmpty(),
            )
        }
        val headers = messageHeaders(session)
        val (body, code) = withContext(Work.waiting) {
            val request = Request.Builder()
                .url("${session.schoolRef.base}${Config.Routes.messageReplyForm(messageId)}")
                .headers(headers)
                .build()
            noCookieClient.newCall(request).execute().use { it.body?.string().orEmpty() to it.code }
        }
        if (MessageCenter.refusedAsSignedOut(code, body)) throw turnedAway(code)
        val json = JsonDyn.parse(body)
        if (code !in 200..299) throw AppError(MessageCenter.reason(body) ?: dev.plattnericus.pokyh.core.i18n.I18n.s.messages.noReply)
        return ReplyForm(
            subject = json["subject"].string.orEmpty(),
            recipientName = json["recipient"]["displayName"].string.orEmpty(),
        )
    }

    /** Sends a reply: multipart like a new message, the text as the HTML paragraphs WebUntis stores. */
    suspend fun sendReply(
        session: UserSession,
        messageId: Int,
        subject: String,
        content: String,
        attachments: List<OutgoingAttachment> = emptyList(),
    ) {
        if (session.isRegister) {
            // Text only: the register takes no files with a reply from here.
            if (attachments.isNotEmpty()) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.registerNotAvailable, httpCode = 403)
            // The answer is a new message to the sender, under the subject the form shows.
            register.json(
                session, "/messages/reply?id=$messageId", "POST",
                kotlinx.serialization.json.buildJsonObject {
                    put("subject", kotlinx.serialization.json.JsonPrimitive(subject.take(MessageCenter.SUBJECT_LIMIT)))
                    put("content", kotlinx.serialization.json.JsonPrimitive(content.take(MessageCenter.TEXT_LIMIT)))
                },
            )
            return
        }
        val headers = messageHeaders(session)
        check(attachments, messagePermissions(session, headers))
        deliver(session, MessageCenter.reply(messageId, subject, content), attachments, headers, failure = dev.plattnericus.pokyh.core.i18n.I18n.s.errors.replyFailed)
    }

    // ── The WebUntis account: settings and two-factor sign-in ─────────────────

    class UntisAccount(
        val email: String,
        val forwardToEmail: Boolean,
        val passwordChangeAllowed: Boolean,
        val twoFactorAvailable: Boolean,
        val twoFactorEnabled: Boolean,
        val twoFactorRequired: Boolean,
        val languageCode: String = "",
        /** The languages WebUntis offers (key to name). */
        val languages: List<Pair<String, String>> = emptyList(),
    )

    suspend fun untisAccount(s: UserSession): UntisAccount = if (s.isRegister) registerAccount(s) else coroutineScope {
        val general = async { get("${s.schoolRef.base}/api/profile/general", s, timeoutMs = 12_000) }
        val access = async { runCatching { get("${s.schoolRef.base}/api/profile/access", s, timeoutMs = 12_000) }.getOrNull() }
        val languages = async { runCatching { get("${s.schoolRef.base}/api/profile/languages", s, timeoutMs = 12_000) }.getOrNull() }
        val (gBody, gResp) = general.await()
        if (isHtmlOrAuthError(gBody, gResp)) throw turnedAway(gResp.code)
        val d = JsonDyn.parse(gBody)["data"]
        val p = d["profile"]
        if (!p.exists) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.settings.devicesFailed)
        val a = access.await()?.first?.let { JsonDyn.parse(it)["data"] } ?: JsonDyn.empty
        val totp = a["totpCredentials"]
        UntisAccount(
            email = p["email"].string.orEmpty(),
            forwardToEmail = p["forwardMessageToEmail"].bool == true,
            passwordChangeAllowed = d["pwChangeAllowed"].bool != false,
            twoFactorAvailable = a["canUseTotp"].bool == true,
            twoFactorEnabled = !totp["secret"].string.isNullOrBlank(),
            twoFactorRequired = totp["isTotpRequired"].bool == true,
            languageCode = p["languageCode"].string.orEmpty(),
            languages = languages.await()?.first?.let { JsonDyn.parse(it)["data"]["languages"].array }.orEmpty()
                .mapNotNull { l -> val k = l["key"].string.orEmpty(); val n = l["name"].string.orEmpty(); if (k.isNotEmpty() && n.isNotEmpty()) k to n else null },
        )
    }

    /** The register's account settings (backend /webuntis/account): e-mail and two-factor stay in the register. */
    private suspend fun registerAccount(s: UserSession): UntisAccount {
        val d = register.json(s, "/account")
        val p = d["profile"]
        return UntisAccount(
            email = p["email"].string.orEmpty(),
            forwardToEmail = p["forwardMessageToEmail"].bool == true,
            passwordChangeAllowed = p["passwordChangeAllowed"].bool != false,
            twoFactorAvailable = false,
            twoFactorEnabled = d["twoFactor"]["enabled"].bool == true,
            twoFactorRequired = false,
            languageCode = p["languageCode"].string.orEmpty(),
            languages = d["languages"].array.mapNotNull { l ->
                val k = l["key"].string.orEmpty()
                val n = l["name"].string.orEmpty()
                if (k.isNotEmpty() && n.isNotEmpty()) k to n else null
            },
        )
    }

    /** Changes some of the settings; WebUntis takes the whole set, so the others go as they are. */
    suspend fun saveUntisAccount(s: UserSession, email: String? = null, forwardToEmail: Boolean? = null, languageCode: String? = null) {
        if (s.isRegister) {
            // A new address needs the password in the register itself.
            if (email != null) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.registerNotAvailable, httpCode = 403)
            val body = kotlinx.serialization.json.buildJsonObject {
                if (forwardToEmail != null) put("forwardMessageToEmail", kotlinx.serialization.json.JsonPrimitive(forwardToEmail))
                if (languageCode != null) put("languageCode", kotlinx.serialization.json.JsonPrimitive(languageCode))
            }
            if (body.isNotEmpty()) register.json(s, "/account", "PUT", body)
            return
        }
        val (body, resp) = get("${s.schoolRef.base}/api/profile/general", s, timeoutMs = 12_000)
        if (isHtmlOrAuthError(body, resp)) throw turnedAway(resp.code)
        val p = JsonDyn.parse(body)["data"]["profile"]
        val raw = JSONObject(body).optJSONObject("data")?.optJSONObject("profile") ?: throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.settings.saveError)
        val next = JSONObject()
            .put("languageCode", languageCode ?: p["languageCode"].string.orEmpty())
            .put("email", email?.trim() ?: p["email"].string.orEmpty())
            .put("forwardMessageToEmail", forwardToEmail ?: (p["forwardMessageToEmail"].bool == true))
            .put("userTaskNotifications", p["userTaskNotifications"].bool == true)
            .put("itemOnStartPage", raw.opt("itemOnStartPage"))
            .put("showLessonsOfDay", raw.opt("showLessonsOfDay"))
            .put("showNextDayPeriods", raw.opt("showNextDayPeriods"))
        val reply = classicWrite(s, "/api/profile/general", "POST", next)
        if (reply.expired) throw AppError.sessionExpired
        if (reply.ok && reply.json["errors"].array.isEmpty()) return
        throw AppError(untisError(reply.json) ?: dev.plattnericus.pokyh.core.i18n.I18n.s.settings.saveError)
    }

    /** A new secret for the authenticator app (as text and as the otpauth link); nothing is on yet. */
    class TwoFactorSetup(val secret: String, val link: String)

    suspend fun startTwoFactorSetup(s: UserSession): TwoFactorSetup {
        if (s.isRegister) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.registerNotAvailable, httpCode = 403)
        val reply = classicWrite(s, "/api/profile/access/totp/create", "POST", JSONObject())
        if (reply.expired) throw AppError.sessionExpired
        val totp = reply.json["data"]["totpCredentials"]
        val secret = totp["secret"].string.orEmpty().replace(Regex("\\s+"), "").uppercase()
        if (!reply.ok || secret.isEmpty()) throw AppError(untisError(reply.json) ?: dev.plattnericus.pokyh.core.i18n.I18n.s.settings.devicesFailed)
        return TwoFactorSetup(secret, totp["qrText"].string.orEmpty())
    }

    /** Turns two-factor sign-in on with the app's current code. */
    suspend fun enableTwoFactor(s: UserSession, secret: String, code: String) {
        if (s.isRegister) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.registerNotAvailable, httpCode = 403)
        val reply = classicWrite(s, "/api/profile/access/totp", "POST", JSONObject().put("key", secret).put("token", code.toInt()).put("algorithm", "STANDARD"))
        if (reply.expired) throw AppError.sessionExpired
        if (reply.ok && reply.json["errors"].array.isEmpty() && reply.json["data"]["totpCredentials"].exists) return
        throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.settings.tfCodeFormat)
    }

    suspend fun disableTwoFactor(s: UserSession) {
        if (s.isRegister) throw AppError(dev.plattnericus.pokyh.core.i18n.I18n.s.errors.registerNotAvailable, httpCode = 403)
        val reply = classicWrite(s, "/api/profile/access/totp", "DELETE", JSONObject())
        if (reply.expired) throw AppError.sessionExpired
        if (reply.ok && reply.json["errors"].array.isEmpty()) return
        throw AppError(untisError(reply.json) ?: dev.plattnericus.pokyh.core.i18n.I18n.s.settings.devicesFailed)
    }

    // ── Classic writes (CSRF) ────────────────────────────────────────────────

    /** CSRF token and tenant of one WebUntis session, from the page WebUntis renders for it. */
    private class PageConfig(val csrf: String?, val tenant: String?)

    private val pageConfigs = ConcurrentHashMap<String, PageConfig>()

    private fun readPageConfig(html: String): PageConfig = PageConfig(
        csrf = Regex("\"csrfToken\"\\s*:\\s*\"([^\"]+)\"").find(html)?.groupValues?.get(1),
        tenant = Regex("\"tenantId\"\\s*:\\s*\"?([0-9A-Za-z-]+)\"?").find(html)?.groupValues?.get(1),
    )

    /**
     * The session's CSRF token: WebUntis embeds it in the configuration of every page it renders
     * for the session, and the official client sends it as `X-CSRF-TOKEN` on every classic
     * (non-REST) request that changes data. Kept per session.
     */
    private suspend fun pageConfig(s: UserSession, force: Boolean = false): PageConfig {
        if (!force) pageConfigs[s.sessionId]?.let { return it }
        val config = withContext(Work.waiting) {
            runCatching {
                val request = Request.Builder()
                    .url("${s.schoolRef.base}/?school=${s.schoolRef.query}")
                    .header("Cookie", cookieHeader(s.sessionId, s.schoolRef))
                    .header("Accept", "text/html")
                    .build()
                noCookieClient.newCall(request).execute().use { readPageConfig(it.body?.string().orEmpty()) }
            }.getOrNull()
        } ?: PageConfig(null, null)
        if (config.csrf != null) pageConfigs[s.sessionId] = config
        return config
    }

    private class UntisReply(val code: Int, val body: String) {
        val json: JsonDyn by lazy { JsonDyn.parse(body) }
        val expired: Boolean get() = code == 401 || body.trimStart().startsWith("<")
        val ok: Boolean get() = code in 200..299 && !expired
    }

    /**
     * A classic write the way the official client sends one: cookie session, `X-CSRF-TOKEN`,
     * `Tenant-Id` and a JSON body, no bearer. A 403 is what WebUntis answers to a stale CSRF
     * token (and nothing was written), so it is retried once with a fresh one.
     */
    private suspend fun classicWrite(session: UserSession, path: String, method: String, body: JSONObject): UntisReply {
        val s = awake(session)
        suspend fun send(config: PageConfig): UntisReply = withContext(Work.waiting) {
            val builder = Request.Builder()
                .url("${s.schoolRef.base}$path")
                .header("Cookie", cookieHeader(s.sessionId, s.schoolRef))
                .header("Accept", "application/json")
                .method(method, body.toString().toRequestBody(jsonMediaType))
            config.csrf?.let { builder.header("X-CSRF-TOKEN", it) }
            (config.tenant ?: tenantIdOf(s.bearerToken))?.let { builder.header("Tenant-Id", it) }
            noCookieClient.newCall(builder.build()).execute().use { UntisReply(it.code, it.body?.string().orEmpty()) }
        }
        val first = send(pageConfig(s))
        if (first.code != 403) return first
        return send(pageConfig(s, force = true))
    }

    /** The reason WebUntis gives for a rejected request, in any of its services' shapes. */
    private fun untisError(json: JsonDyn): String? {
        json["errorMessage"].string?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        json["validationErrors"].array.mapNotNull { it["errorMessage"].string }
            .filter { it.isNotBlank() }.joinToString(" ").takeIf { it.isNotBlank() }?.let { return it }
        json["errors"].array.firstOrNull()?.let { first ->
            listOf(first["title"].string, first["detail"].string).firstOrNull { !it.isNullOrBlank() }?.let { return it.trim() }
        }
        return json["message"].string?.trim()?.takeIf { it.isNotEmpty() }
    }

    /** WebUntis sends times as HHMM (750) or as minutes since midnight (470); a value whose last
     * two digits exceed 59 can only be minutes. Always answers HHMM. */
    private fun hhmmOf(n: Int): Int {
        val minutes = if (n > 2359 || n % 100 > 59) n else (n / 100) * 60 + n % 100
        return (minutes / 60) * 100 + minutes % 60
    }

    /** Plain text from WebUntis' rich text: line breaks kept, tags and entities resolved. */
    private fun plainText(value: String?): String {
        if (value.isNullOrBlank()) return ""
        if (!value.contains('<') && !value.contains('&')) return value.trim()
        return value
            .replace(LineBreak, "\n")
            .replace(BlockEnd, "\n")
            .replace(Tag, "")
            .replace(Entity) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&amp;", "&")
            .replace(EmptyLines, "\n\n")
            .trim()
    }

    private companion object {
        /** JSON-RPC's word for a session that has ended. */
        const val NOT_AUTHENTICATED = -8520

        /** So long without an answer, and a session may have ended. */
        const val PAUSE_MS = 3 * 60_000L

        val IsoDay = Regex("""\d{4}-\d{2}-\d{2}""")
        val AnyTag = Regex("<[a-z][\\s\\S]*>", RegexOption.IGNORE_CASE)
        val LineBreak = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
        val BlockEnd = Regex("</(p|div|li|h\\d)>", RegexOption.IGNORE_CASE)
        val Tag = Regex("<[^>]+>")
        val Entity = Regex("&#(\\d+);")
        val EmptyLines = Regex("\n{3,}")

        /** The lesson-detail fields that hold a text, with the label the popup shows. */
        val DetailTextFields = listOf(
            "Lehrstoff" to "teachingContent",
            "Notiz der Lehrkraft" to "notesAll",
            "Notiz" to "lessonInfo",
            "Vertretungstext" to "substText",
        )

        val EmailPattern = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    }
}
