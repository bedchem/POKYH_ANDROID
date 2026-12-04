package dev.plattnericus.pokyh.state

import dev.plattnericus.pokyh.data.model.ApiMeasure
import dev.plattnericus.pokyh.data.model.ApiModerationRefusal
import dev.plattnericus.pokyh.data.model.ApiStanding
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

/**
 * What moderators decided about the signed-in account, in one place for the whole app: the
 * popups to confirm (ui/moderation/ModerationHost), the banner while a mute or ban runs, the
 * comment field that stays shut, the history in the settings — and a write the backend refused
 * anyway, explained once. Filled by [dev.plattnericus.pokyh.ui.moderation.ModerationViewModel]
 * and by [dev.plattnericus.pokyh.data.backend.BackendClient] when it meets a refusal.
 */
object ModerationState {
    /** A refused write: [banned] or muted, with the measure the backend named. */
    data class Refusal(val banned: Boolean, val measure: ApiMeasure?, val at: Long)

    private val _standing = MutableStateFlow<ApiStanding?>(null)
    val standing: StateFlow<ApiStanding?> = _standing.asStateFlow()

    private val _refusal = MutableStateFlow<Refusal?>(null)
    val refusal: StateFlow<Refusal?> = _refusal.asStateFlow()

    /** Server clock minus this phone's, from the last answer (ms). */
    @Volatile
    var offsetMs: Long = 0L
        private set

    fun take(standing: ApiStanding) {
        val server = runCatching { Instant.parse(standing.serverTime).toEpochMilli() }.getOrNull()
        if (server != null) offsetMs = server - System.currentTimeMillis()
        _standing.value = standing
    }

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * The body of a 403 from the backend: when it is a refusal because of a mute or ban
     * (code account_muted / account_banned), it is noted and true is returned.
     */
    fun noteRefusal(body: String): Boolean {
        val refusal = runCatching { json.decodeFromString<ApiModerationRefusal>(body) }.getOrNull() ?: return false
        return when (refusal.code) {
            "account_banned" -> { refused(banned = true, measure = refusal.moderation); true }
            "account_muted" -> { refused(banned = false, measure = refusal.moderation); true }
            else -> false
        }
    }

    fun refused(banned: Boolean, measure: ApiMeasure?) {
        _refusal.value = Refusal(banned, measure, System.currentTimeMillis())
    }

    fun dismissRefusal() {
        _refusal.value = null
    }

    /** Gone at once on this phone; the answer of the backend says the rest. */
    fun dropNotice(id: String) {
        _standing.value = _standing.value?.let { s -> s.copy(notices = s.notices.filterNot { it.id == id }) }
    }

    /** Signed out or another account: nothing of the old one stays. */
    fun clear() {
        _standing.value = null
        _refusal.value = null
    }

    fun nowOnServer(): Long = System.currentTimeMillis() + offsetMs

    /** A mute or ban still running at [now] (a lapsed end counts as over before the server says so). */
    fun running(measure: ApiMeasure?, now: Long = nowOnServer()): ApiMeasure? {
        measure ?: return null
        val end = measure.until?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
        return if (end != null && end <= now) null else measure
    }

    /** The ban, else the mute, in force now. */
    fun restriction(standing: ApiStanding?, now: Long = nowOnServer()): ApiMeasure? =
        running(standing?.banned, now) ?: running(standing?.muted, now)
}
