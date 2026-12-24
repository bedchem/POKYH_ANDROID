package dev.plattnericus.pokyh.core.push

import dev.plattnericus.pokyh.core.checks.CheckPart
import dev.plattnericus.pokyh.core.notifications.NotificationKind
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import java.net.URLDecoder
import kotlinx.serialization.Serializable

/** This phone's address at Google's push service for one account, and what goes with it. */
@Serializable
data class PushAddress(
    val url: String,
    val p256dh: String,
    val auth: String,
    /** The server's key it was made with: another server key needs another address. */
    val key: String,
    /** When the server last got it; null: not yet. */
    val handedOver: Long? = null,
)

/** A push as the server sends it to the app (backend services/pushNotices.ts appBody). */
@Serializable
data class PushPayload(
    val kind: String = "",
    val key: String? = null,
    val args: List<String> = emptyList(),
    val title: String = "",
    val body: String = "",
    val url: String = "",
    val tag: String = "",
)

/** What a push asks of the app. What the school and the clock bring it words itself. */
sealed interface PushNews {
    /** WebUntis has ended the session the server was given: sign in again and hand over a new one. Nothing is shown. */
    data object Renew : PushNews

    /** [count] new ones at school; [part]: what to look at to say from whom. */
    data class School(val kind: NotificationKind, val part: CheckPart, val count: Int, val changed: Boolean) : PushNews

    /** A to-do or class reminder whose time has come, or comes in a day ([dayBefore]). */
    data class Due(val kind: NotificationKind, val id: String, val title: String, val body: String, val dayBefore: Boolean = false) : PushNews

    /**
     * What others wrote or did, already worded by the server in the app's language. [seen]: its name
     * in the app's own list of what was told about. [who]: its author, or an announcement's title.
     */
    data class Said(
        val kind: NotificationKind, val item: String, val title: String, val body: String, val who: String,
        val route: String, val comment: String?, val seen: String,
    ) : PushNews

    /** From POKYH's team to this account, whatever is switched off: a warning, an answer about the Mensa. */
    data class Team(val tag: String, val title: String, val body: String, val route: String) : PushNews

    /** The settings' "send test". */
    data class Plain(val title: String, val body: String) : PushNews

    companion object {
        /** What the tag of a day-before push ends with. */
        private const val AHEAD = "-daybefore"

        /** Null for a kind this version doesn't know. */
        fun of(p: PushPayload): PushNews? {
            fun school(kind: NotificationKind, part: CheckPart) =
                School(kind, part, p.args.firstOrNull()?.toIntOrNull()?.coerceAtLeast(1) ?: 1, changed = ".changed." in p.key.orEmpty())
            fun due(kind: NotificationKind, prefix: String): Due? {
                val id = p.tag.removePrefix(prefix).takeIf { it != p.tag }?.removeSuffix(AHEAD)?.ifEmpty { null } ?: return null
                return Due(kind, id, p.args.firstOrNull()?.ifBlank { null } ?: p.title, p.body, dayBefore = p.tag.endsWith(AHEAD))
            }
            // "/reminders/<id>/<comment>" or "/dish/<id>/<comment>" (backend pushNotices.ts appLink).
            val path = p.url.split('/').drop(1).map { part -> runCatching { URLDecoder.decode(part.replace("+", "%2B"), "UTF-8") }.getOrDefault("") }
            fun said(kind: NotificationKind, prefix: String, seen: (String) -> String): Said? {
                val item = p.tag.removePrefix(prefix).takeIf { it != p.tag }?.ifEmpty { null } ?: return null
                val route = when (path.firstOrNull()) {
                    "reminders" -> path.getOrNull(1)?.ifEmpty { null }?.let(PokyhDestinations::reminderDetail)
                    "dish" -> path.getOrNull(1)?.ifEmpty { null }?.let(PokyhDestinations::dishDetail)
                    else -> null
                }
                val who = if (kind == NotificationKind.News) p.title else p.args.firstOrNull().orEmpty()
                return Said(kind, item, p.title, p.body, who, route ?: PokyhDestinations.HOME, path.getOrNull(2)?.ifEmpty { null }, seen(item))
            }
            return when (p.kind) {
                "renew" -> Renew
                "messages" -> school(NotificationKind.Messages, CheckPart.Messages)
                "grades" -> school(NotificationKind.Grades, CheckPart.Grades)
                "classreg" -> school(NotificationKind.Classreg, CheckPart.Classreg)
                "todos" -> due(NotificationKind.Todos, "todo-")
                "reminders" -> due(NotificationKind.Reminders, "reminder-")
                "comments" -> said(NotificationKind.Comments, "comment-") { id -> (if (p.key == "push.comment.reply") "reply:" else "comment:") + id }
                "likes" -> said(NotificationKind.Likes, "likes-") { id -> "likes:$id:${p.args.firstOrNull().orEmpty()}" }
                // "news-<id>-<revision>", in the app's list "<id>:<revision>" (popupKey).
                "news" -> said(NotificationKind.News, "news-") { id -> id.substringBeforeLast('-') + ":" + id.substringAfterLast('-') }
                "moderation" -> Team(p.tag, p.title, p.body, PokyhDestinations.HOME)
                "mensa-request" -> Team(p.tag, p.title, p.body, if (p.url == "/mensa/chat") PokyhDestinations.MENSA_CHAT else PokyhDestinations.MENSA)
                "test" -> Plain(p.title, p.body)
                else -> null
            }
        }
    }
}
