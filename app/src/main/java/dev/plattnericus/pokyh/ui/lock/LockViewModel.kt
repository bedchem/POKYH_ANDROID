package dev.plattnericus.pokyh.ui.lock

import dev.plattnericus.pokyh.state.Feedback
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import dev.plattnericus.pokyh.core.calm.Work
import androidx.lifecycle.viewModelScope
import android.content.Context
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.plattnericus.pokyh.core.biometric.biometricUnlockAvailable
import dev.plattnericus.pokyh.data.model.SavedAccount
import dev.plattnericus.pokyh.data.storage.PreferencesStore
import dev.plattnericus.pokyh.state.AppState
import javax.inject.Inject
import kotlinx.coroutines.flow.StateFlow

/**
 * LockView.swift has no view model of its own on iOS (it talks to the injected `AppState`
 * directly) — this exists only so [LockScreen] doesn't have to inject the [AppState] singleton
 * (and [PreferencesStore], for the "Standard" badge — matches [dev.plattnericus.pokyh.ui.profile.
 * ProfileViewModel]'s own `defaultAccount` wiring) itself.
 */
@HiltViewModel
class LockViewModel @Inject constructor(
    private val appState: AppState,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    /** Gates whether the "Entsperren" flow even attempts a biometric prompt — asks for exactly
     * the authenticators [dev.plattnericus.pokyh.core.biometric.BiometricAuthenticator] then
     * requests, so this can never report "available" for a prompt that would be rejected. */
    private val _biometricAvailable = MutableStateFlow(biometricUnlockAvailable(context))
    val biometricAvailable: StateFlow<Boolean> = _biometricAvailable.asStateFlow()

    /**
     * Asked anew each time the lock screen is looked at. Once for the whole life of the app was
     * not enough: a sensor that was busy just then, or a finger enrolled since, and only the
     * password was left until the app was started again.
     */
    fun lookAgain() {
        viewModelScope.launch(Work.reading) { _biometricAvailable.value = biometricUnlockAvailable(context) }
    }

    val busy: StateFlow<Boolean> = appState.busy
    val statusText: StateFlow<String> = appState.statusText

    /** Why the last login failed — shown after a successful fingerprint/PIN whose login did not. */
    val error: StateFlow<String?> = appState.error
    val accounts: StateFlow<List<SavedAccount>> = appState.accounts

    /** LockView.swift's automatic `app.showAddAccount` trigger from [AppState.unlockWithBiometrics]'s
     * no-saved-password fallback (tapping an account without a stored password) — [LockScreen]
     * observes this to open the add-account/password sheet even without an explicit button tap. */
    val showAddAccount: StateFlow<Boolean> = appState.showAddAccount

    /** The saved account whose password is asked for, and why. */
    val passwordPrompt: StateFlow<AppState.PasswordPrompt?> = appState.passwordPrompt

    /** The account the one button opens, when one was chosen, and all of them as they were open last. */
    val defaultUsername: StateFlow<String?> = appState.defaultUsername
    val recentUsernames: StateFlow<List<String>> = appState.recentUsernames

    /** LockView.swift `app.showAddAccount = true` — opens the add-account/password-login flow;
     * whatever hosts [LockScreen] shows [dev.plattnericus.pokyh.ui.login.LoginScreen] (isAdditional
     * = true) while [dev.plattnericus.pokyh.state.AppState.showAddAccount] stays true. */
    fun addAccount() = appState.addAccount()

    fun closeAddAccount() = appState.closeAddAccount()

    /** A saved account signed into by typing its password. */
    fun enterPassword(username: String) = appState.enterPassword(username)

    /** Which accounts biometrics can open; the others ask for their password. */
    val accountsWithPassword: StateFlow<Set<String>> = appState.accountsWithPassword

    fun removeAccount(username: String) {
        appState.removeAccount(username)
        if (accounts.value.none { it.username != username }) appState.leaveEmptyLock()
        Feedback.done(onLockScreen = true) { it.accountRemoved }
    }

    /**
     * Builds the session for [username] (or the default/last-active account) — call ONLY after
     * the UI has already run [dev.plattnericus.pokyh.core.biometric.BiometricAuthenticator]
     * successfully, mirroring `AppState.unlockWithBiometrics`'s own doc comment: `AppState` has
     * no Activity/Fragment context of its own to host the biometric prompt.
     *
     * Success is read back off [AppState.phase] rather than a return value from
     * [AppState.unlockWithBiometrics] itself (LockView.swift `app.unlock(into:)` returns `Bool`;
     * the Android contract's `unlockWithBiometrics` is `Unit`-returning, so this is the
     * equivalent — a successful login/offline-restore always leaves `phase == Authed`).
     */
    suspend fun unlock(username: String? = null): Boolean {
        appState.unlockWithBiometrics(username)
        return appState.phase.value == AppState.Phase.Authed
    }
}
