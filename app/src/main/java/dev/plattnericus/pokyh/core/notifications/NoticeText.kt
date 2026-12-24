package dev.plattnericus.pokyh.core.notifications

import dev.plattnericus.pokyh.core.i18n.Lang
import dev.plattnericus.pokyh.core.i18n.NotifyStrings
import dev.plattnericus.pokyh.core.util.Fmt
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * What a notification says. The title is who or what it is about, the way a chat app names the
 * sender; the line below is a sentence a person would say. Never a grade, and nothing of what a
 * message or a class register entry says: a locked phone shows it to everyone.
 */
data class NoticeText(val title: String, val body: String)

/** Builds them in one language, so every place that notifies says it the same way. */
class NoticeTexts(private val t: NotifyStrings, private val lang: Lang) {
    private companion object {
        /** How many of the many are named. */
        const val NAMED = 3
    }

    /** [senders]: of all [count] new messages; empty when nobody knows yet (a push says only how many). */
    fun messages(count: Int, senders: List<String> = emptyList()): NoticeText {
        val who = named(senders)
        return when {
            who.size == 1 && count <= 1 -> NoticeText(who.first(), t.sentYouOne)
            who.size == 1 -> NoticeText(who.first(), t.sentYouSome(count))
            else -> NoticeText(if (count <= 1) t.newMessage else t.newMessages(count), if (who.isEmpty()) t.tapToRead(count) else t.from(list(who)))
        }
    }

    fun grades(count: Int, subjects: List<String> = emptyList()): NoticeText {
        val which = named(subjects)
        return when {
            which.size == 1 -> NoticeText(which.first(), t.gotGrades(count))
            else -> NoticeText(if (count <= 1) t.newGrade else t.newGrades(count), if (which.isEmpty()) t.tapToSee(count) else t.inSubjects(list(which)))
        }
    }

    fun cancelled(subjects: List<String>, date: Int, startTime: Int, today: LocalDate = LocalDate.now()): NoticeText =
        if (subjects.size == 1) NoticeText(t.isCancelled(subjects.first()), t.at(day(date, today), Fmt.time(startTime)))
        else NoticeText(t.lessonsCancelled(subjects.size), list(named(subjects)))

    /** Only that there are some: what they say is read in the app. */
    fun classreg(added: Int, changed: Int = 0): NoticeText =
        if (added > 0) NoticeText(if (added == 1) t.newClassreg else t.newClassregs(added), t.tapToRead(added))
        else NoticeText(if (changed == 1) t.classregChanged else t.classregsChanged(changed), t.tapToRead(changed))

    fun todo(title: String, dayBefore: Boolean) = NoticeText(title, if (dayBefore) t.todoTomorrow else t.todoNow)

    /** Says that it is the class's reminder: beside a to-do nobody could tell them apart. */
    fun reminder(title: String, body: String, dayBefore: Boolean): NoticeText {
        val what = if (dayBefore) t.classReminderTomorrow else t.classReminder
        return NoticeText(title, if (body.isBlank()) what else "$what: $body")
    }

    /** [preview]: the comment itself, only while the app is open. */
    fun comment(who: String, what: String?, preview: String) = NoticeText(if (what == null) t.replied(who) else t.commented(who, what), preview.ifBlank { t.tapToRead(1) })

    fun comments(count: Int, authors: List<String>) = NoticeText(t.newComments(count), named(authors).let { if (it.isEmpty()) t.tapToRead(count) else t.from(list(it)) })

    fun likes(count: Int, preview: String) = NoticeText(t.liked(count), preview.ifBlank { t.tapToSee(1) })

    fun news(titles: List<String>, count: Int = titles.size): NoticeText {
        val which = named(titles)
        return if (count <= 1 && which.size == 1) NoticeText(which.first(), t.newNews)
        else NoticeText(if (count <= 1) t.newNews else t.newNewsMany(count), if (which.isEmpty()) t.tapToRead(count) else list(which))
    }

    private fun named(names: List<String>) = names.map(String::trim).filter(String::isNotEmpty).distinct()

    /** "Anna, Ben und Carla"; of more than three "Anna, Ben und 2 weitere". */
    private fun list(names: List<String>): String = when {
        names.size <= NAMED -> if (names.size < 2) names.joinToString() else names.dropLast(1).joinToString(", ") + " ${t.and} " + names.last()
        else -> t.andMore(names.take(NAMED - 1).joinToString(", "), names.size - NAMED + 1)
    }

    /** "Heute", "Morgen", within the week the day's name, further away with its date. */
    private fun day(date: Int, today: LocalDate): String {
        val day = runCatching { LocalDate.of(date / 10_000, date / 100 % 100, date % 100) }.getOrNull() ?: return Fmt.dateShort(date)
        val name = day.dayOfWeek.getDisplayName(TextStyle.FULL, lang.locale).replaceFirstChar { it.titlecase(lang.locale) }
        return when (day.toEpochDay() - today.toEpochDay()) {
            0L -> t.today
            1L -> t.tomorrowDay
            in 2L..6L -> name
            else -> "$name, ${Fmt.dateShort(date)}"
        }
    }
}
