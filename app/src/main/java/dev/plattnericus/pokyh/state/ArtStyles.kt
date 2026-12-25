package dev.plattnericus.pokyh.state

import dev.plattnericus.pokyh.core.art.Season
import dev.plattnericus.pokyh.core.art.ArtMemory
import dev.plattnericus.pokyh.core.art.ArtStyle
import dev.plattnericus.pokyh.data.backend.BackendClient
import dev.plattnericus.pokyh.data.storage.PreferencesStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The style the drawings come in, kept with the account (the website's lib/art-style.ts and
 * lib/account-site.ts). Whoever never chose one gets the default the admins set, and follows it when
 * they change it. The phone keeps a copy of both: the sign-in and the lock screen draw before anyone
 * is signed in.
 */
@Singleton
class ArtStyles @Inject constructor(
    private val prefs: PreferencesStore,
    private val backend: BackendClient,
) {
    /** What is known, for the [account] on the screen (the last one while nobody is signed in). */
    data class Known(val memory: ArtMemory = ArtMemory(), val account: String? = null, val failed: Boolean = false) {
        val shown: ArtStyle get() = memory.shown(account)
        /** The season's look here, and whether there is one at all. */
        val season: Season get() = memory.seasonFor(account)
        val festive: Boolean get() = memory.festive(account)
        val default: ArtStyle get() = memory.shown(null)
        /** Chosen here, but the account could not be reached: it is told the next time. */
        val unsaved: Boolean get() = failed && account?.let(memory::waiting) == true
    }

    private val _known = MutableStateFlow(Known())
    val known: StateFlow<Known> = _known.asStateFlow()

    /** Counts the choices made here: an answer from before one is out of date. */
    @Volatile private var changes = 0
    private val writing = Mutex()

    /** Reads the copy on the phone, for the first drawing. */
    suspend fun load(account: String?) {
        val memory = prefs.artMemory.first()
        _known.update { it.copy(memory = memory, account = it.account ?: account) }
    }

    fun showFor(account: String) = _known.update { if (it.account.equals(account, ignoreCase = true)) it else it.copy(account = account, failed = false) }

    /** Asks for POKYH's default and the season's look; without an answer the last ones stay. */
    suspend fun hearDefault() {
        val look = attempt { backend.siteLook() } ?: return
        remember { it.copy(site = ArtStyle.of(look.artStyle) ?: it.site, season = Season.of(look.theme) ?: it.season) }
    }

    /**
     * Reads the account's choices, and tells it a style it has not heard of yet. [call] makes a request with
     * a valid POKYH token.
     */
    suspend fun sync(account: String, call: suspend (suspend (String) -> Any?) -> Any?) {
        val waiting = _known.value.memory
        if (waiting.waiting(account)) waiting.ownOf(account)?.let { send(account, it, call) }
        val before = changes
        attempt {
            call { token ->
                val look = backend.ownLook(token)
                // A style the account has not heard of yet stays, see [ArtMemory.heard].
                if (changes == before) remember { it.heard(account, ArtStyle.of(look.artStyle)).festive(account, look.seasonOff != true) }
            }
        }
    }

    /** The own choice, shown at once; the account is told, now or the next time it can be reached. */
    suspend fun choose(account: String, style: ArtStyle, call: suspend (suspend (String) -> Any?) -> Any?) {
        changes++
        _known.update { it.copy(failed = false) }
        remember { it.chosen(account, style) }
        send(account, style, call)
    }

    private suspend fun send(account: String, style: ArtStyle, call: suspend (suspend (String) -> Any?) -> Any?) {
        val mine = changes
        val sent = attempt { call { token -> backend.setArtStyle(style, token) }; true } == true
        if (mine != changes) return
        if (sent) remember { it.sent(account) }
        _known.update { it.copy(failed = !sent) }
    }

    /** With or without the season's look, shown at once; put back if the account can't be told. False then. */
    suspend fun chooseSeason(account: String, on: Boolean, call: suspend (suspend (String) -> Any?) -> Any?): Boolean {
        val mine = ++changes
        remember { it.festive(account, on) }
        val sent = attempt { call { token -> backend.setSeasonOff(!on, token) }; true } == true
        if (!sent && mine == changes) remember { it.festive(account, !on) }
        return sent
    }

    /** The account left this phone: its choice goes too. */
    suspend fun forget(account: String) = remember { it.forgotten(account) }

    /** Everything on the phone was deleted. */
    suspend fun reset() {
        changes++
        _known.value = Known()
        hearDefault()
    }

    private suspend fun remember(change: (ArtMemory) -> ArtMemory) = writing.withLock {
        val before = _known.value.memory
        val after = change(before)
        if (after == before) return@withLock
        _known.update { it.copy(memory = after) }
        prefs.setArtMemory(after)
    }

    /** Null when it failed: the style is never worth an error on the screen. */
    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
