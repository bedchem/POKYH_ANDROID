package dev.plattnericus.pokyh.ui.recap

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import dev.plattnericus.pokyh.ui.clean.CleanPainter
import dev.plattnericus.pokyh.ui.clean.Drawing
import dev.plattnericus.pokyh.ui.clean.FLOOR
import dev.plattnericus.pokyh.ui.clean.Lettering
import dev.plattnericus.pokyh.ui.clean.Sketch
import dev.plattnericus.pokyh.ui.clean.box
import dev.plattnericus.pokyh.ui.clean.drawing
import dev.plattnericus.pokyh.ui.clean.restingMascot
import dev.plattnericus.pokyh.ui.clean.tone
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

// The recap's poster in the clean art style (web components/recap/ShareCard.tsx): the same poster as
// the pixel one, drawn — round letters, rounded rows, the drawn mascot. One drawing of 180 × 320
// units: the page shows it at its own size, the picture to share is painted at six times that.

/** The poster's words; sizes and widths in its units (web ShareCard.tsx: T, wrapped, Lines). */
private class PosterLetters(private val sketch: Sketch, private val font: DrawnFont) {
    fun width(text: String) = font.width(text)

    private fun ink(color: Int) = tone(color and 0xFFFFFF)

    /** Text at (x, y) at [size] at most, shrunk to fit [room]; a shrunk one keeps its bottom where the full size would have it. */
    fun text(text: String, x: Float, y: Float, size: Float, color: Int, room: Float, along: Float = 0f) {
        var s = size
        while (s > 1 && width(text) * s > room) s--
        val cut = font.clip(text, floor(room / s))
        sketch.fill(font.line(cut, x - width(cut) * s * along, y + (size - s) * DrawnFont.CAP, s), ink(color))
    }

    class Wrapped(val set: List<String>, val size: Float) {
        val height = (set.size * (DrawnFont.CAP + DrawnFont.GAP) - DrawnFont.GAP) * size
    }

    /** Text over up to [lines] lines, as large as fits. */
    fun wrapped(text: String, size: Float, room: Float, lines: Int): Wrapped {
        var s = size
        var set = font.lines(text, floor(room / s))
        while (s > 1 && (set.size > lines || set.any { width(it) * s > room })) { s--; set = font.lines(text, floor(room / s)) }
        return Wrapped(set.take(lines).map { font.clip(it, floor(room / s)) }, s)
    }

    fun lines(w: Wrapped, x: Float, y: Float, color: Int, along: Float = 0f) = w.set.forEachIndexed { i, line ->
        sketch.fill(font.line(line, x - width(line) * w.size * along, y + i * (DrawnFont.CAP + DrawnFont.GAP) * w.size, w.size), ink(color))
    }
}

private const val BIG = 7.5f
private const val VALUE = 1.65f
private const val MASCOT = 2.35f

internal fun cleanPoster(d: PosterData, context: Context): Drawing = drawing(CARD_W.toFloat(), CARD_H.toFloat()) {
    val tx = PosterLetters(this, DrawnFont(Lettering.of(context)))
    val ink = inks(d.color)
    val big = d.items.firstOrNull()
    // Top down: the title (up to three lines), the name, the huge figure and its label, the rows;
    // then the mascot below them, peeking in.
    val title = tx.wrapped(d.title, 2f, 156f, 3)
    var y = 12 + title.height + 6
    val nameY = y
    if (d.name.isNotEmpty()) y += DrawnFont.CAP + 7
    val bigTop = y + 2
    val bigLabelY = bigTop + 7 * BIG + 9
    val bigLabel = big?.let { tx.wrapped(it.first, 2f, 160f, 1) }
    y = bigLabelY + (bigLabel?.height ?: 0f) + 8
    // A row is the label on the left and the figure on the right when both fit on one line; else the
    // label above and the figure large below it.
    val rows = d.items.drop(1).take(CARD_SLOTS - 1).map { row ->
        val oneLine = tx.width(row.first) + 8 + tx.width(row.second) * VALUE <= 144
        val top = y
        y += (if (oneLine) 20 else 30) + 3
        Triple(row, top, oneLine)
    }
    fill(box(0f, 0f, CARD_W.toFloat(), CARD_H.toFloat(), 0f), tone(d.color and 0xFFFFFF))
    // It stands behind the rows, never so low that its face leaves the poster.
    group(72f, max(240f, min(y + 4, 262f)), sx = MASCOT) {
        add(FLOOR)
        add(restingMascot(d.pose.pose, d.pose.worn))
    }
    tx.lines(title, 12f, 12f, ink.ink)
    if (d.name.isNotEmpty()) tx.text(d.name, 12f, nameY, 1f, ink.soft, 156f)
    if (big != null) {
        tx.text(big.second, 90f, bigTop, BIG, ink.ink, 164f, along = 0.5f)
        bigLabel?.let { tx.lines(it, 90f, bigLabelY, ink.ink, along = 0.5f) }
    }
    for ((row, top, oneLine) in rows) {
        fill(box(12f, top, 156f, if (oneLine) 20f else 30f, 6f), tone(ink.box and 0xFFFFFF))
        if (oneLine) {
            tx.text(row.first, 18f, top + 8.4f, 1f, ink.soft, 144f)
            tx.text(row.second, 162f, top + 3.9f, VALUE, ink.ink, 144f, along = 1f)
        } else {
            tx.text(row.first, 18f, top + 4, 1f, ink.soft, 144f)
            tx.text(row.second, 18f, top + 14, VALUE, ink.ink, 144f)
        }
    }
    tx.text("POKYH.COM", 10f, 306f, 1f, ink.ink, 70f)
}

/** The poster as a picture, [scale] pixels to a unit. */
internal fun cleanPosterPicture(d: PosterData, context: Context, scale: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(CARD_W * scale, CARD_H * scale, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.scale(scale.toFloat(), scale.toFloat())
    CleanPainter(dark = false, pictures = false).draw(canvas, cleanPoster(d, context).nodes)
    return bitmap
}

/** A pose on its own, as its tile shows it: the web's PoseIcon (viewBox -4 -16 48 54). */
private val poseDrawings = HashMap<CardPose, Drawing>()

internal fun poseDrawing(pose: CardPose): Drawing = poseDrawings.getOrPut(pose) {
    drawing(48f, 54f, x0 = -4f, y0 = -16f) {
        add(FLOOR)
        add(restingMascot(pose.pose, pose.worn))
    }
}
