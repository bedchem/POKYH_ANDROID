package dev.plattnericus.pokyh.core.checks

import dev.plattnericus.pokyh.core.notifications.NotificationKind
import java.time.DayOfWeek
import java.time.Instant
import java.time.Month
import java.time.ZoneId
import kotlinx.serialization.Serializable

/**
 * One thing a look at an account asks for. Each has its own clock: what is cheap and urgent comes
 * round often, what costs a request per subject rarely. [minutes]: how old the last answer may
 * get on a school day.
 */
enum class CheckPart(val minutes: Long, val needsBackend: Boolean) {
    Messages(15, false),
    Lessons(30, false),
    Grades(120, false),
    Classreg(60, false),
    Todos(60, true),
    Reminders(60, true),
    Social(60, true),
    News(60, true),
    ;

    companion object {
        /** The parts behind the kinds that are switched on. */
        fun behind(on: (NotificationKind) -> Boolean): Set<CheckPart> = buildSet {
            if (on(NotificationKind.Messages)) add(Messages)
            if (on(NotificationKind.Cancellations)) add(Lessons)
            if (on(NotificationKind.Grades)) add(Grades)
            if (on(NotificationKind.Classreg)) add(Classreg)
            if (on(NotificationKind.Todos)) add(Todos)
            if (on(NotificationKind.Reminders)) add(Reminders)
            if (on(NotificationKind.Comments) || on(NotificationKind.Likes)) add(Social)
            if (on(NotificationKind.News)) add(News)
        }
    }
}

/** When an account is looked at: nothing at night, less at the weekend and in summer. */
object CheckPlan {
    /** The night, in minutes since midnight. */
    private const val NIGHT_START = 22 * 60 + 30
    private const val NIGHT_END = 6 * 60

    /** The system is early or late by a little; a part this close to due is taken along. */
    private const val SLACK_MS = 90_000L

    /** Every look at a register account signs in through the backend: not more often than this. */
    const val REGISTER_MINUTES = 60L

    /** What the server's push tells of is looked at only in case one got lost. */
    const val PUSHED_MINUTES = 360L

    fun isNight(now: Instant, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val t = now.atZone(zone).toLocalTime()
        val minutes = t.hour * 60 + t.minute
        return minutes >= NIGHT_START || minutes < NIGHT_END
    }

    private fun stretch(now: Instant, zone: ZoneId): Long {
        val d = now.atZone(zone).toLocalDate()
        return when {
            d.month == Month.JULY || d.month == Month.AUGUST -> 4
            d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY -> 2
            else -> 1
        }
    }

    /** The parts of [wanted] whose last answer is too old by now. */
    fun due(wanted: Set<CheckPart>, last: Map<CheckPart, Long>, now: Instant, atLeastMinutes: Long = 0, zone: ZoneId = ZoneId.systemDefault(), pushed: Set<CheckPart> = emptySet()): Set<CheckPart> {
        val stretch = stretch(now, zone)
        return wanted.filterTo(HashSet()) { part ->
            val seen = last[part] ?: return@filterTo true
            val age = now.toEpochMilli() - seen
            // A clock set back must not stop the checks until it has caught up.
            age < 0 || age + SLACK_MS >= maxOf(part.minutes, atLeastMinutes, if (part in pushed) PUSHED_MINUTES else 0) * stretch * 60_000
        }
    }
}

/** What is remembered about an account's checks between two runs. No names, no contents. */
@Serializable
data class CheckState(
    val answered: Map<CheckPart, Long> = emptyMap(),
    val lastLook: Long? = null,
    val problem: Problem? = null,
    /** Sign-ins that failed in a row for a reason of the school's server. */
    val failures: Int = 0,
    val pausedUntil: Long? = null,
) {
    /** Why an account isn't looked at until the person does something. */
    @Serializable
    enum class Problem {
        /** WebUntis wants the authenticator app's code, which only the person has. */
        NeedsCode,

        /** The password was refused: typed in again, the checks go on. */
        Refused,

        /** Without WebUntis there is nothing to look for. */
        NoUntis,
    }

    enum class Outcome { Looked, Offline, Refused, NeedsCode, Unavailable }

    fun isPaused(now: Long): Boolean {
        if (problem != null) return true
        val until = pausedUntil ?: return false
        // Never longer than a day, also when the clock was turned back meanwhile.
        return now < until && until - now <= LONGEST_PAUSE_MS
    }

    /**
     * What a look came to. Offline counts for nothing: the next run tries again. A server that
     * turns the sign-in down for its own reasons is left alone for an hour, then two, four …
     */
    fun after(outcome: Outcome, parts: Set<CheckPart>, now: Long): CheckState = when (outcome) {
        Outcome.Looked -> copy(answered = answered + parts.associateWith { now }, lastLook = now, failures = 0, pausedUntil = null)
        Outcome.Offline -> this
        Outcome.Unavailable -> {
            val n = minOf(failures + 1, 10)
            copy(lastLook = now, failures = n, pausedUntil = now + minOf(LONGEST_PAUSE_MS, HOUR_MS shl (n - 1)))
        }
        Outcome.Refused -> copy(lastLook = now, problem = Problem.Refused)
        Outcome.NeedsCode -> copy(lastLook = now, problem = Problem.NeedsCode)
    }

    companion object {
        private const val HOUR_MS = 60L * 60 * 1000
        private const val LONGEST_PAUSE_MS = 24 * HOUR_MS
    }
}
