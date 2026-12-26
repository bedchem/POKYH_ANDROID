package dev.plattnericus.pokyh.core.push

import dev.plattnericus.pokyh.core.calm.Work
import android.content.Context
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.plattnericus.pokyh.core.checks.CheckPart
import dev.plattnericus.pokyh.core.checks.CheckState
import dev.plattnericus.pokyh.core.consent.Consents
import dev.plattnericus.pokyh.core.diagnostics.CrashLog
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.data.backend.BackendClient
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.data.storage.PreferencesStore
import dev.plattnericus.pokyh.data.storage.SecureCredentialStore
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.unifiedpush.android.connector.UnifiedPush
import org.unifiedpush.android.connector.data.PushEndpoint

/**
 * Signs this phone up for the server's push, so news arrives while the phone sleeps and the app is
 * closed. It is the website's own web push (backend routes/push.ts): the phone gets an address at
 * Google's push service for the server's key, as Chrome does, and what comes is encrypted up to the
 * app. That needs no Firebase project (the UnifiedPush library).
 *
 * The server asks WebUntis with the session it is given here, never with the password, and only for
 * accounts that agreed (Consents.coversPush). Without Google Play services, or when the server can't
 * push, the app goes on looking by itself (AccountChecks).
 */
@Singleton
class PushRegistrar @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefsStore: PreferencesStore,
    private val credentialStore: SecureCredentialStore,
    private val backendClient: BackendClient,
) {
    private val scope = CoroutineScope(SupervisorJob() + Work.waiting + CrashLog.background)

    /** One change at a time: signing in, an address arriving and signing out may overlap. */
    private val lock = Mutex()

    @Volatile private var open: UserSession? = null
    private var serverKey: String? = null

    /** The accounts Google was asked for since the app started: addresses may change, so once each time. */
    private val asked = HashSet<String>()

    /** What the server has of each account, so the same isn't sent twice. */
    private val sent = ConcurrentHashMap<String, Int>()

    /** The open account, whenever it, its session or its answer changed, and when the app comes back. */
    fun follow(session: UserSession?) {
        open = session
        if (session != null) scope.launch { lock.withLock { sync(session) } }
    }

    private suspend fun sync(session: UserSession) {
        val name = id(session.username)
        // Opened offline: nobody to tell, and nothing changed.
        val token = session.apiToken ?: return
        if (!allowed(name)) return leave(name, token)
        val key = key() ?: return
        // Not from this server: the app looks by itself, as if it had never signed up.
        if (key.isEmpty()) return leave(name, token)
        val known = prefsStore.pushAddresses.first()[name]?.takeIf { it.key == key }
        if (known == null || name !in asked) {
            if (!useOwnDistributor()) return
            asked += name
            // Answered with onNewEndpoint: the same address as before unless Google changed it.
            UnifiedPush.register(context, name, vapid = key)
        }
        if (known != null) handOver(session, token, known, renewal = false)
    }

    /** Agreed to, and notifications are on: what the person can change at any time. */
    private suspend fun allowed(name: String): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() && Consents.coversPush(prefsStore.backgroundAnswers.first(), name)

    /** The server looks into WebUntis with the session; the Digitales Register the app looks at itself. */
    private fun forServer(session: UserSession): Boolean = session.hasUntis && !session.isRegister && session.sessionId.isNotBlank()

    /** The server's public key; empty when it can't push to this app, null when it can't be asked now. */
    private suspend fun key(): String? = serverKey ?: quietly("key") { backendClient.webPushKey() }?.also { if (it.isNotEmpty()) serverKey = it }

    /** The server only takes addresses of the browsers' push services, so never another app's. False without Google Play services. */
    private fun useOwnDistributor(): Boolean {
        val own = context.packageName
        if (own !in UnifiedPush.getDistributors(context)) return false
        if (UnifiedPush.getSavedDistributor(context) != own) UnifiedPush.saveDistributor(context, own)
        return true
    }

    private suspend fun handOver(session: UserSession, token: String, address: PushAddress, renewal: Boolean): Boolean {
        val name = id(session.username)
        val untis = forServer(session)
        val renews = untis && credentialStore.hasCredentialsSync(session.username) &&
            prefsStore.checkStates.first()[name]?.problem != CheckState.Problem.NeedsCode
        val lang = I18n.lang.value.code
        val what = listOf(address.url, address.p256dh, address.auth, if (untis) session.sessionId else "", renews, lang).hashCode()
        if (sent[name] == what) return true
        quietly("registration") {
            backendClient.registerPush(
                address, sessionId = session.sessionId.takeIf { untis }, bearer = session.bearerToken.takeIf { untis }, renews = renews, renewal = renewal, lang = lang, token = token,
            )
        } ?: return false
        sent[name] = what
        prefsStore.setPushAddress(name, address.copy(handedOver = System.currentTimeMillis()))
        return true
    }

    // ── While the app is closed ──────────────────────────────────────────────

    /** The server asked for it (PushNews.Renew): this session is its own from now on. */
    suspend fun renewed(session: UserSession, token: String): Boolean = lock.withLock {
        val name = id(session.username)
        val address = prefsStore.pushAddresses.first()[name] ?: return false
        allowed(name) && handOver(session, token, address, renewal = true)
    }

    /**
     * In case the server asked for a new session and nobody heard: a look in the background
     * (AccountChecks) leaves it its own now and then, instead of signing out. True: it did.
     */
    suspend fun leaveSession(session: UserSession, now: Long, token: suspend () -> String?): Boolean {
        val address = prefsStore.pushAddresses.first()[id(session.username)] ?: return false
        val fresh = address.handedOver != null && now - address.handedOver in 0 until SESSION_MS
        return !fresh && forServer(session) && renewed(session, token() ?: return false)
    }

    /** What the server tells of, so the phone itself needs to look only rarely. */
    suspend fun tellsOf(username: String, isRegister: Boolean): Set<CheckPart> = when {
        prefsStore.pushAddresses.first()[id(username)]?.handedOver == null || !allowed(id(username)) -> emptySet()
        isRegister -> BACKEND_PARTS
        else -> BACKEND_PARTS + setOf(CheckPart.Messages, CheckPart.Grades, CheckPart.Classreg)
    }

    // ── From the push service (PokyhPushService) ─────────────────────────────

    fun arrived(endpoint: PushEndpoint, name: String) {
        val keys = endpoint.pubKeySet ?: return
        scope.launch {
            lock.withLock {
                val before = prefsStore.pushAddresses.first()[name]
                val key = serverKey ?: before?.key ?: return@launch
                val same = before?.takeIf { it.url == endpoint.url && it.p256dh == keys.pubKey && it.auth == keys.auth && it.key == key }
                val address = same ?: PushAddress(endpoint.url, keys.pubKey, keys.auth, key).also { prefsStore.setPushAddress(name, it) }
                val session = open?.takeIf { id(it.username) == name } ?: return@launch
                if (allowed(name)) handOver(session, session.apiToken ?: return@launch, address, renewal = false)
            }
        }
    }

    /** Google took the address back; asked for again with the next start. */
    fun gone(name: String) {
        scope.launch {
            lock.withLock {
                asked -= name
                sent -= name
                prefsStore.setPushAddress(name, null)
            }
        }
    }

    // ── Signing out ──────────────────────────────────────────────────────────

    /** Signed out, removed or no longer agreed to. [token]: to tell the server; without one it finds out with its next push. */
    fun signedOut(username: String, token: String? = null) {
        scope.launch { lock.withLock { leave(id(username), token) } }
    }

    private suspend fun leave(name: String, token: String?) {
        val address = prefsStore.pushAddresses.first()[name]
        if (address == null && name !in asked) return
        asked -= name
        sent -= name
        prefsStore.setPushAddress(name, null)
        // The address is dead from here on, whether or not the server hears of it.
        runCatching { UnifiedPush.unregister(context, name) }.onFailure { Log.w(TAG, "Push not signed off", it) }
        if (address != null && token != null) quietly("sign-off") { backendClient.unregisterPush(address.url, token) }
    }

    private fun id(username: String) = username.lowercase()

    private suspend fun <T : Any> quietly(what: String, work: suspend () -> T?): T? = try {
        work()
    } catch (e: CancellationException) {
        throw e
    } catch (e: AppError) {
        // Tried again with the next start or return to the app; until then the app looks by itself.
        Log.w(TAG, "Push $what failed: ${e.httpCode ?: "no answer"}")
        null
    } catch (e: Exception) {
        Log.w(TAG, "Push $what failed", e)
        null
    }

    private companion object {
        const val TAG = "POKYH"

        /** What the server knows without WebUntis. */
        val BACKEND_PARTS = setOf(CheckPart.Todos, CheckPart.Reminders, CheckPart.Social, CheckPart.News)

        /** How old the session the server has may get before a look in the background replaces it. */
        const val SESSION_MS = 12L * 60 * 60 * 1000
    }
}
