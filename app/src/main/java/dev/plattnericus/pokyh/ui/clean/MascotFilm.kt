package dev.plattnericus.pokyh.ui.clean

import kotlinx.coroutines.yield
import android.graphics.Bitmap
import android.graphics.Canvas
import dev.plattnericus.pokyh.core.util.Ease
import dev.plattnericus.pokyh.ui.pixel.Mascot.Eyes
import dev.plattnericus.pokyh.ui.pixel.Mascot.Mouth
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

// The mascot as an actor: a port of its own animation kit ("POKYH Mascot", src/*.js). A cue says what
// it feels from a moment on; it finds its own way there from whatever it was doing: the eyes change
// while they are shut, the hands wind up, travel on an arc and overshoot, the body takes a little
// "take", signs pop up last. The same second always gives the same picture.
//
// It is drawn from the parts in MascotParts.kt, so it is the same figure as everywhere else.
// Its units are the kit's: 40 × 37, the ground at y 33; hands and face in the logo's 512.

// ── What it can feel ─────────────────────────────────────────────────────────

internal enum class Hands { Down, Wave, Cheer, Fists, Thumb, Lens, Cover, Peek, Left, Right, Up, Hips }

/** What the body does once when a mood arrives. */
internal enum class Act { Hop, Jump, Flip, Shake, Nod, Stretch, Sigh }

/** What it keeps doing while a mood lasts. */
internal enum class Keep { Fume, Buzz, Sway, Bounce }

/** One feeling: `eyes`, `mouth`, `hands`, where it looks (-1 to 1 each way) and what comes with it. */
internal data class Mood(
    val eyes: Eyes,
    val mouth: Mouth,
    val hands: Hands = Hands.Down,
    val lookX: Float = 0f,
    val lookY: Float = 0f,
    val does: Act? = null,
    val keeps: Keep? = null,
    val blink: Boolean = false,
    val mark: Char? = null,
    val sweat: Boolean = false,
    val think: Boolean = false,
    val anger: Boolean = false,
    val zap: Boolean = false,
    val scan: Boolean = false,
)

/** The moods the app uses, under the names of the kit's guide. */
internal object Moods {
    val calm = Mood(Eyes.Open, Mouth.Smile, blink = true)
    val wave = Mood(Eyes.Happy, Mouth.Grin, Hands.Wave, does = Act.Hop)
    val flip = Mood(Eyes.Happy, Mouth.Grin, Hands.Cheer, does = Act.Flip)
    val thumbsUp = Mood(Eyes.Happy, Mouth.Grin, Hands.Thumb, does = Act.Hop)
    val search = Mood(Eyes.Open, Mouth.O, Hands.Lens, lookX = -1f, lookY = 1f)
    val scan = Mood(Eyes.Open, Mouth.O, Hands.Lens, lookX = 1f, scan = true)
    val found = Mood(Eyes.Open, Mouth.Grin, Hands.Lens, lookX = -1f, lookY = 1f, mark = '!', does = Act.Hop)
    val nothingFound = Mood(Eyes.Open, Mouth.Wobble, Hands.Lens, mark = '?')
    val coverEyes = Mood(Eyes.Closed, Mouth.Flat, Hands.Cover)
    val peek = Mood(Eyes.Open, Mouth.O, Hands.Peek, lookX = -1f, lookY = 1f, blink = true)
    val startled = Mood(Eyes.Wide, Mouth.O, mark = '!', does = Act.Jump)
    val ohNo = Mood(Eyes.Open, Mouth.Wobble, lookY = 1f, sweat = true, does = Act.Shake)
    val angry = Mood(Eyes.Angry, Mouth.Frown, Hands.Fists, anger = true, keeps = Keep.Fume)
    val lookLeft = Mood(Eyes.Open, Mouth.Smile, lookX = -1f, blink = true)
    val lookRight = Mood(Eyes.Open, Mouth.Smile, lookX = 1f, blink = true)
    val lookUp = Mood(Eyes.Open, Mouth.O, lookY = -1f)
    /** Watches what is written beside it. */
    val reading = Mood(Eyes.Open, Mouth.Smile, lookX = -1f, lookY = 1f, blink = true)
    /** Hard at work and full of energy, its eyes running over what it does. */
    val working = Mood(Eyes.Angry, Mouth.Grin, Hands.Cheer, lookY = 0.7f, zap = true, keeps = Keep.Buzz)
}

// ── How things speed up and slow down ────────────────────────────────────────

private fun clamp(v: Float, a: Float = 0f, b: Float = 1f) = min(b, max(a, v))
private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

/** Arrives fast and settles softly. */
internal val Arrive = Ease(0.16, 1.0, 0.3, 1.0)
/** Starts softly and leaves fast. */
internal val Leave = Ease(0.7, 0.0, 0.84, 0.0)
/** From one place to another. */
internal val Travel = Ease(0.65, 0.0, 0.35, 1.0)
/** A little too far, then back. */
internal val Spring = Ease(0.3, 1.55, 0.5, 1.0)
/** A weight that falls. */
private val Fall = Ease(0.55, 0.0, 0.9, 0.45)
private val Rise = Ease(0.2, 0.8, 0.4, 1.0)
private val Soft = Ease(0.42, 0.0, 0.58, 1.0)
private val Settle = Ease(0.3, 1.5, 0.5, 1.0)
/** Winds up a little, shoots over its goal, comes back. */
private val Reaching = Ease(0.42, -0.16, 0.3, 1.34)
private val Pop = Ease(0.3, 1.7, 0.5, 1.0)

/** Where the curve is at [t], 0…1. */
internal fun Ease.at(t: Float): Float = this(t.toDouble()).toFloat()

private operator fun Ease.invoke(t: Float) = at(t)

// ── What the body does ───────────────────────────────────────────────────────

/** The body for a moment: shifted, squashed and turned about its feet; [shadow]: how large its shadow is. */
private class Body {
    var x = 0f; var y = 0f; var sx = 1f; var sy = 1f; var turn = 0f; var shadow = 1f

    fun add(o: Body, w: Float = 1f) {
        sx *= 1 + (o.sx - 1) * w; sy *= 1 + (o.sy - 1) * w
        x += o.x * w; y += o.y * w; turn += o.turn * w
        shadow *= 1 + (o.shadow - 1) * w
    }
}

/** At [at] of the act: how high (up is minus), how wide, how tall, how far turned, the shadow. */
private class Step(val at: Float, val y: Float, val sx: Float, val sy: Float, val turn: Float, val shadow: Float, val ease: Ease = Soft)

private class Acting(val seconds: Float, vararg val steps: Step)

private val ACTS: Map<Act, Acting> = mapOf(
    Act.Hop to Acting(0.36f, Step(0f, 0f, 1.03f, 0.95f, 0f, 1f, Rise), Step(0.4f, -3f, 0.98f, 1.03f, 0f, 0.84f, Fall), Step(0.75f, 0f, 1.03f, 0.96f, 0f, 1f, Settle), Step(1f, 0f, 1f, 1f, 0f, 1f)),
    Act.Jump to Acting(
        0.8f, Step(0f, 0f, 1f, 1f, 0f, 1f, Arrive), Step(0.16f, 0f, 1.09f, 0.86f, 0f, 1.06f, Rise), Step(0.46f, -8f, 0.95f, 1.07f, 0f, 0.66f, Fall),
        Step(0.74f, 0f, 1.1f, 0.87f, 0f, 1.06f, Settle), Step(1f, 0f, 1f, 1f, 0f, 1f),
    ),
    Act.Flip to Acting(
        1.04f, Step(0f, 0f, 1f, 1f, 0f, 1f, Arrive), Step(0.16f, 0f, 1.12f, 0.82f, 0f, 1.06f, Rise), Step(0.36f, -13f, 0.96f, 1.05f, -40f, 0.55f, Soft),
        Step(0.68f, -13f, 0.96f, 1.05f, -330f, 0.55f, Fall), Step(0.84f, 0f, 1.12f, 0.85f, -360f, 1.06f, Settle), Step(1f, 0f, 1f, 1f, -360f, 1f),
    ),
    Act.Stretch to Acting(0.72f, Step(0f, 0f, 1f, 1f, 0f, 1f), Step(0.4f, 0f, 0.93f, 1.1f, 0f, 0.95f), Step(0.72f, 0f, 0.94f, 1.09f, 0f, 0.95f), Step(1f, 0f, 1f, 1f, 0f, 1f)),
    Act.Sigh to Acting(0.7f, Step(0f, 0f, 1f, 1f, 0f, 1f), Step(0.36f, 0f, 0.98f, 1.05f, 0f, 0.98f), Step(0.76f, 0f, 1.05f, 0.92f, 0f, 1.03f), Step(1f, 0f, 1f, 1f, 0f, 1f)),
    Act.Nod to Acting(0.5f, Step(0f, 0f, 1f, 1f, 0f, 1f), Step(0.3f, 0f, 1.04f, 0.93f, 0f, 1f), Step(0.6f, 0f, 0.99f, 1.02f, 0f, 1f), Step(1f, 0f, 1f, 1f, 0f, 1f)),
)

private fun acting(kind: Act, t: Float): Body {
    val b = Body()
    if (kind == Act.Shake) {
        val p = t / 0.58f
        if (p <= 0 || p >= 1) return b
        b.x = sin(p * PI.toFloat() * 6) * 2.5f * (1 - p).pow(1.2f)
        b.turn = b.x * 1.1f
        return b
    }
    val act = ACTS.getValue(kind)
    if (t <= 0 || t >= act.seconds) return b
    val p = t / act.seconds
    val i = act.steps.indexOfLast { it.at <= p }.coerceAtMost(act.steps.size - 2)
    val from = act.steps[i]
    val to = act.steps[i + 1]
    val e = from.ease((p - from.at) / (to.at - from.at))
    b.y = lerp(from.y, to.y, e); b.sx = lerp(from.sx, to.sx, e); b.sy = lerp(from.sy, to.sy, e)
    b.turn = lerp(from.turn, to.turn, e); b.shadow = lerp(from.shadow, to.shadow, e)
    return b
}

// ── Where the hands are ──────────────────────────────────────────────────────

/** A hand: its place in the logo's units, its size and its turn. */
internal class Paw(val x: Float, val y: Float, val size: Float = 1f, val turn: Float = 0f)

private val LEFT = Paw(49.2f, 460.6f)
private val RIGHT = Paw(459.6f, 460.6f)

private fun place(hands: Hands, left: Boolean): Paw = when (hands) {
    Hands.Down -> if (left) LEFT else RIGHT
    Hands.Wave -> if (left) LEFT else Paw(522f, 208f, 0.94f)
    Hands.Cheer -> if (left) Paw(-12f, 196f, 0.94f, -10f) else Paw(524f, 196f, 0.94f, 10f)
    Hands.Fists -> if (left) Paw(-2f, 336f, 0.9f) else Paw(514f, 336f, 0.9f)
    Hands.Thumb -> if (left) LEFT else Paw(536f, 372f)
    Hands.Lens -> if (left) LEFT else Paw(478f, 408f, 0.94f, -24f)
    Hands.Cover -> if (left) Paw(160f, 254f, 1f, 8f) else Paw(350f, 254f, 1f, -8f)
    Hands.Peek -> if (left) Paw(160f, 254f, 1f, 8f) else Paw(412f, 420f, 1f, -14f)
    Hands.Left -> if (left) Paw(-62f, 300f, 0.94f, -72f) else RIGHT
    Hands.Right -> if (left) LEFT else Paw(574f, 300f, 0.94f, 72f)
    Hands.Up -> if (left) LEFT else Paw(520f, 96f, 0.94f, 16f)
    Hands.Hips -> if (left) Paw(2f, 392f, 0.94f, 22f) else Paw(510f, 392f, 0.94f, -22f)

}

/**
 * How it stands: free on the ground, or behind something (a field, the edge of a sheet) with only
 * its upper part to be seen and its paws laid over the edge.
 */
internal class Stance {
    /** Where the edge cuts the body, in the logo's units; [FREE]: nothing in front of it. */
    var cut = FREE
    /** 0: the paws are still down behind the edge; 1: they lie over it. */
    var grip = 1f

    companion object {
        const val FREE = 700f
        /** Only the eyes and the cheeks look over the edge. */
        const val PEEKING = 352f
        /** All of it is behind the edge. */
        const val HIDDEN = -150f
    }
}

/** The lightning round it when it is full of energy: x, y, turn, and how much later it flickers. */
private val BOLTS = arrayOf(floatArrayOf(-4f, 1f, -14f, 0f), floatArrayOf(43f, 15f, 12f, 0f), floatArrayOf(-4f, 16f, -22f, 0.5f), floatArrayOf(42f, -1f, 18f, 0.5f))

// ── The actor ────────────────────────────────────────────────────────────────

/**
 * Paints everything the app's moods are made of, in [quality]: a part that is painted when its pose
 * comes takes its time out of the motion that begins just then. Not for the main thread.
 */
internal suspend fun paintAhead(quality: Float, dark: Boolean, moods: List<Mood> = MOODS) {
    val nowhere = Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
    val painter = CleanPainter(dark, pictures = true)
    for (mood in moods) {
        yield()
        MascotFilm().apply { feel(mood, 0f) }.draw(nowhere, painter, t = 1f, u = 1f, quality = quality, stance = Stance(), shadow = true, hat = 1f)
    }
}

/** What it does as soon as the app is up. */
internal val FIRST_MOODS = listOf(Moods.wave, Moods.calm)

/** First what comes next: at work, then the thumb and the wave. */
private val MOODS = listOf(Moods.working, Moods.thumbsUp, Moods.wave, Moods.calm, Moods.ohNo, Moods.startled, Moods.coverEyes, Moods.peek, Moods.search, Moods.nothingFound)

/** The mascot over time: say what it feels with [feel], and [draw] it at any moment after. */
internal class MascotFilm {
    private class Cue(val at: Float, val mood: Mood)

    private val cues = ArrayList<Cue>()
    /** A little squash for each key typed. */
    private var pulsedAt = -10f

    /** Eyes that follow something on the screen, over where the mood looks: x and y from -1 to 1. */
    private var gazeX = 0f
    private var gazeY = 0f
    private var gazing = 0f
    private var gazeTo: FloatArray? = null
    private var lastDraw = 0f

    /** What it is doing now. */
    val mood: Mood? get() = cues.lastOrNull()?.mood

    /** From [t] seconds on it feels like this; the same mood again does nothing unless [again]. */
    fun feel(mood: Mood, t: Float, again: Boolean = false) {
        if (!again && cues.lastOrNull()?.mood == mood) return
        cues.removeAll { it.at > t }
        val before = cues.lastOrNull()?.mood
        // Some ways tell something of their own: it breathes out before it is calm again.
        if (before?.anger == true && !mood.anger && mood.does == null) {
            cues += Cue(t, Mood(Eyes.Closed, Mouth.Flat, does = Act.Sigh))
            cues += Cue(t + 0.7f, mood)
        } else {
            cues += Cue(t, mood)
        }
        // What is long over no longer shows: only the last few are ever looked at.
        while (cues.size > 6) cues.removeAt(0)
    }

    /** A feeling for [seconds], then on to [then]. */
    fun feel(mood: Mood, t: Float, seconds: Float, then: Mood) {
        feel(mood, t, again = true)
        cues += Cue(t + seconds, then)
    }

    fun pulse(t: Float) { pulsedAt = t }

    /** Looks at a place, -1 to 1 each way; null: where the mood looks. */
    fun gaze(x: Float, y: Float) { gazeTo = floatArrayOf(x, y) }
    fun gazeFree() { gazeTo = null }

    private fun at(t: Float): Int {
        var i = 0
        while (i + 1 < cues.size && cues[i + 1].at <= t) i++
        return i
    }

    /** How far something that only some moods have is there, 0…1: it comes with the mood and goes with it. */
    private inline fun here(i: Int, t: Float, wait: Float = 0.08f, come: Float = 0.42f, go: Float = 0.16f, ease: Ease = Pop, has: (Mood) -> Boolean): Float {
        val now = has(cues[i].mood)
        val before = i > 0 && has(cues[i - 1].mood)
        val s = t - cues[i].at
        return when {
            now -> if (before || i == 0) 1f else ease((s - wait) / come)
            before -> 1 - Leave(s / go)
            else -> 0f
        }
    }

    private class Holding(val paw: Paw, val speed: Float = 0f, val angle: Float = 0f)

    /** Where a hand rests: beside the feet, or over the edge it looks across. */
    private fun rest(left: Boolean, stance: Stance): Paw {
        if (stance.cut >= 512f) return if (left) LEFT else RIGHT
        val k = clamp((512f - stance.cut) / (512f - Stance.PEEKING))
        // First the paws come up behind the edge, then they lie down over it.
        val y = stance.cut + if (stance.grip < 0.6f) lerp(120f, -26f, stance.grip / 0.6f) else lerp(-26f, 30f, (stance.grip - 0.6f) / 0.4f)
        return Paw(if (left) lerp(LEFT.x, 74f, k) else lerp(RIGHT.x, 436f, k), lerp(LEFT.y, y, k), lerp(1f, 0.9f, k), if (left) lerp(0f, -6f, k) else lerp(0f, 6f, k))
    }

    private fun goal(hands: Hands, left: Boolean, stance: Stance): Paw {
        val p = place(hands, left)
        return if (p === LEFT || p === RIGHT) rest(left, stance) else p
    }

    private fun hand(left: Boolean, i: Int, t: Float, stance: Stance): Holding {
        val to = goal(cues[i].mood.hands, left, stance)
        if (i == 0) return Holding(to)
        val from = hand(left, i - 1, cues[i].at, stance).paw
        val s = t - cues[i].at
        val dx = to.x - from.x
        val dy = to.y - from.y
        val far = hypot(dx, dy)
        val p = (s - (if (left) 0.035f else 0f)) / (0.4f + min(0.16f, far / 2600))
        if (p >= 1 || (far < 1 && abs(to.turn - from.turn) < 1)) return Holding(to)
        val e = Reaching.at(clamp(p))
        val bow = sin(PI.toFloat() * clamp(e)) * far * 0.17f * (if (left) -1 else 1)
        return Holding(
            Paw(from.x + dx * e + bow, from.y + dy * e, lerp(from.size, to.size, e), lerp(from.turn, to.turn, e)),
            speed = sin(PI.toFloat() * clamp(p)).pow(2) * min(1f, far / 220),
            angle = (atan2(dy, dx) * 180 / PI).toFloat(),
        )
    }

    /** A blink now and then, sometimes twice; the same ones every time. */
    private fun blink(t: Float): Float {
        val slot = floor(t / 3.1f)
        val r = Random(slot.toInt() * 7919 + 13)
        val at = slot * 3.1f + 0.4f + r.nextFloat() * 2f
        val twice = r.nextFloat() > 0.72f
        for (b in if (twice) floatArrayOf(at, at + 0.24f) else floatArrayOf(at)) {
            val d = abs(t - b)
            if (d < 0.085f) return max(0.06f, d / 0.085f)
        }
        return 1f
    }

    private fun wave(t: Float, round: Float, late: Float = 0f) = cos((t / round + late) * 2 * PI.toFloat())

    /**
     * Draws it at [t] seconds with its ground at the canvas' (0, 0), one unit [u] pixels large.
     * [quality] is the size its parts are painted in (the largest it gets, so they are painted
     * once). [still]: nothing moves, it only stands.
     */
    fun draw(canvas: Canvas, painter: CleanPainter, t: Float, u: Float, quality: Float, stance: Stance, shadow: Boolean, still: Boolean = false, hat: Float = 0f) {
        if (cues.isEmpty()) return
        val i = if (still) cues.lastIndex else at(t)
        // At rest everything has long arrived, and nothing breathes.
        val time = if (still) cues[i].at + 60f else t
        val now = cues[i].mood
        val was = cues[max(0, i - 1)].mood
        val s = time - cues[i].at
        val glide = if (i == 0) 1f else Arrive(s / 0.34f)

        // ── The body ──
        val b = Body()
        if (!still) {
            val breath = 0.5f - 0.5f * wave(time, 3.4f)
            b.sx = 1 + 0.012f * breath
            b.sy = 1 - 0.022f * breath
            if (now.does != null && i > 0) b.add(acting(now.does, s - 0.02f))
            if (i > 1 && was.does != null && s < 0.24f) {
                // Whoever was in the middle of a jump comes down softly instead of being cut off.
                val rest = acting(was.does, time - cues[i - 1].at - 0.02f)
                rest.turn = (((rest.turn + 180) % 360) + 360) % 360 - 180
                b.add(rest, 1 - Travel(s / 0.24f))
            }
            if (now.does == null && i > 0 && s < 0.4f) {
                val p = s / 0.4f
                val k = sin(p * PI.toFloat() * 2) * (1 - p)
                b.sx *= 1 + 0.018f * k
                b.sy *= 1 - 0.03f * k
            }
            val p = (time - pulsedAt) / 0.3f
            if (p in 0f..1f) {
                val k = sin(p * PI.toFloat() * 2) * (1 - p)
                b.sx *= 1 + 0.03f * k
                b.sy *= 1 - 0.05f * k
            }
            val fume = here(i, time, 0f, 0.3f, 0.2f, Travel) { it.keeps == Keep.Fume }
            if (fume > 0) { val k = wave(time, 0.24f); b.x += 0.35f * k * fume; b.turn += 0.5f * k * fume }
            val buzz = here(i, time, 0f, 0.3f, 0.2f, Travel) { it.keeps == Keep.Buzz }
            if (buzz > 0) { val k = 0.5f - 0.5f * wave(time, 0.36f); b.y -= 2.6f * k * buzz; b.x += (k - 0.5f) * buzz; b.sx *= 1 + (0.03f - 0.05f * k) * buzz; b.sy *= 1 + (-0.03f + 0.06f * k) * buzz; b.shadow *= 1 - 0.12f * k * buzz }
            val sway = here(i, time, 0f, 0.3f, 0.2f, Travel) { it.keeps == Keep.Sway }
            if (sway > 0) { val k = wave(time, 2.6f, 0.25f); b.x += 1.1f * k * sway; b.turn += 5 * k * sway }
            val bounce = here(i, time, 0f, 0.3f, 0.2f, Travel) { it.keeps == Keep.Bounce }
            if (bounce > 0) { val k = abs(sin(time * PI.toFloat() / 0.5f)); b.y -= 1.7f * k * bounce; b.sx *= 1 + (0.03f - 0.04f * k) * bounce; b.sy *= 1 + (-0.04f + 0.05f * k) * bounce }
            b.turn += 0.8f * here(i, time, 0.24f, 0.3f, 0.12f, Travel) { it.hands == Hands.Wave } * wave(time, 1.84f, 0.25f)
        }

        val save = canvas.save()
        canvas.scale(u, u)
        val hidden = stance.cut < 512f
        if (shadow) {
            val k = canvas.save()
            canvas.translate(b.x, -0.4f)
            canvas.scale(b.shadow, b.shadow)
            canvas.translate(-20f, -32.6f)
            painter.draw(canvas, FLOOR, quality)
            canvas.restoreToCount(k)
        }
        // From here on (0, 0) is the top left of its 40 × 37 box.
        canvas.translate(-20f, -33f)
        // The edge it stands behind keeps still while the body squashes and hops.
        val edge = 0.94f + stance.cut * LOGO

        val body = canvas.save()
        if (hidden) canvas.clipRect(-60f, -80f, 100f, edge)
        move(canvas, b)
        val figure = canvas.save()
        logo(canvas)
        val q = quality * LOGO
        painter.draw(canvas, BODY_BACK, q)
        val left = hand(true, i, time, stance)
        val right = hand(false, i, time, stance)
        corner(canvas, painter, q, CORNER_LEFT, away(left.paw, LEFT))
        corner(canvas, painter, q, CORNER_RIGHT, away(right.paw, RIGHT))
        painter.draw(canvas, FRONT, q)
        face(canvas, painter, q, i, time, s, glide, now, was, still)
        val wet = here(i, time, ease = Travel) { it.sweat }
        if (wet > 0.01f && !still) sweat(canvas, painter, q, (s % 1.5f) / 1.5f, wet)
        // Santa's hat, put on as large as [hat] says.
        if (hat > 0.01f) {
            canvas.translate(HAT_X, HAT_Y); canvas.scale(hat, hat); canvas.translate(-HAT_X, -HAT_Y)
            painter.draw(canvas, SANTA_HAT, q)
        }
        canvas.restoreToCount(figure)
        signs(canvas, painter, quality, i, time, s, still)
        canvas.restoreToCount(body)

        // ── The hands, over the edge ──
        val hands = canvas.save()
        if (hidden && stance.grip < 1f) {
            // Until they lie over it, they are behind the edge too.
            canvas.clipRect(-60f, -80f, 100f, edge + 9f * clamp((stance.grip - 0.6f) / 0.3f))
        }
        // A hand on the edge does not breathe with the body; one that is up does.
        if (!hidden) move(canvas, b) else canvas.translate(b.x * 0.3f, 0f)
        logo(canvas)
        val lens = here(i, time, 0.16f, 0.4f, 0.14f) { it.hands == Hands.Lens }
        paw(canvas, painter, q, true, left, i, time, s, b, still)
        if (lens > 0.01f) {
            val k = canvas.save()
            canvas.translate(478f, 408f); canvas.scale(lens, lens); canvas.translate(-478f, -408f)
            painter.draw(canvas, LENS, q)
            canvas.restoreToCount(k)
        }
        paw(canvas, painter, q, false, right, i, time, s, b, still)
        canvas.restoreToCount(hands)
        canvas.restoreToCount(save)
        lastDraw = t
    }

    private fun move(canvas: Canvas, b: Body) {
        canvas.translate(b.x, b.y)
        // A somersault turns about its middle, everything else about its feet.
        canvas.rotate(b.turn, 20f, if (abs(b.turn) > 12) 18f else 33f)
        canvas.scale(b.sx, b.sy, 20f, 33f)
    }

    private fun logo(canvas: Canvas) {
        canvas.translate(20f - 256f * LOGO, 0.94f)
        canvas.scale(LOGO, LOGO)
    }

    private fun away(p: Paw, rest: Paw) = clamp(hypot(p.x - rest.x, p.y - rest.y) / 60)

    /** The corner a hand usually covers is round when the hand is somewhere else. */
    private fun corner(canvas: Canvas, painter: CleanPainter, q: Float, what: List<Node>, there: Float) {
        if (there > 0.5f) painter.draw(canvas, what, q)
    }

    private fun face(canvas: Canvas, painter: CleanPainter, q: Float, i: Int, t: Float, s: Float, glide: Float, now: Mood, was: Mood, still: Boolean) {
        // Eyes that follow something glide there and back.
        val dt = clamp(t - lastDraw, 0f, 0.1f)
        val k = if (still) 1f else 1 - exp(-dt * 11)
        gazeTo?.let { gazeX = lerp(gazeX, it[0], k); gazeY = lerp(gazeY, it[1], k) }
        gazing = lerp(gazing, if (gazeTo != null) 1f else 0f, k)

        val scan = here(i, t, come = 0.5f, ease = Travel) { it.scan }
        // At work the eyes run from side to side.
        val busy = if (still) 0f else here(i, t, 0.3f, 0.4f, ease = Travel) { it.eyes == Eyes.Angry && !it.anger }
        val lookX = 0.8f * busy * wave(t, 1.3f) + lerp(lerp(was.lookX, now.lookX, glide) - scan * (0.9f - 0.9f * wave(t, 3f, 0.25f)), gazeX, gazing)
        val lookY = lerp(lerp(was.lookY, now.lookY, glide), gazeY, gazing)

        // The eyes change while they are shut.
        val other = i > 0 && was.eyes != now.eyes && !(was.eyes.sees() && now.eyes.sees())
        val eyes = if (other && s < SWAP) was.eyes else now.eyes
        var lid = 1f
        if (other) lid = if (s < SWAP) lerp(1f, 0.08f, Leave(s / SWAP)) else lerp(0.08f, 1f, Spring((s - SWAP) / 0.2f))
        if (now.blink && !still && eyes.sees() && s > 0.4f) lid = min(lid, blink(t))
        val wide = here(i, t, 0f, 0.3f, ease = Spring) { it.eyes == Eyes.Wide }
        val lens = here(i, t, 0.16f, 0.4f, 0.14f) { it.hands == Hands.Lens }
        val brow = here(i, t, 0f, 0.26f, 0.14f, Spring) { it.eyes == Eyes.Angry }
        val pop = (if (other && s < 0.5f) Pop((s - SWAP) / 0.4f) else 1f) * (if (still) 1f else 1 + 0.045f * (1 - wave(t, 1.1f)))

        val whole = canvas.save()
        canvas.translate(lookX * 7, lookY * 5)
        for (left in booleanArrayOf(true, false)) {
            val k2 = canvas.save()
            canvas.translate(if (left) EYE_LEFT else EYE_RIGHT, EYE_Y)
            when (eyes) {
                Eyes.Happy -> { canvas.scale(1f, lid); painter.draw(canvas, HAPPY_EYE, q) }
                Eyes.Closed, Eyes.Blink -> { canvas.scale(1f, lid); painter.draw(canvas, CLOSED_EYE, q) }
                Eyes.Stars -> { canvas.scale(pop, pop); painter.draw(canvas, STARS, q) }
                Eyes.Hearts -> { canvas.scale(pop, pop); painter.draw(canvas, HEARTS, q) }
                Eyes.Open, Eyes.Wide, Eyes.Angry -> {
                    val big = if (left) 0f else lens
                    val size = 1 + 0.1f * max(big, wide)
                    val k3 = canvas.save()
                    canvas.scale(size, size * lid)
                    painter.draw(canvas, WHITE_OF_EYE, q)
                    canvas.translate((if (left) 14f else -8f) + lookX * 9, lookY * 14)
                    val pupil = 1 + 0.16f * big - 0.2f * wide * (1 - big)
                    canvas.scale(pupil, pupil)
                    painter.draw(canvas, if (left) PUPIL_LEFT else PUPIL_RIGHT, q)
                    canvas.restoreToCount(k3)
                    if (brow > 0.01f) {
                        if (!left) canvas.scale(-1f, 1f)
                        // Pressed down in anger, only narrowed at work.
                        canvas.translate(0f, -70 * (1 - brow) - if (now.anger) 0f else 24f)
                        painter.draw(canvas, ANGRY_LID, q)
                    }
                }
            }
            canvas.restoreToCount(k2)
        }
        painter.draw(canvas, if (now.anger && brow > 0.5f) CHEEKS_ANGRY else CHEEKS, q)

        // The mouth gets narrow, changes, and springs open.
        var lips = now.mouth
        var open = 1f
        if (i > 0 && was.mouth != now.mouth && !(was.mouth.smiles() && now.mouth.smiles())) {
            if (s < 0.07f) { lips = was.mouth; open = lerp(1f, 0.2f, s / 0.07f) } else open = lerp(0.2f, 1f, Spring((s - 0.07f) / 0.24f))
        }
        canvas.translate(0f, 344f); canvas.scale(1f, open); canvas.translate(0f, -344f)
        if (lips.smiles()) {
            val grin = lerp(if (was.mouth == Mouth.Grin) 1f else 0f, if (now.mouth == Mouth.Grin) 1f else 0f, if (i == 0) 1f else Spring(s / 0.3f))
            canvas.translate(-40.9f * grin, -50.6f * grin)
            canvas.scale(1 + 0.16f * grin, 1 + 0.16f * grin)
            painter.draw(canvas, mouth(Mouth.Smile), q)
        } else {
            painter.draw(canvas, mouth(lips), q)
        }
        canvas.restoreToCount(whole)
    }

    private fun paw(canvas: Canvas, painter: CleanPainter, q: Float, left: Boolean, at: Holding, i: Int, t: Float, s: Float, b: Body, still: Boolean) {
        val k = canvas.save()
        val half = if (left) 0.5f else 0f
        // In the air the hands trail behind the body a little.
        val drag = clamp(-b.y / 13) * -10
        canvas.translate(at.paw.x, at.paw.y + drag)
        val stretch = 1 + 0.16f * at.speed
        canvas.rotate(at.angle); canvas.scale(stretch, 1 / stretch); canvas.rotate(-at.angle)
        canvas.rotate(at.paw.turn)
        canvas.scale(at.paw.size, at.paw.size)
        if (!still) {
            val hello = if (left) 0f else here(i, t, 0.24f, 0.3f, 0.12f, Travel) { it.hands == Hands.Wave }
            val cheer = here(i, t, 0.24f, 0.3f, 0.12f, Travel) { it.hands == Hands.Cheer }
            val fists = here(i, t, 0.24f, 0.3f, 0.12f, Travel) { it.hands == Hands.Fists }
            when {
                hello > 0.001f -> canvas.rotate(13 * hello * wave(s, 0.92f, 0.25f), -40f, 170f)
                cheer > 0.001f -> canvas.rotate(7 * cheer * wave(t, 0.6f, half))
                fists > 0.001f -> canvas.rotate(7 * fists * wave(t, 0.34f, half))
            }
        }
        val thumb = if (left) 0f else here(i, t, 0.2f, 0.5f, 0.13f) { it.hands == Hands.Thumb }
        if (thumb > 0.01f) {
            val k2 = canvas.save()
            canvas.translate(0f, -20f); canvas.scale(1f, thumb); canvas.translate(0f, 20f)
            painter.draw(canvas, THUMB, q)
            canvas.restoreToCount(k2)
        }
        painter.draw(canvas, if (left) PAW_LEFT else PAW_RIGHT, q)
        canvas.restoreToCount(k)
    }

    private fun sweat(canvas: Canvas, painter: CleanPainter, q: Float, p: Float, there: Float) {
        val k = canvas.save()
        val y: Float
        val size: Float
        if (p < 0.28f) { val e = Arrive(p / 0.28f); y = -14 * (1 - e); size = 0.2f + 0.8f * e } else { val e = Leave((p - 0.28f) / 0.72f); y = 120 * e; size = 1 - clamp((p - 0.8f) / 0.2f) }
        canvas.translate(456f, 92f + y)
        canvas.scale(size * there, size * there)
        painter.draw(canvas, DROP_OF_SWEAT, q)
        canvas.restoreToCount(k)
    }

    /** What stands above its head, in the figure's own units. */
    private fun signs(canvas: Canvas, painter: CleanPainter, quality: Float, i: Int, t: Float, s: Float, still: Boolean) {
        val mark = here(i, t) { it.mark != null }
        if (mark > 0.01f) {
            val k = canvas.save()
            canvas.translate(20f, -6 + 2.5f * (1 - mark))
            canvas.scale(mark, mark)
            if (!still) canvas.rotate(-6 * wave(t, 1.6f), 0f, 6f)
            painter.draw(canvas, if ((cues[i].mood.mark ?: cues[max(0, i - 1)].mood.mark) == '!') EXCLAIM else QUESTION, quality)
            canvas.restoreToCount(k)
        }
        val think = here(i, t) { it.think }
        if (think > 0.01f) {
            val k = canvas.save()
            canvas.translate(26f, 2f); canvas.scale(think, think); canvas.translate(2f, -7f)
            painter.draw(canvas, THOUGHT_CLOUD, quality)
            floatArrayOf(4.3f, 7.4f, 10.5f).forEachIndexed { n, x ->
                val p = ((t / 1.3f - n * 0.123f) % 1 + 1) % 1
                val up = if (p < 0.6f && !still) sin(p / 0.6f * PI.toFloat()) else 0f
                val k2 = canvas.save()
                canvas.translate(x, -0.3f - 1.1f * up)
                painter.draw(canvas, THOUGHT_DOT, quality)
                canvas.restoreToCount(k2)
            }
            canvas.restoreToCount(k)
        }
        val zap = here(i, t) { it.zap }
        if (zap > 0.01f) for (at in BOLTS) {
            val k = canvas.save()
            canvas.translate(at[0], at[1])
            canvas.rotate(at[2])
            // They flicker by their size: that costs no layer of its own.
            val size = zap * (if (still) 1f else 0.45f + 0.55f * (0.5f + 0.5f * wave(t, 0.5f, at[3])))
            canvas.scale(size, size)
            painter.draw(canvas, BOLT, quality)
            canvas.restoreToCount(k)
        }
        val anger = here(i, t) { it.anger }
        if (anger > 0.01f) {
            for (side in floatArrayOf(1f, -1f)) for (n in 0..1) {
                val p = if (still) 0.3f else (max(0f, s) / 1.1f + n * 0.5f) % 1
                val e = Arrive(p)
                val k = canvas.save()
                canvas.translate(if (side > 0) 35.2f else 4.8f, 8f)
                canvas.scale(side, 1f)
                canvas.rotate(-9f)
                canvas.translate(5 * e, -1.5f * e)
                val size = (0.15f + 0.9f * e) * (1 - clamp((p - 0.7f) / 0.3f)) * anger
                canvas.scale(size, if (n == 0) size else -size * 0.72f)
                painter.draw(canvas, PUFF_OF_STEAM, quality)
                canvas.restoreToCount(k)
            }
            val k = canvas.save()
            canvas.translate(22f, -4.5f)
            val size = anger * (if (still) 1f else 1 - 0.14f * wave(t, 0.56f))
            canvas.scale(size, size)
            painter.draw(canvas, VEIN, quality)
            canvas.restoreToCount(k)
        }
    }

    private companion object {
        /** One unit of the logo in the figure's. */
        const val LOGO = 0.06f
        /** How long the eyes take to shut before they change. */
        const val SWAP = 0.075f
        const val EYE_LEFT = 163f
        const val EYE_RIGHT = 347f
        const val EYE_Y = 248f
    }
}

private fun Eyes.sees() = this == Eyes.Open || this == Eyes.Wide || this == Eyes.Angry
private fun Mouth.smiles() = this == Mouth.Smile || this == Mouth.Grin
