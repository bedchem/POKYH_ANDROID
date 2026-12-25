package dev.plattnericus.pokyh.ui.clean

import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

// What every drawing in the clean art style is built from — the website's components/stylized/kit.tsx.
// One thing is one shape with one outline in a darker tone of its colour, a light edge along its top
// and plain colour inside; nothing inside it is outlined again unless it is a thing of its own. The
// colours are true ones, a little muted.

/** What a shape is painted with. */
internal sealed interface Ink

/** A colour in the light and in the dark theme, as ARGB. */
internal class Tone(val day: Int, val night: Int = day) : Ink {
    fun at(dark: Boolean) = if (dark) night else day
}

/** A gradient; its points in the drawing's units, or (with [box]) from 0 to 1 across the shape's own box. */
internal class Linear(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val stops: List<Pair<Float, Tone>>, val box: Boolean = false) : Ink

/** A gradient from the middle of the shape's own box to its edge. */
internal class Radial(val stops: List<Pair<Float, Tone>>) : Ink

/** `0xRRGGBB` for both themes, or one for each. */
internal fun tone(day: Int, night: Int = day) = Tone(OPAQUE or day, OPAQUE or night)

/** The same with an alpha for each theme. */
internal fun veil(day: Int, dayAlpha: Float, night: Int, nightAlpha: Float) = Tone(withAlpha(day, dayAlpha), withAlpha(night, nightAlpha))

private const val OPAQUE = 0xFF shl 24
private fun withAlpha(rgb: Int, alpha: Float) = ((alpha * 255).roundToInt() shl 24) or rgb

/** A thing's colour, its light edge and its outline. */
internal class Tones(val tone: Ink, val light: Ink, val dark: Ink)

private fun tones(tone: Int, light: Int, dark: Int) = Tones(tone(tone), tone(light), tone(dark))

internal val RED = tones(0xDC4343, 0xF59A8C, 0x8C1F2B)
/** Black things; a little lighter in the dark theme, where they would vanish. */
internal val INK = Tones(tone(0x3B3846, 0x57536A), tone(0x68647A, 0x8B87A0), tone(0x1D1A27, 0x322F40))
internal val GREEN = tones(0x5B8A72, 0x8FB8A2, 0x27493A)
internal val WOOD = tones(0x8F5F3E, 0xB98A63, 0x54321F)
internal val GOLD = tones(0xFFC233, 0xFFE08A, 0xC47508)
internal val BLUE = tones(0x6156FC, 0x9A95FD, 0x3423C0)
internal val ORANGE = tones(0xE58A35, 0xF5B87A, 0x93480F)
internal val STEEL = tones(0xAAB0BE, 0xE0E4EB, 0x565C70)
internal val SAND = tones(0xECD3A0, 0xF9ECD0, 0xA98348)
internal val WATER = tones(0x5F9FCB, 0xA9D0E8, 0x2C5F8A)
internal val ROSE = tones(0xE0899B, 0xF5C2CB, 0x8A3B53)
internal val CARROT = tones(0xEE8A2E, 0xF8B878, 0x9C4A10)
internal val CORAL = tones(0xE9797F, 0xF8B6B3, 0x8F3040)
internal val SKIN = tones(0xF0BF98, 0xFBDCC2, 0x96593C)
internal val LILAC = tones(0x9A95FD, 0xC9C6FF, 0x4A3FC0)

/** The outline of white things: paper, snow, clouds. */
internal val PALE = tone(0x8089AD, 0x6C7090)
internal val WHITE = tone(0xFFFFFF)
internal val PAGE = tone(0xFFFFFF, 0xECEAF6)
internal val PAGE_LOW = tone(0xEEECF8, 0xD3D0E6)
internal val PAGE_FOLD = tone(0xD6D3E8, 0xB4B0CF)
internal val GREY = tone(0x8F8FA3, 0x6F6F84)
internal val FOLD = tone(0xDEDCFB, 0xA9A4DD)
internal val LINE = tone(0xCFD2E2, 0xA5A5BD)
internal val CLOUD = tone(0xFFFFFF, 0xDEDAF2)
internal val CLOUD_SHADE = tone(0xD5D1EE, 0x8D86B8)
internal val FLAKE = tone(0xFFFFFF, 0xDFE1FF)
internal val STEAM = tone(0xC3C7D8, 0x8B8EA6)
internal val SHADOW = veil(0x302468, 0.13f, 0x000000, 0.4f)

private fun n(v: Float) = (v * 10).roundToInt() / 10f

internal fun circle(cx: Float, cy: Float, r: Float) = "M${n(cx - r)} ${cy}a$r $r 0 1 1 ${2 * r} 0a$r $r 0 1 1 ${-2 * r} 0Z"

internal fun oval(cx: Float, cy: Float, rx: Float, ry: Float) = "M${cx - rx} ${cy}a$rx $ry 0 1 1 ${2 * rx} 0a$rx $ry 0 1 1 ${-2 * rx} 0Z"

internal fun box(x: Float, y: Float, w: Float, h: Float, r: Float) =
    "M${n(x + r)} ${y}H${n(x + w - r)}a$r $r 0 0 1 $r ${r}V${n(y + h - r)}a$r $r 0 0 1 ${-r} ${r}H${n(x + r)}a$r $r 0 0 1 ${-r} ${-r}V${n(y + r)}a$r $r 0 0 1 $r ${-r}Z"

/** A polygon with rounded corners: x, y, how round. */
internal fun polygon(vararg points: Triple<Float, Float, Float>): String {
    val out = StringBuilder()
    points.forEachIndexed { i, (x, y, r) ->
        fun toward(q: Triple<Float, Float, Float>): String {
            val d = hypot(q.first - x, q.second - y)
            val k = min(r, d * 0.48f) / d
            return "${n(x + (q.first - x) * k)} ${n(y + (q.second - y) * k)}"
        }
        out.append(if (i == 0) "M" else "L").append(toward(points[(i + points.size - 1) % points.size]))
        out.append("Q$x $y ").append(toward(points[(i + 1) % points.size]))
    }
    return out.append("Z").toString()
}

/** One solid thing. What [on] draws lies on it and is cut off at its edge. */
internal fun Sketch.solid(d: String, c: Tones, line: Float = 5.2f, edge: Float = 1.7f, on: Sketch.() -> Unit = {}) {
    body(d, c.dark, line)
    group(clip = d) {
        fill(d, c.light)
        group(y = edge) { fill(d, c.tone) }
        on()
    }
}

/** A white thing: shaded along its lower side instead of lit along its top. */
internal fun Sketch.pale(d: String, line: Float = 5.2f, edge: Float = 2.6f, on: Sketch.() -> Unit = {}) {
    body(d, PALE, line)
    group(clip = d) {
        fill(d, FOLD)
        group(y = -edge) { fill(d, PAGE) }
        on()
    }
}

/** A thin thing (a stick, a pole, a stem): a line [width] wide with its outline around it. */
internal fun Sketch.rod(d: String, tone: Ink, dark: Ink, width: Float, line: Float = 5.2f) {
    stroke(d, dark, width + line)
    stroke(d, tone, width)
}

/** The shadow a thing throws on the ground below it. */
internal fun Sketch.ground(x: Float, y: Float, w: Float) = fill(box(x - w / 2, y, w, 4.5f, 2.25f), SHADOW)
