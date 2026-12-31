package dev.plattnericus.pokyh.state

import kotlinx.coroutines.flow.update
import dev.plattnericus.pokyh.core.util.SchoolDay
import dev.plattnericus.pokyh.data.untis.SessionRenewal
import dev.plattnericus.pokyh.core.calm.Calm
import dev.plattnericus.pokyh.core.calm.Work
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.Flow
import android.os.SystemClock
import dev.plattnericus.pokyh.core.consent.ConsentPurpose
import dev.plattnericus.pokyh.core.consent.ConsentQuestion
import dev.plattnericus.pokyh.core.consent.Consents
import dev.plattnericus.pokyh.core.art.ArtStyle
import dev.plattnericus.pokyh.core.checks.CheckState
import dev.plattnericus.pokyh.core.notifications.PokyhNotifications
import dev.plattnericus.pokyh.core.push.PushRegistrar
import dev.plattnericus.pokyh.core.widgets.WidgetDataBridge
import dev.plattnericus.pokyh.data.backend.BackendClient
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.BackendStatus
import dev.plattnericus.pokyh.data.model.MessageFolder
import dev.plattnericus.pokyh.data.model.SavedAccount
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.status.PokyhService
import dev.plattnericus.pokyh.core.status.NetworkMonitor
import dev.plattnericus.pokyh.core.status.ServiceHealth
import dev.plattnericus.pokyh.core.status.ServiceState
import dev.plattnericus.pokyh.core.status.ServiceWatch
import dev.plattnericus.pokyh.core.status.unreachable
import dev.plattnericus.pokyh.data.storage.DiskCache
import dev.plattnericus.pokyh.data.storage.PreferencesStore
import dev.plattnericus.pokyh.data.storage.SecureCredentialStore
import dev.plattnericus.pokyh.data.untis.UntisClient
import dev.plattnericus.pokyh.core.util.SchoolDates
import dev.plattnericus.pokyh.ui.navigation.AppTab
import dev.plattnericus.pokyh.ui.theme.PokyhThemeMode
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import dev.plattnericus.pokyh.data.model.School

/**
 * Central app state (Store.swift `AppState`): auth phase, multi-account, the offline-restore
 * race, auto-lock. A plain Hilt singleton — deliberately **not** a ViewModel — so every screen's
 * `@HiltViewModel` can inject this exact same instance; `AppState` outlives any one screen or
 * back-stack entry, same as `@StateObject private var app = AppState()` living above the whole
 * `WindowGroup` on iOS.
 *
 * Store split across the two real data-layer stores (not one do-everything credential store):
 *  - [SecureCredentialStore]: ONLY the encrypted username/password blob (Keystore AES-GCM).
 *  - [PreferencesStore]: the account LIST (`accounts`), `defaultAccount`, `lastActive`, `themeMode`
 *    — plain DataStore-backed bookkeeping, no secrets.
 */
@Singleton
class AppState @Inject constructor(
    private val untisClient: UntisClient,
    private val backendClient: BackendClient,
    private val registerClient: dev.plattnericus.pokyh.data.register.RegisterClient,
    private val credentialStore: SecureCredentialStore,
    private val prefsStore: PreferencesStore,
    private val diskCache: DiskCache,
    private val notifications: PokyhNotifications,
    private val widgetDataBridge: WidgetDataBridge,
    private val serviceHealth: ServiceHealth,
    private val networkMonitor: NetworkMonitor,
    private val serviceWatch: ServiceWatch,
    private val chatKeys: dev.plattnericus.pokyh.data.storage.ChatKeyStore,
    private val artStyles: ArtStyles,
    private val pushes: PushRegistrar,
    @param:dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
) {
    /** `AppState.Phase` (Store.swift) — which top-level screen currently owns the UI. */
    sealed interface Phase {
        data object Login : Phase
        data object Lock : Phase
        data object Authed : Phase
    }

    // ── Coroutine scopes ──────────────────────────────────────────────────────
    /** Drives ordinary state-mutating work. Lives as long as the process (this is a singleton). */
    // Both with [CrashLog.background]: an error nobody catches in work launched here (the sync
    // after signing in, alarms, widgets) is logged instead of ending the app. Honor phones crashed
    // right after signing in, where the emulator never did.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + dev.plattnericus.pokyh.core.diagnostics.CrashLog.background)

    /** Hosts logins that must keep running after an offline-timeout race gives up waiting on
     * them — NEVER cancelled by [withTimeoutOrNull] losing the race (Store.swift `race(_:timeout:)`
     * "der Login-Task läuft bei Timeout weiter"). */
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + dev.plattnericus.pokyh.core.diagnostics.CrashLog.background)

    // ── Published state ──────────────────────────────────────────────────────

    /** Resolved once accounts have loaded from disk — see [isReady]. Login until proven otherwise. */
    private val _phase = MutableStateFlow<Phase>(Phase.Login)
    val phase: StateFlow<Phase> = _phase.asStateFlow()

    private val _session = MutableStateFlow<UserSession?>(null)
    val session: StateFlow<UserSession?> = _session.asStateFlow()

    /** The privacy notice waiting to be confirmed (see [checkPrivacyNotice]). */
    private val _privacyNotice = MutableStateFlow<PrivacyNoticePrompt?>(null)
    val privacyNotice: StateFlow<PrivacyNoticePrompt?> = _privacyNotice.asStateFlow()

    private val _accounts = MutableStateFlow<List<SavedAccount>>(emptyList())
    val accounts: StateFlow<List<SavedAccount>> = _accounts.asStateFlow()

    /**
     * Unread inbox count, for the badge on the Messages action in every tab-root header.
     *
     * Populated by [syncNotifications] (which already fetches the inbox to decide what to notify
     * about, so this costs nothing extra) and decremented locally by [messageWasRead] when the
     * user opens one — otherwise the badge would sit there stale until the next sync.
     */
    private val _unreadMessages = MutableStateFlow(0)
    val unreadMessages: StateFlow<Int> = _unreadMessages.asStateFlow()

    /** Whose inbox [unreadMessages] was counted in. */
    @Volatile private var unreadOf: String? = null

    /** The inbox of [username] as Home shows it: the badge comes with the page, not only after the next look at the server. */
    fun inboxRead(username: String, messages: List<dev.plattnericus.pokyh.data.model.MessagePreview>) {
        if (_session.value?.username != username) return
        unreadOf = username
        _unreadMessages.value = messages.count { !it.isRead }
    }

    /** Called when messages are opened or marked read, so the badge drops immediately. */
    fun messageWasRead(count: Int = 1, ids: Collection<Int> = emptyList()) {
        _unreadMessages.value = (_unreadMessages.value - count).coerceAtLeast(0)
        if (ids.isNotEmpty()) _readMessages.tryEmit(ids.toSet())
    }

    private val _readMessages = kotlinx.coroutines.flow.MutableSharedFlow<Set<Int>>(extraBufferCapacity = 8)

    /** Whether the account's school has a menu (null until known): without one, no Mensa tab. */
    val mensaAvailable: StateFlow<Boolean?> get() = backendClient.mensaAvailable

    /** Messages just read in the app, so the bell's inbox follows without reading it again. */
    val readMessages: kotlinx.coroutines.flow.SharedFlow<Set<Int>> = _readMessages

    /** Usernames with a stored password — sync snapshot for UI badges ("Passwort nötig"),
     * refreshed whenever [accounts] changes or a credential is saved/deleted. */
    private val _accountsWithPassword = MutableStateFlow<Set<String>>(emptySet())

    /** Which accounts have their password stored here: biometrics open them, and the background can check them. */
    val accountsWithPassword: StateFlow<Set<String>> = _accountsWithPassword.asStateFlow()

    private val _defaultUsername = MutableStateFlow<String?>(null)

    /** The account that opens by itself, when one was chosen. */
    val defaultUsername: StateFlow<String?> = _defaultUsername.asStateFlow()
    private val _recentUsernames = MutableStateFlow<List<String>>(emptyList())

    /** The accounts as they were open last, the newest first. */
    val recentUsernames: StateFlow<List<String>> = _recentUsernames.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /** Offline mode active (cached data shown, real login didn't make it in time). */
    private val _isOffline = MutableStateFlow(false)
    val isOffline: StateFlow<Boolean> = _isOffline.asStateFlow()

    /** Why the sign-in behind the stored copy did not work, where it is neither the connection nor WebUntis being away. */
    private val _offlineReason = MutableStateFlow<String?>(null)
    val offlineReason: StateFlow<String?> = _offlineReason.asStateFlow()

    /**
     * The app is open with what this phone keeps while the sign-in runs behind it. Nothing is wrong
     * yet: whoever needs the servers waits for it ([awaitSignedIn]) instead of saying so.
     */
    private val _catchingUp = MutableStateFlow(false)
    val catchingUp: StateFlow<Boolean> = _catchingUp.asStateFlow()

    /** What is on screen is what this phone keeps: the sign-in is on its way, or there is no connection. */
    val onStoredCopy: Boolean get() = _isOffline.value || _catchingUp.value

    /**
     * Which servers are answering, for the app-wide status strip.
     *
     * Re-exposed from [ServiceHealth] here because the shell already takes an `AppState` and
     * nothing else about it is a ViewModel — threading a second singleton through the composable
     * tree to say one thing would be ceremony.
     */
    val serviceStates: StateFlow<Map<PokyhService, ServiceState>> get() = serviceHealth.states

    /** Whether the phone itself has a usable network — see [NetworkMonitor]. */
    val deviceOnline: StateFlow<Boolean> get() = networkMonitor.online

    private val _statusText = MutableStateFlow("")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)

    /**
     * Schools whose sign-in failed because of WebUntis. The popup host (ui/popups) lets the
     * backend find out what is wrong there and says it.
     */
    private val _outages = kotlinx.coroutines.flow.MutableSharedFlow<dev.plattnericus.pokyh.data.model.School>(
        extraBufferCapacity = 1,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    val outages: kotlinx.coroutines.flow.SharedFlow<dev.plattnericus.pokyh.data.model.School> = _outages
    val error: StateFlow<String?> = _error.asStateFlow()

    /** LoginView.swift `.onAppear { app.error = nil }` — called when [dev.plattnericus.pokyh.ui.
     * login.LoginScreen] (re)appears, so a stale error from a previous failed attempt doesn't
     * flash on a freshly (re)opened "Konto hinzufügen" sheet. */
    fun clearError() {
        _error.value = null
    }

    /**
     * A sign-in waiting for the code of the authenticator app (two-factor sign-in): the password
     * was right, WebUntis wants the code too. Kept **in memory only** while the code dialog
     * ([dev.plattnericus.pokyh.ui.TwoFactorDialog]) is open; a stored-password sign-in (unlock,
     * relaunch) ends up here as well, since such an account cannot sign itself in.
     */
    data class TwoFactorRequest(val username: String, val password: String, val save: Boolean, val wrongCode: Boolean)

    private val _twoFactor = MutableStateFlow<TwoFactorRequest?>(null)
    val twoFactor: StateFlow<TwoFactorRequest?> = _twoFactor.asStateFlow()

    /** The code from the dialog: signs in again with it. */
    fun submitTwoFactorCode(code: String) {
        val request = _twoFactor.value ?: return
        val digits = code.filter { it.isDigit() }
        if (digits.length != 6) return
        _twoFactor.value = null
        codeUsedBy = request.username
        scope.launch { performLogin(request.username, request.password, request.save, allowOffline = false, fresh = true, token = digits) }
    }

    fun cancelTwoFactor() {
        _twoFactor.value = null
        _busy.value = false
        _statusText.value = ""
    }

    /** True when [e] was WebUntis asking for the code; the dialog then opens instead of an error. */
    private fun askForCode(e: Throwable, username: String, password: String, save: Boolean): Boolean {
        if (e !is dev.plattnericus.pokyh.data.untis.TwoFactorRequiredException) return false
        _twoFactor.value = TwoFactorRequest(username, password, save, e.wrongCode)
        return true
    }

    private val _selectedTab = MutableStateFlow(AppTab.Home)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _backendStatus = MutableStateFlow<BackendStatus>(BackendStatus.Unknown)
    val backendStatus: StateFlow<BackendStatus> = _backendStatus.asStateFlow()

    /** Bumped whenever the Timetable tab is (re-)selected → the screen jumps back to "today". */
    private val _timetableHomeSignal = MutableStateFlow(0)
    val timetableHomeSignal: StateFlow<Int> = _timetableHomeSignal.asStateFlow()

    private val _themeMode = MutableStateFlow(PokyhThemeMode.System)
    val themeMode: StateFlow<PokyhThemeMode> = _themeMode.asStateFlow()

    /** The style the drawings come in ([ArtStyles]). */
    val art: StateFlow<ArtStyles.Known> = artStyles.known

    /** Add-account / re-enter-password sheet, mirroring iOS's `showAddAccount`/`prefillUsername`. */
    private val _showAddAccount = MutableStateFlow(false)
    val showAddAccount: StateFlow<Boolean> = _showAddAccount.asStateFlow()

    private val _prefillUsername = MutableStateFlow<String?>(null)
    val prefillUsername: StateFlow<String?> = _prefillUsername.asStateFlow()

    /** Why a saved account has to type its password again; the sheet says it. */
    enum class PromptReason { Missing, WrongPassword, WrongKey, SignedOutElsewhere }

    data class PasswordPrompt(val username: String, val reason: PromptReason)

    private val _passwordPrompt = MutableStateFlow<PasswordPrompt?>(null)
    val passwordPrompt: StateFlow<PasswordPrompt?> = _passwordPrompt.asStateFlow()

    /** Opens the sheet that asks a saved account for its password. */
    private fun askForPassword(username: String, reason: PromptReason) {
        _passwordPrompt.value = PasswordPrompt(username, reason)
        _prefillUsername.value = username
        _error.value = null
        _showAddAccount.value = true
    }

    /** A saved account signed into by typing its password, without biometrics. */
    fun enterPassword(username: String) {
        if (!_busy.value) askForPassword(username, PromptReason.Missing)
    }

    /** What a refused stored password means for the sheet; null for any other failure. */
    private fun promptReason(e: Throwable, password: String): PromptReason? = when ((e as? AppError)?.refusal) {
        AppError.Refusal.WrongCredentials ->
            if (dev.plattnericus.pokyh.data.untis.AppKey.isKey(password)) PromptReason.WrongKey else PromptReason.WrongPassword
        AppError.Refusal.SignedOutElsewhere -> PromptReason.SignedOutElsewhere
        null -> null
    }

    /**
     * The stored password does not sign in anymore: it goes, since trying it again would only
     * count towards WebUntis' lock-out, and the sheet asks for the current one. The account and
     * its offline copies stay. False for any other failure.
     */
    private fun storedPasswordRefused(e: Throwable, username: String, password: String): Boolean {
        val reason = promptReason(e, password) ?: return false
        logout(username)
        askForPassword(username, reason)
        return true
    }

    /** Flips true once accounts + theme have loaded — MainActivity keeps the splash screen up
     * until then so the very first frame never flashes the wrong phase/light-dark scheme. */
    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    /** One-shot signal for MainActivity to launch the POST_NOTIFICATIONS system prompt, back to false once it has. */
    private val _requestNotifPermission = MutableStateFlow(false)
    val requestNotifPermission: StateFlow<Boolean> = _requestNotifPermission.asStateFlow()

    fun notifPermissionRequested() {
        _requestNotifPermission.value = false
    }

    /** Android's question is still to come: shown on the home screen once nothing else is being asked (ui/PokyhApp.kt). */
    private val _notifPermissionDue = MutableStateFlow(false)
    val notifPermissionDue: StateFlow<Boolean> = _notifPermissionDue.asStateFlow()

    fun askForNotifPermission() {
        _notifPermissionDue.value = false
        _requestNotifPermission.value = true
        scope.launch { prefsStore.setNotifAsked(true) }
    }

    /** A page is on the screen, just opened or come back to: its notifications have done their work. */
    fun pageOpened(page: String) {
        val name = _session.value?.username ?: return
        scope.launch(Work.reading) { notifications.pageOpened(page, name) }
    }

    /** Allowed just now: the server's push can start. */
    fun notificationsAllowed() = pushes.follow(_session.value)

    init {
        // A request whose token ran out gets a fresh one and tries again (renewBackendToken).
        backendClient.tokenRenewal = { expired -> renewBackendToken(expired) }
        // A page that opened before the sign-in was through reads as soon as it is.
        untisClient.signedIn = { asked -> awaitSignedIn(asked.username) }
        untisClient.renewal = SessionRenewal(SystemClock::elapsedRealtime, ::signInAgain)
        registerClient.signedIn = { asked -> awaitSignedIn(asked.username) }
        // The menu follows the account's school.
        scope.launch {
            _session.collect { s -> backendClient.setMenuAccount(s?.apiToken, s?.schoolRef?.let { "${it.server}/${it.loginName}" }.orEmpty()) }
        }
        // The notification channels carry the app's language in the system settings.
        scope.launch {
            I18n.lang.collect {
                runCatching { notifications.ensureChannels() }
                runCatching { widgetDataBridge.redrawAll() }
            }
        }
        // The Mensa's widgets show what the app shows: the menu and the stars whenever either was read, from
        // this phone too while the server is away.
        scope.launch {
            combine(_session, backendClient.menu, backendClient.ratingUpdates) { s, menu, _ -> s?.username to menu }.collectLatest { (owner, menu) ->
                if (owner == null || menu == null) return@collectLatest
                // The stars come one by one.
                delay(800)
                runCatching { widgetDataBridge.publishMenu(menu, backendClient.storedRatings(menu.map { it.id }), owner) }.onFailure { syncFailed("Mensa widget", it) }
            }
        }
        // The server's push follows the open account, its session and what it agreed to.
        scope.launch {
            combine(_session, prefsStore.backgroundAnswers.distinctUntilChanged()) { s, _ -> s }.collect { pushes.follow(it) }
        }
        scope.launch { prefsStore.defaultAccount.collect { _defaultUsername.value = it } }
        scope.launch { prefsStore.recentAccounts.collect { _recentUsernames.value = it } }
        scope.launch {
            prefsStore.accounts.collect { list ->
                _accounts.value = list
                _accountsWithPassword.value = list.map { it.username }
                    .filter { credentialStore.hasCredentialsSync(it) }
                    .toSet()
            }
        }
        scope.launch {
            // Wait for the first real snapshot before deciding Login vs. Lock, so a returning
            // user with saved accounts never flashes the Login screen first.
            val first = prefsStore.accounts.first()
            // Read once: from here on this is where it changes, and what comes back from the disk late
            // would only undo a quick second change.
            _themeMode.value = prefsStore.themeMode.first()
            // The lock screen shows these first: known before it is there, so nothing changes places.
            _defaultUsername.value = prefsStore.defaultAccount.first()
            _recentUsernames.value = prefsStore.recentAccounts.first()
            // Known before the first drawing: the lock screen's mascot comes in the right style.
            runCatching { artStyles.load(prefsStore.lastActive.first()) }
            _phase.value = if (first.isEmpty()) Phase.Login else Phase.Lock
            _isReady.value = true
            _accounts.value = first
            learnRoles(first)
        }
        scope.launch { artStyles.hearDefault() }
        scope.launch {
            _session.map { it?.username }.distinctUntilChanged().collect { if (it != null) artStyles.showFor(it) }
        }
        // Signed in with a POKYH token: the account's own style of the drawings.
        scope.launch {
            _session.map { s -> s?.username?.takeIf { s.apiToken != null } }.distinctUntilChanged().collect { if (it != null) syncArtStyle() }
        }
        // Back online while signed in on the stored session → sign in for real in the background,
        // so the POKYH token (and with it the outbox) comes back without the user doing anything.
        scope.launch {
            var wasOnline = networkMonitor.online.value
            networkMonitor.online.collect { online ->
                // Requests that failed while the phone had no network say nothing about the
                // servers. Without this the banner kept claiming "WebUntis antwortet nicht" after
                // the connection came back, until some screen happened to load again.
                if (online && !wasOnline) serviceHealth.forgetOutages()
                wasOnline = online
                if (online) {
                    retryOfflineLogin()
                    refreshArtStyle()
                }
            }
        }
    }

    // ── A server comes back ─────────────────────────────────────────────────────

    private val _serverBack = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** A server that gave no answer does again, or the POKYH account is there at last: what a page could not read is read now. */
    val serverBack: SharedFlow<Unit> = _serverBack.asSharedFlow()

    init {
        // What says how something went stays silent while nobody is signed in on screen.
        scope.launch {
            combine(_phase, _isOffline) { phase, offline -> (phase != Phase.Authed) to offline }
                .distinctUntilChanged()
                .collect { (locked, offline) -> Feedback.follow(locked, offline) }
        }
        scope.launch { serviceWatch.run() }
        scope.launch {
            serviceWatch.back.collect {
                when {
                    _session.value == null -> Unit
                    // The sign-in first; it has its own signal ([connected]).
                    onStoredCopy -> retryOfflineLogin()
                    !joinBackend() -> _serverBack.tryEmit(Unit)
                }
            }
        }
        // Signed in without the POKYH server: asked again until the account is there.
        scope.launch {
            combine(_session, _backendStatus, _isOffline, _catchingUp) { s, status, offline, catching -> !offline && !catching && lacksBackend(s, status) }
                .distinctUntilChanged()
                .collectLatest { lacks ->
                    var wait = RECONNECT_FIRST_MS
                    while (lacks) {
                        delay(wait)
                        wait = (wait * 2).coerceAtMost(JOIN_MAX_MS)
                        if (backgroundedAt == null && networkMonitor.usableNow()) joinBackend()
                    }
                }
        }
    }

    /** Signed in for real, but the POKYH server did not answer then, or did not say who the account is. */
    private fun lacksBackend(s: UserSession?, status: BackendStatus): Boolean =
        s != null && !s.isStored && (if (s.apiToken == null) status is BackendStatus.Failed else s.stableUid == null)

    private val joining = Mutex()

    /**
     * Gets the POKYH account of a session that has none ([lacksBackend]); true when it is there now. Before, to-dos,
     * reminders and comments stayed "not reachable" until the app was started again.
     */
    private suspend fun joinBackend(): Boolean = joining.withLock {
        val s = _session.value ?: return false
        failedRenewal = null
        if (deletingAccount || onStoredCopy || !lacksBackend(s, _backendStatus.value)) return false
        val tokens = if (s.apiToken != null) null else renewalLock.withLock { freshBackendTokens(s) } ?: return false
        val user = runCatching { backendClient.me(tokens?.first ?: s.apiToken.orEmpty()) }.getOrNull() ?: return false
        val now = _session.value?.takeIf { it.username == s.username } ?: return false
        _session.value = now.copy(
            apiToken = tokens?.first ?: now.apiToken, apiRefresh = tokens?.second ?: now.apiRefresh,
            stableUid = user.stableUid, classId = user.classId,
        )
        val classless = user.classId == null && (user.role ?: "student") == "student" && s.isStudent
        _backendStatus.value = if (classless) BackendStatus.NoClass(if (user.classCheckPending) "pending" else user.classNote) else BackendStatus.Ok
        _serverBack.tryEmit(Unit)
        onAuthenticated()
        true
    }

    /** Pulled down or "Erneut versuchen": what the sign-in lacks is fetched first, without waiting for its next try. */
    suspend fun reconnect() {
        if (onStoredCopy) {
            retryOfflineLogin()
            withTimeoutOrNull(RECONNECT_WAIT_MS) { reconnectJob?.join() }
        } else {
            joinBackend()
        }
    }

    // ── Login ─────────────────────────────────────────────────────────────────

    /**
     * New/manual login (LoginView "Anmelden").
     *
     * **Falls back to the cached session only for an account this device already knows, and only
     * when the typed password matches the stored one.** A brand-new account has nothing cached
     * and nothing to check a password against, so it waits for the real round-trip however long
     * that takes — but someone who types the right password for an account they are already
     * signed into should not be locked out of their own timetable because WebUntis is down. That
     * is the same trust the lock screen already places in the Keystore-encrypted store when it
     * restores a session behind a fingerprint; typing the password is, if anything, the stronger
     * proof of the two.
     */
    /** The school picked on the sign-in screen for the login under way (see [schoolFor]). */
    private var loginSchool: Pair<String, School>? = null

    /** The school [username] signs in at: the one just picked, the saved account's, or the default one. */
    private fun schoolFor(username: String): School =
        loginSchool?.takeIf { it.first.equals(username, ignoreCase = true) }?.second
            ?: _accounts.value.firstOrNull { it.username.equals(username, ignoreCase = true) }?.school
            ?: School.Default

    suspend fun login(username: String, password: String, save: Boolean = true, school: School? = null) {
        // Only this sign-in uses the school just picked; a failed one at the wrong school must not
        // carry it into later silent or fingerprint re-logins.
        loginSchool = school?.let { username to it }
        val stored = credentialStore.getCredentials(username)?.second
        // The verifier covers a signed-out account: its password is gone, the hash is not.
        val known = (stored != null && stored == password) || credentialStore.verifyOfflinePassword(username, password)
        performLogin(username, password, save, allowOffline = known, fresh = true)
    }

    /** Re-login for an already-saved account (Face-ID unlock, silent relaunch) — races
     * [OFFLINE_TIMEOUT_MS] against the real login when a usable cached snapshot exists. */
    private suspend fun loginSaved(username: String) {
        loginSchool = null
        val password = credentialStore.getCredentials(username)?.second
        if (password == null) {
            // No password stored (was signed out) → offer password re-entry.
            askForPassword(username, PromptReason.Missing)
            _busy.value = false
            _statusText.value = ""
            return
        }
        performLogin(username, password, save = false, allowOffline = true)
    }

    /** Call once the UI has already run [dev.plattnericus.pokyh.core.biometric.
     * BiometricAuthenticator] successfully — `AppState` has no Activity/Fragment context of its
     * own to host the biometric prompt, so that step happens at the UI layer, not here. Loads
     * the target account's session (racing the offline timeout like any saved-account login) and
     * unlocks into it. */
    suspend fun unlockWithBiometrics(username: String? = null) {
        _error.value = null
        // A default account that was removed since is none.
        val target = username
            ?: _defaultUsername.value?.takeIf { name -> _accounts.value.any { it.username == name } }
            ?: _accounts.value.firstOrNull()?.username
        if (target == null) {
            _phase.value = Phase.Login
            return
        }
        scope.launch { prefsStore.setLastActive(target) }
        loginSaved(target)
    }

    /**
     * [fresh]: the password was just typed in, not taken from the store (a first sign-in).
     * [token]: the authenticator app's code, for an account with two-factor sign-in.
     */
    private suspend fun performLogin(username: String, password: String, save: Boolean, allowOffline: Boolean = false, fresh: Boolean = false, token: String? = null) {
        // Started from the add-account/re-auth sheet? Then the sheet-dismiss sequencing in
        // [finalize] applies (Store.swift `viaSheet`).
        val viaSheet = _showAddAccount.value
        _busy.value = true
        _error.value = null
        _statusText.value = dev.plattnericus.pokyh.core.i18n.I18n.s.errors.connecting

        val snap: UserSession? = if (allowOffline) diskCache.read(sessionKey(username), UserSession.serializer())?.takeIf { it.studentId > 0 } else null
        // A fingerprint unlock right after returning to the app beats Android releasing the
        // network, and that login failed instantly into "Offline angemeldet" on working Wi-Fi.
        networkMonitor.awaitSettled()
        val startedAt = System.currentTimeMillis()
        val untisAnswered = java.util.concurrent.atomic.AtomicBoolean(false)
        // Only a password just typed in is the person signing in; the stored one is the app
        // renewing its own sign-in (refused by the backend for a device signed out elsewhere).
        val loginDeferred = backgroundScope.async { buildSession(username, password, untisAnswered, renewal = !fresh, token = token) }

        if (snap == null) {
            // No offline candidate → just wait for the real answer, however long it takes.
            try {
                finalize(loginDeferred.await(), save, password, viaSheet, fresh)
            } catch (e: Throwable) {
                explainOutage(e, username)
                // Say which of the two it was. “Keine Verbindung” on an account that simply
                // has no stored copy yet reads as a bug in the app; the real answer is that
                // there is nothing to open offline until it has been opened online once.
                if (askForCode(e, username, password, save)) {
                    // The code dialog takes over.
                } else if (!fresh && storedPasswordRefused(e, username, password)) {
                    // The sheet asks for the current password, with the reason.
                } else _error.value = if (e.isNetworkError() && networkMonitor.usableNow()) {
                    // The internet works: it is WebUntis that doesn't answer.
                    dev.plattnericus.pokyh.core.i18n.I18n.s.errors.untisDown
                } else if (e.isNetworkError() && !allowOffline) {
                    dev.plattnericus.pokyh.core.i18n.I18n.s.errors.offlineNever
                } else {
                    signInError(e, username, password)
                }
            }
            _busy.value = false
            _statusText.value = ""
            return
        }

        val raced = withTimeoutOrNull(QUICK_OPEN_MS) { runCatching { loginDeferred.await() } }
        if (raced == null) {
            // Everything the account last saw is on this phone: the app opens with it, and the
            // sign-in goes on behind it ([catchUp]). Waiting for four servers' worth of answers
            // before showing the timetable of this morning was most of what felt slow.
            openStored(snap, viaSheet)
            offlineLogin = OfflineLogin(snap.username, password, save)
            catchUp(loginDeferred, snap.username, password, save, fresh, untisAnswered, startedAt)
            return
        }
        raced.fold(
            onSuccess = { s -> finalize(s, save, password, viaSheet, fresh) },
            onFailure = { e ->
                explainOutage(e, username)
                // Fast network failure (e.g. airplane mode), or WebUntis down, + cache → also go offline.
                if (askForCode(e, username, password, save)) {
                    // The code dialog takes over.
                } else if (e.isUntisFault()) {
                    openStored(snap, viaSheet)
                    goOffline(snap.username, startedAt)
                    offlineLogin = OfflineLogin(snap.username, password, save)
                } else if (!fresh && storedPasswordRefused(e, username, password)) {
                    // The sheet asks for the current password, with the reason.
                } else if (!fresh) {
                    // As when the answer comes a moment later, behind the open app ([catchUp]).
                    openStored(snap, viaSheet)
                    goOffline(snap.username, startedAt, why = signInError(e, username, password))
                    offlineLogin = OfflineLogin(snap.username, password, save)
                } else {
                    _error.value = signInError(e, username, password)
                }
            },
        )
        _busy.value = false
        _statusText.value = ""
    }

    /** WebUntis login → POKYH-only backend fallback → POKYH backend account. Sets [backendStatus]. */
    private suspend fun buildSession(
        username: String,
        password: String,
        untisAnswered: java.util.concurrent.atomic.AtomicBoolean? = null,
        renewal: Boolean = true,
        token: String? = null,
    ): UserSession {
        val school = schoolFor(username)
        if (school.isRegister) return registerSession(username, password, school, untisAnswered, renewal, token)
        var s: UserSession
        var backendOnly = false
        try {
            s = untisClient.login(username, password, token, school)
            untisAnswered?.set(true)
        } catch (untisError: Throwable) {
            // WebUntis wants the authenticator app's code: the password was right, nothing to
            // try with a POKYH-only account. An app key is never a POKYH password either.
            if (untisError is dev.plattnericus.pokyh.data.untis.TwoFactorRequiredException) throw untisError
            if (dev.plattnericus.pokyh.data.untis.AppKey.isKey(password)) throw untisError
            // No (working) WebUntis account → try a direct POKYH-backend login with the same
            // credentials (the backend also knows pure-POKYH accounts).
            s = try {
                val backend = backendClient.login(username, password)
                _backendStatus.value = BackendStatus.Ok
                backendOnly = true
                backendOnlySession(backend)
            } catch (backendError: Throwable) {
                // Both failed. The backend message is more informative for a POKYH account
                // (e.g. "invalid credentials"); on a pure network failure, pass the original
                // WebUntis error through instead. The same when WebUntis is down and POKYH doesn't
                // know the name as one of its own: its "wrong password" says nothing about the
                // WebUntis password.
                val unknownHere = (backendError as? AppError)?.httpCode == 401 && untisError.isUntisFault()
                if ((untisError as? AppError)?.refusal != null) {
                    // Both turned it down: WebUntis' word for it, in the app's language.
                    if ((backendError as? AppError)?.httpCode == 401) throw untisError
                    // POKYH didn't answer, so a POKYH-only account may still be fine: no refusal.
                    if (backendError.isNetworkError()) throw AppError(untisError.message.orEmpty())
                }
                throw if (backendError.isNetworkError() || unknownHere) untisError else backendError
            }
        }

        // Resolve/create the POKYH backend account for student AND parent sessions (never
        // teacher/admin). A backend-only session above already has its tokens.
        if (!backendOnly) {
            s = if (s.isStudent || s.isParent) {
                val role = if (s.isParent) "parent" else "student"
                val method = if (dev.plattnericus.pokyh.data.untis.AppKey.isKey(password)) "office" else null
                // The backend asks WebUntis itself, with this very session, whose it is and which
                // class the account has; the class worked out here does not count.
                when (val outcome = backendClient.loginWithUntis(s.username, s.sessionId, role, renewal, s.school, method)) {
                    is BackendClient.UntisLoginResult.Ok -> {
                        var upgraded = s.copy(apiToken = outcome.token, apiRefresh = outcome.refresh)
                        _backendStatus.value = BackendStatus.Ok
                        runCatching { backendClient.me(outcome.token) }.getOrNull()?.let { user ->
                            upgraded = upgraded.copy(stableUid = user.stableUid, classId = user.classId)
                            // A pupil WebUntis names no class for: signed in all the same, only
                            // what needs the class says why it is missing.
                            if (user.classId == null && (user.role ?: "student") == "student" && s.isStudent) {
                                _backendStatus.value = BackendStatus.NoClass(if (user.classCheckPending) "pending" else user.classNote)
                            }
                        }
                        upgraded
                    }
                    is BackendClient.UntisLoginResult.UntisSessionExpired -> {
                        _backendStatus.value = BackendStatus.Failed(I18n.s.common.sessionExpired)
                        s
                    }
                    is BackendClient.UntisLoginResult.UntisUnavailable -> {
                        _backendStatus.value = BackendStatus.Failed(outcome.message)
                        s
                    }
                    is BackendClient.UntisLoginResult.Failed -> {
                        _backendStatus.value = BackendStatus.Failed(outcome.message)
                        s
                    }
                    is BackendClient.UntisLoginResult.Revoked -> {
                        // Signed out from another device: the saved password goes, so this
                        // phone asks for it again instead of signing itself back in.
                        withContext(Dispatchers.Main) { logout(username) }
                        throw AppError(outcome.message, refusal = AppError.Refusal.SignedOutElsewhere)
                    }
                }
            } else {
                _backendStatus.value = BackendStatus.NotStudent
                s
            }
        }
        return s
    }

    /**
     * A school of the Digitales Register: pokyh-backend signs in there and makes the POKYH session
     * in one step (data/register). A wrong password is never tried as a POKYH-only account: the
     * school was picked, so the account is the register's.
     */
    private suspend fun registerSession(
        username: String,
        password: String,
        school: School,
        answered: java.util.concurrent.atomic.AtomicBoolean?,
        renewal: Boolean,
        token: String?,
    ): UserSession {
        val s = try {
            registerClient.login(school, username, password, token, renewal)
        } catch (e: dev.plattnericus.pokyh.data.register.RegisterClient.Revoked) {
            // Signed out from another device: the saved password goes, as for WebUntis.
            withContext(Dispatchers.Main) { logout(username) }
            throw AppError(e.message ?: I18n.s.common.sessionExpired, refusal = AppError.Refusal.SignedOutElsewhere)
        }
        answered?.set(true)
        _backendStatus.value = BackendStatus.Ok
        val apiToken = s.apiToken ?: return s
        runCatching { backendClient.me(apiToken) }.getOrNull()?.let { user ->
            // The register names no class: signed in all the same, only what needs the class says why.
            if (user.classId == null && (user.role ?: "student") == "student" && s.isStudent) {
                _backendStatus.value = BackendStatus.NoClass(if (user.classCheckPending) "pending" else user.classNote)
            }
            s.stableUid = user.stableUid
            s.classId = user.classId
        }
        return s
    }

    /** The account signs in again: whatever stopped its checks in the background is over, or is what it is. */
    private suspend fun signedInWith(s: UserSession) {
        val problem = when {
            codeUsedBy.equals(s.username, ignoreCase = true) -> CheckState.Problem.NeedsCode
            !s.hasUntis -> CheckState.Problem.NoUntis
            else -> null
        }
        codeUsedBy = null
        runCatching { prefsStore.updateCheckState(s.username) { it.copy(problem = problem, failures = 0, pausedUntil = null) } }
    }

    /** Who just signed in with the authenticator app's code: such an account can't sign in by itself. */
    private var codeUsedBy: String? = null

    /** Successful online login: persist account + offline snapshot, then swap in the session. */
    private suspend fun finalize(s: UserSession, save: Boolean, password: String, viaSheet: Boolean, fresh: Boolean) {
        keepSignIn(s, save, password)
        prefsStore.setLastActive(s.username)
        if (viaSheet) {
            // Close the add-account sheet and let its dismiss animation finish BEFORE swapping the
            // session — swapping too early collides with the sheet's own transition (Store.swift).
            // With animations off there is none, and the lock screen would flash up in between.
            _showAddAccount.value = false
            _busy.value = false
            _statusText.value = ""
            if (android.animation.ValueAnimator.areAnimatorsEnabled()) delay(420)
        }
        // Whoever was signing in behind the app before is not on screen any more.
        reconnectJob?.cancel()
        offlineLogin = null
        _session.value = withPicture(s)
        dev.plattnericus.pokyh.core.notifications.NotificationRoute.opened(s.username)
        _phase.value = Phase.Authed
        _showAddAccount.value = false
        settled()
        onAuthenticated()
        checkPrivacyNotice(fresh)
    }

    /** What a real sign-in leaves on this phone: the account, its password and the copy the app opens with next time. */
    private suspend fun keepSignIn(s: UserSession, save: Boolean, password: String) {
        loginSchool = null
        signedInWith(s)
        if (save) {
            credentialStore.saveCredentials(s.username, password)
            // From now on biometrics open it on the lock screen.
            _accountsWithPassword.value = _accountsWithPassword.value + s.username
            upsertAccount(SavedAccount(username = s.username, displayName = s.klasseName.ifEmpty { s.username }, nickname = null, imageUrl = s.imageUrl ?: pictureOf(s.username), school = s.school, isParent = s.isParent))
        } else {
            // Silent re-login: still backfill the profile image so the account list / lock
            // screen show the cached picture even when the password wasn't re-saved.
            updateAccountImage(s.username, s.imageUrl)
            credentialStore.ensureOfflineVerifier(s.username, password)
        }
        if (s.hasUntis) diskCache.write(sessionKey(s.username), offlineSnapshot(s), UserSession.serializer())
    }

    /** The picture the account had last: on screen at once, looked up again behind it ([ensureProfileImageUrl]). */
    private fun pictureOf(username: String): String? = _accounts.value.firstOrNull { it.username == username }?.imageUrl
    private fun withPicture(s: UserSession): UserSession = if (s.imageUrl != null) s else s.copy(imageUrl = pictureOf(s.username))

    /** The session on screen is a real one, or none: nothing stored is shown any more. */
    private fun settled() {
        _isOffline.value = false
        _offlineReason.value = null
        _catchingUp.value = false
    }

    // ── Datenschutzerklärung ──────────────────────────────────────────────────
    // PrivacyNotice.swift, the website's PrivacyGate: after a sign-in, an account that has not
    // confirmed the current notice sees it — after a first sign-in as the notice, when it is
    // already signed in as "aktualisiert". The current version comes from the website, which holds
    // the text; the confirmation goes to the backend. Without network nothing is shown and nothing
    // blocked; it comes back with the next sign-in. Versions sort as text (date, then tag): a newer
    // version confirmed elsewhere (beta.pokyh.com can be ahead of pokyh.com) covers this one, so
    // the app and the website never ask again after each other.
    private fun checkPrivacyNotice(fresh: Boolean) {
        scope.launch {
            val s = _session.value ?: return@launch
            val token = s.apiToken ?: return@launch
            if (_isOffline.value) return@launch
            val status = try {
                backendClient.privacyStatus(token)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@launch
            }
            val notice = backendClient.currentPrivacyNotice()
            // Not asked while the account's own answer can't be read: it may have one already.
            val known = shareBackgroundAnswer(s.username, token) || s.username.lowercase() in prefsStore.backgroundAnswers.first()
            val questions = Consents.due(
                account = s.username,
                statisticsAnswered = status.usageStatsAt != null,
                answers = prefsStore.backgroundAnswers.first(),
                canCheck = known && s.hasUntis && credentialStore.hasCredentialsSync(s.username),
                problem = prefsStore.checkStates.first()[s.username.lowercase()]?.problem,
            )
            if (_session.value?.username != s.username) return@launch
            val acknowledged = status.acknowledgedVersion
            if (notice != null && (acknowledged == null || acknowledged < notice.version)) {
                _privacyNotice.value = PrivacyNoticePrompt(
                    kind = if (fresh) PrivacyNoticePrompt.Kind.First else PrivacyNoticePrompt.Kind.Updated,
                    version = notice.version,
                    username = s.username,
                )
            }
            _consentQuestion.value = if (questions.isEmpty()) null else ConsentQuestion(s.username, questions)
            // Nothing about notifications to ask here (two-factor accounts, POKYH-only ones, answered before): Android's own question, once.
            if (ConsentPurpose.Background !in questions && !prefsStore.notifAsked.first()) _notifPermissionDue.value = true
        }
    }

    /**
     * The answer about the background is the account's: what another device or an earlier sign-in here
     * said counts on this phone too, and what was answered here goes to the server. False when it
     * could not be asked.
     */
    private suspend fun shareBackgroundAnswer(username: String, token: String): Boolean = try {
        val kept = backendClient.backgroundAnswer(token)
        val here = prefsStore.backgroundAnswers.first()[username.lowercase()]
        val counts = Consents.latest(kept, here)
        if (counts != null && counts == here && counts != kept) {
            backendClient.setBackgroundAnswer(counts, token)?.let { prefsStore.keepBackgroundAnswer(username, it) }
        } else if (counts != null && counts != here) {
            prefsStore.keepBackgroundAnswer(username, counts)
        }
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    /** Answered: counts on this phone at once, for the open account on its other devices as well. */
    suspend fun answerBackground(accounts: Collection<String>, agreed: Boolean) {
        prefsStore.answerBackground(accounts, agreed)
        val s = _session.value ?: return
        if (accounts.any { it.equals(s.username, ignoreCase = true) }) s.apiToken?.let { shareBackgroundAnswer(s.username, it) }
    }

    /** What the open account hasn't answered yet; asked once the notice above is out of the way (ui/privacy/ConsentSheet.kt). */
    private val _consentQuestion = MutableStateFlow<ConsentQuestion?>(null)
    val consentQuestion: StateFlow<ConsentQuestion?> = _consentQuestion.asStateFlow()

    /** The answers, a no included: the account keeps both, this phone a copy of the background's. */
    suspend fun answerConsents(question: ConsentQuestion, agreed: Set<ConsentPurpose>): Boolean {
        if (!keepConsents(question, agreed)) return false
        // Android only after a yes; it asks nobody who allowed them already.
        if (ConsentPurpose.Background in agreed) _notifPermissionDue.value = true
        // The sheet said what the privacy notice says and links to it. Not recorded now, its banner comes.
        acknowledgePrivacyNotice()
        _consentQuestion.compareAndSet(question, null)
        return true
    }

    private suspend fun keepConsents(question: ConsentQuestion, agreed: Set<ConsentPurpose>): Boolean {
        if (_session.value?.username != question.username) return false
        if (ConsentPurpose.Background in question.purposes) answerBackground(listOf(question.username), ConsentPurpose.Background in agreed)
        if (ConsentPurpose.Statistics in question.purposes) {
            try {
                withFreshApiToken { backendClient.setUsageStats(ConsentPurpose.Statistics in agreed, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return false
            }
        }
        return true
    }

    /**
     * Put away without an answer: that is no yes, so it is kept as a no. Each account is asked once;
     * the settings have both switches for whoever changes their mind.
     */
    fun closeConsents(question: ConsentQuestion) {
        if (_consentQuestion.compareAndSet(question, null)) scope.launch { keepConsents(question, emptySet()) }
    }

    /** "Verstanden": recorded by the backend, then the notice closes. */
    suspend fun acknowledgePrivacyNotice(): Boolean {
        val notice = _privacyNotice.value ?: return false
        val token = _session.value?.apiToken ?: return false
        if (!backendClient.acknowledgePrivacy(notice.version, token)) return false
        _privacyNotice.compareAndSet(notice, null)
        return true
    }

    // ── Nach erfolgreichem Login: Benachrichtigungen einrichten ───────────────
    // Store.swift `onAuthenticated()` — bewusst erst NACH dem Login (UI bereits aktiv), nicht
    // beim App-Start.
    private fun onAuthenticated() {
        scope.launch {
            // Nobody sees this work, and most of it asks again for what the page being opened asks for:
            // it begins once the app has opened and what is on the screen is there.
            delay(OPENED_MS)
            Calm.awaitLong(1_000)
            syncNotifications()
        }
    }

    /** Store.swift `syncNotifications()` — messages + reminders on every call (throttled to at
     * most once/minute), grades + cancelled-lesson checks additionally throttled to every 30 min
     * (heavier: grades load per-subject). [lastNotifSync]/[lastHeavySync] reset with the process,
     * same as iOS's in-memory `Date.distantPast`-seeded timestamps. */
    private var lastNotifSync = 0L
    private var lastHeavySync = 0L
    private var syncedFor: String? = null

    private suspend fun syncNotifications() {
        val s = _session.value ?: return
        val now = SystemClock.elapsedRealtime()
        // Another account's look says nothing about this one.
        if (syncedFor != s.username) {
            syncedFor = s.username
            lastNotifSync = 0L
            lastHeavySync = 0L
            if (unreadOf != s.username) _unreadMessages.value = 0
        }
        if (lastNotifSync > 0 && now - lastNotifSync <= NOTIF_SYNC_THROTTLE_MS) return
        lastNotifSync = now
        withContext(Work.reading) { syncNotifications(s, now) }
    }

    private suspend fun syncNotifications(s: UserSession, now: Long) {
        // Each step on its own: this runs right after signing in, and what it hands to the system
        // (notifications, alarms, widgets) throws on some phones where it doesn't on others —
        // a failure there skips that step, never the others, never the app.
        if (s.hasUntis) {
            runCatching { untisClient.messages(s, MessageFolder.Inbox) }.getOrNull()
                ?.let { list ->
                    runCatching { notifications.checkInbox(list, s.username) }.onSuccess { _unreadMessages.value = it }.onFailure { syncFailed("messages", it) }
                    runCatching { widgetDataBridge.publishMessages(list, s.username) }.onFailure { syncFailed("messages widget", it) }
                }
        }
        val token = s.apiToken
        scheduleReminders()
        if (token != null) {
            runCatching { backendClient.todos(s.username, token) }.getOrNull()
                ?.let {
                    runCatching { notifications.scheduleTodos(it, s.username) }.onFailure { e -> syncFailed("todos", e) }
                    runCatching { widgetDataBridge.publishTodos(it, s.username) }.onFailure { e -> syncFailed("to-dos widget", e) }
                }
        }

        if (s.hasUntis && (lastHeavySync == 0L || now - lastHeavySync > HEAVY_SYNC_INTERVAL_MS)) {
            lastHeavySync = now
            if (s.isStudent) {
                runCatching { untisClient.grades(s, s.studentId, null) }.getOrNull()?.let {
                    runCatching { notifications.checkGrades(it, s.username) }.onFailure { e -> syncFailed("grades", e) }
                    runCatching { widgetDataBridge.publishGrades(it, s.username) }.onFailure { e -> syncFailed("grades widget", e) }
                }
            }
            runCatching { untisClient.timetable(s, s.studentId, SchoolDates.mondayIso()) }.getOrNull()
                ?.let {
                    runCatching { notifications.checkTimetable(it, s.username) }.onFailure { e -> syncFailed("timetable", e) }
                    runCatching { widgetDataBridge.publishTimetable(it, s.username) }.onFailure { e -> syncFailed("timetable widget", e) }
                }
            if (!s.isRegister) runCatching { untisClient.classregEvents(s, s.studentId) }.getOrNull()
                ?.let { runCatching { notifications.checkClassreg(it, s.username) }.onFailure { e -> syncFailed("class register", e) } }
            if (token != null) runCatching { backendClient.social(token) }.getOrNull()
                ?.let { runCatching { notifications.checkSocial(it, s.username) }.onFailure { e -> syncFailed("comments", e) } }
            // The widgets follow what is read here (init).
            runCatching { backendClient.dishes() }
        }
    }

    private fun syncFailed(step: String, error: Throwable) {
        if (error is kotlinx.coroutines.CancellationException) throw error
        android.util.Log.w("POKYH", "Notification sync: $step failed", error)
    }

    /**
     * A page was told that the WebUntis session has ended (`AppError.sessionExpired`). Reading has
     * tried to renew it by then ([SessionRenewal]); after a write that is done here, so the next try
     * goes through. The app is locked only if the session *on screen* can't be renewed: a late
     * answer to a session from before says nothing about this one.
     */
    fun handleSessionExpired() {
        val s = _session.value ?: return
        if (_phase.value != Phase.Authed || onStoredCopy || s.isStored) return
        // The Digitales Register has renewed its own by now, where that is possible (RegisterClient).
        if (s.isRegister) return lock()
        scope.launch {
            val over = untisClient.renewal?.renew(s) is SessionRenewal.Outcome.Ended
            if (over && _phase.value == Phase.Authed && _session.value?.sessionId == s.sessionId) lock()
        }
    }

    /**
     * Back behind the lock. Nothing asks in the account's name any more, and nothing of its sign-in
     * stays in memory; what the pages held goes with them (ui/OpenPages.kt).
     */
    private fun lock() {
        reconnectJob?.cancel()
        offlineLogin = null
        // A sheet that was open over the app would lie over the lock screen, in place of the fingerprint.
        closeAddAccount()
        _phase.value = if (_accounts.value.isEmpty()) Phase.Login else Phase.Lock
        _session.value = null
        settled()
    }

    // ── Am Computer anmelden (QR-Code der Website) ───────────────────────────
    // The website shows a QR code (pokyh.com/login → "Mit der POKYH-App anmelden"); the app scans
    // it, shows where that computer is and, once confirmed, lets it sign in as this account.

    /** The computer waiting for this code (device, place, address); `null` when the code ran out. */
    suspend fun webSignInInfo(code: String): BackendClient.QrLoginInfo? =
        withFreshApiToken { token -> backendClient.qrLoginInfo(code, token) }

    /**
     * Signs the computer in: hands over the app's WebUntis session, which the website takes over
     * (so no authenticator code is asked there), and the saved password where there is one, which
     * renews the website's sign-in later. `false`: the code ran out meanwhile.
     */
    suspend fun approveWebSignIn(code: String): Boolean {
        val s = _session.value ?: throw AppError.sessionExpired
        val password = credentialStore.getCredentials(s.username)?.second
        val school = if (s.hasUntis) s.schoolRef.loginName to s.schoolRef.server else null
        return withFreshApiToken { token ->
            backendClient.approveQrLogin(
                code = code,
                token = token,
                username = s.username,
                password = password,
                sessionId = s.sessionId.takeIf { s.hasUntis && it.isNotBlank() },
                school = school,
            )
        }
    }

    /**
     * The POKYH access token lasts an hour: after a 401 the app signs in to the backend again, as
     * at start, and tries once more. A request through [BackendClient] renews by itself
     * ([BackendClient.tokenRenewal]) and has already tried again with the new token; this retries
     * only what goes past it (UntisViaBackend, the register), whose 401 leaves the token as it was.
     */
    /**
     * Each time a session opened from the stored copy becomes a real one, or a server is back
     * ([serverBack]): what a page could not read until then is read now, without leaving the page.
     */
    val connected: Flow<Unit>
        get() = combine(_isOffline, _catchingUp) { offline, catching -> offline || catching }.distinctUntilChanged()
            .drop(1).filter { stored -> !stored && _session.value != null }.map { }.let { merge(it, serverBack) }

    /** Opened from the stored copy, with a connection: the real sign-in is on its way. */
    val isConnecting: Boolean get() = onStoredCopy && _session.value != null && networkMonitor.usableNow()

    /** [username]'s session, waiting for the sign-in behind the stored copy; null when it did not come. */
    private suspend fun awaitSignedIn(username: String): UserSession? {
        _catchingUp.first { !it }
        return _session.value?.takeIf { it.username == username && !it.isStored }
    }

    /**
     * The POKYH token, waiting for the sign-in behind a stored session ([isConnecting]); null when
     * there is none to wait for or it takes too long. So nobody has to wait before typing.
     */
    suspend fun awaitApiToken(timeoutMs: Long = 20_000L): String? {
        val s = _session.value ?: return null
        s.apiToken?.let { return it }
        if (!isConnecting) return null
        retryOfflineLogin()
        return kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
            _session.first { it?.username != s.username || it.apiToken != null }?.takeIf { it.username == s.username }?.apiToken
        }
    }

    suspend fun <T> withFreshApiToken(block: suspend (String) -> T): T {
        val s = _session.value ?: throw AppError.sessionExpired
        // No POKYH token: offline, or the backend was not reachable at sign-in.
        val token = s.apiToken ?: awaitSignedIn(s.username)?.apiToken ?: throw AppError(if (_isOffline.value) I18n.s.common.noConnection else I18n.s.common.failedLater, isNetwork = _isOffline.value)
        return try {
            block(token)
        } catch (e: AppError) {
            if (e.httpCode != 401 || _session.value?.apiToken != token) throw e
            block(renewBackendToken(token) ?: throw e)
        }
    }

    /**
     * Through pokyh-backend when it can do it for the app ([backend], with a fresh POKYH token),
     * else on the device ([device]): without a POKYH token, with a backend that has no app
     * sessions yet ([dev.plattnericus.pokyh.data.backend.UntisViaBackend.Unsupported]), or a
     * token that can't be renewed. In each of those the backend did nothing, so a write is not
     * made twice.
     */
    suspend fun <T> backendOrDevice(backend: suspend (String) -> T, device: suspend () -> T): T {
        _catchingUp.first { !it }
        if (_session.value?.apiToken == null) return device()
        return try {
            try {
                withFreshApiToken(backend)
            } catch (e: AppError) {
                // The backend asks WebUntis about the session before it does anything: renewed, it is asked once more.
                val s = _session.value
                if (!e.isSessionExpired || s == null || untisClient.renewal?.renew(s) !is SessionRenewal.Outcome.Renewed) throw e
                withFreshApiToken(backend)
            }
        } catch (e: dev.plattnericus.pokyh.data.backend.UntisViaBackend.Unsupported) {
            device()
        } catch (e: AppError) {
            if (e.httpCode == 401) device() else throw e
        }
    }

    /** One renewal at a time: requests that ran out together share it (iOS `renewBackendToken`). */
    private val renewalLock = Mutex()

    /** Tokens a renewal replaced, with their account (the last few): a request still carrying one
     * gets its successor, but only while that account is the one signed in. */
    private val renewedTokens = LinkedHashMap<String, String>()

    /** The token whose renewal just failed, and when: requests that waited for it don't try again. */
    private var failedRenewal: Pair<String, Long>? = null

    /** While the account is being deleted, nothing may sign in to the backend again: that would
     * create the account anew. */
    @Volatile
    private var deletingAccount = false

    /**
     * A fresh POKYH token after a request got a 401 with [expired] ([BackendClient.tokenRenewal],
     * [withFreshApiToken]); null when none can be had now. Only the session's own token is
     * renewed: a request sent for an account that is no longer signed in is never retried as the
     * one that is.
     */
    private suspend fun renewBackendToken(expired: String): String? = renewalLock.withLock {
        if (deletingAccount) return@withLock null
        val s = _session.value ?: return@withLock null
        val current = s.apiToken
        // Renewed meanwhile, by a request that failed at the same moment.
        if (current != expired) return@withLock current?.takeIf { renewedTokens[expired] == s.username }
        failedRenewal?.let { (token, at) ->
            if (token == expired && SystemClock.elapsedRealtime() - at < RENEWAL_RETRY_MS) return@withLock null
        }
        val fresh = freshBackendTokens(s)
        val now = _session.value
        // Switched accounts in the meantime: the new token belongs to the old one.
        if (fresh == null || now?.username != s.username) {
            failedRenewal = expired to SystemClock.elapsedRealtime()
            return@withLock null
        }
        renewedTokens[expired] = s.username
        if (renewedTokens.size > 8) renewedTokens.remove(renewedTokens.keys.first())
        _session.value = now.copy(apiToken = fresh.first, apiRefresh = fresh.second)
        fresh.first
    }

    /** New POKYH tokens for [s], as on iOS (`freshBackendTokens`); null when none can be had now. */
    private suspend fun freshBackendTokens(s: UserSession): Pair<String, String>? {
        // The session as it is now: its WebUntis session or refresh token may be newer than [s]'s.
        val now = _session.value?.takeIf { it.username == s.username } ?: s
        if (now.isRegister) return freshRegisterTokens(now)
        if (now.hasUntis) {
            if (!(now.isStudent || now.isParent)) return null
            val role = if (now.isParent) "parent" else "student"
            var outcome = backendClient.loginWithUntis(now.username, now.sessionId, role, renewal = true, school = now.school)
            // The WebUntis session has ended: sign in to WebUntis again with the saved password,
            // then once more at the backend.
            if (outcome is BackendClient.UntisLoginResult.UntisSessionExpired) {
                (untisClient.renewal?.renew(now) as? SessionRenewal.Outcome.Renewed)?.session?.let { renewed ->
                    outcome = backendClient.loginWithUntis(now.username, renewed.sessionId, role, renewal = true, school = now.school)
                }
            }
            return when (val o = outcome) {
                is BackendClient.UntisLoginResult.Ok -> o.token to o.refresh
                is BackendClient.UntisLoginResult.Revoked -> null
                // WebUntis away or the session not renewable now: the device's own refresh token
                // keeps the POKYH session going until the next sign-in checks again.
                else -> now.apiRefresh?.let { backendClient.refresh(it) }
            }
        }
        // POKYH-only accounts: the refresh token first, then the saved password.
        now.apiRefresh?.let { backendClient.refresh(it) }?.let { return it }
        val password = credentialStore.getCredentials(now.username)?.second ?: return null
        return runCatching { backendClient.login(now.username, password) }.getOrNull()?.let { it.token to it.refreshToken }
    }

    /**
     * A register account: the refresh token first (the register session stays valid with it), else
     * a new sign-in with the saved password, whose register session the active session takes over.
     */
    private suspend fun freshRegisterTokens(now: UserSession): Pair<String, String>? {
        now.apiRefresh?.let { backendClient.refresh(it) }?.let { return it }
        val password = credentialStore.getCredentials(now.username)?.second ?: return null
        val again = runCatching { registerClient.login(now.schoolRef, now.username, password, renewal = true) }.getOrNull() ?: return null
        val current = _session.value
        if (current?.username == now.username) _session.value = current.copy(sessionId = again.sessionId)
        return (again.apiToken ?: return null) to (again.apiRefresh ?: return null)
    }

    /**
     * [SessionRenewal]: a new WebUntis session for the open account, signed in with the saved
     * password; the open session takes it over. Without a saved password, or with a code from the
     * authenticator app to ask for, there is none: that is the end of the session.
     */
    private suspend fun signInAgain(ended: UserSession): UserSession {
        // Locked, signed out or changed over meanwhile: nobody waits for this any more.
        val s = _session.value?.takeIf { it.username == ended.username } ?: throw AppError.sessionExpired
        // The sign-in behind the stored copy is on its way.
        if (s.isStored) throw AppError.noConnection()
        if (s.sessionId != ended.sessionId) return s
        val password = credentialStore.getCredentials(s.username)?.second ?: throw AppError.sessionExpired
        val again = untisClient.login(s.username, password, school = s.schoolRef)
        _session.update { open ->
            if (open?.username == s.username && open.sessionId == s.sessionId) open.copy(sessionId = again.sessionId, bearerToken = again.bearerToken) else open
        }
        return again
    }

    /** Opens the app with the stored (token-less) session; the sign-in behind it is still on its way. */
    private fun openStored(snap: UserSession, viaSheet: Boolean) {
        reconnectJob?.cancel()
        _busy.value = false
        _statusText.value = ""
        // Before the session: a page that opens with it knows that it can wait.
        _isOffline.value = false
        _catchingUp.value = true
        if (viaSheet) _showAddAccount.value = false
        _session.value = withPicture(snap)
        dev.plattnericus.pokyh.core.notifications.NotificationRoute.opened(snap.username)
        _backendStatus.value = if (snap.isStudent || snap.isParent) BackendStatus.Unknown else BackendStatus.NotStudent
        _phase.value = Phase.Authed
        scope.launch { prefsStore.setLastActive(snap.username) }
    }

    /** The sign-in behind an app opened from the stored copy: it takes the copy's place, or says why it can't. */
    private fun catchUp(
        login: kotlinx.coroutines.Deferred<UserSession>,
        username: String,
        password: String,
        save: Boolean,
        fresh: Boolean,
        untisAnswered: java.util.concurrent.atomic.AtomicBoolean,
        startedAt: Long,
    ) {
        reconnectJob = backgroundScope.launch(Work.waiting) {
            // **WebUntis answering means the connection is fine**, so a slow POKYH backend (a cold
            // server, a long token exchange) gets extra time instead of dropping a working phone into
            // offline mode — that is how "Offline angemeldet" used to appear on good Wi-Fi.
            val inTime = withTimeoutOrNull(OFFLINE_TIMEOUT_MS) { runCatching { login.await() } }
                ?: if (untisAnswered.get()) withTimeoutOrNull(BACKEND_GRACE_MS) { runCatching { login.await() } } else null
            if (inTime == null) withContext(Dispatchers.Main) { goOffline(username, startedAt) }
            (inTime ?: runCatching { login.await() }).fold(
                onSuccess = { upgradeFromBackground(it, save, password, fresh) },
                onFailure = { e ->
                    if (e is CancellationException) throw e
                    if (refusedBehind(e, username, password)) return@fold
                    val code = askForCode(e, username, password, save)
                    if (!code) explainOutage(e, username)
                    withContext(Dispatchers.Main) {
                        // Whoever is in stays in. Only a password that is wrong now, or being signed out from
                        // elsewhere, leads back to the lock ([refusedBehind]); anything else (an answer nobody
                        // expected, a school the server can't reach) is said on the banner and tried again.
                        // It used to lock the app again without a word, seconds after the fingerprint.
                        goOffline(username, startedAt, why = if (code) null else reasonFor(e, username, password))
                    }
                },
            )
        }
    }

    /** What a failed sign-in is put down to when it is neither the connection nor WebUntis being away. */
    private fun reasonFor(e: Throwable, username: String, password: String): String? =
        if (e.isUntisFault() || (e is AppError && e.isSessionExpired)) null else signInError(e, username, password)

    /** No sign-in for now: what is on screen stays the stored copy, and the banner says so, and [why]. */
    private fun goOffline(username: String, loginStartedAt: Long, why: String? = null) {
        val s = _session.value?.takeIf { it.username == username && it.isStored }
        if (s == null || _isOffline.value) return
        // The snapshot carries no backend token, so without this every POKYH feature fell through
        // to "benötigt ein POKYH-Konto" — true of no account that has ever signed in online.
        _backendStatus.value = if (s.isStudent || s.isParent) BackendStatus.Offline else BackendStatus.NotStudent
        _offlineReason.value = why
        _isOffline.value = true
        _catchingUp.value = false
        if (why != null) return keepReconnecting(TURNED_DOWN_MS)
        // Reaching this line *means* WebUntis did not answer the login — either it failed or it
        // ran past the offline timeout. Say so straight away instead of waiting for the
        // interceptor's second strike, which offline may never arrive: the banner explaining why
        // this session is cached has to be on screen from the moment the session is.
        serviceHealth.markDown(PokyhService.UNTIS, dev.plattnericus.pokyh.core.i18n.I18n.s.errors.signInImpossible, unlessOkSince = loginStartedAt)
        keepReconnecting()
    }

    private var healJob: Job? = null

    /**
     * Retry the real sign-in on a backoff for as long as the session is offline.
     *
     * The other triggers — the network coming back, the app returning to the foreground — only
     * fire on a *change*. A login that failed while the network already counted as online (a
     * slow wake from Doze, a stale DNS answer, a server hiccup) had no change left to wait for,
     * so the app sat in "Offline angemeldet" on working Wi-Fi until it was closed and reopened.
     */
    private fun keepReconnecting(first: Long = RECONNECT_FIRST_MS) {
        if (healJob?.isActive == true) return
        healJob = scope.launch {
            var wait = first
            while (_isOffline.value) {
                delay(wait)
                wait = (wait * 2).coerceAtMost(maxOf(first, RECONNECT_MAX_MS))
                if (backgroundedAt != null || !networkMonitor.usableNow()) continue
                retryOfflineLogin()
                reconnectJob?.join()
            }
        }
    }

    /** What an offline session was opened with — kept **in memory only**, so a reconnect can sign
     * in for real without asking again. Never written anywhere; gone with the process. */
    private data class OfflineLogin(val username: String, val password: String, val save: Boolean)

    private var offlineLogin: OfflineLogin? = null
    private var reconnectJob: Job? = null

    /**
     * Try the real sign-in again for the offline session.
     *
     * Before this, the only upgrade path was the one login that lost the offline race — and in
     * flight mode that one fails at once, so the session stayed offline (no POKYH token, nothing
     * syncing) until the user signed in again by hand. Called whenever the network comes back
     * and when the app returns to the foreground.
     */
    fun retryOfflineLogin() {
        if (!_isOffline.value) return
        val login = offlineLogin ?: return
        if (_session.value?.username != login.username) return
        if (reconnectJob?.isActive == true) return
        reconnectJob = backgroundScope.launch(Work.waiting) {
            runCatching { buildSession(login.username, login.password) }
                .onFailure {
                    // Needs the authenticator app's code: ask once instead of retrying forever.
                    if (askForCode(it, login.username, login.password, login.save)) offlineLogin = null
                    else refusedBehind(it, login.username, login.password)
                }
                .getOrNull()
                ?.let { upgradeFromBackground(it, login.save, login.password) }
        }
    }

    /** The sign-in behind the stored copy came through: it takes over silently,
     * without disrupting whatever the user is currently doing. */
    private suspend fun upgradeFromBackground(s: UserSession, save: Boolean, password: String, fresh: Boolean = false) {
        if (_session.value?.username != s.username) return // Account switched away meanwhile?
        offlineLogin = null
        _session.value = withPicture(s)
        settled()
        keepSignIn(s, save, password)
        // The login that just succeeded went through WebUntis; clear the "Anmeldung nicht
        // möglich" mark from going offline instead of waiting for the next screen to load.
        if (s.hasUntis) serviceHealth.reportOk(PokyhService.UNTIS)
        onAuthenticated()
        checkPrivacyNotice(fresh)
    }

    // ── Offline helpers ──────────────────────────────────────────────────────

    private fun sessionKey(username: String) = "session-${username.lowercase()}"

    /** Token-less snapshot for the offline restore — NEVER persist tokens/cookies to disk; a
     * real re-login brings those back, offline only needs the display data + cache keys. */
    private fun offlineSnapshot(s: UserSession): UserSession =
        s.copy(sessionId = "", bearerToken = "", apiToken = null, apiRefresh = null, stableUid = null, classId = null)

    /** Pure POKYH-backend session (no WebUntis) — WebUntis fields stay neutral → `hasUntis == false`. */
    private fun backendOnlySession(backend: dev.plattnericus.pokyh.data.model.AuthResponse): UserSession = UserSession(
        sessionId = "", bearerToken = "", studentId = 0, klasseId = 0,
        klasseName = backend.user.webuntisKlasseName ?: "",
        username = backend.user.username,
        personName = null, personType = null,
        isParent = backend.user.role == "parent",
        apiToken = backend.token, apiRefresh = backend.refreshToken,
        stableUid = backend.user.stableUid, classId = backend.user.classId,
        imageUrl = null,
    )

    /**
     * A login failure, phrased so it points at something the reader can act on.
     *
     * A raw `UnknownHostException` or an OkHttp timeout message on the login screen reads as
     * "the app is broken", when the actual situation is one of three very different things —
     * the phone has no connection, WebUntis is down, or the credentials are wrong — and only the
     * last one is answered by trying again. [ServiceHealth] already knows which server stopped
     * answering, so the message says it.
     */
    private fun errorMessage(e: Throwable): String {
        if (e is AppError) return e.message ?: dev.plattnericus.pokyh.core.i18n.I18n.s.common.unknownError
        if (!e.isNetworkError()) return e.message ?: dev.plattnericus.pokyh.core.i18n.I18n.s.common.unknownError
        val down = serviceHealth.states.value.unreachable()
        return when {
            down.isEmpty() -> dev.plattnericus.pokyh.core.i18n.I18n.s.errors.checkNetwork
            else -> I18n.s.system.unreachable(down.joinToString(" & ") { it.label }) + ". " + dev.plattnericus.pokyh.core.i18n.I18n.s.errors.tryLater
        }
    }

    /**
     * Was this a connectivity failure?
     *
     * **Both forms count.** The clients catch [IOException] and rethrow it as an [AppError]
     * carrying a readable message, so by the time a login failure reaches here the original
     * type is usually gone. Testing only `is IOException` is what stopped a saved account from
     * signing in offline: the fallback to the stored session never fired, and the screen showed
     * the words “Keine Verbindung” while refusing to act on it.
     */
    /** The sign-in behind a stored copy was refused: the copy goes behind the lock, where the password is asked for. */
    private suspend fun refusedBehind(e: Throwable, username: String, password: String): Boolean {
        if (promptReason(e, password) == null) return false
        return withContext(Dispatchers.Main) {
            // Signed out or switched away meanwhile: the password still goes, nobody is asked.
            val open = _session.value?.username == username || _phase.value == Phase.Lock
            logout(username)
            if (open) {
                // The lock screen comes in first; a sheet opened over a screen being swapped is lost.
                delay(450)
                if (_phase.value == Phase.Lock && !_showAddAccount.value && !_busy.value) {
                    promptReason(e, password)?.let { askForPassword(username, it) }
                }
            }
            true
        }
    }

    /** Why a typed password failed: with the account given, only the password can be wrong. */
    private fun signInError(e: Throwable, username: String, password: String): String {
        val asked = _passwordPrompt.value?.username.equals(username, ignoreCase = true)
        val wrong = (e as? AppError)?.refusal == AppError.Refusal.WrongCredentials
        if (asked && wrong && !dev.plattnericus.pokyh.data.untis.AppKey.isKey(password)) return I18n.s.login.promptAgain
        return errorMessage(e)
    }

    /** WebUntis didn't answer, or answered with an error of its own: not the person's doing. */
    private fun Throwable.isUntisFault(): Boolean = isNetworkError() || (this is AppError && untisFault)

    /** Has the popup host say what is wrong with WebUntis; without internet it is not WebUntis. */
    private fun explainOutage(e: Throwable, username: String) {
        val school = schoolFor(username)
        if (e.isUntisFault() && !school.isRegister && networkMonitor.usableNow()) _outages.tryEmit(school)
    }

    private fun Throwable.isNetworkError(): Boolean = this is IOException || (this is AppError && isNetwork)

    // ── Account list bookkeeping (PreferencesStore-backed) ───────────────────

    private suspend fun upsertAccount(account: SavedAccount) {
        val current = _accounts.value.toMutableList()
        val idx = current.indexOfFirst { it.username == account.username }
        if (idx >= 0) {
            // Preserve a locally-set nickname across re-logins.
            current[idx] = account.copy(nickname = current[idx].nickname)
        } else {
            current.add(account)
        }
        prefsStore.setAccounts(current)
    }

    private fun updateAccountImage(username: String, imageUrl: String?) {
        if (imageUrl == null) return
        scope.launch {
            val updated = _accounts.value.map { if (it.username == username) it.copy(imageUrl = imageUrl) else it }
            prefsStore.setAccounts(updated)
        }
    }

    /**
     * Accounts saved before the list kept the role: their stored copy says whether they are a
     * guardian's, so the lock screen and the profile show it before anyone signs in again.
     */
    private suspend fun learnRoles(saved: List<SavedAccount>) {
        val known = saved.filter { it.isParent == null }.mapNotNull { a ->
            diskCache.read(sessionKey(a.username), UserSession.serializer())?.let { a.username to it.isParent }
        }.toMap()
        if (known.isEmpty()) return
        prefsStore.setAccounts(_accounts.value.map { a -> if (a.isParent == null) a.copy(isParent = known[a.username]) else a })
    }

    /** Usernames a profile-image lookup has already been attempted for this process, so a screen
     * that re-composes (or five tab roots showing the same avatar) can't fan out into repeated
     * app-data fetches. A failed attempt counts — retrying per recomposition would be worse than
     * showing initials. */
    private val profileImageAttempted = mutableSetOf<String>()

    /**
     * Resolves the signed-in user's WebUntis profile picture if login didn't already capture it.
     *
     * Login only fetches app-data when it still needs something (an unresolved class, a guardian
     * with no student list), so a normal student session arrives with `imageUrl == null` even
     * though the account has a picture. This fills that in on demand — once per account per
     * process, also when the one from last time is on screen already (it may have changed) — and
     * updates both the live session and the saved-account entry.
     *
     * Safe to call from UI composition: it returns immediately when there's nothing to do.
     */
    fun ensureProfileImageUrl() {
        val current = _session.value ?: return
        if (!current.hasUntis || current.sessionId.isBlank()) return
        if (!profileImageAttempted.add(current.username)) return

        scope.launch {
            val resolved = runCatching { untisClient.fetchProfileImageUrl(current) }.getOrNull()
            if (resolved.isNullOrBlank()) return@launch
            // Account may have been switched away while app-data was in flight.
            val latest = _session.value ?: return@launch
            if (latest.username != current.username) return@launch
            _session.value = latest.copy(imageUrl = resolved)
            updateAccountImage(latest.username, resolved)
        }
    }

    // ── Account switching / management ──────────────────────────────────────

    /** Clean switch with a loading state; the caller (UI) is expected to have already confirmed
     * biometrics before calling this, mirroring [unlockWithBiometrics]. */
    suspend fun switchAccount(username: String) {
        if (username == _session.value?.username) return
        if (!accountHasPassword(username)) {
            // No saved password → straight to password re-entry (no biometrics needed for that).
            askForPassword(username, PromptReason.Missing)
            return
        }
        _busy.value = true
        _statusText.value = dev.plattnericus.pokyh.core.i18n.I18n.s.errors.confirming
        loginSaved(username)
    }

    fun accountHasPassword(username: String): Boolean = credentialStore.hasCredentialsSync(username)

    /** Opens the "add account" flow — a screens-phase LoginScreen reacts to [showAddAccount]. */
    fun addAccount(prefillUsername: String? = null) {
        _passwordPrompt.value = null
        _prefillUsername.value = prefillUsername
        // A failed unlock behind it no longer applies: the sheet opens without its error.
        _error.value = null
        _showAddAccount.value = true
    }

    /** The last saved account was removed on the lock screen: there is nothing left to unlock. */
    fun leaveEmptyLock() {
        if (_phase.value == Phase.Lock) _phase.value = Phase.Login
    }

    /** The sheet was closed without signing in: the next one opens afresh. */
    fun closeAddAccount() {
        _showAddAccount.value = false
        _passwordPrompt.value = null
        _prefillUsername.value = null
        _error.value = null
    }

    /** Signs an account out (drops only its saved password) — the account stays listed. */
    fun logout(username: String) {
        pushes.signedOut(username, _session.value?.takeIf { it.username == username }?.apiToken)
        scope.launch {
            credentialStore.deleteCredentials(username)
            chatKeys.forget(username)
            notifications.forget(username)
            // Without a password nothing is checked. What was answered about that stays with the
            // account, so signing in again asks nothing twice.
        }
        _accountsWithPassword.value = _accountsWithPassword.value - username
        if (_session.value?.username == username) {
            offlineLogin = null
            _session.value = null
            settled()
            // The next account gets a clean slate: this one's outage is not theirs, and an
            // amber bar left over from a signed-out session would be explaining nothing.
            serviceHealth.reset()
            _phase.value = if (_accounts.value.isEmpty()) Phase.Login else Phase.Lock
        }
    }

    /** Removes an account from the device entirely. */
    fun removeAccount(username: String) {
        pushes.signedOut(username, _session.value?.takeIf { it.username == username }?.apiToken)
        scope.launch {
            credentialStore.deleteCredentials(username)
            credentialStore.deleteOfflineVerifier(username)
            chatKeys.forget(username)
            notifications.forget(username)
            // Nothing of the account stays: its timetable, grades and messages either.
            val stored = diskCache.read(sessionKey(username), UserSession.serializer())
            val studentId = stored?.studentId?.takeIf { it > 0 }
            studentId?.let { dev.plattnericus.pokyh.ui.absences.AbsenceCalc.forget(context, it) }
            stored?.let { dev.plattnericus.pokyh.core.recap.RecapStore.forget(context, it) }
            diskCache.forget(listOfNotNull(username, studentId?.toString()))
            widgetDataBridge.forget(username)
            prefsStore.forgetAccount(username)
            artStyles.forget(username)
            prefsStore.setAccounts(_accounts.value.filterNot { it.username == username })
        }
        if (_session.value?.username == username) {
            _session.value = null
            settled()
            serviceHealth.reset()
        }
    }

    /** Whose comments and reminders the signed-in account doesn't want to see (the authors' ids). */
    val blockedPeople: kotlinx.coroutines.flow.Flow<Set<String>> =
        combine(session, prefsStore.blockedPeople) { s, all -> all[s?.username?.lowercase()].orEmpty().toSet() }.distinctUntilChanged()

    /** Someone the account has blocked; without a [name] if that was before names were kept. */
    data class BlockedPerson(val id: String, val name: String?)

    /** The same people with their names, the last one blocked first. */
    val blockedList: Flow<List<BlockedPerson>> = combine(session, prefsStore.blockedPeople, prefsStore.blockedNames) { s, ids, names ->
        val account = s?.username?.lowercase()
        ids[account].orEmpty().asReversed().map { BlockedPerson(it, names[account]?.get(it)) }
    }.distinctUntilChanged()

    fun blockPerson(id: String, name: String) {
        val account = _session.value?.username ?: return
        scope.launch {
            // The name first: the list never shows someone without one.
            if (name.isNotBlank()) prefsStore.nameBlocked(account, mapOf(id to name))
            prefsStore.blockPerson(account, id)
            Feedback.done { it.blocked(name.ifBlank { I18n.s.common.unknownPerson }) }
            scheduleReminders()
        }
    }

    fun unblock(id: String) {
        val account = _session.value?.username ?: return
        scope.launch { prefsStore.unblock(account, id); scheduleReminders() }
    }

    /** Looks for the names still missing in [blockedList] among the class's reminders. */
    suspend fun findBlockedNames() {
        val s = _session.value ?: return
        val nameless = blockedList.first().filter { it.name == null }.map { it.id }.ifEmpty { return }
        val found = runCatching { backendClient.reminders(s.classId ?: return, s.apiToken ?: return) }.getOrNull().orEmpty()
            .filter { it.createdBy in nameless }.associate { it.createdBy to it.createdByUsername.ifEmpty { it.createdByName } }
        if (found.isNotEmpty()) prefsStore.nameBlocked(s.username, found)
    }

    fun unblockEveryone() {
        val account = _session.value?.username ?: return
        scope.launch { prefsStore.unblockAll(account); Feedback.done { it.unblocked }; scheduleReminders() }
    }

    /** The class reminders' alarms anew: those of blocked people stay quiet. */
    private suspend fun scheduleReminders() {
        val s = _session.value ?: return
        val token = s.apiToken ?: return
        val classId = s.classId ?: return
        runCatching { backendClient.reminders(classId, token) }.getOrNull()
            ?.let { runCatching { notifications.scheduleReminders(it, s.username) }.onFailure { e -> syncFailed("reminders", e) } }
    }

    /** What came of [deleteAccount]. */
    sealed interface AccountDeletion {
        data object Deleted : AccountDeletion
        /** A backend from before deleting existed (404): the website is the way. */
        data object NotAvailable : AccountDeletion
        data class Failed(val message: String) : AccountDeletion
    }

    /**
     * Deletes the signed-in POKYH account on the server (iOS `deleteAccount`), then removes it
     * from this phone. The WebUntis account stays; a later sign-in starts a new, empty one.
     */
    suspend fun deleteAccount(): AccountDeletion {
        val s = _session.value
        if (s == null || onStoredCopy || s.apiToken == null) return AccountDeletion.Failed(I18n.s.common.noConnection)
        // A token that ran out is renewed now, not halfway through: once the backend has revoked
        // it, requests failing at that moment would renew themselves and create the account anew.
        runCatching { withFreshApiToken { backendClient.me(it) } }
        val token = _session.value?.takeIf { it.username == s.username }?.apiToken
            ?: return AccountDeletion.Failed(I18n.s.common.sessionExpired)
        deletingAccount = true
        try {
            try {
                backendClient.deleteAccount(token)
            } catch (e: AppError) {
                return when (e.httpCode) {
                    404 -> AccountDeletion.NotAvailable
                    401 -> AccountDeletion.Failed(I18n.s.common.sessionExpired)
                    else -> AccountDeletion.Failed(e.message ?: I18n.s.common.unknownError)
                }
            }
            removeAccount(s.username)
        } finally {
            deletingAccount = false
        }
        _phase.value = if (_accounts.value.none { it.username != s.username }) Phase.Login else Phase.Lock
        return AccountDeletion.Deleted
    }

    /**
     * Everything was just wiped from the device — drop every trace of the signed-in state and go
     * to Login.
     *
     * [removeAccount] alone was not enough: it nulls the session but leaves [phase] at Authed,
     * so "Alle Daten löschen" left the user inside the app with no session behind it.
     */
    fun resetAfterDataWipe() {
        _accounts.value.forEach { a -> pushes.signedOut(a.username, _session.value?.takeIf { it.username == a.username }?.apiToken) }
        offlineLogin = null
        _session.value = null
        settled()
        _backendStatus.value = BackendStatus.Unknown
        _accounts.value = emptyList()
        _accountsWithPassword.value = emptySet()
        _defaultUsername.value = null
        _unreadMessages.value = 0
        _showAddAccount.value = false
        _error.value = null
        _selectedTab.value = AppTab.Home
        serviceHealth.reset()
        _phase.value = Phase.Login
        scope.launch { artStyles.reset() }
    }

    /** Widgets/notifications use the default account's data; `null` clears it (single-user case
     * then just falls back to whichever account is active). */
    fun setDefaultAccount(username: String?) {
        scope.launch { prefsStore.setDefaultAccount(username) }
    }

    /** Sets/clears (`null`/blank) a local nickname for an account. */
    fun renameAccount(username: String, nickname: String?) {
        scope.launch {
            val updated = _accounts.value.map {
                if (it.username == username) it.copy(nickname = nickname?.trim()?.takeIf { n -> n.isNotEmpty() }) else it
            }
            prefsStore.setAccounts(updated)
        }
    }

    // ── Tabs ──────────────────────────────────────────────────────────────────

    /** RootTabView's `tabSelection` binding, ported: selecting Timetable always bumps
     * [timetableHomeSignal] — even on a re-tap of an already-selected tab — so the screen jumps
     * back to "today". */
    fun selectTab(tab: AppTab) {
        if (tab == AppTab.Timetable) _timetableHomeSignal.value += 1
        _selectedTab.value = tab
    }

    /** Going back to a tab: it is shown as it was left, the timetable too. */
    fun returnToTab(tab: AppTab) {
        _selectedTab.value = tab
    }

    private val _timetableJump = MutableStateFlow<Int?>(null)

    /** A pending "show the timetable at this date" (yyyyMMdd), consumed by the timetable screen. */
    val timetableJump: StateFlow<Int?> = _timetableJump.asStateFlow()

    /**
     * Switch to the Stundenplan tab showing the week (and, in day mode, the day) of [dateNum].
     * Deliberately does not bump [timetableHomeSignal] — that would jump straight back to today.
     */
    fun openTimetableAt(dateNum: Int, lessonId: Int? = null) {
        jumpLesson = lessonId
        _timetableJump.value = dateNum
        _selectedTab.value = AppTab.Timetable
    }

    private var jumpLesson: Int? = null

    /** The lesson whose detail the pending jump opens, once (see [openTimetableAt]). */
    fun takeJumpLesson(): Int? = jumpLesson.also { jumpLesson = null }

    fun consumeTimetableJump() {
        _timetableJump.value = null
    }

    // ── Theme ─────────────────────────────────────────────────────────────────

    fun setThemeMode(mode: PokyhThemeMode) {
        _themeMode.value = mode
        scope.launch { prefsStore.setThemeMode(mode) }
    }

    // ── Style of the drawings ─────────────────────────────────────────────────

    /** Shown at once and kept with the account; when that can't be reached it is told later ([ArtStyles.Known.unsaved]). */
    fun chooseArtStyle(style: ArtStyle) {
        val username = _session.value?.username ?: return
        scope.launch { artStyles.choose(username, style) { withFreshApiToken(it) } }
    }

    /** The season's look for this account; [failed] when the account could not be told and it is back as it was. */
    fun showSeason(on: Boolean, failed: () -> Unit) {
        val username = _session.value?.username ?: return
        scope.launch { if (!artStyles.chooseSeason(username, on) { withFreshApiToken(it) }) failed() }
    }

    private suspend fun syncArtStyle() {
        val username = _session.value?.takeIf { it.apiToken != null }?.username ?: return
        artStyles.sync(username) { withFreshApiToken(it) }
    }

    private var artAskedAt = 0L

    /** Changed on the website meanwhile, or the default by the admins: asked again when the app comes back, at most once a minute. */
    private fun refreshArtStyle() {
        val now = SystemClock.elapsedRealtime()
        if (artAskedAt != 0L && now - artAskedAt < ART_REFRESH_MS) return
        artAskedAt = now
        scope.launch { artStyles.hearDefault() }
        scope.launch { syncArtStyle() }
    }

    // ── Auto-lock after time spent backgrounded ───────────────────────────────

    private var backgroundedAt: Long? = null

    /** A tapped notification is about another account of this phone: it is unlocked first. False when it isn't here. */
    fun lockFor(username: String): Boolean {
        if (_accounts.value.none { it.username.equals(username, ignoreCase = true) }) return false
        lock()
        return true
    }

    /** Bumped on every "was backgrounded, now foregrounded" transition that DIDN'T hard-lock —
     * [HomeViewModel] reloads on each bump so a WebUntis session that quietly expired while the
     * app sat in the background/app-switcher gets caught (→ [handleSessionExpired]) as soon as
     * the user comes back, instead of only on the next manual pull-to-refresh. No iOS equivalent
     * (Store.swift only re-checks the hard-lock timer on `appDidBecomeActive`) — an Android-side
     * strengthening of the same "don't leave a dead session on screen" intent. */
    private val _resumeSignal = MutableStateFlow(0)
    val resumeSignal: StateFlow<Int> = _resumeSignal.asStateFlow()

    private val _shown = MutableStateFlow(false)

    /** Whether the app is on screen; live connections end with it (DishRatingsLive). */
    val shown: StateFlow<Boolean> = _shown.asStateFlow()

    private val _day = MutableStateFlow(SchoolDay.now())

    /** The day and the school week it is, also in an app that stays open past midnight or the weekend. */
    val day: StateFlow<SchoolDay> = _day.asStateFlow()

    init {
        scope.launch {
            _shown.collectLatest { shown ->
                while (shown) {
                    _day.value = SchoolDay.now()
                    delay(DAY_LOOK_MS)
                }
            }
        }
        // A new day: what is on screen is read again.
        scope.launch { _day.drop(1).collect { if (_phase.value == Phase.Authed) _resumeSignal.value += 1 } }
    }

    /** Wired to `ON_STOP` by MainActivity via `ProcessLifecycleOwner`. */
    fun onAppBackgrounded() {
        _shown.value = false
        networkMonitor.onBackgrounded()
        // At the lock as well: a sign-in under way may open the app while nobody looks.
        backgroundedAt = SystemClock.elapsedRealtime()
    }

    /** Wired to `ON_START`. Force-locks if the app spent >= [AUTO_LOCK_INTERVAL_MS] backgrounded,
     * otherwise bumps [resumeSignal] so still-authed screens can silently revalidate. */
    fun onAppForegrounded() {
        networkMonitor.onForegrounded()
        val since = backgroundedAt
        backgroundedAt = null
        _shown.value = true
        if (since == null || _phase.value != Phase.Authed) return
        if (SystemClock.elapsedRealtime() - since >= AUTO_LOCK_INTERVAL_MS) {
            lock()
        } else {
            // Android releases a backgrounded app's network a moment after it is back on screen;
            // reloading before that just fails and leaves the old data (and a banner) up.
            scope.launch {
                networkMonitor.awaitSettled()
                refreshArtStyle()
                // Notifications may have been switched in the system settings meanwhile.
                pushes.follow(_session.value)
                _resumeSignal.value += 1
                retryOfflineLogin()
            }
        }
    }

    private companion object {
        /** How often the clock is looked at for a new day. */
        const val DAY_LOOK_MS = 30_000L

        /** How often the style of the drawings is asked for again. */
        const val ART_REFRESH_MS = 60_000L

        /** How long the sign-in may take before the app opens with what this phone keeps. */
        const val QUICK_OPEN_MS = 500L

        /** Time without a login answer before the stored copy is all there is for now. */
        const val OFFLINE_TIMEOUT_MS = 5_000L

        /** Between two tries of a sign-in that was turned down: soon enough, and no hammering at a locked account. */
        const val TURNED_DOWN_MS = 5 * 60_000L

        /** Extra wait once WebUntis has answered but the POKYH backend has not yet. */
        const val BACKEND_GRACE_MS = 15_000L

        /** Backoff for [keepReconnecting]: first retry, doubling up to the cap. */
        const val RECONNECT_FIRST_MS = 3_000L
        const val RECONNECT_MAX_MS = 60_000L

        /** The same for [joinBackend]; [ServiceWatch] says sooner when the server is back. */
        const val JOIN_MAX_MS = 5 * 60_000L

        /** How long a page pulled down waits for the sign-in. */
        const val RECONNECT_WAIT_MS = 15_000L

        /** How long a failed token renewal stands for the requests that failed with it. */
        const val RENEWAL_RETRY_MS = 30_000L

        /** Time spent backgrounded before auto-locking — 10 minutes, same as iOS. */
        const val AUTO_LOCK_INTERVAL_MS = 600_000L

        /** [syncNotifications] throttle — at most once/minute, same as iOS's `lastNotifSync`. */
        const val NOTIF_SYNC_THROTTLE_MS = 60_000L

        /** By then the app has opened after signing in, and its first page has asked for what it shows. */
        const val OPENED_MS = 2_500L

        /** Grades/cancelled-lesson check throttle within [syncNotifications] — every 30 min,
         * same as iOS's `heavySyncInterval` (grades load per-subject, too heavy for the 60-s tick). */
        const val HEAVY_SYNC_INTERVAL_MS = 1_800_000L
    }
}
