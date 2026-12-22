package dev.plattnericus.pokyh.core.notifications

import dev.plattnericus.pokyh.data.model.UserSession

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

/** A to-do or class reminder with a time to speak up at. */
data class DueNotice(val id: String, val title: String, val body: String = "", val at: Long)

/** How many new things become how many notifications: one says itself, several come as one. */
object NotificationBatch {
    /** How many of the many are named. */
    const val NAMED = 3

    sealed interface Plan<out T> {
        data object None : Plan<Nothing>
        data class One<T>(val item: T) : Plan<T>
        data class Many<T>(val count: Int, val first: List<T>) : Plan<T>
    }

    /** [firstLook]: nothing was seen before, so an account's first look only takes stock. */
    fun <T> plan(fresh: List<T>, firstLook: Boolean): Plan<T> = when {
        firstLook || fresh.isEmpty() -> Plan.None
        fresh.size == 1 -> Plan.One(fresh.first())
        else -> Plan.Many(fresh.size, fresh.take(NAMED))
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

    /** [due]: when it is due; [ahead]: also a day before, unless that moment has passed. */
    fun alarms(kind: NotificationKind, account: String, notices: List<DueNotice>, due: Boolean, ahead: Boolean, now: Long): List<Alarm> =
        notices.filter { it.at > now }.flatMap { n ->
            val key = prefix(kind, account) + n.id
            listOfNotNull(
                Alarm(key, n, n.at, dayBefore = false).takeIf { due },
                Alarm("$key|before", n, n.at - DAY_MS, dayBefore = true).takeIf { ahead && n.at - DAY_MS > now },
            )
        }
}
