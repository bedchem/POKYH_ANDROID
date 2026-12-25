package dev.plattnericus.pokyh.debug

import android.app.Activity
import android.appwidget.AppWidgetHostView
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Choreographer
import android.view.Gravity
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.AbsListView
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.ScrollView
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import dev.plattnericus.pokyh.core.art.ArtStyle
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.i18n.Lang
import dev.plattnericus.pokyh.core.widgets.DishPhotos
import dev.plattnericus.pokyh.core.widgets.Everything
import dev.plattnericus.pokyh.core.widgets.GradeItemSnapshot
import dev.plattnericus.pokyh.core.widgets.GradesSnapshot
import dev.plattnericus.pokyh.core.widgets.GradesWidget
import dev.plattnericus.pokyh.core.widgets.LessonSnapshot
import dev.plattnericus.pokyh.core.widgets.MensaWidget
import dev.plattnericus.pokyh.core.widgets.MenuDaySnapshot
import dev.plattnericus.pokyh.core.widgets.MenuDishSnapshot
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
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Every widget at every size with sample data, for a look at them without placing one.
 * am start -n …/WidgetGalleryActivity --es show lesson --ez dark true --es art Pixel --es state empty
 *   --ei dpi 200 draws them smaller, so that more of them are on the screen
 *   --es show all shows every widget once, --es sizes 172x172,364x172 only these sizes
 * With --ez check true it draws every widget in every state at every size it can be pulled to, and
 * writes down (files/widget_check.txt) what is cut off, meets or covers something else: nothing should.
 * With --ez export true it writes the pictures of res/drawable*-xhdpi (widget_preview_*) into the app's
 * files instead, in every language, light and dark: what the launcher shows of a widget before it is placed.
 */
@OptIn(ExperimentalGlanceRemoteViewsApi::class)
class WidgetGalleryActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DishPhotos.keep(this, SAMPLE_DISH, sampleDish())
        val dark = intent.getBooleanExtra("dark", false)
        val art = if (intent.getStringExtra("art") == "Pixel") ArtStyle.Pixel else ArtStyle.Clean
        val look = WidgetLook(themed(dark, dpi = intent.getIntExtra("dpi", 0)), art)
        val state = intent.getStringExtra("state") ?: "full"
        when {
            intent.getBooleanExtra("export", false) -> scope.launch { exportAll(art) }
            intent.getBooleanExtra("check", false) -> scope.launch { check(dark, art) }
            else -> scope.launch { show(intent.getStringExtra("show") ?: "lesson", state, look, dark) }
        }
    }

    private suspend fun show(which: String, state: String, look: WidgetLook, dark: Boolean) {
        val density = look.density
        val wide = resources.displayMetrics.widthPixels / density - 24
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; val p = (12 * density).toInt(); setPadding(p, (resources.displayMetrics.density * 40).toInt(), p, p) }
        setContentView(ScrollView(this).apply { setBackgroundColor(if (dark) Color.rgb(38, 52, 66) else Color.rgb(148, 170, 186)); addView(page) })
        var row: LinearLayout? = null
        var left = 0f
        val widgets = if (which == "all") NAMES else listOf(which)
        for (name in widgets) {
            val asked = intent.getStringExtra("sizes")?.split(',')?.map { s -> s.split('x').let { it[0].toInt() to it[1].toInt() } }
            for ((w, h) in asked ?: if (which == "all") listOf(172 to 172, 364 to 172) else SHOWN.filter { (w, h) -> limits(name).let { w in it.first && h in it.second } }) {
                if (row == null || w > left) {
                    row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP }
                    page.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = (12 * density).toInt() })
                    left = wide
                }
                left -= w + 12
                val frame = put(name, state, look, w, h)
                row.addView(frame, LinearLayout.LayoutParams((w * density).toInt(), (h * density).toInt()).apply { marginEnd = (12 * density).toInt() })
            }
        }
    }

    // ── One widget in a frame, as a launcher does it ────────────────────────

    private suspend fun put(name: String, state: String, look: WidgetLook, w: Int, h: Int): AppWidgetHostView {
        suspend fun <T : Any> draw(widget: PokyhWidget<T>, data: T) = GlanceRemoteViews().compose(look.context, DpSize(w.dp, h.dp)) { Widget(look) { widget.Content(data, Samples.now) } }.remoteViews
        val views = when (name) {
            "lesson" -> draw(NextLessonWidget(), Samples.timetable(state))
            "today" -> draw(TodayWidget(), Samples.timetable(state))
            "grades" -> draw(GradesWidget(), Samples.grades(state))
            "messages" -> draw(MessagesWidget(), Samples.messages(state))
            "todos" -> draw(TodosWidget(), Samples.todos(state))
            "mensa" -> draw(MensaWidget(), Samples.menu(state))
            else -> draw(OverviewWidget(), Everything(Samples.timetable(state), Samples.grades(state), Samples.messages(state), Samples.todos(state), Samples.menu(state)))
        }
        return framed(views, look, 28f)
    }

    /** Lists fill themselves only in a host view. */
    private fun framed(views: RemoteViews, look: WidgetLook, radius: Float): AppWidgetHostView {
        val frame = AppWidgetHostView(look.context)
        frame.setPadding(0, 0, 0, 0)
        frame.addView(views.apply(look.context, frame))
        frame.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, radius * look.density)
        }
        frame.clipToOutline = true
        return frame
    }

    // ── The check ───────────────────────────────────────────────────────────

    private suspend fun check(dark: Boolean, art: ArtStyle) {
        val root = FrameLayout(this)
        setContentView(ScrollView(this).apply { addView(root) })
        val found = StringBuilder()
        var drawn = 0
        for (letters in listOf(1f, 1.2f)) {
            val look = WidgetLook(themed(dark, letters), art)
            for (name in intent.getStringExtra("show")?.split(',') ?: NAMES) for (state in states(name)) for (h in HEIGHTS) for (w in WIDTHS) {
                val limits = limits(name)
                if (w !in limits.first || h !in limits.second) continue
                val frame = put(name, state, look, w, h)
                root.addView(frame, FrameLayout.LayoutParams((w * look.density).toInt(), (h * look.density).toInt()))
                withFrame { }
                withFrame { }
                val wrong = wrongIn(frame, look.density, photo = name == "mensa" || name == "overview")
                if (wrong.isNotEmpty()) found.append("$name $state ${w}x$h letters $letters\n").append(wrong.joinToString("") { "    $it\n" })
                drawn++
                root.removeAllViews()
            }
            File(filesDir, "widget_check.txt").writeText("$drawn drawn, letters $letters done\n$found")
        }
        Log.i("WidgetGallery", "checked $drawn")
    }

    private suspend fun withFrame(then: () -> Unit) = suspendCancellableCoroutine { go -> Choreographer.getInstance().postFrameCallback { then(); go.resume(Unit) } }

    private class Leaf(val view: View, val at: Rect, val order: Int, val says: String)

    /** What is cut off by what it lies in, what meets something else, and what something lies over. */
    private fun wrongIn(root: ViewGroup, density: Float, photo: Boolean): List<String> {
        val leaves = mutableListOf<Leaf>()
        val covers = mutableListOf<Leaf>()
        val wrong = mutableListOf<String>()
        var order = 0
        fun rect(view: View) = Rect(0, 0, view.width, view.height).also { root.offsetDescendantRectToMyCoords(view, it) }
        fun visit(view: View, clip: Rect) {
            if (view.visibility != View.VISIBLE) return
            order++
            val at = rect(view)
            val solid = (view.background as? ColorDrawable)?.let { it.alpha == 255 } == true
            if (solid) covers += Leaf(view, at, order, "")
            if (view is ViewGroup) {
                val inside = Rect(clip).apply { if (!intersect(at)) setEmpty() }
                for (i in 0 until view.childCount) visit(view.getChildAt(i), inside)
                return
            }
            val says = (view as? TextView)?.text?.toString() ?: view.contentDescription?.toString().orEmpty()
            // Only pictures and words: what shows a touch lies over everything it is for.
            val empty = (view as? ImageView)?.drawable !is BitmapDrawable && (view as? TextView)?.text.isNullOrEmpty()
            if (empty || view.width == 0) return
            val seen = Rect(clip).let { if (it.intersect(at)) it else Rect() }
            // A row of a list that has not been scrolled to yet.
            if (seen.height() <= 2 && view.parentList() != null) return
            val lost = maxOf(at.width() - seen.width(), at.height() - seen.height()) / density
            if (lost > 1f) wrong += "cut by %.1f dp: ${says.ifEmpty { view.javaClass.simpleName }}".format(lost)
            leaves += Leaf(view, at, order, says)
        }
        visit(root, Rect(0, 0, root.width, root.height))
        fun meet(a: Rect, b: Rect) = Rect(a).let { if (it.intersect(b)) minOf(it.width(), it.height()) / density else 0f }
        for (i in leaves.indices) {
            val one = leaves[i]
            for (k in i + 1 until leaves.size) {
                val other = leaves[k]
                if (photo && (one.isPhoto() || other.isPhoto())) continue
                val by = meet(one.at, other.at)
                if (by > 1f) wrong += "meet by %.1f dp: ${one.says} | ${other.says}".format(by)
            }
            for (cover in covers) if (cover.order > one.order) {
                val by = meet(one.at, cover.at)
                if (by > 1f && !one.isPhoto()) wrong += "covered by %.1f dp: ${one.says}".format(by)
            }
        }
        return wrong
    }

    private fun View.lists(): List<AbsListView> = if (this is AbsListView) listOf(this) else (this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).lists() } }.orEmpty()
    private fun Leaf.isPhoto() = (view as? ImageView)?.colorFilter == null && view is ImageView && says.isEmpty()
    private fun View.parentList(): AbsListView? { var p = parent; while (p is View) { if (p is AbsListView) return p; p = (p as View).parent }; return null }

    // ── The pictures for res ────────────────────────────────────────────────

    private suspend fun exportAll(art: ArtStyle) {
        val chosen = I18n.choice.value
        for (lang in Lang.entries) {
            I18n.choose(this, lang)
            for (dark in listOf(false, true)) export(WidgetLook(themed(dark), art), File(filesDir, "previews/" + (if (lang == Lang.De) "drawable" else "drawable-${lang.code}") + (if (dark) "-night" else "") + "-xhdpi").apply { mkdirs() })
        }
        I18n.choose(this, chosen)
        Log.i("WidgetGallery", "exported")
    }

    /** Each widget as the picker shows it, at two pixels per dp. */
    private suspend fun export(look: WidgetLook, to: File) {
        val root = FrameLayout(this)
        setContentView(root)
        suspend fun <T : Any> one(name: String, widget: PokyhWidget<T>, sample: T, w: Int, h: Int) {
            val size = DpSize(w.dp, h.dp)
            val views = GlanceRemoteViews().compose(look.context, size) { Widget(look) { widget.Content(sample, WidgetSamples.now) } }.remoteViews
            val frame = framed(views, look, 26f)
            val wide = (w * look.density).toInt()
            val high = (h * look.density).toInt()
            root.addView(frame, FrameLayout.LayoutParams(wide, high))
            // The lists fill themselves a moment later.
            delay(700)
            frame.lists().forEach { it.isVerticalScrollBarEnabled = false }
            delay(100)
            val shot = Bitmap.createBitmap(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels, Bitmap.Config.ARGB_8888)
            suspendCancellableCoroutine { go -> PixelCopy.request(window, shot, { go.resume(Unit) }, Handler(Looper.getMainLooper())) }
            val at = IntArray(2).also(frame::getLocationInWindow)
            val scale = 2f / look.density
            val picture = Bitmap.createBitmap((wide * scale).toInt(), (high * scale).toInt(), Bitmap.Config.ARGB_8888)
            Canvas(picture).apply {
                val r = 26 * 2f
                clipPath(Path().apply { addRoundRect(0f, 0f, picture.width.toFloat(), picture.height.toFloat(), r, r, Path.Direction.CW) })
                drawBitmap(shot, Rect(at[0], at[1], at[0] + wide, at[1] + high), Rect(0, 0, picture.width, picture.height), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            }
            File(to, "widget_preview_$name.webp").outputStream().use { picture.compress(Bitmap.CompressFormat.WEBP_LOSSY, 74, it) }
            root.removeAllViews()
        }
        one("next_lesson", NextLessonWidget(), WidgetSamples.timetable(), 172, 172)
        one("today", TodayWidget(), WidgetSamples.timetable(), 364, 258)
        one("grades", GradesWidget(), WidgetSamples.grades(), 172, 172)
        one("messages", MessagesWidget(), WidgetSamples.messages(), 364, 172)
        one("todos", TodosWidget(), WidgetSamples.todos(), 364, 172)
        one("mensa", MensaWidget(), WidgetSamples.menu(), 364, 172)
        one("overview", OverviewWidget(), WidgetSamples.everything(), 364, 172)
    }

    private fun themed(dark: Boolean, letters: Float = 1f, dpi: Int = 0): Context = createConfigurationContext(
        Configuration(resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            fontScale = letters
            if (dpi > 0) densityDpi = dpi
        },
    )

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        val NAMES = listOf("lesson", "today", "grades", "messages", "todos", "mensa", "overview")
        val WIDTHS = listOf(130, 140, 156, 172, 200, 226, 234, 252, 268, 300, 332, 364, 400, 420, 520, 660)
        val HEIGHTS = listOf(48, 56, 66, 76, 90, 106, 110, 124, 140, 156, 172, 200, 226, 244, 258, 300, 340, 400, 430, 520)
        val SHOWN = listOf(130 to 48, 172 to 66, 364 to 66, 252 to 90, 130 to 124, 172 to 172, 156 to 200, 268 to 124, 364 to 172, 300 to 200, 140 to 300, 172 to 340, 252 to 250, 364 to 258, 400 to 340, 364 to 430)

        /** How far each may be pulled, as in res/xml. */
        fun limits(name: String): Pair<IntRange, IntRange> = when (name) {
            "messages", "todos" -> 130..660 to 48..430
            "today" -> 130..660 to 110..520
            "overview" -> 250..660 to 110..340
            else -> 130..660 to 48..340
        }

        fun states(name: String): List<String> = when (name) {
            "lesson", "today" -> listOf("full", "tomorrow", "exam", "empty", "never")
            "mensa" -> listOf("full", "nophoto", "empty", "never")
            "messages" -> listOf("full", "read", "empty", "never")
            "overview" -> listOf("full", "nophoto", "empty", "never")
            else -> listOf("full", "empty", "never")
        }
    }
}

internal const val SAMPLE_DISH = "sample://dish"

/** A plate from above, cut out as the canteen's photos are. */
private fun sampleDish(): Bitmap = Bitmap.createBitmap(540, 540, Bitmap.Config.ARGB_8888).also { picture ->
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    Canvas(picture).apply {
        translate(-130f, -30f)
        fun disc(x: Float, y: Float, r: Float, color: Int) { paint.color = color; drawCircle(x, y, r, paint) }
        disc(400f, 300f, 260f, Color.rgb(240, 236, 228))
        disc(400f, 300f, 200f, Color.rgb(226, 220, 208))
        disc(330f, 270f, 84f, Color.rgb(108, 140, 74))
        disc(470f, 250f, 84f, Color.rgb(120, 150, 80))
        disc(405f, 380f, 84f, Color.rgb(98, 130, 68))
        for (i in 0 until 24) disc(300f + (i * 47) % 210, 210f + (i * 71) % 200, 9f, Color.rgb(246, 226, 150))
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
            listOf(
                MenuDaySnapshot(
                    today.toString(),
                    listOf(
                        MenuDishSnapshot("Spinatknödel mit Parmesan", "Krautsalat, brauner Butter", SAMPLE_DISH, 4.6, 12), MenuDishSnapshot("Hähnchencurry mit Reis und Gemüse", "Naan", SAMPLE_DISH),
                        MenuDishSnapshot("Kartoffelgratin", photo = SAMPLE_DISH), MenuDishSnapshot("Apfelstrudel", "Vanillesauce"),
                    ).map { if (state == "nophoto") it.copy(photo = null) else it },
                ),
            ),
        )
    }
}
