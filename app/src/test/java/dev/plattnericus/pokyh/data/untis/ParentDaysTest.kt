package dev.plattnericus.pokyh.data.untis

import dev.plattnericus.pokyh.core.i18n.StringsDe
import dev.plattnericus.pokyh.core.i18n.StringsEn
import dev.plattnericus.pokyh.core.i18n.StringsIt
import dev.plattnericus.pokyh.core.parentdays.ParentDaysStore.Coming
import dev.plattnericus.pokyh.data.json.JsonDyn
import dev.plattnericus.pokyh.data.model.ParentDay
import dev.plattnericus.pokyh.data.model.ParentDayPhase
import dev.plattnericus.pokyh.data.model.ParentDayState
import dev.plattnericus.pokyh.ui.parentdays.ParentDayTexts
import dev.plattnericus.pokyh.ui.parentdays.ParentDayTexts.Line
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same cases as the server's reader (pokyh-backend, tests/parentDays.test.mjs) and the website's rules (tests/parent-days.test.mjs). */
class ParentDaysTest {

    private class Entry(val title: String, val range: String, val note: String, val link: String = "")

    // The Today page as it was on 2026-12-26, three weeks before the registration.
    private fun page(vararg entries: Entry): String = "<div><h1>Heute <span class=\"dimmed\">26.12.2026</span></h1></div><div><form id=\"llco\">" +
        entries.joinToString("") {
            """
  <div class="message pd-message">
    <div class="pd-container"><div class="pd-circle pd-icon"></div></div>
    <a class="float-left pd-text"${it.link}>
      <span class="label">${it.title}</span>
      <span class="dimmed"> ${it.range}</span><br/>
      <span class="dimmed">${it.note}</span>
    </a>
    <div class="clear"></div>
    <div class="pd-arrow"></div>
  </div>"""
        } + "<div id=\"messageOfDayList\"></div></form></div>"

    private fun fullTime(note: String = "Die Anmeldephase beginnt am 16.01.2027 00:30", range: String = "25.01.2027 - 26.01.2027", link: String = "") =
        Entry("Elternsprechtag f&uuml;r VOLLZEITKLASSEN (nicht für Lehrlinge)", range, note, link)

    private val soon = ParentDay(
        title = "Elternsprechtag für VOLLZEITKLASSEN (nicht für Lehrlinge)",
        start = "2027-01-25",
        end = "2027-01-26",
        opens = "2027-01-16T00:30",
        note = "Die Anmeldephase beginnt am 16.01.2027 00:30",
    )

    @Test fun `the Today page says title, days and when the registration starts`() {
        assertEquals(listOf(soon), ParentDaysReader.onPage(page(fullTime())))
    }

    @Test fun `several entries, and none`() {
        val two = ParentDaysReader.onPage(page(fullTime(), Entry("Sprechtag Lehrlinge", "03.02.2027", "Die Anmeldephase beginnt am 20.01.2027 08:00")))!!
        assertEquals(listOf("2027-01-25", "2027-02-03"), two.map { it.start })
        assertEquals(listOf("2027-01-26", "2027-02-03"), two.map { it.end })
        assertEquals("2027-01-20T08:00", two[1].opens)
        assertEquals(emptyList<ParentDay>(), ParentDaysReader.onPage(page()))
    }

    /** WebUntis writes class="anonymous" around the page whether someone is signed in or not (seen on 2026-12-26). */
    @Test fun `the anonymous wrapper does not hide the days`() {
        val signedOut = "<div><h1>Heute</h1></div><div class=\"anonymous\"><form id=\"llco\"><div id=\"messageOfDayList\"></div></form></div>"
        assertEquals(emptyList<ParentDay>(), ParentDaysReader.onPage(signedOut))
        val signedIn = signedOut.replace("<form id=\"llco\">", "<form id=\"llco\"><div class=\"message pd-message\"><a class=\"float-left pd-text\"><span class=\"label\">Elternsprechtag</span><span class=\"dimmed\"> 25.01.2027 - 26.01.2027</span></a></div>")
        assertEquals("2027-01-25", ParentDaysReader.onPage(signedIn)!!.single().start)
    }

    @Test fun `another page is unknown, not none`() {
        assertNull(ParentDaysReader.onPage("<html><body>Login</body></html>"))
        assertNull(ParentDaysReader.onPage(""))
    }

    @Test fun `once one can register the entry has its address`() {
        val note = "Hier können Sie sich bis 24.01.2027 23:59 zum Sprechtag anmelden"
        listOf(
            " href=\"/parent-teacher-day/42\"",
            " href=\"#parentsday/parentview?x=1&amp;selId=42\"",
            " onclick=\"untis.go('parentsday/parentview?selId=42')\"",
        ).forEach { link ->
            val day = ParentDaysReader.onPage(page(fullTime(note = note, link = link)))!!.single()
            assertEquals(42L, day.id)
            // The sentence is WebUntis' own to say: it is no beginning.
            assertNull(day.opens)
            assertEquals(note, day.note)
        }
    }

    @Test fun `accounts in other languages`() {
        fun read(range: String, note: String) = ParentDaysReader.onPage(page(Entry("X", range, note)))!!.single().let { listOf(it.start, it.end, it.opens, it.until) }
        assertEquals(listOf("2027-01-25", "2027-01-26", "2027-01-16T00:30", null), read("25/01/2027 - 26/01/2027", "La fase di iscrizione inizia il 16/01/2027 00:30"))
        assertEquals(listOf("2027-02-05", "2027-02-05", "2027-02-03T08:00", null), read("05/02/2027", "Registration starts on 03/02/2027 08:00"))
        assertEquals(listOf("2027-01-25", "2027-01-26", "2027-01-06T13:30", null), read("1/25/2027 - 1/26/2027", "The registration phase begins at 1/6/2027 1:30 PM"))
        assertEquals(listOf("2027-01-25", "2027-01-26", "2027-01-16T00:30", null), read("2027-01-25 - 2027-01-26", "Registration opens 2027-01-16 00:30"))
        assertEquals(
            listOf("2027-01-25", "2027-01-25", "2027-01-16T00:30", "2027-01-20T12:00"),
            read("25.01.2027", "Die Anmeldephase beginnt am 16.01.2027 00:30 und endet am 20.01.2027 12:00"),
        )
    }

    @Test fun `a sentence that is not understood is passed on, never guessed at`() {
        val said = "Die Anmeldephase ist vorbei. Die Zuteilung wird demnächst hier veröffentlicht."
        val over = ParentDaysReader.onPage(page(fullTime(note = said)))!!.single()
        assertEquals(listOf(null, null, said), listOf(over.opens, over.until, over.note))
        val odd = ParentDaysReader.onPage(page(fullTime(range = "31.02.2027", note = "")))!!.single()
        assertEquals(listOf(null, null, null), listOf(odd.start, odd.end, odd.opens))
    }

    private fun api(status: String, until: String = "2027-01-22T12:00:00") = ParentDaysReader.listed(
        JsonDyn.parse(
            """{"parentTeacherDayDashboardDtos":[{"id":42,"title":"Elternsprechtag","status":"$status","enrolled":0,
            "startDateTime":"2027-01-25T14:00:00","endDateTime":"2027-01-26T18:00:00","endOfRegistrationDateTime":"$until"}]}""",
        ),
    )!!.single()

    @Test fun `the API says how far the registration is`() {
        val open = "PARENT_STUDENT_TEACHERSELECTION_OR_APPOINTMENTSELECTION"
        assertEquals(
            ParentDay(id = 42, title = "Elternsprechtag", start = "2027-01-25", end = "2027-01-26", until = "2027-01-22T12:00", phase = ParentDayPhase.Open),
            api(open),
        )
        assertEquals(ParentDayPhase.Assigned to "2027-01-25T14:00", api("PARENT_STUDENT_REWORK_PHASE").let { it.phase to it.until })
        assertEquals(ParentDayPhase.Waiting, api("PARENT_STUDENT_OPTIMIZATION").phase)
        assertEquals(ParentDayPhase.Done, api("PARENT_STUDENT_FINISHED").phase)
        assertNull(api("TEACHER_BEFORE").phase)
        // A time with a zone, on the school's clock.
        assertEquals("2027-01-22T12:00", api(open, until = "2027-01-22T11:00:00Z").until)
        assertEquals("2027-01-22T12:00", api(open, until = "2027-01-22T12:00:00+0100").until)
        assertEquals(emptyList<ParentDay>(), ParentDaysReader.listed(JsonDyn.parse("""{"parentTeacherDayDashboardDtos":[]}""")))
        assertNull(ParentDaysReader.listed(JsonDyn.parse("""{"errorCode":"INTERNAL_ERROR"}""")))
    }

    @Test fun `both together have each day once, the API first, in order`() {
        val listed = soon.copy(id = 42, opens = null, until = "2027-01-22T12:00", phase = ParentDayPhase.Open, note = "")
        assertEquals(listOf(listed.copy(note = soon.note)), ParentDaysReader.joined(listOf(listed), listOf(soon)))
        val other = soon.copy(title = "Sprechtag Lehrlinge", start = "2027-01-20", end = "2027-01-20")
        assertEquals(listOf("Sprechtag Lehrlinge", soon.title), ParentDaysReader.joined(listOf(listed), listOf(soon, other)).map { it.title })
        assertEquals(soon.opens, ParentDaysReader.joined(listOf(listed.copy(phase = null, until = null)), listOf(soon)).single().opens)
    }

    @Test fun `where one registers`() {
        assertEquals("https://lbs-brixen.webuntis.com/parent-teacher-day/42?school=lbs-brixen", ParentDaysReader.address("https://lbs-brixen.webuntis.com/WebUntis", "lbs-brixen", 42))
        assertEquals("https://nessa.webuntis.com/today?school=gym", ParentDaysReader.address("https://nessa.webuntis.com/WebUntis", "gym", null))
    }

    @Test fun `the clock moves a day on without WebUntis being asked again`() {
        assertEquals(ParentDayState.Before, soon.stateAt("2027-01-16T00:29"))
        assertEquals(ParentDayState.Open, soon.stateAt("2027-01-16T00:30"))
        val until = soon.copy(until = "2027-01-22T12:00")
        assertEquals(ParentDayState.Open, until.stateAt("2027-01-22T12:00"))
        assertEquals(ParentDayState.Waiting, until.stateAt("2027-01-22T12:01"))
        assertEquals(ParentDayState.Waiting, until.copy(phase = ParentDayPhase.Open).stateAt("2027-01-23T08:00"))
        assertEquals(ParentDayState.Note, soon.copy(opens = null).stateAt("2027-01-16T00:30"))
        assertFalse(soon.isOver("2027-01-26T23:59"))
        assertTrue(soon.isOver("2027-01-27T00:00"))
        assertFalse(soon.copy(start = null, end = null).isOver("2030-01-01T00:00"))
    }

    @Test fun `the button is there only where there is something to do in WebUntis`() {
        val withButton = { day: ParentDay -> ParentDayState.entries.filter { ParentDayTexts.action(day, it, StringsDe) != null } }
        val always = listOf(ParentDayState.Open, ParentDayState.Registered, ParentDayState.Assigned, ParentDayState.Done)
        assertEquals(always, withButton(soon))
        // Only a sentence: no reason to go there, until WebUntis links the day itself.
        assertEquals(always + ParentDayState.Note, withButton(soon.copy(id = 42)))
        assertEquals(always, withButton(soon.copy(id = 42, note = "")))
    }

    @Test fun `whoever has registered is not asked to again`() {
        val json = """{"parentTeacherDayDashboardDtos":[{"id":42,"title":"Elternsprechtag","status":"PARENT_STUDENT_TEACHERSELECTION_OR_APPOINTMENTSELECTION","enrolled":3,
            "startDateTime":"2027-01-25T14:00:00","endDateTime":"2027-01-26T18:00:00","endOfRegistrationDateTime":"2027-01-22T12:00:00"}]}"""
        val mine = ParentDaysReader.joined(ParentDaysReader.listed(JsonDyn.parse(json))!!, listOf(soon.copy(title = "Elternsprechtag"))).single()
        assertEquals(3, mine.enrolled)
        assertEquals(ParentDayState.Registered, mine.stateAt("2027-01-20T08:00"))
        assertEquals(ParentDayState.Waiting, mine.stateAt("2027-01-22T12:01"))
        assertEquals("Du bist angemeldet", ParentDayTexts.notice(listOf(Coming(mine, ParentDayState.Registered)), "2027-01-20", StringsDe).value)
        assertEquals("Du bist angemeldet, die Termine folgen", ParentDayTexts.lines(mine, ParentDayState.Waiting, StringsDe).last().value)
    }

    @Test fun `what is written, in every language`() {
        assertEquals("25.–26. Januar", ParentDayTexts.range(soon, StringsDe))
        assertEquals("25–26 gennaio", ParentDayTexts.range(soon, StringsIt))
        assertEquals("25–26 January", ParentDayTexts.range(soon, StringsEn))
        assertEquals("Mo, 25. – Di, 26. Januar", ParentDayTexts.range(soon, StringsDe, full = true))
        assertEquals("Lun 25 – mar 26 gennaio", ParentDayTexts.range(soon, StringsIt, full = true))
        assertEquals("31. Januar – 1. Februar", ParentDayTexts.range(soon.copy(start = "2027-01-31", end = "2027-02-01"), StringsDe))
        assertEquals("Wed 3 February", ParentDayTexts.range(soon.copy(start = "2027-02-03", end = "2027-02-03"), StringsEn, full = true))
        assertEquals("", ParentDayTexts.range(soon.copy(start = null, end = null), StringsDe))

        val before = Coming(soon, ParentDayState.Before)
        val open = Coming(soon.copy(until = "2027-01-22T12:00"), ParentDayState.Open)
        val later = Coming(soon.copy(start = "2027-02-03", end = "2027-02-03"), ParentDayState.Before)
        // The card on Home: the name is the one WebUntis has.
        assertEquals(Line(soon.title, "Anmelden ab 16. Jän"), ParentDayTexts.notice(listOf(before), "2026-12-26", StringsDe))
        assertEquals(Line(soon.title, "Anmelden bis 22. Jän"), ParentDayTexts.notice(listOf(open), "2027-01-17", StringsDe))
        assertEquals("Anmelden bis 22. Jän, 12:00 Uhr", ParentDayTexts.notice(listOf(open), "2027-01-22", StringsDe).value)
        assertEquals(Line(soon.title, "Register until 22 Jan"), ParentDayTexts.notice(listOf(open), "2027-01-17", StringsEn))
        assertEquals("2 stehen an, Anmeldung offen", ParentDayTexts.notice(listOf(open, later), "2027-01-17", StringsDe).value)
        assertEquals("2 stehen an, der nächste am 3. Feb", ParentDayTexts.notice(listOf(before, later), "2027-01-26", StringsDe).value)
        assertEquals("25.\u2060–\u206026.\u00A0Jän", ParentDayTexts.cardDate(soon, StringsDe))
        assertEquals("3\u00A0Feb", ParentDayTexts.cardDate(later.day, StringsEn))
        assertEquals("31.\u00A0Jän\u00A0\u2060–\u2060\u00A01.\u00A0Feb", ParentDayTexts.cardDate(soon.copy(start = "2027-01-31", end = "2027-02-01"), StringsDe))
        assertEquals(null, ParentDayTexts.cardDate(soon.copy(start = null), StringsDe))
        // The page.
        assertEquals(
            listOf(Line("Wann", "Mo, 25. – Di, 26. Januar"), Line("Anmeldung ab", "Sa, 16. Januar, 00:30 Uhr")),
            ParentDayTexts.lines(soon, ParentDayState.Before, StringsDe),
        )
        assertEquals(Line("Registration open until", "Fri 22 January, 12:00"), ParentDayTexts.lines(open.day, ParentDayState.Open, StringsEn).last())
        assertEquals(Line("Iscrizioni aperte fino al", "Ven 22 gennaio, ore 12:00"), ParentDayTexts.lines(open.day, ParentDayState.Open, StringsIt).last())
        assertEquals(1, ParentDayTexts.lines(soon.copy(note = ""), ParentDayState.Note, StringsDe).size)
    }
}
