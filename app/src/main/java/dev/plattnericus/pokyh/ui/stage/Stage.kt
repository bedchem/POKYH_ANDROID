package dev.plattnericus.pokyh.ui.stage

import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalDensity
import dev.plattnericus.pokyh.ui.clean.Arrive
import dev.plattnericus.pokyh.ui.clean.Leave
import dev.plattnericus.pokyh.ui.clean.MascotFilm
import dev.plattnericus.pokyh.ui.clean.Mood
import dev.plattnericus.pokyh.ui.clean.Moods
import dev.plattnericus.pokyh.ui.clean.Spring
import dev.plattnericus.pokyh.ui.clean.Stance
import dev.plattnericus.pokyh.ui.clean.Travel
import dev.plattnericus.pokyh.ui.clean.at
import dev.plattnericus.pokyh.ui.pixel.rememberReducedMotion
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * The stage of everything around signing in: the welcome, the school, the form, the lock screen and
 * the moment the app opens. There is one stage and one mascot for all of it, so nothing is ever cut:
 * a sheet comes and goes in front of it, and the mascot moves on it.
 *
 * It has a place for every situation ([Seat]): it stands on the edge of the sheet; while something
 * is typed it ducks and looks out from behind that field, watching the text; and while the app signs
 * in the sheet is gone and it works in the middle, full of energy if that takes a while ([work], [strain]).
 *
 * With reduced motion ([still]) it plays nothing: it is one calm picture on the screens the app begins
 * with, and nowhere else (`picture` of [StageScaffold]).
 */
internal sealed interface Seat {
    /** On the upper edge of the sheet (beside it on wide windows). */
    data object Edge : Seat
    /** Behind a field, looking over its upper edge. */
    data class Field(val key: String) : Seat
    /** In the middle of the empty stage. */
    data object Floor : Seat
    /** Where the system showed it over the app's name while the app started, and as large: it is that logo. */
    data object Logo : Seat
}

/** Where it is for one moment: the point its edge (or the ground) is at, in pixels, how large, and how it stands. */
internal class Perch(val x: Float, val y: Float, val unit: Float, val cut: Float = STANDING, val grip: Float = 1f, val ground: Boolean = false) {
    /** The ground under its feet, from which it is drawn. */
    val groundY get() = y + (33f - (0.94f + min(cut, OVER) * LOGO)) * unit
    val headY get() = groundY - (33f - 0.94f) * unit
    val standing get() = cut >= STANDING - 40

    companion object {
        /** The feet on the edge, all of it in view. */
        const val STANDING = 512f
        /** How tall it is without its hands: the logo's tile, in units. */
        const val TILE = 30.72f
        private const val OVER = 580f
        private const val LOGO = 0.06f
    }
}

/** What the mascot says; the same [key] keeps the bubble, only the words change. */
internal class Say(val words: String, val key: Any = words)

@Stable
internal class Stage(private val density: Float, largest: Float = LARGEST, starting: Boolean = false, val still: Boolean = false) {
    val film = MascotFilm()

    /**
     * The stage's own clock (nanoseconds): it goes on with every frame that is drawn, and waits while the
     * app is too busy to draw any. So no motion is skipped then, it only goes on a little later.
     */
    private var clock by mutableLongStateOf(0L)
    private var ticked = 0L

    /** A frame is drawn at [now]; the same one again (two layouts at once) counts once. */
    fun tick(now: Long) {
        if (now <= ticked) return
        if (ticked > 0) clock += min(now - ticked, LONGEST_FRAME)
        ticked = now
    }

    fun seconds() = clock / 1e9f

    /** Until the stage has played for so long. */
    suspend fun pass(seconds: Float) {
        val until = seconds() + seconds
        while (seconds() < until) withFrameNanos {}
    }

    // ── The room, told by the layout (pixels) ──

    var width = 0f
    var height = 0f
    /** Below the status bar. */
    var top = 0f
    var sheetTop by mutableFloatStateOf(0f)
    /** How tall the sheet was last: the next one goes on from there. */
    var sheetTall = 0f
    /** Wide windows: the part of the window beside the sheet. */
    var panel by mutableStateOf<Rect?>(null)
    var root: LayoutCoordinates? = null
    private val fields = androidx.compose.runtime.mutableStateMapOf<String, Rect>()

    fun field(key: String, at: LayoutCoordinates) {
        val root = root?.takeIf { it.isAttached } ?: return
        if (at.isAttached) fields[key] = Rect(root.localPositionOf(at, Offset.Zero), androidx.compose.ui.geometry.Size(at.size.width.toFloat(), at.size.height.toFloat()))
    }

    private fun dp(v: Float) = v * density

    /** The largest it is ever drawn: its parts are painted in this size once. */
    val quality = dp(largest)

    private val floorUnit get() = dp(5.6f).coerceAtMost((height - top) / 90)

    /** Where the light behind it ends while it stands in the middle: words go under it, never across its edge. */
    val underLight get() = top + (height - top) * FLOOR + (LIGHT - LIGHT_MIDDLE) * floorUnit

    private fun perch(seat: Seat): Perch? = when (seat) {
        Seat.Edge -> panel?.let { p ->
            Perch(p.center.x, p.top + p.height * 0.7f, min(p.width / 58, p.height / 74).coerceIn(dp(2.4f), dp(LARGEST)), ground = true)
        } ?: run {
            val room = sheetTop - top
            // Above its head there is room for what it says; the less there is, the closer it gets, without a jump
            // while the sheet rises with the keyboard. Where there is little, it says it beside it.
            val free = dp(6f) + dp(64f) * ((room - dp(TALL)) / dp(90f)).coerceIn(0f, 1f)
            Perch(width / 2, sheetTop + 1, ((room - free) / 33).coerceIn(dp(1.4f), dp(LARGEST)))
        }
        is Seat.Field -> fields[seat.key]?.let { r ->
            // Left of what stands at the end of the field (the eye, the cross).
            Perch(r.right - dp(100f), r.top + 1, dp(2.9f), Stance.PEEKING)
        }
        Seat.Logo -> Perch(width / 2, height / 2 + dp(LOGO_FOOT), dp(LOGO))
        Seat.Floor -> Perch(width / 2, top + (height - top) * FLOOR, floorUnit, ground = true)
    }

    /** Whether what it says is over its head (there is room) or beside it. */
    val tall get() = panel != null || sheetTop - top > dp(TALL)

    /** The upper edge of the light round it while it stands on the sheet: above is only empty stage. */
    val skyline get() = perch(Seat.Edge)?.let { it.groundY - (LIGHT_MIDDLE + LIGHT) * it.unit } ?: 0f

    // ── Its places ──

    var seat by mutableStateOf(if (starting) Seat.Logo else Seat.Edge)
        private set
    private var fromSeat: Seat? = null
    private var from: Perch? = null
    private var lightFrom: Perch? = null
    private var movedAt = if (starting) -60f else 0f
    private var shown = starting

    /** The app has just started: the stage is still the logo's, until [begin]. */
    var starting by mutableStateOf(starting)
        private set

    /** Every kind of shape was drawn once ([FirstStrokes]), and what the mascot does next is painted. */
    val drawn = Job()
    val painted = Job()

    /** The logo comes alive: it stands until what comes next is at hand, and stirs as it leaves. */
    suspend fun wake() {
        if (!starting) return
        if (still) return delay(160)
        withTimeoutOrNull(READY) { joinAll(drawn, painted) }
        key()
        delay(130)
    }

    private var next: Seat? = null

    /** From the logo to where it is wanted; the sheet comes up at the same time. */
    fun begin() {
        if (!starting) return
        starting = false
        sit(next ?: Seat.Edge)
    }

    fun sit(to: Seat) {
        if (starting) {
            next = to
            return
        }
        if (to == seat && shown) return
        val now = seconds()
        if (shown) {
            lightFrom = if (seat is Seat.Field || seat == Seat.Logo) null else lightAt(now)
            from = where(now)
            fromSeat = seat
        } else {
            shown = true
            movedAt = now + 0.18f
            seat = to
            return
        }
        seat = to
        movedAt = now
    }

    /** It is there already, without coming up first (the app's own opening goes on from here). */
    val there get() = shown

    /**
     * Where the light behind it is. It lies on the stage and stays there, however the mascot leaps, ducks and
     * comes up again; only to another place on the stage it glides along. Behind a field and round the logo
     * there is none: it goes out where it was, and comes on where it is wanted next.
     */
    fun lightAt(t: Float): Perch? {
        val before = lightFrom
        val to = perch(seat).takeIf { seat !is Seat.Field } ?: return before
        if (before == null) return to
        val e = Travel.at(((t - movedAt) / LEAP).coerceIn(0f, 1f))
        return Perch(lerp(before.x, to.x, e), lerp(before.y, to.y, e), lerp(before.unit, to.unit, e))
    }

    fun where(t: Float): Perch? {
        val to = perch(seat) ?: return from
        val s = t - movedAt
        val before = from
        if (before == null) return rising(to, s / RISE)
        if (seat == Seat.Floor || fromSeat == Seat.Logo || (fromSeat == Seat.Floor && seat == Seat.Edge)) {
            // Out from behind the field first, then one leap.
            val up = if (before.cut < Perch.STANDING) 0.12f else 0f
            if (s < up) return Perch(before.x, before.y, before.unit, lerp(before.cut, Perch.STANDING, Arrive.at(s / up)), 1f)
            val p = ((s - up) / LEAP).coerceIn(0f, 1f)
            if (p >= 1f) return to
            val e = Travel.at(p)
            val high = sin(p * PI.toFloat()) * dp(56f)
            val a = Perch(before.x, before.y, before.unit)
            return Perch(lerp(a.x, to.x, e), lerp(a.y, to.y, e) - high, lerp(a.unit, to.unit, e), ground = to.ground && p > 0.86f)
        }
        // Ducks where it is, comes up where it is wanted.
        if (s < DUCK) {
            val live = fromSeat?.let(::perch) ?: before
            val p = s / DUCK
            return Perch(live.x, live.y, live.unit, lerp(min(before.cut, Perch.STANDING), Stance.HIDDEN, Leave.at(p)), 1 - p)
        }
        return rising(to, (s - DUCK) / RISE)
    }

    private fun rising(to: Perch, p: Float): Perch {
        if (p >= 1f) return to
        if (p <= 0f) return Perch(to.x, to.y, to.unit, Stance.HIDDEN, 0f, false)
        // On the free ground there is no edge to come up from: it lands from above.
        if (to.ground) {
            val e = Arrive.at(p)
            return Perch(to.x, to.y - (1 - e) * dp(40f), to.unit * (0.7f + 0.3f * e), ground = true)
        }
        return Perch(to.x, to.y, to.unit, lerp(Stance.HIDDEN, to.cut, Spring.at(p)), (p * 1.5f).coerceAtMost(1f))
    }

    // ── What it feels and says ──

    /** For the pixel figure, which has poses instead of a film: the mood and what restarts its motion. */
    var mood by mutableStateOf(Moods.calm)
        private set
    var moodKey by mutableIntStateOf(0)
        private set
    var say by mutableStateOf<Say?>(null)

    init {
        // Drawn from the first frame on, before anybody says how it feels.
        film.feel(Moods.calm, 0f)
    }

    fun feel(mood: Mood, again: Boolean = false) {
        if (still) return
        film.feel(mood, seconds(), again)
        if (again || mood != this.mood) { this.mood = mood; moodKey++ }
    }

    fun key() { film.pulse(seconds()) }

    // ── Working: the sheet is away, and once it takes a while it is full of energy ──

    /** Since when it works (seconds); below zero: it doesn't. */
    var worksAt by mutableFloatStateOf(-1f)
        private set
    /** Since when it is full of energy; below zero: it isn't (yet). */
    var strainsAt by mutableFloatStateOf(-1f)
        private set
    /** The order its words come in while it works, and how many have been there already ([WorkWords]). */
    var words = 0
        private set
    fun wordsSaid(): Int = if (strainsAt < 0) 0 else ((seconds() - strainsAt) / WORD).toInt()

    /** Since when the app opens. */
    var openedAt by mutableFloatStateOf(-1f)
        private set

    fun work() {
        if (worksAt >= 0) return
        begin()
        say = null
        film.gazeFree()
        sit(Seat.Floor)
        feel(Moods.calm)
        words = kotlin.random.Random.nextInt()
        worksAt = seconds()
        strainsAt = -1f
        openedAt = -1f
    }

    /** Full of energy, but only if the work lasts longer than [QUICK]: what is done before that gets its thumb right away. */
    suspend fun strain() {
        delay(((worksAt + QUICK - seconds()) * 1000).toLong())
        if (worksAt < 0 || strainsAt >= 0 || openedAt >= 0) return
        feel(Moods.working)
        strainsAt = seconds()
    }

    /** Until it was full of energy for [SEEN], if it is: less would only flicker. */
    suspend fun strained() {
        if (strainsAt >= 0) pass(strainsAt + SEEN - seconds())
    }

    /** All is there: a thumb up. */
    fun cheer() {
        film.gazeFree()
        feel(Moods.thumbsUp, again = true)
    }

    fun open() { openedAt = seconds() }

    /** Back in front of the form or the accounts. */
    fun rest() {
        worksAt = -1f
        strainsAt = -1f
        openedAt = -1f
        sit(Seat.Edge)
    }

    /** Everything as in the beginning, for the next time. */
    fun reset() {
        starting = false
        rest()
        shown = false
        from = null
        lightFrom = null
        fromSeat = null
        say = null
        film.gazeFree()
        feel(Moods.calm)
    }

    companion object {
        /** The longest the logo waits for a phone that has much to do, in milliseconds. */
        private const val READY = 700L
        /** How far down the empty stage it stands, 0…1. */
        const val FLOOR = 0.6f
        /** The soft light behind it, in units: its middle over the ground, and how far it reaches. */
        const val LIGHT_MIDDLE = 15f
        const val LIGHT = 27f
        /** While the app starts its tile is 116 dp, with this much of it below the screen's middle (res/drawable/pokyh_splash.xml). */
        private const val LOGO = 116f / Perch.TILE
        private const val LOGO_FOOT = 41f
        private const val DUCK = 0.15f
        private const val RISE = 0.46f
        private const val LEAP = 0.56f
        /** Work done within this is not shown as work: longer than the app waits before it opens with its stored copy (AppState.QUICK_OPEN_MS). */
        private const val QUICK = 1f
        /** How long each of its words stands. */
        private const val WORD = 1.5f
        /** How long it is full of energy at least. */
        private const val SEEN = 0.7f
        /** A frame that took longer counts as this long. */
        const val LONGEST_FRAME = 100_000_000L
        /** The largest unit, in dp. */
        private const val LARGEST = 8.8f
        /** With this much stage above the sheet (dp) it speaks over its head. */
        private const val TALL = 210f
    }
}

internal fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

@Composable
internal fun rememberStage(): Stage {
    val density = LocalDensity.current.density
    // Only when the app starts: brought back by the system, or turned, it goes on where it was.
    var started by rememberSaveable { mutableStateOf(false) }
    val still = rememberReducedMotion()
    val stage = remember(density) { Stage(density, starting = !started, still = still) }
    LaunchedEffect(Unit) { started = true }
    return stage
}
