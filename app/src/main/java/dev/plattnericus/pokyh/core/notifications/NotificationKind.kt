package dev.plattnericus.pokyh.core.notifications

import dev.plattnericus.pokyh.data.model.UserSession
import kotlinx.serialization.Serializable

/**
 * What POKYH can notify about. [wire] is the backend's name for it (`GET /users/me/notifications`),
 * so a choice made here counts on the website and on every other device too.
 */
enum class NotificationKind(val wire: String) {
    Messages("messages"),
    Grades("grades"),
    Cancellations("cancellations"),
    Classreg("classreg"),
    Todos("todos"),
    Reminders("reminders"),
    Comments("comments"),
    Likes("likes"),
    News("news"),
    ;

    /** Before anyone chose: cancelled lessons are off until they are switched on (backend services/notifyPrefs.ts). */
    val onAtFirst: Boolean get() = this != Cancellations

    companion object {
        fun of(wire: String): NotificationKind? = entries.firstOrNull { it.wire == wire }

        /** What the account can get at all: the settings offer nothing else. */
        fun availableTo(session: UserSession?): List<NotificationKind> {
            if (session == null) return emptyList()
            val signedIn = session.apiToken != null
            return entries.filter { kind ->
                when (kind) {
                    Messages, Cancellations -> session.hasUntis
                    // WebUntis' class register: guardians and pupils, not the Digitales Register.
                    Classreg -> session.hasUntis && !session.isRegister
                    Grades -> session.isStudent
                    Todos -> signedIn
                    Reminders -> signedIn && !session.isParent
                    Comments, Likes, News -> signedIn
                }
            }
        }
    }
}

/** The backend's name for the notice a day ahead: a choice kept like the kinds, but none of its own. */
const val DAY_BEFORE = "daybefore"

/** A to-do or class reminder with a time to speak up at. */
data class DueNotice(val id: String, val title: String, val body: String = "", val at: Long)

/**
 * One notification per account and kind at a time: what still waits on the screen and what is new
 * become one, so "Anna Berger" never stands beside "4 new messages".
 */
object NoticeMerge {
    sealed interface Plan {
        /** Nothing changes. */
        data object Leave : Plan

        /** Everything it told about was dealt with elsewhere. */
        data object Cancel : Plan

        /** [quiet]: it only becomes truer (one was read, or a push's "3 new messages" gets its names). */
        data class Show(val ids: List<String>, val quiet: Boolean) : Plan
    }

    /**
     * [listed]: what there is now, unread messages only. [seen]: what was told about before; null on
     * an account's first look, which only takes stock. [shown]: what the notification on the screen is
     * about; null when there is none. [told]: a push rang for the new ones already, without names.
     */
    fun plan(listed: List<String>, seen: Collection<String>?, shown: List<String>?, told: Boolean): Plan {
        if (seen == null) return Plan.Leave
        val known = seen.toHashSet()
        val fresh = listed.filterTo(HashSet()) { it !in known }
        val waiting = shown.orEmpty().toHashSet()
        val now = listed.filter { it in fresh || it in waiting }
        return when {
            // Rung for and swiped away or tapped: the person knows.
            told && shown == null -> Plan.Leave
            told -> if (now.isEmpty()) Plan.Cancel else Plan.Show(now, quiet = true)
            fresh.isNotEmpty() -> Plan.Show(now, quiet = false)
            shown != null && now.size < waiting.size -> if (now.isEmpty()) Plan.Cancel else Plan.Show(now, quiet = true)
            else -> Plan.Leave
        }
    }
}

/**
 * The server's pushes and the looks this phone takes itself find the same things; whichever comes
 * first rings. [toldAt]: a push rang and the app could not look itself, so the next look only adds
 * the names. [rangAt]: a look rang, so the server's push for the same, up to a round later, doesn't.
 */
@Serializable
data class PushNote(val toldAt: Long? = null, val rangAt: Long? = null) {
    fun coversPush(kind: NotificationKind, now: Long): Boolean =
        rangAt != null && now - rangAt in 0..(if (kind == NotificationKind.Messages) ROUND_MS else SLOW_ROUND_MS)

    companion object {
        /** The server's rounds and a little more: messages every 5 minutes, the rest every 30. */
        const val ROUND_MS = 7L * 60_000
        const val SLOW_ROUND_MS = 35L * 60_000
    }
}

/** What is kept as seen: everything listed now plus the newest of what was seen before. */
object SeenList {
    const val KEPT = 400

    fun next(listed: List<String>, stored: List<String>?): List<String> {
        val now = listed.toHashSet()
        return listed.distinct() + stored.orEmpty().filter { it !in now }.take(KEPT)
    }
}

/** The notifications of a list of to-dos or reminders that still have to come. */
object NoticeSchedule {
    const val DAY_MS = 24L * 60 * 60 * 1000

    data class Alarm(val key: String, val notice: DueNotice, val at: Long, val dayBefore: Boolean)

    fun prefix(kind: NotificationKind, account: String) = "${kind.wire}|${account.lowercase()}|"

    fun key(kind: NotificationKind, account: String, id: String, dayBefore: Boolean) = prefix(kind, account) + id + if (dayBefore) "|before" else ""

    /** [due]: when it is due; [ahead]: also a day before, unless that moment has passed. */
    fun alarms(kind: NotificationKind, account: String, notices: List<DueNotice>, due: Boolean, ahead: Boolean, now: Long): List<Alarm> =
        notices.filter { it.at > now }.flatMap { n ->
            listOfNotNull(
                Alarm(key(kind, account, n.id, dayBefore = false), n, n.at, dayBefore = false).takeIf { due },
                Alarm(key(kind, account, n.id, dayBefore = true), n, n.at - DAY_MS, dayBefore = true).takeIf { ahead && n.at - DAY_MS > now },
            )
        }
}
