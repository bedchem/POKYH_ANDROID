package dev.plattnericus.pokyh.ui.parentdays

import dev.plattnericus.pokyh.core.i18n.Strings
import dev.plattnericus.pokyh.core.parentdays.ParentDaysStore.Coming
import dev.plattnericus.pokyh.data.model.ParentDay
import dev.plattnericus.pokyh.data.model.ParentDayState
import java.time.LocalDate

/** What is written about a parent-teacher day, in the language of the app. */
internal object ParentDayTexts {

    private fun date(value: String?): LocalDate? = value?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }

    /** What a line says, and what it is about. */
    data class Line(val label: String, val value: String)

    /** "16. Jan" */
    private fun short(value: String, s: Strings): String = date(value)?.let { s.common.dayMonthShort(it.dayOfMonth, it.monthValue) } ?: value

    /** "16. Jan, 00:30 Uhr" */
    private fun shortMoment(value: String, s: Strings): String = value.drop(11).let { if (it.isEmpty() || it == "00:00") short(value, s) else "${short(value, s)}, ${s.parentDays.clock(it)}" }

    /** "Sa, 16. Januar, 00:30 Uhr". Midnight is how a day without a time is written. */
    fun moment(value: String, s: Strings): String {
        val d = date(value) ?: return value
        val time = value.drop(11)
        val day = s.parentDays.weekdayDay(s.common.weekdaysShort[d.dayOfWeek.ordinal], s.common.dayMonth(d.dayOfMonth, d.monthValue)).replaceFirstChar { it.uppercase() }
        return if (time.isEmpty() || time == "00:00") day else "$day, ${s.parentDays.clock(time)}"
    }

    /** The date on the card on Home, kept in one line: "25.–26. Jän"; null without one. */
    fun cardDate(d: ParentDay, s: Strings): String? {
        val from = date(d.start) ?: return null
        val to = date(d.end)?.takeIf { it > from }
        val text = when {
            to == null -> short(d.start!!, s)
            from.month == to.month && from.year == to.year -> "${s.parentDays.dayNumber(from.dayOfMonth)}–${short(d.end!!, s)}"
            else -> "${short(d.start!!, s)} – ${short(d.end!!, s)}"
        }
        return text.replace(' ', '\u00A0').replace("–", "\u2060–\u2060")
    }

    /** "25.–26. Januar", "31. Januar – 1. Februar"; [full] with the weekdays. */
    fun range(d: ParentDay, s: Strings, full: Boolean = false): String {
        val from = date(d.start) ?: return ""
        val to = date(d.end)?.takeIf { it > from } ?: from
        val c = s.common
        val t = s.parentDays
        fun named(day: LocalDate, text: String) = if (full) t.weekdayDay(c.weekdaysShort[day.dayOfWeek.ordinal], text) else text
        val last = named(to, c.dayMonth(to.dayOfMonth, to.monthValue))
        val text = when {
            from == to -> last
            from.month == to.month && from.year == to.year -> named(from, t.dayNumber(from.dayOfMonth)) + (if (full) " – " else "–") + last
            else -> named(from, c.dayMonth(from.dayOfMonth, from.monthValue)) + " – " + last
        }
        return text.replaceFirstChar { it.uppercase() }
    }

    /** When it is and how far the registration is, one line each. */
    fun lines(d: ParentDay, state: ParentDayState, s: Strings): List<Line> {
        val t = s.parentDays
        val until = d.until?.let { moment(it, s) }
        val rest = when (state) {
            ParentDayState.Before -> listOfNotNull(Line(t.opensLabel, moment(d.opens.orEmpty(), s)), until?.let { Line(t.untilLabel, it) })
            ParentDayState.Open -> listOf(if (until != null) Line(t.openUntilLabel, until) else Line(t.registration, t.open))
            ParentDayState.Registered -> listOfNotNull(Line(t.registration, t.registered), until?.let { Line(t.openUntilLabel, it) })
            ParentDayState.Assigned -> listOfNotNull(Line(t.appointments, t.assigned), until?.let { Line(t.changeLabel, it) })
            ParentDayState.Waiting -> listOf(Line(t.registration, if (d.enrolled > 0) t.waitingRegistered else t.waiting))
            ParentDayState.Done -> listOf(Line(t.appointments, t.done))
            ParentDayState.Note -> listOf(Line(t.registration, d.note))
        }
        return (listOf(Line(t.whenLabel, range(d, s, full = true))) + rest).filter { it.value.isNotBlank() }
    }

    /** The button's words; null where there is nothing to do in WebUntis ([ParentDay.leadsToUntis]). */
    fun action(d: ParentDay, state: ParentDayState, s: Strings): String? = if (!d.leadsToUntis(state)) null else when (state) {
        ParentDayState.Open -> s.parentDays.register
        ParentDayState.Registered -> s.parentDays.seeRegistration
        ParentDayState.Assigned -> s.parentDays.change
        ParentDayState.Done -> s.parentDays.see
        ParentDayState.Note -> s.parentDays.openUntis
        ParentDayState.Before, ParentDayState.Waiting -> null
    }

    /** The card on Home: one day under the name WebUntis has for it, or how many there are. The time of day only matters on the day itself. */
    fun notice(days: List<Coming>, today: String, s: Strings): Line {
        val t = s.parentDays
        val one = days.singleOrNull()
        val at = { value: String -> if (value.take(10) == today) shortMoment(value, s) else short(value, s) }
        if (one != null) return Line(
            one.day.title,
            when (one.state) {
                ParentDayState.Before -> t.fromShort(at(one.day.opens.orEmpty()))
                ParentDayState.Open -> one.day.until?.let { t.untilShort(at(it)) } ?: t.openShort
                ParentDayState.Registered -> t.registeredShort
                ParentDayState.Assigned -> t.assignedShort
                ParentDayState.Waiting -> t.waitingShort
                ParentDayState.Done -> t.doneShort
                ParentDayState.Note -> one.day.note
            },
        )
        val next = days.firstOrNull { it.day.start != null && it.day.start >= today }?.day?.start
        return Line(
            t.viewAll,
            when {
                days.any { it.state == ParentDayState.Open } -> t.manyOpen(days.size)
                next != null -> t.manyNext(days.size, short(next, s))
                else -> t.many(days.size)
            },
        )
    }
}
