package dev.plattnericus.pokyh.core.notifications

import dev.plattnericus.pokyh.core.i18n.Lang
import dev.plattnericus.pokyh.core.i18n.stringsFor
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeTextTest {
    private fun texts(lang: Lang) = NoticeTexts(stringsFor(lang).notify, lang)
    private val de = texts(Lang.De)
    private val monday = LocalDate.of(2027, 1, 11)

    private fun check(title: String, body: String, text: NoticeText) = assertEquals(NoticeText(title, body), text)

    @Test
    fun `the title is who or what it is about`() {
        check("Anna Berger", "Hat dir eine Nachricht geschickt", de.messages(1, listOf("Anna Berger")))
        check("Mathematik", "Du hast eine neue Note bekommen", de.grades(1, listOf("Mathematik")))
        check("Mathematik fällt aus", "Morgen um 08:00 Uhr", de.cancelled(listOf("Mathematik"), 20270112, 800, monday))
        check("Referat abgeben", "Dein To-do ist jetzt fällig", de.todo("Referat abgeben", dayBefore = false))
        check("Mathetest", "Klassenerinnerung für morgen: Kapitel 3", de.reminder("Mathetest", "Kapitel 3", dayBefore = true))
        check("Schulfest", "Neue Ankündigung", de.news(listOf("Schulfest")))
    }

    @Test
    fun `several from one say so, several from many name them`() {
        check("Anna", "Hat dir 3 Nachrichten geschickt", de.messages(3, listOf("Anna", "Anna", "Anna ")))
        check("2 neue Nachrichten", "Von Anna und Ben", de.messages(2, listOf("Anna", "Ben")))
        check("3 neue Nachrichten", "Von Anna, Ben und Carla", de.messages(3, listOf("Anna", "Ben", "Carla")))
        check("5 neue Nachrichten", "Von Anna, Ben und 3 weitere", de.messages(5, listOf("Anna", "Ben", "C", "D", "E")))
        check("Deutsch", "Du hast 2 neue Noten bekommen", de.grades(2, listOf("Deutsch", "Deutsch")))
        check("2 neue Noten", "In Deutsch und Mathematik", de.grades(2, listOf("Deutsch", "Mathematik")))
        check("2 Stunden fallen aus", "Deutsch", de.cancelled(listOf("Deutsch", "Deutsch"), 20270112, 800, monday))
    }

    @Test
    fun `a push that only knows how many still reads well`() {
        check("Neue Nachricht", "Tippe zum Lesen", de.messages(1))
        check("3 neue Nachrichten", "Tippe, um sie zu lesen", de.messages(3))
        check("Neue Note", "Tippe zum Ansehen", de.grades(1))
        check("Neue Nachricht", "Tippe zum Lesen", de.messages(1, listOf(" ")))
    }

    @Test
    fun `the day is said as people say it`() {
        fun day(date: Int) = de.cancelled(listOf("M"), date, 955, monday).body
        assertEquals(
            listOf("Heute um 09:55 Uhr", "Morgen um 09:55 Uhr", "Freitag um 09:55 Uhr", "Montag, 18.01.27 um 09:55 Uhr"),
            listOf(20270111, 20270112, 20270115, 20270118).map(::day),
        )
    }

    @Test
    fun `every text exists in every language, fits a line and differs from the others`() {
        val all = Lang.entries.map { lang ->
            val t = texts(lang)
            val said = listOf(
                t.messages(1), t.messages(2), t.messages(1, listOf("Anna")), t.messages(2, listOf("Anna")), t.messages(2, listOf("Anna", "Ben")),
                t.grades(1), t.grades(2), t.grades(1, listOf("M")), t.grades(2, listOf("M")), t.grades(2, listOf("M", "D")),
                t.cancelled(listOf("M"), 20270112, 800, monday), t.cancelled(listOf("M", "D"), 20270112, 800, monday),
                t.classreg(1), t.classreg(2), t.classreg(0, 1), t.classreg(0, 2),
                t.todo("T", false), t.todo("T", true), t.reminder("R", "", false), t.reminder("R", "x", false), t.reminder("R", "", true), t.reminder("R", "x", true),
                t.comment("Anna", "Test", ""), t.comment("Anna", null, "Ja"), t.comments(4, listOf("Anna", "Ben")), t.likes(1, ""), t.likes(3, ""),
                t.news(listOf("A")), t.news(listOf("A", "B")), t.news(emptyList(), 1),
            )
            for (n in said) {
                assertTrue("$lang $n", n.title.isNotBlank() && n.body.isNotBlank())
                assertTrue("$lang $n", n.title.length <= 42 && n.body.length <= 48 && !n.body.endsWith("."))
            }
            said
        }
        assertNotEquals(all[0], all[1])
        assertNotEquals(all[1], all[2])
    }
}
