package dev.plattnericus.pokyh.core.checks

import android.content.Context
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.plattnericus.pokyh.core.consent.Consents
import dev.plattnericus.pokyh.core.notifications.PokyhNotifications
import dev.plattnericus.pokyh.core.push.PushRegistrar
import dev.plattnericus.pokyh.core.util.SchoolDates
import dev.plattnericus.pokyh.core.widgets.WidgetDataBridge
import dev.plattnericus.pokyh.data.backend.BackendClient
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.MessageFolder
import dev.plattnericus.pokyh.data.model.SavedAccount
import dev.plattnericus.pokyh.data.model.School
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.data.register.RegisterClient
import dev.plattnericus.pokyh.data.storage.PreferencesStore
import dev.plattnericus.pokyh.data.storage.SecureCredentialStore
import dev.plattnericus.pokyh.data.untis.AppKey
import dev.plattnericus.pokyh.data.untis.TwoFactorRequiredException
import dev.plattnericus.pokyh.data.untis.UntisClient
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.toKotlinLocalDate

/**
 * Looks for news while the app is closed, in the accounts that agreed to it (Consents): one sign-in
 * with the saved password, what is due read side by side, signed out again. It only reads:
 * nothing is sent, marked as read or changed, at WebUntis or anywhere else, and nothing but what
 * was seen is kept. The open account's session is never touched.
 *
 * A password that is refused is tried once, not every quarter of an hour: WebUntis locks accounts
 * after a few wrong ones. The person is told, and the next sign-in by hand goes on with the checks.
 */
@Singleton
class AccountChecks @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefsStore: PreferencesStore,
    private val credentialStore: SecureCredentialStore,
    private val untisClient: UntisClient,
    private val backendClient: BackendClient,
    private val notifications: PokyhNotifications,
    private val widgets: WidgetDataBridge,
    private val pushes: PushRegistrar,
) {
    private val running = Mutex()

    /** One run over all accounts; one asked for meanwhile has nothing left to do. */
    suspend fun run(now: Instant = Instant.now()) {
        if (!allowed(now) || !running.tryLock()) return
        try {
            val answers = prefsStore.backgroundAnswers.first()
            val states = prefsStore.checkStates.first()
            // Whoever waited longest first, so a run that is cut short never skips the same account twice.
            prefsStore.accounts.first()
                .filter { Consents.covers(answers, it.username) }
                .sortedBy { states[it.username.lowercase()]?.lastLook ?: 0L }
                .forEach { look(it, states[it.username.lowercase()] ?: CheckState(), now) }
        } finally {
            running.unlock()
        }
    }

    /** Not when nobody would see it, at night, or on a battery the person is saving. */
    private fun allowed(now: Instant): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            context.getSystemService(PowerManager::class.java)?.isPowerSaveMode != true &&
            !CheckPlan.isNight(now)

    private suspend fun look(account: SavedAccount, state: CheckState, now: Instant) {
        if (state.isPaused(now.toEpochMilli())) return
        val name = account.username
        val school = account.school ?: School.Default
        val choices = prefsStore.notifyChoices.first()[name.lowercase()].orEmpty()
        // A widget or the running lesson's notice needs the lessons, whether or not cancelled ones ring.
        val wanted = CheckPart.behind { choices[it.wire] ?: it.onAtFirst } + if (widgets.needsLessons(name)) setOf(CheckPart.Lessons) else emptySet()
        val due = CheckPlan.due(
            wanted, state.answered, now, atLeastMinutes = if (school.isRegister) CheckPlan.REGISTER_MINUTES else 0,
            pushed = pushes.tellsOf(name, school.isRegister),
        )
        if (due.isEmpty()) return
        val password = credentialStore.getCredentials(name)?.second ?: return

        val session = signIn(name, password, school, now) ?: return
        var left = false
        try {
            val answers = read(session, name, password, due)
            prefsStore.updateCheckState(name) { it.after(CheckState.Outcome.Looked, answers.answered, now.toEpochMilli()) }
            left = pushes.leaveSession(session, now.toEpochMilli()) { backendToken(session, name, password) }
        } catch (_: RegisterClient.Revoked) {
            signedOutElsewhere(name)
        } finally {
            // One session less left open at the school's server, unless POKYH's server has it now.
            if (!left) runCatching { untisClient.signOut(session) }
        }
    }

    private suspend fun signIn(name: String, password: String, school: School, now: Instant): UserSession? = try {
        untisClient.login(name, password, school = school)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        failed(name, e, now)
        null
    }

    // ── Woken by the server's push (core/push/PushInbox.kt) ──────────────────

    /**
     * There is something new of this kind: looked at in the few seconds the push keeps the phone
     * awake and online. False when that didn't work out, so nothing was said about it yet.
     */
    suspend fun lookNow(username: String, part: CheckPart): Boolean = awake(username) { session, name, password ->
        val answers = read(session, name, password, setOf(part))
        prefsStore.updateCheckState(name) { it.after(CheckState.Outcome.Looked, answers.answered, System.currentTimeMillis()) }
        // Once more what the periodic look does: the server gets a session of its own now and then.
        Woken(done = part in answers.read, keep = pushes.leaveSession(session, System.currentTimeMillis()) { backendToken(session, name, password) })
    }

    /** WebUntis has ended the session the server looked with: it gets a new one, made with the password only this phone has. */
    suspend fun renewSession(username: String): Boolean = awake(username) { session, name, password ->
        val done = backendToken(session, name, password)?.let { pushes.renewed(session, it) } == true
        Woken(done, keep = done)
    }

    private class Woken(val done: Boolean, val keep: Boolean)

    private suspend fun awake(username: String, work: suspend (UserSession, name: String, password: String) -> Woken): Boolean {
        val account = prefsStore.accounts.first().firstOrNull { it.username.equals(username, ignoreCase = true) } ?: return false
        val name = account.username
        if (!Consents.coversPush(prefsStore.backgroundAnswers.first(), name)) return false
        if (prefsStore.checkStates.first()[name.lowercase()]?.isPaused(System.currentTimeMillis()) == true) return false
        val password = credentialStore.getCredentials(name)?.second ?: return false
        var session: UserSession? = null
        var woken: Woken? = null
        try {
            withTimeoutOrNull(AWAKE_MS) {
                running.withLock {
                    val s = signIn(name, password, account.school ?: School.Default, Instant.now()) ?: return@withLock
                    session = s
                    woken = work(s, name, password)
                }
            }
        } catch (_: RegisterClient.Revoked) {
            signedOutElsewhere(name)
            // Signed out elsewhere: nothing more is said on this phone.
            return true
        } finally {
            session?.takeIf { woken?.keep != true }?.let { s -> withContext(NonCancellable) { withTimeoutOrNull(SIGN_OUT_MS) { runCatching { untisClient.signOut(s) } } } }
        }
        return woken?.done == true
    }

    private suspend fun failed(name: String, e: Exception, now: Instant) {
        if (e is RegisterClient.Revoked) return signedOutElsewhere(name)
        val outcome = outcomeOf(e)
        prefsStore.updateCheckState(name) { it.after(outcome, emptySet(), now.toEpochMilli()) }
        if (outcome == CheckState.Outcome.Refused) notifications.postChecksStopped(name)
    }

    /** Signed out on another device: the saved password goes, as when the open app finds out itself. */
    private suspend fun signedOutElsewhere(name: String) {
        credentialStore.deleteCredentials(name)
        prefsStore.withdrawBackground(name)
        prefsStore.updateCheckState(name) { it.copy(problem = CheckState.Problem.Refused) }
        notifications.forget(name)
    }

    /** [answered]: need not be asked again for a while, also because the school turned it down; [read]: really looked at. */
    private class Answers(val answered: Set<CheckPart>, val read: Set<CheckPart>)

    /** Each part on its own: one that fails is asked again next time, the others count. */
    private suspend fun read(session: UserSession, name: String, password: String, due: Set<CheckPart>): Answers = coroutineScope {
        val done = ConcurrentHashMap.newKeySet<CheckPart>()
        val person = session.studentId
        suspend fun part(which: CheckPart, applies: Boolean = true, work: suspend () -> Unit): CheckPart? {
            if (which !in due) return null
            if (!applies) return which
            return try {
                work()
                done += which
                which
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Turned down for a reason (a right the school switched off): at its own pace, not on every run.
                which.takeIf { outcomeOf(e) != CheckState.Outcome.Offline }
            }
        }

        val token = if (due.any { it.needsBackend }) backendToken(session, name, password) else null
        val classId = if (token != null && CheckPart.Reminders in due) runCatching { session.classId ?: backendClient.me(token).classId }.getOrNull() else null
        val todoOwner = session.username

        listOf(
            async { part(CheckPart.Messages, session.hasUntis) { untisClient.messages(session, MessageFolder.Inbox).let { notifications.checkInbox(it, name, discreet = true); widgets.publishMessages(it, name) } } },
            async { part(CheckPart.Lessons, session.hasUntis) { lessons(session).let { notifications.checkTimetable(it, name); widgets.publishTimetable(it, name) } } },
            async { part(CheckPart.Grades, session.isStudent) { untisClient.grades(session, person, null).let { notifications.checkGrades(it, name); widgets.publishGrades(it, name) } } },
            async { part(CheckPart.Classreg, session.hasUntis && !session.isRegister) { notifications.checkClassreg(untisClient.classregEvents(session, person), name) } },
            async { token?.let { t -> part(CheckPart.Todos) { backendClient.todos(todoOwner, t).let { notifications.scheduleTodos(it, name); widgets.publishTodos(it, name) } } } },
            async { token?.let { t -> part(CheckPart.Reminders, classId != null && !session.isParent) { notifications.scheduleReminders(backendClient.reminders(classId.orEmpty(), t), name) } } },
            async { token?.let { t -> part(CheckPart.Social) { notifications.checkSocial(backendClient.social(t), name, discreet = true) } } },
            async { token?.let { t -> part(CheckPart.News) { notifications.checkNews(backendClient.activePopups(t), prefsStore.popupsSeen.first().keys, name) } } },
        ).awaitAll().filterNotNull().toSet().let { Answers(it, done) }
    }

    /** This week's lessons and next week's, so one cancelled for Monday is known on Friday. */
    private suspend fun lessons(session: UserSession) =
        listOf(LocalDate.now(), LocalDate.now().plusWeeks(1)).flatMap { untisClient.timetable(session, session.studentId, SchoolDates.mondayIso(it.toKotlinLocalDate())) }

    /** The backend's session, made with the WebUntis one while that is open; null when there is none to be had now. */
    private suspend fun backendToken(session: UserSession, name: String, password: String): String? {
        session.apiToken?.let { return it }
        if (!session.isStudent && !session.isParent) return null
        val answer = backendClient.loginWithUntis(
            session.username, session.sessionId, role = if (session.isParent) "parent" else "student", renewal = true,
            school = session.school, method = if (AppKey.isKey(password)) "office" else null,
        )
        return when (answer) {
            is BackendClient.UntisLoginResult.Ok -> answer.token
            is BackendClient.UntisLoginResult.Revoked -> throw RegisterClient.Revoked(answer.message)
            else -> null
        }
    }

    companion object {
        /** A push keeps a sleeping phone online for about ten seconds. */
        private const val AWAKE_MS = 8_500L
        private const val SIGN_OUT_MS = 1_500L

        internal fun outcomeOf(e: Throwable): CheckState.Outcome = when {
            e is TwoFactorRequiredException -> CheckState.Outcome.NeedsCode
            e is IOException || (e is AppError && e.isNetwork) -> CheckState.Outcome.Offline
            e is AppError && e.refusal != null -> CheckState.Outcome.Refused
            else -> CheckState.Outcome.Unavailable
        }
    }
}
