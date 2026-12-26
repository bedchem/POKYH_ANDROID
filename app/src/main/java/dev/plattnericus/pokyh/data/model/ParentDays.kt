package dev.plattnericus.pokyh.data.model

import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.serialization.Serializable

/** How far the registration for a parent-teacher day is, as WebUntis names it. */
@Serializable
enum class ParentDayPhase {
    /** Open: register until [ParentDay.until]. */
    Open,

    /** Appointments are assigned and can still be changed until [ParentDay.until]. */
    Assigned,

    /** Over: WebUntis is assigning the appointments. */
    Waiting,

    /** The appointments are fixed. */
    Done,
}

/**
 * A parent-teacher day ("Sprechtag") of the school. The website has the same rules
 * (lib/parent-days.ts), the server the same reader (src/webuntis/parentDays.ts).
 * Dates are written yyyy-MM-dd, moments yyyy-MM-ddTHH:mm on the school's clock, so they compare as text.
 */
@Serializable
data class ParentDay(
    val id: Long? = null,
    val title: String,
    /** First and last day. */
    val start: String? = null,
    val end: String? = null,
    /** From when one can register. */
    val opens: String? = null,
    /** Until when one can register or change something. */
    val until: String? = null,
    /** Null when only WebUntis' Today page knows it. */
    val phase: ParentDayPhase? = null,
    /** How many registrations the account has for it already. */
    val enrolled: Int = 0,
    /** WebUntis' own sentence about it, in the language of the account there. */
    val note: String = "",
    /** Its page in WebUntis, where one registers. */
    val url: String = "",
) {
    fun isOver(now: String): Boolean = (end ?: start)?.let { it < now.take(10) } ?: false

    /**
     * Worked out by the clock, so an answer from yesterday is right today: once the announced start
     * is there one can register, whether or not WebUntis was asked again.
     */
    fun stateAt(now: String): ParentDayState {
        val over = until != null && now > until
        val open = if (enrolled > 0) ParentDayState.Registered else ParentDayState.Open
        return when (phase) {
            ParentDayPhase.Open -> if (over) ParentDayState.Waiting else open
            ParentDayPhase.Assigned -> ParentDayState.Assigned
            ParentDayPhase.Waiting -> ParentDayState.Waiting
            ParentDayPhase.Done -> ParentDayState.Done
            null -> when {
                opens == null -> ParentDayState.Note
                now < opens -> ParentDayState.Before
                over -> ParentDayState.Waiting
                else -> open
            }
        }
    }

    /**
     * There is something to do in WebUntis, or something only WebUntis shows: the day gets its button.
     * Nobody is sent there for nothing, so a day WebUntis only has a sentence about gets one once
     * WebUntis itself links it (it has a number then).
     */
    fun leadsToUntis(state: ParentDayState): Boolean = when (state) {
        ParentDayState.Open, ParentDayState.Registered, ParentDayState.Assigned, ParentDayState.Done -> true
        ParentDayState.Note -> id != null && note.isNotEmpty()
        ParentDayState.Before, ParentDayState.Waiting -> false
    }

    companion object {
        private val SCHOOL = ZoneId.of("Europe/Rome")
        private val CLOCK = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")

        /** Now on the school's clock, written like the moments above. */
        fun now(): String = ZonedDateTime.now(SCHOOL).format(CLOCK)

        /** [at] on the school's clock. */
        fun onSchoolClock(at: java.time.OffsetDateTime): String = at.atZoneSameInstant(SCHOOL).format(CLOCK)
    }
}

/** What to say about a day now: before its registration, one of WebUntis' phases ([Registered]: still open, but done already), or only what WebUntis says itself. */
enum class ParentDayState { Before, Open, Registered, Assigned, Waiting, Done, Note }
