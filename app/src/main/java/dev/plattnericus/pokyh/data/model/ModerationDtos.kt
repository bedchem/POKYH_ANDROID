package dev.plattnericus.pokyh.data.model

import kotlinx.serialization.Serializable

/**
 * What moderators decided about the account (backend GET /users/me/standing, the same on the
 * website and on iOS): a mute or ban in force, the notices the account has not confirmed yet
 * and the measures of the last 180 days. Never who decided, never the moderators' note.
 */
@Serializable
data class ApiStanding(
    val muted: ApiMeasure? = null,
    val banned: ApiMeasure? = null,
    /** Not confirmed yet: shown as popups, oldest first. */
    val notices: List<ApiMeasure> = emptyList(),
    /** Everything of the last 180 days, newest first. */
    val history: List<ApiMeasure> = emptyList(),
    val warnings: Int = 0,
    val serverTime: String = "",
)

@Serializable
data class ApiMeasure(
    val id: String,
    /** "warn" | "mute" | "ban" */
    val kind: String,
    val reason: String = "",
    /** The kind of offence: insult, hate, sexual, personal, spam, other. */
    val category: String = "other",
    val createdAt: String = "",
    /** When a mute or ban ends; null: until lifted (or a warning). */
    val until: String? = null,
    val liftedAt: String? = null,
    val active: Boolean = false,
    val seen: Boolean = false,
    val comment: ApiMeasureComment? = null,
)

@Serializable
data class ApiMeasureComment(
    val kind: String = "dish",
    val body: String = "",
    val context: String = "",
)

/** A write the backend refused because of a mute or ban (403, code account_muted / account_banned). */
@Serializable
data class ApiModerationRefusal(
    val error: String = "",
    val code: String? = null,
    val moderation: ApiMeasure? = null,
)
