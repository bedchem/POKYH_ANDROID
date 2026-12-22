package dev.plattnericus.pokyh.ui.popups

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.plattnericus.pokyh.data.backend.BackendClient
import dev.plattnericus.pokyh.data.model.ApiPopup
import dev.plattnericus.pokyh.data.model.School
import dev.plattnericus.pokyh.data.storage.PreferencesStore
import dev.plattnericus.pokyh.state.AppState
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Admin announcement popups (backend `/popups/active`), shown as one stack: "Weiter" steps
 * through it, the last one says "Fertig". Every popup has to be on screen for a few seconds
 * first (the countdown in [AnnouncementPopupDialog]); until then nothing closes or skips it.
 * A popup counts as seen once it has been on screen that long — never just because it was
 * composed, so one that flashed past during a sign-in check comes back. Closing (X, back, tap
 * outside) closes the whole stack and counts every popup in it as seen, so the ones skipped by
 * closing don't return on the next start or sign-in.
 *
 * The ones the server writes itself, about WebUntis being down, go as soon as it stops sending
 * them. Which are due on this device is decided in [PopupSchedule].
 */
@HiltViewModel
class AnnouncementPopupViewModel @Inject constructor(
    private val backendClient: BackendClient,
    private val prefsStore: PreferencesStore,
    private val appState: AppState,
) : ViewModel() {

    private val _stack = MutableStateFlow(PopupStack())
    val stack: StateFlow<PopupStack> = _stack.asStateFlow()

    private var lastCheck = 0L

    /** Whether that check went out with the account's token. */
    private var checkedSignedIn = false
    private var owner: String? = null

    /** What /popups/active said last for this account. */
    private var feed: List<ApiPopup> = emptyList()

    /** The last word on a WebUntis outage: it belongs to the school, so it outlives a change of account. */
    private var outage: ApiPopup? = null
    private var outageSchool: School? = null
    private var outageAskedAt = 0L

    init {
        // A sign-in failed because of WebUntis: what is wrong there, as the backend finds it out.
        // Without an answer the screen's own message stays.
        viewModelScope.launch { appState.outages.collect { askAbout(it) } }
    }

    /** Called when the app comes to the foreground and while it stays there; throttled here. */
    fun check() {
        val session = appState.session.value
        val who = session?.username
        // Another account may have its own popups, and shouldn't get the last one's.
        if (owner != who) {
            owner = who
            _stack.value = PopupStack()
            feed = emptyList()
            lastCheck = 0
            checkedSignedIn = false
            viewModelScope.launch { refresh(feed) }
        }
        val token = session?.apiToken
        val now = System.currentTimeMillis()
        // Without the token the backend only hands out what's meant for every school, so the first
        // check with it can't wait: the school's own popups come with it.
        val gotToken = token != null && !checkedSignedIn
        val wait = if (_stack.value.hasAutomatic) PopupSchedule.AUTOMATIC_RECHECK_MS else PopupSchedule.RECHECK_MS
        if (now - lastCheck < wait && !gotToken) return
        lastCheck = now
        checkedSignedIn = token != null
        viewModelScope.launch {
            // Popups are optional — a network or parse failure never surfaces.
            val live = orNull { backendClient.activePopups(token) }
            if (owner != who) return@launch
            if (live != null) feed = live
            refresh(live)
        }
    }

    /** While it is known that WebUntis is down: asks every minute whether that is over. */
    fun keepOutageCurrent() {
        val school = outageSchool ?: return
        if (System.currentTimeMillis() - outageAskedAt < PopupSchedule.AUTOMATIC_RECHECK_MS) return
        viewModelScope.launch { askAbout(school) }
    }

    private suspend fun askAbout(school: School) {
        outageAskedAt = System.currentTimeMillis()
        // No answer says nothing; the answer that nothing is wrong ends what was said before.
        val answer = orNull { backendClient.outage(school) } ?: return refresh(null)
        if (answer.popup == null && outageSchool != school) return
        outage = answer.popup
        outageSchool = school.takeIf { answer.popup != null }
        refresh(feed)
    }

    /** Takes in what the server says now ([live] null: nothing) and what is known about WebUntis. */
    private suspend fun refresh(live: List<ApiPopup>?) {
        val seen = prefsStore.popupsSeen.first()
        val now = System.currentTimeMillis()
        val known = live.orEmpty() + listOfNotNull(outage)
        val due = known.filter { PopupSchedule.isDue(it, seen, now) }
        _stack.update { it.refreshed(known.takeIf { live != null }, due, now) }
    }

    private suspend fun <T> orNull(ask: suspend () -> T): T? = try {
        ask()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** The popup has been on screen for the minimum viewing time: unlock it and count it as seen. */
    fun markViewed(popup: ApiPopup) {
        _stack.update { s -> s.copy(viewed = s.viewed + popupKey(popup)) }
        markSeen(listOf(popup))
    }

    fun goTo(index: Int) {
        _stack.update { s -> if (s.canReach(index)) s.copy(index = index) else s }
    }

    fun next() {
        val s = _stack.value
        if (s.locked) return
        if (s.isLast) close() else goTo(s.index + 1)
    }

    fun back() = goTo(_stack.value.index - 1)

    fun close() {
        val s = _stack.value
        if (s.locked) return
        _stack.value = PopupStack()
        markSeen(s.popups)
    }

    private fun markSeen(popups: List<ApiPopup>) {
        if (popups.isEmpty()) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            prefsStore.updatePopupsSeen { seen -> PopupSchedule.withSeen(seen, popups, now) }
        }
    }
}
