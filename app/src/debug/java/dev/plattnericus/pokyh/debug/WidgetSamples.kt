package dev.plattnericus.pokyh.debug

import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.i18n.Lang
import dev.plattnericus.pokyh.core.widgets.Everything
import dev.plattnericus.pokyh.core.widgets.GradeItemSnapshot
import dev.plattnericus.pokyh.core.widgets.GradesSnapshot
import dev.plattnericus.pokyh.core.widgets.LessonSnapshot
import dev.plattnericus.pokyh.core.widgets.MenuDaySnapshot
import dev.plattnericus.pokyh.core.widgets.MenuDishSnapshot
import dev.plattnericus.pokyh.core.widgets.MenuSnapshot
import dev.plattnericus.pokyh.core.widgets.MessageSnapshot
import dev.plattnericus.pokyh.core.widgets.MessagesSnapshot
import dev.plattnericus.pokyh.core.widgets.TimetableSnapshot
import dev.plattnericus.pokyh.core.widgets.TodoSnapshot
import dev.plattnericus.pokyh.core.widgets.TodosSnapshot
import java.time.LocalDate
import java.time.ZoneId

/** A made-up school day at 9:55 in the app's language, for the pictures in the launcher's widget picker. */
internal object WidgetSamples {
    private const val OWNER = "mara"
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.now()
    private fun at(hour: Int, minute: Int, day: Long = 0) = today.plusDays(day).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
    val now = at(9, 55)

    private fun <T> say(de: T, it: T, en: T): T = when (I18n.lang.value) {
        Lang.De -> de
        Lang.It -> it
        Lang.En -> en
    }

    private val maths get() = say("Mathematik", "Matematica", "Maths")
    private val physics get() = say("Physik", "Fisica", "Physics")
    private val english get() = say("Englisch", "Inglese", "English")
    private val german get() = say("Deutsch", "Tedesco", "German")
    private val computing get() = say("Informatik", "Informatica", "Computing")
    private val sport get() = say("Sport", "Motoria", "PE")
    private val history get() = say("Geschichte", "Storia", "History")
    private val biology get() = say("Biologie", "Biologia", "Biology")

    private fun lesson(id: Int, name: String, hue: Float, room: String, teacher: String, from: Pair<Int, Int>, to: Pair<Int, Int>, cancelled: Boolean = false, exam: Boolean = false) =
        LessonSnapshot(id, name.take(3).uppercase(), room, teacher, at(from.first, from.second), at(to.first, to.second), cancelled, exam, name, hue)

    fun timetable(): TimetableSnapshot = TimetableSnapshot(
        1, OWNER,
        listOf(
            lesson(1, maths, 230f, "R204", "Mussner", 9 to 45, 10 to 35), lesson(2, physics, 30f, "R101", "Huber", 10 to 40, 11 to 30, exam = true),
            lesson(3, english, 150f, "207", "Mair", 11 to 30, 12 to 20), lesson(4, computing, 290f, "EDV 2", "Plattner", 13 to 20, 14 to 10),
            lesson(5, german, 350f, "204", "Ober", 14 to 10, 15 to 0), lesson(6, sport, 90f, "TH1", "Kofler", 15 to 10, 16 to 0),
        ),
    )

    fun grades(): GradesSnapshot = GradesSnapshot(
        1, OWNER, 7.86, 21, 2,
        listOf(maths to 8.5, physics to 5.25, english to 9.0, german to 7.0, computing to 10.0, sport to 8.0, history to 6.5, biology to 7.75)
            .mapIndexed { i, (subject, value) -> GradeItemSnapshot(i.toLong(), subject, value, 0) },
    )

    fun messages(): MessagesSnapshot = MessagesSnapshot(
        1, OWNER, 3,
        listOf(
            "Anna Berger" to say("Ausflug am Freitag", "Gita di venerdì", "Trip on Friday"),
            "Sofia Rossi" to say("Elternsprechtag", "Udienze generali", "Parents’ evening"),
            "Thomas Huber" to say("Physiktest – was kommt dran?", "Verifica di fisica", "Physics test: topics"),
            "Lukas Mair" to say("Re: Referat", "Re: Relazione", "Re: Presentation"),
            "Julia Rieder" to say("Hausaufgaben", "Compiti", "Homework"),
        ).mapIndexed { i, (sender, subject) -> MessageSnapshot(i, sender, subject, i > 2) },
    )

    fun todos(): TodosSnapshot = TodosSnapshot(
        1, OWNER,
        listOf(
            TodoSnapshot("a", say("Vokabeln Unit 5 lernen", "Studiare i vocaboli", "Learn unit 5 words"), at(18, 0)),
            TodoSnapshot("b", say("Physikprotokoll abgeben", "Consegnare la relazione", "Hand in the report"), at(14, 0, 1)),
            TodoSnapshot("c", say("Referat vorbereiten", "Preparare la relazione", "Prepare the talk"), at(8, 0, 3)),
            TodoSnapshot("d", say("Buch zurückgeben", "Restituire il libro", "Return the book")),
        ),
    )

    fun menu(): MenuSnapshot = say(
        listOf("Spinatknödel mit Parmesan", "Gemischter Salat", "Apfelstrudel"), listOf("Canederli agli spinaci", "Insalata mista", "Strudel di mele"), listOf("Spinach dumplings", "Mixed salad", "Apple strudel"),
    ).let { MenuSnapshot(1, OWNER, listOf(MenuDaySnapshot(today.toString(), it.mapIndexed { i, name -> MenuDishSnapshot(name, photo = if (i == 0) SAMPLE_DISH else null, rating = 4.6, ratings = if (i == 0) 12 else 0) }))) }

    fun everything() = Everything(timetable(), grades(), messages(), todos(), menu())
}
