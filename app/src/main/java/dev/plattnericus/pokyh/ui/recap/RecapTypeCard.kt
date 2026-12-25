package dev.plattnericus.pokyh.ui.recap

import dev.plattnericus.pokyh.ui.theme.ownLayer
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import dev.plattnericus.pokyh.R
import dev.plattnericus.pokyh.core.recap.PixelRect
import dev.plattnericus.pokyh.core.recap.RecapCardFrame
import dev.plattnericus.pokyh.core.recap.RecapPixelFont
import dev.plattnericus.pokyh.core.recap.RecapStoryModel
import dev.plattnericus.pokyh.core.recap.RecapTypeCard
import dev.plattnericus.pokyh.core.util.Ease
import dev.plattnericus.pokyh.ui.clean.Lettering
import dev.plattnericus.pokyh.ui.pixel.rememberReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

// The school type as a trading card, as the website's TypeCard.tsx draws it: every card the same
// pixel form (RecapCardFrame), dark, with a faint lattice of its own pixels (in the clean art style a
// plain card with round corners and a line round it). Top left the logo and
// "pokyh.com", top right the rating, in the pixel font; then the student's own picture, large
// (RecapCardFace.kt; their first name, large, when there is none); over its foot the type's name,
// centred, in holo, and what it means; below the picture the three figures. On the back the logo
// and "POKYH". The picture stays as it is; only four-pointed sparkles twinkle on it now and then,
// as a shiny Pokémon comes in, and burst once as the card lands. The card stands in 3D, as thick
// as a real one, and sways on its own; a tap turns it over.
//
// The reveal, the first time the page comes: the card rises face down and is turned over once,
// lifted a little while it turns; landed, it leans once while a light sweeps over it. Coming back
// to the page it just turns in. With reduced motion it simply lies there.
//
// Every face is drawn flat in dp and put in its place in space through one projective matrix, so
// the card is exactly the website's 3D transforms.

/** What a card says. */
internal data class CardInfo(
    val name: String,
    val text: String,
    val why: List<RecapStoryModel.StatusStat>,
    val share: String?,
    val rating: String,
)

internal enum class CardRun { Deal, Reveal, Still }

// ── 3D ──────────────────────────────────────────────────────────────────────

/** A CSS transform matrix (column vectors, y down), row by row. */
internal class M4(val m: DoubleArray) {
    operator fun get(r: Int, c: Int) = m[r * 4 + c]

    operator fun times(b: M4): M4 {
        val out = DoubleArray(16)
        for (r in 0 until 4) for (c in 0 until 4) {
            var s = 0.0
            for (k in 0 until 4) s += this[r, k] * b[k, c]
            out[r * 4 + c] = s
        }
        return M4(out)
    }

    /** A point through the matrix: x, y, z and w. */
    fun apply(x: Double, y: Double, z: Double = 0.0) = doubleArrayOf(
        this[0, 0] * x + this[0, 1] * y + this[0, 2] * z + this[0, 3],
        this[1, 0] * x + this[1, 1] * y + this[1, 2] * z + this[1, 3],
        this[2, 0] * x + this[2, 1] * y + this[2, 2] * z + this[2, 3],
        this[3, 0] * x + this[3, 1] * y + this[3, 2] * z + this[3, 3],
    )

    /** The depth of the point it puts the origin at. */
    val depth: Double get() = this[2, 3]

    /** As a flat face (z = 0) is drawn through it: the 2D projective part. */
    fun into(out: Matrix) {
        out.setValues(floatArrayOf(
            this[0, 0].toFloat(), this[0, 1].toFloat(), this[0, 3].toFloat(),
            this[1, 0].toFloat(), this[1, 1].toFloat(), this[1, 3].toFloat(),
            this[3, 0].toFloat(), this[3, 1].toFloat(), this[3, 3].toFloat(),
        ))
    }

    companion object {
        val identity = M4(doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0))
        fun translate(x: Double, y: Double, z: Double = 0.0) = M4(doubleArrayOf(1.0, 0.0, 0.0, x, 0.0, 1.0, 0.0, y, 0.0, 0.0, 1.0, z, 0.0, 0.0, 0.0, 1.0))
        fun scale(s: Double) = M4(doubleArrayOf(s, 0.0, 0.0, 0.0, 0.0, s, 0.0, 0.0, 0.0, 0.0, s, 0.0, 0.0, 0.0, 0.0, 1.0))
        fun rotateX(deg: Double): M4 {
            val a = Math.toRadians(deg); val c = cos(a); val s = sin(a)
            return M4(doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0, c, -s, 0.0, 0.0, s, c, 0.0, 0.0, 0.0, 0.0, 1.0))
        }
        fun rotateY(deg: Double): M4 {
            val a = Math.toRadians(deg); val c = cos(a); val s = sin(a)
            return M4(doubleArrayOf(c, 0.0, s, 0.0, 0.0, 1.0, 0.0, 0.0, -s, 0.0, c, 0.0, 0.0, 0.0, 0.0, 1.0))
        }
        fun perspective(d: Double) = M4(doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, -1 / d, 1.0))
    }
}

/** The light on the holo: where it falls (percent) and how strong. */
internal data class Light(val mx: Double = 50.0, val my: Double = 50.0, val hyp: Double = 0.3)

// ── The card's art ──────────────────────────────────────────────────────────

/** Everything a card is drawn with, read once: the font, the logo, the pixel parts as paths in grid units. */
internal class CardArt private constructor(context: Context, val clean: Boolean) {
    private val res = context.resources
    /** Plus Jakarta Sans (one variable file); each paint sets its weight. */
    val jakarta: Typeface = runCatching { ResourcesCompat.getFont(context, R.font.plus_jakarta_sans_variable) }.getOrNull() ?: Typeface.DEFAULT
    // The app's own logo at its full size, whatever the screen's density.
    val logo: Bitmap = BitmapFactory.decodeResource(res, R.drawable.pokyh_logo, BitmapFactory.Options().apply { inScaled = false })

    private val px = RecapCardFrame.pixels
    private val font = DrawnFont(Lettering.of(context))
    // In the clean art style a plain card with round corners (cardFrame.ts drawn()), the same mirrored.
    val form = if (clean) soft(1f, 1f, RecapCardFrame.W.toFloat() - 2, RecapCardFrame.H.toFloat() - 2, 15f) else path(px.form)
    val formMirrored = if (clean) form else path(px.form, mirrored = true)
    /** The picture's window, in its own units (0, 0 its top left). */
    val photo = if (clean) soft(0f, 0f, PHOTO_W, PHOTO_H, RecapCardFrame.PHOTO_R.toFloat()) else path(px.photo)
    /** All of the card's room but the window: what is cut off it, softly. */
    val offPhoto = Path(photo).apply { toggleInverseFillType() }
    val brand = if (clean) font.line("pokyh.com", 27f, 13f, 1f) else path(RecapPixelFont.rects("pokyh.com", 1.0).rects, dx = 27.0, dy = 13.0)
    val back = if (clean) font.line("POKYH", (RecapCardFrame.W.toFloat() - font.width("POKYH") * 3) / 2, 156f, 3f)
    else RecapPixelFont.rects("POKYH", 3.0).let { path(it.rects, dx = (RecapCardFrame.W - it.width) / 2, dy = 156.0) }
    val lattice = Path().apply {
        val cells = listOf(0 to 0, 2 to 2, 4 to 4, 6 to 6, 6 to 2, 2 to 6)
        var ty = 0.0
        while (ty < RecapCardFrame.H) {
            var tx = 0.0
            while (tx < RecapCardFrame.W) {
                for ((cx, cy) in cells) addRect((tx + cx).toFloat(), (ty + cy).toFloat(), (tx + cx + 2).toFloat(), (ty + cy + 2).toFloat(), Path.Direction.CW)
                tx += 8
            }
            ty += 8
        }
    }
    /** A sparkle's four points, in a box of 24. */
    val star = Path().apply {
        moveTo(12f, 1f)
        cubicTo(12.7f, 8.3f, 15.7f, 11.3f, 23f, 12f)
        cubicTo(15.7f, 12.7f, 12.7f, 15.7f, 12f, 23f)
        cubicTo(11.3f, 15.7f, 8.3f, 12.7f, 1f, 12f)
        cubicTo(8.3f, 11.3f, 11.3f, 8.3f, 12f, 1f)
        close()
    }
    private val ratings = HashMap<String, Path>()

    fun rating(text: String): Path = ratings.getOrPut(text) {
        if (clean) return@getOrPut font.line(text, RecapCardFrame.PHOTO_X1.toFloat() - font.width(text) * 2, 10f, 2f)
        val shape = RecapPixelFont.rects(text, 2.0)
        path(shape.rects, dx = RecapCardFrame.PHOTO_X1 - shape.width, dy = 10.0)
    }

    companion object {
        private const val PHOTO_W = (RecapCardFrame.PHOTO_X1 - RecapCardFrame.PHOTO_X0).toFloat()
        private const val PHOTO_H = (RecapCardFrame.PHOTO_Y1 - RecapCardFrame.PHOTO_Y0).toFloat()

        private val shared = HashMap<Boolean, CardArt>()
        fun of(context: Context, clean: Boolean): CardArt = synchronized(shared) { shared.getOrPut(clean) { CardArt(context.applicationContext, clean) } }

        private fun soft(x: Float, y: Float, w: Float, h: Float, r: Float) = Path().apply { addRoundRect(x, y, x + w, y + h, r, r, Path.Direction.CW) }

        fun path(rects: List<PixelRect>, mirrored: Boolean = false, dx: Double = 0.0, dy: Double = 0.0) = Path().apply {
            for (r in rects) {
                val x = if (mirrored) RecapCardFrame.W - (r.x + r.w) else r.x + dx
                addRect(x.toFloat(), (r.y + dy).toFloat(), (x + r.w).toFloat(), (r.y + dy + r.h).toFloat(), Path.Direction.CW)
            }
        }

        val HUES = RecapTypeCard.HUES.map { it.toInt() }.toIntArray()

        fun white(alpha: Double) = android.graphics.Color.argb((alpha * 255).toInt().coerceIn(0, 255), 255, 255, 255)

        /** The sheen: two soft white lines. */
        fun sheen(a: Float, b: Float, c: Float, d: Float, e: Float, f: Float, peak1: Double, peak2: Double) =
            intArrayOf(white(0.0), white(peak1), white(0.0), white(0.0), white(peak2), white(0.0)) to floatArrayOf(a, b, c, d, e, f)

        fun rainbow(hues: IntArray = HUES) = hues to FloatArray(hues.size) { it / (hues.size - 1f) }

        /**
         * A CSS linear-gradient at [angle] degrees, as large as [size] times the box and placed at
         * [px], [py] (percent, as background-position), repeating; drawn over the box at 0, 0.
         */
        fun gradient(canvas: Canvas, bw: Float, bh: Float, angle: Double, stops: Pair<IntArray, FloatArray>, size: Float, px: Double, py: Double, paint: Paint) {
            val tw = bw * size
            val th = bh * size
            fun start(free: Float, p: Double, tile: Float): Float {
                var o = (free * p / 100).toFloat() % tile
                if (o > 0) o -= tile
                return o
            }
            val x0 = start(bw - tw, px, tw)
            val y0 = start(bh - th, py, th)
            val a = Math.toRadians(angle)
            val dx = sin(a).toFloat()
            val dy = (-cos(a)).toFloat()
            val half = (abs(tw * sin(a)) + abs(th * cos(a))).toFloat() / 2
            var y = y0
            while (y < bh) {
                var x = x0
                while (x < bw) {
                    val cx = x + tw / 2
                    val cy = y + th / 2
                    paint.shader = LinearGradient(cx - dx * half, cy - dy * half, cx + dx * half, cy + dy * half, stops.first, stops.second, Shader.TileMode.CLAMP)
                    canvas.drawRect(x, y, x + tw, y + th, paint)
                    x += tw
                }
                y += th
            }
            paint.shader = null
        }
    }
}

/** A text paint in Plus Jakarta Sans at a weight; its letters at their exact places, as the card is laid out in dp, where whole ones bunch them up. */
private fun jakarta(art: CardArt, weight: Int, size: Float, color: Int, spacing: Float = 0f) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
    typeface = art.jakarta
    fontVariationSettings = "'wght' $weight"
    textSize = size
    this.color = color
    letterSpacing = spacing
}

private fun layout(s: String, paint: TextPaint, width: Int, lines: Int, spacing: Float, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL): StaticLayout =
    StaticLayout.Builder.obtain(s, 0, s.length, paint, max(1, width))
        .setAlignment(align)
        .setMaxLines(lines)
        .setEllipsize(TextUtils.TruncateAt.END)
        .setLineSpacing(0f, spacing)
        .setIncludePad(false)
        .build()

private fun widthOf(s: String, paint: TextPaint) = kotlin.math.ceil(Layout.getDesiredWidth(s, paint)).toInt()

/** A card's words laid out once for its width: the name, what it means, the figures, the share label. */
private class CardWords(art: CardArt, info: CardInfo, w: Float) {
    val cqw = w / 100
    val unit = w / RecapCardFrame.W.toFloat()
    // The name and what it means: over the picture's foot, centred, 7 units in from its sides.
    val titleWidth = ((RecapCardFrame.PHOTO_X1 - RecapCardFrame.PHOTO_X0 - 14) * unit).toFloat()
    val nameLines: List<String>
    val nameFont: TextPaint
    val text: StaticLayout
    // The three figures side by side: the first two as wide as they are, the last the rest.
    val figures: List<Pair<StaticLayout, StaticLayout>>
    val columns: FloatArray
    val share: StaticLayout?

    init {
        val (lines, size) = RecapTypeCard.nameLines(info.name)
        nameLines = lines
        nameFont = jakarta(art, 800, (size * cqw).toFloat(), android.graphics.Color.WHITE, -0.025f)
        text = layout(info.text, jakarta(art, 600, 3.3f * cqw, 0xDBECECF4.toInt()), titleWidth.toInt(), 2, 1.32f, Layout.Alignment.ALIGN_CENTER)
        val label = jakarta(art, 700, 2.8f * cqw, 0xFF8D8D9C.toInt())
        val value = jakarta(art, 800, 4.2f * cqw, 0xFFECECF4.toInt()).apply { fontFeatureSettings = "tnum" }
        val total = ((RecapCardFrame.PHOTO_X1 - RecapCardFrame.PHOTO_X0) * unit).toFloat()
        val gap = 4.5f * cqw
        val fixed = info.why.dropLast(1).map { max(widthOf(it.label, label), widthOf(it.value, value)).toFloat() }
        val last = max(1f, total - fixed.sum() - gap * fixed.size)
        columns = (fixed + last).toFloatArray()
        figures = info.why.mapIndexed { i, f ->
            val cw = columns.getOrElse(i) { last }.toInt()
            val lines = if (i == info.why.lastIndex) 2 else 1
            layout(f.label, label, cw, lines, 1.2f) to layout(f.value, value, cw, lines, 1.2f)
        }
        share = info.share?.let { s ->
            val chip = jakarta(art, 800, 3f * cqw, 0xFF1A1424.toInt())
            layout(s, chip, widthOf(s, chip) + 1, 1, 1.2f)
        }
    }

    val nameLine get() = nameFont.textSize * 1.04f
    val nameHeight get() = nameLines.size * nameLine

    // Over the picture's foot, centred: the name, then what it means; the block's foot 6 units above the picture's.
    fun titleLeft(unit: Float) = ((RecapCardFrame.PHOTO_X0 + 7) * unit).toFloat()
    fun nameTop(unit: Float) = ((RecapCardFrame.PHOTO_Y1 - 6) * unit).toFloat() - (nameHeight + 1.6f * cqw + text.height)
    fun textTop(unit: Float) = nameTop(unit) + nameHeight + 1.6f * cqw
}

/**
 * Draws cards. Every face is drawn flat into bitmaps first, and only those bitmaps go through the
 * card's perspective: drawn straight through a perspective matrix, Android lost gradients, layers
 * and text now and then (the holo name, the picture's darkened foot, the label vanished). The
 * still parts are drawn once; the holo name and label again only when the light moves; the
 * sparkles are one small sprite.
 */
internal class CardPainter(private val art: CardArt, private val density: Float) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    // Pixels keep their edges; drawn lines are smooth.
    private val plain = Paint(if (art.clean) Paint.ANTI_ALIAS_FLAG else 0)
    /** A drawn card has a line round it. */
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; color = 0xFF3A3A49.toInt() }
    private val cutOff = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
    private val image = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val faded = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val words = HashMap<Pair<CardInfo, Float>, CardWords>()
    private val whoFonts = HashMap<Pair<String, Float>, Pair<List<String>, TextPaint>>()
    private val rect = RectF()
    private val spriteMatrix = Matrix()

    /** A bitmap drawn for a key, drawn anew only when the key changes. */
    private class Cached { var key: Any? = null; var bitmap: Bitmap? = null }
    private val frontArt = Cached()
    private val backArt = Cached()
    private val nameArt = Cached()
    private val shareArt = Cached()
    private val bandArt = Cached()

    private fun cached(c: Cached, key: Any, wDp: Float, hDp: Float, draw: (Canvas) -> Unit): Bitmap {
        val pw = max(1, kotlin.math.ceil(wDp * density).toInt())
        val ph = max(1, kotlin.math.ceil(hDp * density).toInt())
        val old = c.bitmap
        if (c.key == key && old != null && old.width == pw && old.height == ph) return old
        val bitmap = if (old != null && old.width == pw && old.height == ph) old.apply { eraseColor(0) } else Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(density, density)
        draw(canvas)
        c.bitmap = bitmap
        c.key = key
        return bitmap
    }

    /** One sparkle, white: four points and a soft halo, 64 px for a box of 24 units. */
    private val sprite: Bitmap by lazy {
        Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).also { bitmap ->
            val c = Canvas(bitmap)
            c.scale(64f / 24f, 64f / 24f)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = RadialGradient(12f, 12f, 8f, intArrayOf(CardArt.white(0.75), 0), null, Shader.TileMode.CLAMP)
            c.drawCircle(12f, 12f, 8f, p)
            p.shader = null
            p.color = android.graphics.Color.WHITE
            c.drawPath(art.star, p)
        }
    }

    private fun wordsOf(info: CardInfo, w: Float) = words.getOrPut(info to w) {
        if (words.size > 24) words.clear()
        CardWords(art, info, w)
    }

    private fun grid(canvas: Canvas, unit: Float, draw: () -> Unit) {
        canvas.save()
        canvas.scale(unit, unit)
        draw()
        canvas.restore()
    }

    fun edge(canvas: Canvas, w: Float, color: Int) {
        val unit = w / RecapCardFrame.W.toFloat()
        plain.color = color
        grid(canvas, unit) { canvas.drawPath(art.form, plain) }
    }

    /** The front, through the card's place in space: its still art, the holo name and label, the sparkles, the light band. */
    fun front(canvas: Canvas, info: CardInfo, face: CardFace, light: Light, sweep: Double?, sparkles: Sparkles?, w: Float, h: Float) {
        val unit = w / RecapCardFrame.W.toFloat()
        val c = wordsOf(info, w)
        val still = cached(frontArt, listOf(info, face.name, face.ready, face.picture?.generationId, System.identityHashCode(face.picture), w), w, h) { flat(it, info, face, c, w, h, unit) }
        rect.set(0f, 0f, w, h)
        canvas.drawBitmap(still, null, rect, image)
        // The light moves the holo by whole steps of half a percent: no need to draw it anew for less.
        val lightKey = listOf((light.mx * 2).toInt(), (light.my * 2).toInt(), (light.hyp * 100).toInt())
        val pad = c.nameFont.textSize * 0.3f
        val nameW = c.titleWidth + 2 * pad
        val nameH = c.nameHeight + 2 * pad
        val name = cached(nameArt, listOf(info.name, lightKey, w), nameW, nameH) { holoName(it, c, light, pad) }
        val left = c.titleLeft(unit)
        val top = c.nameTop(unit)
        rect.set(left - pad, top - pad, left - pad + nameW, top - pad + nameH)
        canvas.drawBitmap(name, null, rect, image)
        c.share?.let { layout ->
            val pw = layout.getLineWidth(0) + 4.4f * c.cqw
            val ph = layout.height + 1f * c.cqw
            val label = cached(shareArt, listOf(info.share, lightKey, w), pw, ph) { shareLabel(it, layout, light, pw, ph, c.cqw) }
            val x = ((RecapCardFrame.PHOTO_X0 + 6) * unit).toFloat()
            val y = ((RecapCardFrame.PHOTO_Y0 + 6) * unit).toFloat()
            rect.set(x, y, x + pw, y + ph)
            canvas.drawBitmap(label, null, rect, image)
        }
        if (sparkles != null) {
            val pw = ((RecapCardFrame.PHOTO_X1 - RecapCardFrame.PHOTO_X0) * unit).toFloat()
            val ph = ((RecapCardFrame.PHOTO_Y1 - RecapCardFrame.PHOTO_Y0) * unit).toFloat()
            val x0 = (RecapCardFrame.PHOTO_X0 * unit).toFloat()
            val y0 = (RecapCardFrame.PHOTO_Y0 * unit).toFloat()
            RecapTypeCard.SPARKLES.forEachIndexed { i, sp ->
                val s = sparkles.at(i, sp)
                if (s.scale <= 0.001 || s.opacity <= 0.001) return@forEachIndexed
                val side = (sp.size * 11 * c.cqw * s.scale).toFloat()
                spriteMatrix.reset()
                spriteMatrix.postTranslate(-32f, -32f)
                spriteMatrix.postScale(side / 64f, side / 64f)
                spriteMatrix.postRotate(s.turn.toFloat())
                spriteMatrix.postTranslate(x0 + (sp.x / 100 * pw).toFloat(), y0 + (sp.y / 100 * ph).toFloat())
                faded.alpha = (s.opacity * 255).toInt().coerceIn(0, 255)
                canvas.drawBitmap(sprite, spriteMatrix, faded)
            }
        }
        if (sweep != null) sweepBand(canvas, sweep, w, h, unit)
    }

    /** The front's still art, flat: the form, logo row, picture (or first name) with its darkened foot, what it means, the figures. */
    private fun flat(canvas: Canvas, info: CardInfo, face: CardFace, c: CardWords, w: Float, h: Float, unit: Float) {
        grid(canvas, unit) {
            plain.color = RecapCardFrame.GROUND.toInt(); canvas.drawPath(art.form, plain)
            if (art.clean) canvas.drawPath(art.form, rim)
            plain.color = RecapCardFrame.INK.toInt()
            canvas.drawPath(art.brand, plain)
            canvas.drawPath(art.rating(info.rating), plain)
        }
        depth(canvas, w, h, mirrored = false)
        logo(canvas, w * 0.073f, h * 0.049f, w * 0.056f)
        photo(canvas, face, unit, c.cqw)
        canvas.save()
        canvas.translate(c.titleLeft(unit), c.textTop(unit))
        c.text.draw(canvas)
        canvas.restore()
        figures(canvas, c, unit)
    }

    /** The card's stock: a faint quilted lattice of its own pixels and a lighter middle, within its form. */
    private fun depth(canvas: Canvas, w: Float, h: Float, mirrored: Boolean) {
        val unit = w / RecapCardFrame.W.toFloat()
        canvas.save()
        canvas.scale(unit, unit)
        canvas.clipPath(if (mirrored) art.formMirrored else art.form)
        canvas.scale(1 / unit, 1 / unit)
        fill.shader = RadialGradient(w / 2, h * 0.4f, w * 0.49f, intArrayOf(CardArt.white(0.03), 0), null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, fill)
        fill.shader = null
        if (!art.clean) {
            canvas.scale(unit, unit)
            plain.color = CardArt.white(0.05)
            canvas.drawPath(art.lattice, plain)
        }
        canvas.restore()
    }

    private fun logo(canvas: Canvas, x: Float, y: Float, side: Float) {
        canvas.save()
        val path = Path().apply { addRoundRect(x, y, x + side, y + side, side * 0.22f, side * 0.22f, Path.Direction.CW) }
        canvas.clipPath(path)
        rect.set(x, y, x + side, y + side)
        canvas.drawBitmap(art.logo, null, rect, image)
        canvas.restore()
    }

    /** The student's picture (or first name), its corners rounded in pixels, the foot darkened. */
    private fun photo(canvas: Canvas, face: CardFace, unit: Float, cqw: Float) {
        val pw = ((RecapCardFrame.PHOTO_X1 - RecapCardFrame.PHOTO_X0) * unit).toFloat()
        val ph = ((RecapCardFrame.PHOTO_Y1 - RecapCardFrame.PHOTO_Y0) * unit).toFloat()
        canvas.save()
        canvas.translate((RecapCardFrame.PHOTO_X0 * unit).toFloat(), (RecapCardFrame.PHOTO_Y0 * unit).toFloat())
        // Round corners are cut off at the end, softly; a clip's edge is hard.
        if (art.clean) canvas.saveLayer(0f, 0f, pw, ph, null) else {
            canvas.scale(unit, unit)
            canvas.clipPath(art.photo)
            canvas.scale(1 / unit, 1 / unit)
        }
        fill.shader = RadialGradient(pw * 0.5f, ph * 0.3f, max(pw, ph) * 1.05f, intArrayOf(0xFF23232E.toInt(), 0xFF121218.toInt()), null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, pw, ph, fill)
        fill.shader = null
        // A picture drawn here (a software canvas) must not live in graphics memory.
        val picture = face.picture?.let { if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it }
        if (picture != null) {
            // Filling the window; faces sit in a picture's upper part.
            val s = max(pw / picture.width, ph / picture.height)
            val bw = picture.width * s
            val bh = picture.height * s
            val left = (pw - bw) * 0.5f
            val top = (ph - bh) * 0.3f
            rect.set(left, top, left + bw, top + bh)
            canvas.drawBitmap(picture, null, rect, image)
        } else if (face.ready && face.name.isNotEmpty()) {
            who(canvas, face.name, pw, ph, cqw)
        }
        // Its foot darkens into the card, so the name reads on any picture.
        fill.shader = LinearGradient(
            0f, 0f, 0f, ph,
            intArrayOf(0, 0, android.graphics.Color.argb(128, 11, 11, 15), android.graphics.Color.argb(240, 11, 11, 15)),
            floatArrayOf(0f, 0.45f, 0.66f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, pw, ph, fill)
        fill.shader = null
        if (art.clean) {
            canvas.scale(unit, unit)
            canvas.drawPath(art.offPhoto, cutOff)
            canvas.restore()
        }
        canvas.restore()
    }

    /** No picture: the first name, large, in the window's upper part (the type's name has the foot). */
    private fun who(canvas: Canvas, name: String, pw: Float, ph: Float, cqw: Float) {
        val (lines, font) = whoFonts.getOrPut(name to cqw) {
            if (whoFonts.size > 8) whoFonts.clear()
            val (lines, size) = RecapTypeCard.nameLines(name, 70.0, 17.0)
            lines to jakarta(art, 800, (size * cqw).toFloat(), RecapCardFrame.INK.toInt(), -0.025f)
        }
        val line = font.textSize * 0.95f
        val fm = font.fontMetrics
        val box = ph * 0.6f
        var y = (box - line * lines.size) / 2 + line / 2 - (fm.ascent + fm.descent) / 2
        for (l in lines) {
            canvas.drawText(l, (pw - font.measureText(l)) / 2, y, font)
            y += line
        }
    }

    /** The type's name in holo, flat, with [pad] of room around it (for the dots of Ä Ö Ü). */
    private fun holoName(canvas: Canvas, c: CardWords, light: Light, pad: Float) {
        val bw = c.titleWidth
        val font = c.nameFont
        val fm = font.fontMetrics
        var y = pad + c.nameLine / 2 - (fm.ascent + fm.descent) / 2
        for (l in c.nameLines) {
            canvas.drawText(l, pad + (bw - font.measureText(l)) / 2, y, font)
            y += c.nameLine
        }
        val boxW = bw + 2 * pad
        val boxH = c.nameHeight + 2 * pad
        fill.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        CardArt.gradient(canvas, boxW, boxH, 120.0, CardArt.rainbow(), 4f, light.mx * 1.6, light.my * 1.6, fill)
        fill.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        CardArt.gradient(canvas, boxW, boxH, 115.0, CardArt.sheen(0.25f, 0.33f, 0.41f, 0.62f, 0.69f, 0.76f, 0.8, 0.67), 3f, light.mx * 2.2, light.my * 2.2, fill)
        fill.xfermode = null
    }

    /** How many have it: a small holo label, flat. */
    private fun shareLabel(canvas: Canvas, share: StaticLayout, light: Light, pw: Float, ph: Float, cqw: Float) {
        canvas.clipPath(Path().apply { addRoundRect(0f, 0f, pw, ph, ph / 2, ph / 2, Path.Direction.CW) })
        CardArt.gradient(canvas, pw, ph, 120.0, CardArt.rainbow(), 4f, light.mx * 1.6, light.my * 1.6, fill)
        CardArt.gradient(canvas, pw, ph, 115.0, intArrayOf(CardArt.white(0.0), CardArt.white(0.6), CardArt.white(0.0)) to floatArrayOf(0.25f, 0.33f, 0.41f), 3f, light.mx * 2.2, light.my * 2.2, fill)
        canvas.translate(2.2f * cqw, 0.5f * cqw)
        share.draw(canvas)
    }

    /** Below the picture: the three figures side by side. */
    private fun figures(canvas: Canvas, c: CardWords, unit: Float) {
        if (c.figures.isEmpty()) return
        val cqw = c.cqw
        canvas.save()
        canvas.translate((RecapCardFrame.PHOTO_X0 * unit).toFloat(), ((RecapCardFrame.PHOTO_Y1 + 5) * unit).toFloat())
        c.figures.forEachIndexed { i, (label, value) ->
            canvas.save()
            label.draw(canvas)
            canvas.translate(0f, label.height + 0.5f * cqw)
            value.draw(canvas)
            canvas.restore()
            canvas.translate(c.columns.getOrElse(i) { 0f } + 4.5f * cqw, 0f)
        }
        canvas.restore()
    }

    /** The light band of the lean, across the card once: a band drawn once, moved and faded within the card's form. */
    private fun sweepBand(canvas: Canvas, t: Double, w: Float, h: Float, unit: Float) {
        val opacity = if (t < 0.18) t / 0.18 else if (t > 0.8) (1 - t) / 0.2 else 1.0
        val bw = w * 0.55f
        val bh = h * 1.3f
        val band = cached(bandArt, w, bw, bh) { c ->
            fill.shader = LinearGradient(
                0f, 0f, bw, 0f,
                intArrayOf(CardArt.white(0.0), CardArt.white(0.07), CardArt.white(0.25), CardArt.white(0.07), CardArt.white(0.0)),
                floatArrayOf(0f, 0.3f, 0.5f, 0.7f, 1f), Shader.TileMode.CLAMP,
            )
            c.drawRect(0f, 0f, bw, bh, fill)
            fill.shader = null
        }
        canvas.save()
        canvas.scale(unit, unit)
        canvas.clipPath(art.form)
        canvas.scale(1 / unit, 1 / unit)
        canvas.translate((-bw + bw * 3 * SWEEP(t)).toFloat(), -h * 0.15f)
        canvas.skew(-tan(Math.toRadians(14.0)).toFloat(), 0f)
        faded.alpha = (opacity * 255).toInt().coerceIn(0, 255)
        rect.set(0f, 0f, bw, bh)
        canvas.drawBitmap(band, null, rect, faded)
        canvas.restore()
    }

    /** The back, through its place in space: the form mirrored (so it lies exactly on the edge), the logo, "POKYH" under it. */
    fun back(canvas: Canvas, w: Float, h: Float) {
        val unit = w / RecapCardFrame.W.toFloat()
        val still = cached(backArt, w, w, h) { c ->
            grid(c, unit) {
                plain.color = RecapCardFrame.GROUND.toInt(); c.drawPath(this.art.formMirrored, plain)
                if (this.art.clean) c.drawPath(this.art.formMirrored, rim)
                plain.color = RecapCardFrame.INK.toInt()
                c.drawPath(this.art.back, plain)
            }
            depth(c, w, h, mirrored = true)
            logo(c, w * 0.28f, h * 0.26f, w * 0.44f)
        }
        rect.set(0f, 0f, w, h)
        canvas.drawBitmap(still, null, rect, image)
    }

    private companion object {
        val SWEEP = Ease(0.45, 0.0, 0.55, 1.0)
    }
}

// ── The sparkles ────────────────────────────────────────────────────────────

internal data class SparkleState(val scale: Double, val turn: Double, val opacity: Double)

/** Where the sparkles are in their motion: twinkling now and then, or (after [burstAt]) all bursting once. */
internal class Sparkles(private val now: Double, private val twinkleFrom: Double, private val burstAt: Double?) {
    fun at(i: Int, sp: RecapTypeCard.Sparkle): SparkleState {
        if (burstAt != null) {
            val t = (now - burstAt - i * 0.09) / 1.1
            if (t <= 0) return SparkleState(0.0, 0.0, 0.0)
            return SparkleState(
                track(at(0.0, 0.0, BURST), at(0.35, 1.25, BURST), at(1.0, 0.0))(t),
                track(at(0.0, 0.0, BURST), at(0.35, 60.0, BURST), at(1.0, 150.0))(t),
                track(at(0.0, 0.0, BURST), at(0.35, 1.0, BURST), at(1.0, 0.0))(t),
            )
        }
        val since = now - twinkleFrom - sp.delay
        if (since < 0) return SparkleState(0.0, 0.0, 0.0)
        val t = (since % TWINKLE) / TWINKLE
        val e = Ease.EaseInOut
        return SparkleState(
            track(at(0.0, 0.0, e), at(0.72, 0.0, e), at(0.82, 1.0, e), at(0.92, 0.3, e), at(1.0, 0.0))(t),
            track(at(0.0, 0.0, e), at(0.72, 0.0, e), at(0.82, 45.0, e), at(0.92, 90.0, e), at(1.0, 0.0))(t),
            track(at(0.0, 0.0, e), at(0.72, 0.0, e), at(0.82, 1.0, e), at(0.92, 0.7, e), at(1.0, 0.0))(t),
        )
    }

    private companion object {
        const val TWINKLE = 4.2
        val BURST = Ease(0.2, 0.8, 0.3, 1.0)
    }
}

// ── The card on its stage ───────────────────────────────────────────────────

private const val GLEAM = 1.7
private const val PERSPECTIVE = 1100.0
private const val EDGES = 7
private val LEAN_OUT = Ease(0.45, 0.0, 0.55, 1.0)
private val LEAN_BACK = Ease(0.4, 0.0, 0.3, 1.0)

@Composable
internal fun TypeCardView(info: CardInfo, face: CardFace, run: CardRun, label: String, modifier: Modifier = Modifier, onLanded: (() -> Unit)? = null) {
    val context = LocalContext.current
    val reduced = rememberReducedMotion()
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val clean = isClean()
    val painter = remember(density, clean) { CardPainter(CardArt.of(context, clean), density) }
    // Seconds since the card came; every frame while it moves.
    val clock = remember { mutableDoubleStateOf(0.0) }
    var landed by remember { mutableStateOf(run == CardRun.Still || reduced) }
    // When the reveal began (it waits a moment for the picture), in clock seconds.
    var dealFrom by remember { mutableStateOf<Double?>(null) }
    var gleamAt by remember { mutableStateOf<Double?>(null) }
    var swayFrom by remember { mutableDoubleStateOf(0.0) }
    var flipped by remember { mutableStateOf(false) }
    var flipAt by remember { mutableStateOf<Double?>(null) }
    val ready by rememberUpdatedState(face.ready)

    LaunchedEffect(reduced) {
        if (reduced) return@LaunchedEffect
        var start = -1L
        while (true) androidx.compose.runtime.withFrameNanos { now ->
            if (start < 0) start = now
            clock.doubleValue = (now - start) / 1e9
        }
    }
    LaunchedEffect(Unit) {
        if (reduced || run == CardRun.Still) {
            landed = true
            return@LaunchedEffect
        }
        if (run == CardRun.Deal) {
            // The picture first (a moment at most), so it never comes in while the card turns.
            withTimeoutOrNull(RecapTypeCard.PICTURE_WAIT) { snapshotFlow { ready }.first { it } }
            dealFrom = clock.doubleValue
            delay(RecapTypeCard.DEAL.toLong())
            landed = true
            onLanded?.invoke()
            delay(120)
        } else {
            landed = true
            swayFrom = clock.doubleValue
            delay(500)
            onLanded?.invoke()
            delay(250)
        }
        gleamAt = clock.doubleValue
        delay((GLEAM * 1000).toLong())
        gleamAt = null
        swayFrom = clock.doubleValue
    }

    Box(
        modifier
            .widthIn(max = 352.dp)
            .aspectRatio((RecapCardFrame.W / RecapCardFrame.H).toFloat())
            .pointerInput(landed, run) {
                detectTapGestures {
                    if (!landed && run == CardRun.Deal) return@detectTapGestures
                    flipped = !flipped
                    flipAt = clock.doubleValue
                }
            }
            .semantics {
                contentDescription = label
                role = Role.Image
            },
    ) {
        Canvas(Modifier.matchParentSize().ownLayer()) {
            val now = clock.doubleValue
            val w = (size.width / density).toDouble()
            val h = w * RecapCardFrame.H / RecapCardFrame.W
            drawIntoCanvas { c ->
                val canvas = c.nativeCanvas
                canvas.save()
                canvas.scale(density, density)
                stage(canvas, painter, now, w, h, info, face, run, reduced, landed, dealFrom, gleamAt, swayFrom, flipped, flipAt)
                canvas.restore()
            }
        }
    }
}

private class Tilt(val rx: Double, val ry: Double, val light: Light, val sweep: Double?)

/** The tilt and the light: the lean after landing, else the sway on its own. */
private fun tiltAt(now: Double, landed: Boolean, reduced: Boolean, gleamAt: Double?, swayFrom: Double): Tilt {
    if (gleamAt != null) {
        val t = min(1.0, (now - gleamAt) / GLEAM)
        val rx = track(at(0.0, 0.0, LEAN_OUT), at(0.38, -4.0, LEAN_BACK), at(1.0, 0.0))(t)
        val ry = track(at(0.0, 0.0, LEAN_OUT), at(0.38, 22.0, LEAN_BACK), at(1.0, 0.0))(t)
        val mx = track(at(0.0, 50.0, LEAN_OUT), at(0.38, 84.0, LEAN_BACK), at(1.0, 50.0))(t)
        val my = track(at(0.0, 50.0, LEAN_OUT), at(0.38, 36.0, LEAN_BACK), at(1.0, 50.0))(t)
        val sweepT = (now - gleamAt - 0.15) / 1.1
        return Tilt(rx, ry, Light(mx, my, 0.3), if (sweepT in 0.0..1.0) sweepT else null)
    }
    if (!landed || reduced) return Tilt(0.0, 0.0, Light(), null)
    val t = ((now - swayFrom) % 7) / 7
    val e = Ease.EaseInOut
    fun sway(a: Double, b: Double, c: Double) = track(at(0.0, a, e), at(0.25, b, e), at(0.6, c, e), at(1.0, a))(t)
    return Tilt(sway(0.0, 3.0, -2.0), sway(0.0, -7.0, 6.0), Light(sway(50.0, 30.0, 70.0), sway(50.0, 38.0, 60.0), sway(0.3, 0.55, 0.5)), null)
}

private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
private val groupPaint = Paint()
private val faceMatrix = Matrix()

// The reveal's easings (TypeCard.tsx).
private val RISE = Ease(0.16, 1.0, 0.3, 1.0)
private val SETTLE = Ease(0.25, 1.0, 0.5, 1.0)
private val TAKE_UP = Ease(0.45, 0.0, 0.55, 1.0)
private val TURN_OVER = Ease(0.5, 0.0, 0.15, 1.0)

private fun stage(
    canvas: Canvas, painter: CardPainter, now: Double, w: Double, h: Double, info: CardInfo, face: CardFace,
    run: CardRun, reduced: Boolean, landed: Boolean, dealFrom: Double?, gleamAt: Double?, swayFrom: Double, flipped: Boolean, flipAt: Double?,
) {
    val tilt = tiltAt(now, landed, reduced, gleamAt, swayFrom)
    val flip = run {
        val target = if (flipped) 180.0 else 0.0
        if (flipAt == null) target else {
            val k = Ease.InOut(min(1.0, (now - flipAt) / 0.8))
            if (flipped) 180 * k else 180 * (1 - k)
        }
    }
    val thick = w * 0.024
    val tiltM = M4.rotateX(tilt.rx) * M4.rotateY(tilt.ry + flip)
    val view = M4.translate(w / 2, h / 2) * M4.perspective(PERSPECTIVE)
    val center = M4.translate(-w / 2, -h / 2)
    val sparkles = if (reduced) null else Sparkles(now, swayFrom, gleamAt)

    if (run == CardRun.Deal && !landed && !reduced) {
        // Waiting for the picture: nothing yet.
        val from = dealFrom ?: return
        val t = (now - from) * 1000 / RecapTypeCard.DEAL
        // Rises and comes into the light; lifted a little while it turns; set down softly.
        val y = track(at(0.0, 0.16, RISE), at(0.32, 0.0), at(0.4, 0.0, Ease.InOut), at(0.66, -0.04, SETTLE), at(0.94, 0.0), at(1.0, 0.0))(t)
        val scale = track(at(0.0, 0.86, RISE), at(0.32, 1.0), at(0.4, 1.0, Ease.InOut), at(0.66, 1.06, SETTLE), at(0.94, 1.0), at(1.0, 1.0))(t)
        val opacity = track(at(0.0, 0.0, RISE), at(0.32, 1.0), at(1.0, 1.0))(t)
        // Face down; a small swing back as it is taken up, then turned over in one go.
        val turn = track(at(0.0, 180.0), at(0.3, 180.0, TAKE_UP), at(0.42, 166.0, TURN_OVER), at(0.92, 360.0), at(1.0, 360.0))(t)
        // The light runs over the holo as the face comes round, back in the middle as it lands.
        val light = Light(
            track(at(0.0, 50.0), at(0.5, 50.0, Ease.InOut), at(0.74, 14.0, Ease.InOut), at(0.94, 50.0), at(1.0, 50.0))(t),
            track(at(0.0, 50.0), at(0.5, 50.0, Ease.InOut), at(0.74, 78.0, Ease.InOut), at(0.94, 50.0), at(1.0, 50.0))(t),
            track(at(0.0, 0.3), at(0.5, 0.3, Ease.InOut), at(0.74, 0.9, Ease.InOut), at(0.94, 0.3), at(1.0, 0.3))(t),
        )
        shadow(canvas, w, h, tilt.ry, opacity)
        val chain = tiltM * M4.translate(0.0, y * h) * M4.scale(scale) * M4.rotateY(turn)
        layers(canvas, painter, info, face, chain, view, center, w, h, thick, light, null, sparkles, opacity)
    } else if (run == CardRun.Reveal && !reduced && now * 1000 < 900) {
        val e = Ease.Out(now * 1000 / 900)
        shadow(canvas, w, h, tilt.ry, 1.0)
        val turn = M4.translate(0.0, 0.1 * h * (1 - e)) * M4.rotateY(-70 * (1 - e)) * M4.scale(0.9 + 0.1 * e)
        layers(canvas, painter, info, face, tiltM * turn, view, center, w, h, thick, tilt.light, tilt.sweep, sparkles, e)
    } else {
        shadow(canvas, w, h, tilt.ry, 1.0)
        layers(canvas, painter, info, face, tiltM, view, center, w, h, thick, tilt.light, tilt.sweep, sparkles, 1.0)
    }
}

/** The card's shadow on the ground, following the tilt. */
private fun shadow(canvas: Canvas, w: Double, h: Double, ry: Double, opacity: Double) {
    val sw = (w * 0.76).toFloat()
    val sh = (h * 0.08).toFloat()
    val sx = (w / 2 + w * 0.76 * (-0.006 * ry)).toFloat()
    val sy = (h / 2 + h * 0.52).toFloat()
    shadowPaint.shader = RadialGradient(sx, sy, (w * 0.38).toFloat(), intArrayOf(android.graphics.Color.argb((115 * opacity).toInt(), 0, 0, 0), 0), null, Shader.TileMode.CLAMP)
    canvas.save()
    canvas.scale(1f, sh / sw, sx, sy)
    canvas.drawCircle(sx, sy, sw / 2, shadowPaint)
    canvas.restore()
}

/** The card's front, back and the layers of its thickness, in depth order, each drawn through its own place in space. */
private fun layers(
    canvas: Canvas, painter: CardPainter, info: CardInfo, face: CardFace, chain: M4, view: M4, center: M4,
    w: Double, h: Double, thick: Double, light: Light, sweep: Double?, sparkles: Sparkles?, opacity: Double,
) {
    val models = ArrayList<Pair<Int, M4>>(EDGES + 2)
    for (i in 0 until EDGES) models.add(i to chain * M4.translate(0.0, 0.0, thick * (i / (EDGES - 1.0) - 0.5) * 0.9))
    models.add(EDGES to chain * M4.translate(0.0, 0.0, thick / 2))
    models.add(EDGES + 1 to chain * M4.rotateY(180.0) * M4.translate(0.0, 0.0, thick / 2))
    models.sortBy { it.second.depth }
    val group = opacity < 0.999
    if (group) {
        groupPaint.alpha = (opacity * 255).toInt().coerceIn(0, 255)
        canvas.saveLayer(-w.toFloat(), -h.toFloat(), (w * 2).toFloat(), (h * 2).toFloat(), groupPaint)
    }
    val fw = w.toFloat()
    val fh = h.toFloat()
    for ((i, model) in models) {
        val full = view * model * center
        if (i >= EDGES && !facing(full, w, h)) continue
        full.into(faceMatrix)
        canvas.save()
        canvas.concat(faceMatrix)
        when (i) {
            EDGES -> painter.front(canvas, info, face, light, sweep, sparkles, fw, fh)
            EDGES + 1 -> painter.back(canvas, fw, fh)
            else -> painter.edge(canvas, fw, RecapCardFrame.EDGE[i % 2].toInt())
        }
        canvas.restore()
    }
    if (group) canvas.restore()
}

/** Whether a face turns its front to the viewer, by the winding of its projected corners. */
private fun facing(full: M4, w: Double, h: Double): Boolean {
    fun p(x: Double, y: Double): Pair<Double, Double> {
        val q = full.apply(x, y)
        return q[0] / q[3] to q[1] / q[3]
    }
    val a = p(0.0, 0.0)
    val b = p(w, 0.0)
    val c = p(0.0, h)
    return (b.first - a.first) * (c.second - a.second) - (b.second - a.second) * (c.first - a.first) > 0
}
