package dev.plattnericus.pokyh.core.push

import dev.plattnericus.pokyh.core.checks.CheckPart
import dev.plattnericus.pokyh.core.notifications.NotificationKind
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The bodies as backend tests/pushNotices.test.mjs has them. */
class PushNewsTest {
    private val json = Json { ignoreUnknownKeys = true }
    private fun news(text: String) = PushNews.of(json.decodeFromString<PushPayload>(text))

    @Test
    fun `school news say which kind and how many`() {
        assertEquals(
            PushNews.School(NotificationKind.Messages, CheckPart.Messages, 2, changed = false),
            news("""{"kind":"messages","key":"push.messages.new.other","args":["2"],"title":"2 neue Mitteilungen","body":"","url":"/messages","tag":"messages"}"""),
        )
        assertEquals(PushNews.School(NotificationKind.Grades, CheckPart.Grades, 1, changed = false), news("""{"kind":"grades","key":"push.grades.new.one","args":["1"],"title":"Neue Note"}"""))
        assertEquals(PushNews.School(NotificationKind.Classreg, CheckPart.Classreg, 3, changed = true), news("""{"kind":"classreg","key":"push.classreg.changed.other","args":["3"]}"""))
        // Whatever stands there, it is at least one.
        assertEquals(1, (news("""{"kind":"grades","args":["x"]}""") as PushNews.School).count)
    }

    @Test
    fun `what is due opens itself`() {
        assertEquals(PushNews.Due(NotificationKind.Reminders, "r1", "Ausflug", "Jause"), news("""{"kind":"reminders","key":"push.reminder","args":["Ausflug"],"title":"Erinnerung: Ausflug","body":"Jause","url":"/reminders/r1","tag":"reminder-r1"}"""))
        assertEquals(PushNews.Due(NotificationKind.Todos, "t1", "Referat", ""), news("""{"kind":"todos","args":["Referat"],"title":"x","tag":"todo-t1"}"""))
        assertNull(news("""{"kind":"todos","args":["Referat"],"tag":"messages"}"""))
        // A day ahead it is the same to-do, said differently.
        assertEquals(PushNews.Due(NotificationKind.Todos, "t1", "Referat", "", dayBefore = true), news("""{"kind":"todos","key":"push.todo.dayBefore","args":["Referat"],"title":"x","tag":"todo-t1-daybefore"}"""))
        assertNull(news("""{"kind":"todos","args":["Referat"],"tag":"todo--daybefore"}"""))
    }

    @Test
    fun `what others wrote comes worded, and opens the comment`() {
        assertEquals(
            PushNews.Said(NotificationKind.Comments, "c/2", "Ben hat dir geantwortet", "Stimmt", "Ben", "mensa/dish 7+", "c/2", "reply:c/2"),
            news("""{"kind":"comments","key":"push.comment.reply","args":["Ben"],"title":"Ben hat dir geantwortet","body":"Stimmt","url":"/dish/dish%207+/c%2F2","tag":"comment-c/2"}"""),
        )
        val hearts = news("""{"kind":"likes","key":"push.likes.other","args":["5"],"title":"5 Personen gefällt dein Kommentar","body":"Hi","url":"/reminders/r1/c9","tag":"likes-c9"}""") as PushNews.Said
        assertEquals(listOf("likes:c9:5", "reminders/r1", "c9"), listOf(hearts.seen, hearts.route, hearts.comment))
        val said = news("""{"kind":"news","key":"push.news","title":"Schulfest","body":"Neue Ankündigung","url":"/home","tag":"news-ab-12-3"}""") as PushNews.Said
        assertEquals(listOf("ab-12:3", "Schulfest", null), listOf(said.seen, said.who, said.comment))
        assertNull(news("""{"kind":"comments","title":"x","tag":"messages"}"""))
    }

    @Test
    fun `the team's own open where they belong`() {
        assertEquals("mensa-chat", (news("""{"kind":"mensa-request","title":"x","body":"y","url":"/mensa/chat","tag":"mensa-request-1"}""") as PushNews.Team).route)
        assertEquals("mensa", (news("""{"kind":"mensa-request","title":"x","body":"y","url":"/mensa","tag":"mensa-request-1"}""") as PushNews.Team).route)
        assertEquals("moderation-7", (news("""{"kind":"moderation","title":"x","body":"y","url":"/moderation","tag":"moderation-7"}""") as PushNews.Team).tag)
    }

    @Test
    fun `the silent one, the test and what a later server may send`() {
        assertEquals(PushNews.Renew, news("""{"kind":"renew","tag":"renew"}"""))
        assertEquals(PushNews.Plain("Es klappt", "Hallo"), news("""{"kind":"test","title":"Es klappt","body":"Hallo","tag":"test","extra":1}"""))
        assertNull(news("""{"kind":"weather"}"""))
        assertNull(news("{}"))
    }
}
