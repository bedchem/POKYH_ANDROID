package dev.plattnericus.pokyh.debug

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import dev.plattnericus.pokyh.core.art.ArtStyle
import dev.plattnericus.pokyh.core.widgets.Everything
import dev.plattnericus.pokyh.core.widgets.GradeItemSnapshot
import dev.plattnericus.pokyh.core.widgets.GradesSnapshot
import dev.plattnericus.pokyh.core.widgets.GradesWidget
import dev.plattnericus.pokyh.core.widgets.LessonSnapshot
import dev.plattnericus.pokyh.core.widgets.MensaWidget
import dev.plattnericus.pokyh.core.widgets.MenuDaySnapshot
import dev.plattnericus.pokyh.core.widgets.MenuSnapshot
import dev.plattnericus.pokyh.core.widgets.MessageSnapshot
import dev.plattnericus.pokyh.core.widgets.MessagesSnapshot
import dev.plattnericus.pokyh.core.widgets.MessagesWidget
import dev.plattnericus.pokyh.core.widgets.NextLessonWidget
import dev.plattnericus.pokyh.core.widgets.OverviewWidget
import dev.plattnericus.pokyh.core.widgets.PokyhWidget
import dev.plattnericus.pokyh.core.widgets.TimetableSnapshot
import dev.plattnericus.pokyh.core.widgets.TodayWidget
import dev.plattnericus.pokyh.core.widgets.TodoSnapshot
import dev.plattnericus.pokyh.core.widgets.TodosSnapshot
import dev.plattnericus.pokyh.core.widgets.TodosWidget
import dev.plattnericus.pokyh.core.widgets.Widget
import dev.plattnericus.pokyh.core.widgets.WidgetLook
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Every widget at every size with sample data, for a look at them without placing one.
 * am start -n …/WidgetGalleryActivity --es show lesson --ez dark true --es art Pixel --es state empty
 */
@OptIn(ExperimentalGlanceRemoteViewsApi::class)
class WidgetGalleryActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dark = intent.getBooleanExtra("dark", false)
        val look = WidgetLook(themed(dark), if (intent.getStringExtra("art") == "Pixel") ArtStyle.Pixel else ArtStyle.Clean)
        val state = intent.getStringExtra("state") ?: "full"
        val sizes = intent.getStringExtra("sizes")?.split(',')?.map { s -> s.split('x').let { DpSize(it[0].toInt().dp, it[1].toInt().dp) } }
            ?: listOf(DpSize(172.dp, 172.dp), DpSize(172.dp, 76.dp), DpSize(364.dp, 76.dp), DpSize(364.dp, 172.dp), DpSize(172.dp, 300.dp), DpSize(364.dp, 330.dp))
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(12), px(44), px(12), px(20)) }
        setContentView(ScrollView(this).apply { setBackgroundColor(if (dark) Color.rgb(38, 52, 66) else Color.rgb(148, 170, 186)); addView(page) })
        scope.launch {
            var row: LinearLayout? = null
            var left = 0f
            for (size in sizes) {
                if (row == null || size.width.value > left) {
                    row = LinearLayout(this@WidgetGalleryActivity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP }
                    page.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = px(12) })
                    left = 388f
                }
                left -= size.width.value + 12
                val frame = FrameLayout(look.context)
                row.addView(frame, LinearLayout.LayoutParams(px(size.width.value.toInt()), px(size.height.value.toInt())).apply { marginEnd = px(12) })
                draw(intent.getStringExtra("show") ?: "lesson", state, look, size, frame)
            }
        }
    }

    private suspend fun draw(show: String, state: String, look: WidgetLook, size: DpSize, frame: FrameLayout) {
        when (show) {
            "lesson" -> put(NextLessonWidget(), Samples.timetable(state), look, size, frame)
            "today" -> put(TodayWidget(), Samples.timetable(state), look, size, frame)
            "grades" -> put(GradesWidget(), Samples.grades(state), look, size, frame)
            "messages" -> put(MessagesWidget(), Samples.messages(state), look, size, frame)
            "todos" -> put(TodosWidget(), Samples.todos(state), look, size, frame)
            "mensa" -> put(MensaWidget(), Samples.menu(state), look, size, frame)
            else -> put(OverviewWidget(), Everything(Samples.timetable(state), Samples.grades(state), Samples.messages(state), Samples.todos(state), Samples.menu(state)), look, size, frame)
        }
    }

    private suspend fun <T : Any> put(widget: PokyhWidget<T>, data: T, look: WidgetLook, size: DpSize, frame: FrameLayout) {
        val views = GlanceRemoteViews().compose(look.context, size) { Widget(look) { widget.Content(data, Samples.now) } }.remoteViews
        frame.addView(views.apply(look.context, frame))
        // As a launcher does it.
        frame.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: android.view.View, outline: android.graphics.Outline) = outline.setRoundRect(0, 0, view.width, view.height, 28 * view.resources.displayMetrics.density)
        }
        frame.clipToOutline = true
    }

    private fun px(dp: Int) = (dp * resources.displayMetrics.density).toInt()

    private fun themed(dark: Boolean): Context = createConfigurationContext(
        Configuration(resources.configuration).apply { uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO },
    )

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

/** A made-up school day, always at 9:55. */
private object Samples {
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.now()
    private fun at(hour: Int, minute: Int, day: Long = 0) = today.plusDays(day).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
    val now = at(9, 55)

    private fun lesson(id: Int, short: String, long: String, room: String, teacher: String, from: Pair<Int, Int>, to: Pair<Int, Int>, cancelled: Boolean = false, exam: Boolean = false, day: Long = 0) =
        LessonSnapshot(id, short, room, teacher, at(from.first, from.second, day), at(to.first, to.second, day), cancelled, exam, long)

    fun timetable(state: String): TimetableSnapshot = when (state) {
        "never" -> TimetableSnapshot.EMPTY
        "empty" -> TimetableSnapshot(1, "mara")
        "tomorrow" -> TimetableSnapshot(1, "mara", listOf(lesson(1, "D", "Deutsch", "204", "Ober", 7 to 50, 8 to 40, day = 1), lesson(2, "GK", "Gemeinschaftskunde", "204", "Rieder", 8 to 40, 9 to 30, day = 1), lesson(3, "BSP", "Bewegung und Sport", "TH1", "Kofler", 9 to 45, 11 to 25, day = 1)))
        "exam" -> TimetableSnapshot(1, "mara", listOf(lesson(2, "PH", "Physik", "R101", "Huber", 10 to 40, 11 to 30, exam = true), lesson(3, "E", "Englisch", "207", "Mair", 11 to 30, 12 to 20)))
        else -> TimetableSnapshot(
            1, "mara",
            listOf(
                lesson(1, "M", "Mathematik", "R204", "Mussner", 9 to 45, 10 to 35), lesson(2, "PH", "Physik", "R101", "Huber", 10 to 40, 11 to 30, exam = true),
                lesson(3, "E", "Englisch", "207", "Mair", 11 to 30, 12 to 20, cancelled = true), lesson(4, "INF", "Informatik", "EDV 2", "Plattner", 13 to 20, 14 to 10),
                lesson(5, "INF", "Informatik", "EDV 2", "Plattner", 14 to 10, 15 to 0), lesson(6, "BSP", "Bewegung und Sport", "TH1", "Kofler", 15 to 10, 16 to 0),
            ),
        )
    }

    fun grades(state: String): GradesSnapshot = when (state) {
        "never" -> GradesSnapshot.EMPTY
        "empty" -> GradesSnapshot(1, "mara")
        else -> GradesSnapshot(
            1, "mara", 7.86, 21, 2,
            listOf("Mathematik" to 8.5, "Physik" to 5.25, "Englisch" to 9.0, "Deutsch" to 7.0, "Informatik" to 10.0, "Bewegung und Sport" to 8.0, "Geschichte" to 6.5, "Biologie" to 7.75)
                .mapIndexed { i, (subject, value) -> GradeItemSnapshot(i.toLong(), subject, value, 20261200 + i) },
        )
    }

    fun messages(state: String): MessagesSnapshot = when (state) {
        "never" -> MessagesSnapshot()
        "empty" -> MessagesSnapshot(1, "mara")
        else -> {
            val read = state == "read"
            MessagesSnapshot(
                1, "mara", if (read) 0 else 3,
                listOf("Anna Berger" to "Ausflug am Freitag", "Direktion" to "Elternsprechtag: Anmeldung ab heute", "Thomas Huber" to "Physiktest – was kommt dran?", "Lukas Mair" to "Re: Referat", "Sekretariat" to "Schülerausweis 🎓 abholen", "Julia Rieder" to "Hausaufgaben")
                    .mapIndexed { i, (sender, subject) -> MessageSnapshot(i, sender, subject, read || i > 2) },
            )
        }
    }

    fun todos(state: String): TodosSnapshot = when (state) {
        "never" -> TodosSnapshot()
        "empty" -> TodosSnapshot(1, "mara")
        else -> TodosSnapshot(
            1, "mara",
            listOf(
                TodoSnapshot("a", "Physikprotokoll abgeben", at(8, 0)), TodoSnapshot("b", "Vokabeln Unit 5 lernen", at(18, 0)), TodoSnapshot("c", "Referat vorbereiten mit Lukas und Julia", at(14, 0, 1)),
                TodoSnapshot("d", "Turnbeutel einpacken 🎒", at(7, 30, 3)), TodoSnapshot("e", "Buch zurückgeben"),
            ),
        )
    }

    fun menu(state: String): MenuSnapshot = when (state) {
        "never" -> MenuSnapshot()
        "empty" -> MenuSnapshot(1, "mara")
        else -> MenuSnapshot(
            1, "mara",
            listOf(MenuDaySnapshot(today.toString(), listOf("Spinatknödel mit Parmesan", "Gemischter Salat", "Kartoffelgratin", "Apfelstrudel"), "Spinatknödel mit Parmesan", "sample://dish".takeIf { state != "nophoto" })),
        )
    }
}
