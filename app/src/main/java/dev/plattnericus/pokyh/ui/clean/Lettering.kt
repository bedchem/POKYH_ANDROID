package dev.plattnericus.pokyh.ui.clean

import android.content.Context
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import dev.plattnericus.pokyh.R
import kotlin.math.max

// Lettering in the clean art style: Grandstander, a round, hand-lettered typeface, set right into the
// drawings as outlines — the website's components/stylized/text.ts and the bubble of school/parts.tsx.

/** Measures and draws words in bold; safe to use from any thread. */
internal class Lettering private constructor(context: Context) {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = runCatching { ResourcesCompat.getFont(context, R.font.grandstander_variable) }.getOrNull() ?: Typeface.DEFAULT_BOLD
        fontVariationSettings = "'wght' 700"
        textSize = 100f
    }

    /** How wide a line is at size 1. */
    @Synchronized
    fun width(text: String): Float = brush.measureText(text) / 100

    /** The line's outline at [size], starting at [x] on the baseline [y]. */
    @Synchronized
    fun path(text: String, x: Float, y: Float, size: Float): Path = Path().also {
        brush.getTextPath(text, 0, text.length, 0f, 0f, it)
        it.transform(android.graphics.Matrix().apply { setScale(size / 100, size / 100); postTranslate(x, y) })
    }

    /**
     * Text broken into lines at the spaces; a word longer than a line (a long user name) is split,
     * and after [most] lines the rest ends in "…".
     */
    fun lines(text: String, room: Float, size: Float, most: Int = 3): List<String> {
        fun fits(t: String) = width(t) * size <= room
        val lines = ArrayList<String>()
        var line = ""
        for (word in text.split(SPACES).filter { it.isNotEmpty() }) {
            word.split(SEPARATORS).filter { it.isNotEmpty() }.forEachIndexed { i, part ->
                val joined = if (line.isNotEmpty()) line + (if (i == 0) " " else "") + part else part
                if (fits(joined)) { line = joined; return@forEachIndexed }
                if (line.isNotEmpty()) lines += line
                var rest = part
                while (!fits(rest) && rest.length > 1) {
                    var cut = rest.length - 1
                    while (cut > 1 && !fits(rest.substring(0, cut))) cut--
                    lines += rest.substring(0, cut)
                    rest = rest.substring(cut)
                }
                line = rest
            }
        }
        if (line.isNotEmpty()) lines += line
        if (lines.size <= most) return lines.ifEmpty { listOf("") }
        var last = lines[most - 1]
        while (last.length > 1 && !fits("$last…")) last = last.dropLast(1)
        return lines.take(most - 1) + "$last…"
    }

    companion object {
        private val SPACES = Regex("\\s+")
        private val SEPARATORS = Regex("(?<=[-._/])")
        @Volatile private var shared: Lettering? = null
        fun of(context: Context): Lettering = shared ?: synchronized(this) { shared ?: Lettering(context.applicationContext).also { shared = it } }
    }
}

private const val SIZE = 5f
private const val PITCH = 5.7f
private const val ROUNDING = 4.2f
private val WORDS = tone(0x2D1C6A)

/** What the mascot says, and the top of its bubble. */
internal class Bubble(val nodes: List<Node>, val top: Float)

/** A bubble beside the mascot's head, its tail curving down out of the left corner to (x, y). */
internal fun bubbleBeside(text: String, x: Float, y: Float, room: Float, letters: Lettering): Bubble {
    val lines = letters.lines(text, max(12f, room - 6), SIZE)
    return bubble(lines, widthOf(lines, letters), x + 2, y - 9.6f - heightOf(lines), null, letters)
}

/** The same bubble over the head, centred over [cx], its tail under the middle; the tip at the height [y]. */
internal fun bubbleOver(text: String, cx: Float, y: Float, room: Float, letters: Lettering): Bubble {
    val lines = letters.lines(text, max(12f, room - 6), SIZE)
    val w = widthOf(lines, letters)
    val left = cx - w / 2
    return bubble(lines, w, left, y - 3.8f - heightOf(lines), cx - 1.6f - left, letters)
}

private fun widthOf(lines: List<String>, letters: Lettering) = max(13f, lines.maxOf { letters.width(it) } * SIZE + 7.6f)
private fun heightOf(lines: List<String>) = lines.size * PITCH + 4.2f

/** White, with a grey line and a soft shade that rises from its lower side; the tail [tail] from its left, or out of its left corner. */
private fun bubble(lines: List<String>, w: Float, left: Float, top: Float, tail: Float?, letters: Lettering): Bubble {
    val h = heightOf(lines)
    val r = ROUNDING
    val t = tail ?: 0f
    fun at(dx: Float, dy: Float) = "${left + dx} ${top + h + dy}"
    val d = buildString {
        append("M${left + r} ${top}H${left + w - r}a$r $r 0 0 1 $r ${r}V${top + h - r}a$r $r 0 0 1 ${-r} ${r}H${left + t + 7.4f}")
        append("C${at(t + 5.6f, 1.7f)} ${at(t + 3f, 3f)} ${at(t - 0.4f, 3f)}")
        if (tail == null) append("C${at(0.9f, 1.5f)} ${at(1.4f, -0.2f)} ${at(1.1f, -1.7f)}Q${at(0f, -2.8f)} ${at(0f, -r)}")
        else append("C${at(t + 0.9f, 1.7f)} ${at(t + 1.5f, 0.8f)} ${at(t + 1.3f, 0f)}H${left + r}a$r $r 0 0 1 ${-r} ${-r}")
        append("V${top + r}a$r $r 0 0 1 $r ${-r}Z")
    }
    val paper = Linear(left, top + h * 0.25f, left + 1.5f, top + h, listOf(0f to PAGE, 1f to PAGE_LOW))
    val nodes = sketch {
        group(0.5f, 1.3f) { fill(d, SHADOW) }
        solid(d, Tones(paper, PAGE_LOW, GREY), line = 1.7f, edge = 0f) {
            // The crisp part of the shade, along the lower and the right side.
            group(-0.8f, -1f) { fill("${d}M${left - 9} ${top - 9}h${w + 30}v${h + 30}h${-w - 30}Z", PAGE_FOLD, evenOdd = true) }
        }
        lines.forEachIndexed { i, line ->
            fill(letters.path(line, left + (w - letters.width(line) * SIZE) / 2, top + 2.1f + PITCH * (i + 0.5f) + SIZE * 0.33f, SIZE), WORDS)
        }
    }
    // It pops up from its tail.
    return Bubble(nodes, top)
}

/** Where a bubble pops up from: the foot of its tail. */
internal fun popFrom(x: Float, y: Float) = Cl.pop(x, y)
