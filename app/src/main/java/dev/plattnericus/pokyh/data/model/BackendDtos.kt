package dev.plattnericus.pokyh.data.model

import dev.plattnericus.pokyh.core.consent.BackgroundAnswer
import dev.plattnericus.pokyh.data.network.BackendUrls
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * POKYH backend DTOs — the backend returns exact matching camelCase JSON, safe to decode
 * directly with kotlinx.serialization. Mirrors the backend-facing structs in `Models.swift`.
 */

// ── Todos / Reminders / Class ───────────────────────────────────────────

@Serializable
data class ApiTodo(
    val id: String,
    val title: String,
    val details: String,
    val dueAt: String? = null,
    val done: Boolean,
    val doneAt: String? = null,
    val createdAt: String,
)

@Serializable
data class ApiReminder(
    val id: String,
    val classId: String,
    val title: String,
    val body: String,
    val remindAt: String,
    val createdBy: String,
    val createdByName: String,
    val createdByUsername: String,
    val createdAt: String,
)

@Serializable
data class ApiClassMember(
    val stableUid: String,
    val username: String,
    val joinedAt: String? = null,
)

@Serializable
data class ApiClass(
    val id: String,
    val name: String,
    val code: String,
    val webuntisKlasseId: Int,
    val createdBy: String,
    val createdByName: String,
    val createdAt: String,
    val members: List<ApiClassMember> = emptyList(),
)

/** One emoji under a comment and how many gave it. */
@Serializable
data class ApiReaction(val emoji: String, val count: Int)

@Serializable
data class ApiComment(
    val id: String,
    val stableUid: String,
    val username: String,
    val body: String,
    /** How many gave it a heart (never who), and whether this account did; null from an older backend. */
    val likes: Int? = null,
    val liked: Boolean = false,
    /** The same for the broken heart (given instead of a heart). */
    val dislikes: Int? = null,
    val disliked: Boolean = false,
    /** Which emoji it was given how often (never by whom), the most given first, and this account's. */
    val reactions: List<ApiReaction>? = null,
    val reaction: String? = null,
    /** The comment it answers, if any; none from an older backend. */
    val parentId: String? = null,
    val createdAt: String,
    val updatedAt: String? = null,
    /** Under a dish, signed in: the stars its author gave it (the backend matches them by account). */
    val stars: Int? = null,
)

@Serializable
data class ApiUser(
    val stableUid: String,
    val username: String,
    val webuntisKlasseId: Int? = null,
    val webuntisKlasseName: String? = null,
    val classId: String? = null,
    val isAdmin: Boolean,
    /** Account role: "student" (default), "parent", or "none" (no class is meant for it). */
    val role: String? = null,
    /** Why the account has no class (the backend's ClassNote, e.g. "no_class_found", "shared_person"). */
    val classNote: String? = null,
    /** The class waits for its check at the next sign-in. */
    val classCheckPending: Boolean = false,
)

// ── Auth ─────────────────────────────────────────────────────────────────

@Serializable
data class AuthResponse(
    val token: String,
    val refreshToken: String,
    val user: ApiUser,
)

@Serializable
data class ApiErrorBody(
    val error: String,
    /** A machine-readable reason, where the backend gives one (e.g. "session_revoked"). */
    val code: String? = null,
)

// ── Cafeteria ────────────────────────────────────────────────────────────

@Serializable
data class DishDto(
    val id: String,
    val internalId: String? = null,
    val name: JsonElement,
    /** What comes with it ("Gemüse / Salat", "Fruchtsalat"); none from an older backend. */
    val extras: List<String> = emptyList(),
    /** How many comments it has; null from an older backend. */
    val commentCount: Int? = null,
    /** Why the own school has no lessons on the day of the dish; null on a school day. */
    val noSchool: String? = null,
    val imageUrl: String? = null,
    val tags: List<String> = emptyList(),
    val prepTime: Int = 0,
    val calories: Double? = null,
    val price: Double = 0.0,
    val protein: Double? = null,
    val carbs: Double? = null,
    val fat: Double? = null,
    val allergens: List<String> = emptyList(),
    val isVegetarian: Boolean = false,
    val isVegan: Boolean = false,
    val date: String = "",
)

@Serializable
data class MenuResponse(
    /** false: this school has no menu — the app shows no Mensa at all (backend routes/dishes.ts). */
    val available: Boolean = true,
    val menu: MenuBody,
    /** The breaks the plan waits out (backend utils/mensaSchedule.ts); none from a menu set to manual. */
    val breaks: List<MenuBreak> = emptyList(),
)

/** A stretch without a menu: YYYY-MM-DD, both included, and why ("christmas", "school", "holiday", …). */
@Serializable
data class MenuBreak(
    val start: String,
    val end: String,
    val reason: String = "",
)

@Serializable
data class MenuBody(
    val dishes: List<DishDto> = emptyList(),
    /** The plan's dishes of the days without school, sent apart; none from an older backend. */
    val offDishes: List<DishDto> = emptyList(),
)

@Serializable
data class DishRatingsResponse(
    val ratings: Map<String, Double> = emptyMap(),
    val myRating: Int? = null,
)

/**
 * One event of `/sse/dish-comment-counts`: how many comments dishes have: every dish with
 * comments on connect ([full]), then the one that changed.
 */
@Serializable
data class DishCommentCounts(
    val counts: Map<String, Int> = emptyMap(),
    val full: Boolean = false,
) {
    /** With a later event taken in. */
    fun plus(event: DishCommentCounts): DishCommentCounts =
        if (event.full) event else copy(counts = counts + event.counts)

    /** The dish with its count as it is now; as it came with the menu while none is known. */
    fun on(dish: Dish): Dish {
        val count = counts[dish.id] ?: if (full) 0 else return dish
        return if (count == dish.commentCount) dish else dish.copy(commentCount = count)
    }
}

/** One event of `/sse/dish-ratings`: a dish's ratings right after anyone voted on it. */
@Serializable
data class DishRatingEvent(
    val dishId: String,
    val ratings: Map<String, Double> = emptyMap(),
    val myRating: Int? = null,
)

/**
 * `name` is a plain string OR an object with de/it/en on the wire.
 * Tries a direct string first, then the language in use, then de -> it -> en from the object
 * (web lib/mensa.ts `localized`), else empty string.
 */
fun JsonElement.resolveLocalized(): String {
    (this as? JsonPrimitive)?.let { prim ->
        return prim.contentOrNull ?: ""
    }
    (this as? JsonObject)?.let { obj ->
        for (key in listOf(dev.plattnericus.pokyh.core.i18n.I18n.lang.value.code, "de", "it", "en")) {
            val value = (obj[key] as? JsonPrimitive)?.contentOrNull
            if (!value.isNullOrEmpty()) return value
        }
    }
    return ""
}

fun DishDto.toDomain(baseUrl: String): Dish {
    return Dish(
        id = id,
        name = name.resolveLocalized(),
        extras = extras,
        commentCount = commentCount,
        noSchool = noSchool != null,
        date = date,
        // The backend names its own pictures by path; a dish without one has "". The menu on
        // disk is mapped here too when read back, so payloads saved before still load.
        imageUrl = BackendUrls.resolve(imageUrl, baseUrl),
        price = price,
        allergens = allergens,
        tags = tags,
        // A figure of 0 is one that wasn't entered: the web hides it.
        calories = calories?.takeIf { it > 0 },
        protein = protein?.takeIf { it > 0 },
        carbs = carbs?.takeIf { it > 0 },
        fat = fat?.takeIf { it > 0 },
    )
}

// ── Announcement popups ─────────────────────────────────────────────────

/**
 * An admin-authored popup (`GET /popups/active`). [html] is already rendered from Markdown and
 * sanitised by the backend. The window [startsAt]..[endsAt] is split into [showCount] slots of
 * [slotMs]; the popup is shown at most once per slot. [slotMs] == null means "show once".
 */
@Serializable
data class ApiPopup(
    val id: String,
    val revision: Int,
    val title: String,
    val html: String,
    val showCount: Int,
    val startsAt: String? = null,
    val endsAt: String? = null,
    val slotMs: Long? = null,
    /** The same by language, for the popups the server writes itself; [title] and [html] are then all in one. */
    val texts: Map<String, ApiPopupText>? = null,
    /** Written by the server while something is wrong: it goes by itself once that is over. */
    val automatic: Boolean = false,
)

/** What a popup says in one language. */
@Serializable
data class ApiPopupText(val title: String, val html: String)

@Serializable
data class ApiPopupsResponse(val popups: List<ApiPopup> = emptyList())

/** `GET /webuntis/outage`: what is wrong with WebUntis, or no popup when nothing is. */
@Serializable
data class ApiOutage(val popup: ApiPopup? = null)

// ── Aktivität / Statistiken (GET /users/me/activity) ────────────────────

/** One day of the account's activity: online at all, sign-ins and, with consent, time in POKYH. */
@Serializable
data class ApiActivityDay(
    val date: String, // YYYY-MM-DD
    val active: Boolean = false,
    val logins: Int = 0,
    val activeSeconds: Int = 0,
    val visits: Int = 0,
    val screens: Int = 0,
)

@Serializable
data class ApiActivityTotals(
    val activeDays: Int = 0,
    val logins: Int = 0,
    val activeSeconds: Long = 0,
    val visits: Int = 0,
    val screens: Int = 0,
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
)

@Serializable
data class ApiActivityPlatforms(val phone: Int = 0, val desktop: Int = 0, val app: Int = 0, val web: Int = 0)

@Serializable
data class ApiActivityPage(val page: String, val views: Int = 0)

@Serializable
data class ApiActivityCreated(
    val todosDone: Int = 0,
    val todosOpen: Int = 0,
    val reminders: Int = 0,
    val comments: Int = 0,
    val ratings: Int = 0,
)

/**
 * The account's own activity, as the POKYH server already keeps it (pokyh-backend
 * services/accountActivity.ts): active days and sign-ins from its logs and, only with consent to
 * the personal usage statistics, the time spent. Nothing is measured on the device for this.
 */
/** How long the server keeps what the grid shows: days, or the running school year ([schoolYear]). */
@Serializable
data class ApiActivityRetention(
    val activeDays: Int = 30,
    val usage: Int = 30,
    val schoolYear: Boolean = false,
)

@Serializable
data class ApiAccountActivity(
    val today: String = "",
    val retention: ApiActivityRetention = ApiActivityRetention(),
    val usageConsent: Boolean = false,
    val memberSince: String? = null,
    val days: List<ApiActivityDay> = emptyList(),
    val totals: ApiActivityTotals = ApiActivityTotals(),
    val weekdays: List<Int> = emptyList(),
    val hours: List<Int> = emptyList(),
    val platforms: ApiActivityPlatforms = ApiActivityPlatforms(),
    val pages: List<ApiActivityPage> = emptyList(),
    val created: ApiActivityCreated = ApiActivityCreated(),
)

/** What others did with the account's own posts (`GET /users/me/social`). */
@Serializable
data class ApiSocialItem(
    /** Stable; that of hearts changes with their count, so more hearts are new again. */
    val key: String,
    /** "comment", "reply" or "likes". */
    val kind: String,
    val commentId: String,
    val reminderId: String? = null,
    val dishId: String? = null,
    val title: String = "",
    val author: String? = null,
    val preview: String = "",
    val count: Int = 1,
)

@Serializable
data class ApiSocialFeed(val items: List<ApiSocialItem> = emptyList())

/**
 * `GET /site` (POKYH's own look: the season's [theme]) and `GET`/`PUT /users/me/site` (the account's: whether it
 * does without that, [seasonOff]); in both the style of the drawings, null for an account that never chose one.
 */
@Serializable
data class ApiSiteLook(val artStyle: String? = null, val theme: String? = null, val seasonOff: Boolean? = null)

/**
 * `GET`/`PUT /users/me/notifications`: the kinds by name and whether the account wants them, and what it
 * answered about the checks in the background; null where it wasn't asked, or on a server older than that.
 */
@Serializable
data class ApiNotifyChoices(val kinds: Map<String, Boolean> = emptyMap(), val background: BackgroundAnswer? = null)
