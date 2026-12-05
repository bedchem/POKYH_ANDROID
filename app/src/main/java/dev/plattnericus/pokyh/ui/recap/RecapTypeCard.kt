package dev.plattnericus.pokyh.ui.recap

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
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
import android.os.Build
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
import androidx.compose.runtime.setValue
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
import dev.plattnericus.pokyh.core.recap.RecapStoryModel.StatusId
import dev.plattnericus.pokyh.core.recap.RecapTypeCard
import dev.plattnericus.pokyh.ui.pixel.rememberReducedMotion
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

// The school type as a holo trading card, as the website's TypeCard.tsx draws it: every card the
// same pixel form (RecapCardFrame), dark, its whole edge holo; top left the logo and "pokyh.com",
// top right the rating, then the name in holo, the painted picture in a pixel frame (its purple
// swirls foil too), what it means, three figures and how many have it. On the back the logo and
// "POKYH". The card stands in 3D, as thick as a real one, and sways on its own; a tap turns it over.
//
// The reveal, the first time the page comes: a face-down stack falls in, fans out in an arc and
// turns face up (the student's type and the four nearest it), turns over again and gathers,
// spinning, into the stack; the stack is cut, one card is drawn and turned over and lands facing
// the student, the others sink back. Landed, it leans once while a light sweeps over it. Coming
// back to the page it just turns in. With reduced motion it simply lies there.
//
// Every face is drawn flat in dp and put in its place in space through one projective matrix, so
// the cards are exactly the website's 3D transforms.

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
        fun rotateZ(deg: Double): M4 {
            val a = Math.toRadians(deg); val c = cos(a); val s = sin(a)
            return M4(doubleArrayOf(c, -s, 0.0, 0.0, s, c, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0))
        }
        fun perspective(d: Double) = M4(doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, -1 / d, 1.0))
    }
}

/** Where a card lies in the deal: translate3d (x, y in parts of the card, z in dp), rotateY, rotateZ, a further translateY and a scale. */
internal data class DealPose(
    val x: Double = 0.0, val y: Double = 0.0, val z: Double = 0.0, val ry: Double = 0.0, val rz: Double = 0.0,
    val up: Double = 0.0, val scale: Double = 1.0, val opacity: Double = 1.0,
) {
    fun matrix(w: Double, h: Double): M4 =
        M4.translate(x * w, y * h, z) * M4.rotateY(ry) * M4.rotateZ(rz) * M4.translate(0.0, up * h) * M4.scale(scale)

    companion object {
        fun mix(a: DealPose, b: DealPose, k: Double): DealPose {
            fun l(p: Double, q: Double) = p + (q - p) * k
            return DealPose(l(a.x, b.x), l(a.y, b.y), l(a.z, b.z), l(a.ry, b.ry), l(a.rz, b.rz), l(a.up, b.up), l(a.scale, b.scale), l(a.opacity, b.opacity))
        }
    }
}

/** Keyframes of a pose, each segment with the easing of its start. */
private fun poseAt(frames: List<Triple<Double, DealPose, Ease>>, t: Double): DealPose {
    val first = frames.first()
    if (t <= first.first) return first.second
    for (i in 1 until frames.size) {
        val b = frames[i]
        if (t <= b.first) {
            val a = frames[i - 1]
            return DealPose.mix(a.second, b.second, a.third(if (b.first > a.first) (t - a.first) / (b.first - a.first) else 1.0))
        }
    }
    return frames.last().second
}

/** The deal's moments, every card's track and its turns, as TypeCard.tsx animates them. */
internal class Deal(val hero: Int) {
    private val T = RecapTypeCard.T

    /** Each card a card's thickness above the one below, so none cuts through another. */
    fun stack(k: Int, cqw: Double) = DealPose(x = k * 0.008, y = -k * 0.01, z = k * 3.4 * cqw, rz = (k - 2) * 1.5)

    fun fan(k: Int): DealPose {
        val o = (k - 2).toDouble()
        return DealPose(x = o * 0.74, y = abs(o) * 0.09, z = -abs(o) * 110, ry = -o * 7, rz = o * 6)
    }

    fun card(k: Int, ms: Double, cqw: Double): DealPose {
        val isHero = k == hero
        val cutOut = if (k == (hero + 1) % 5) -1.0 else if (k == (hero + 3) % 5) 1.0 else 0.0
        val top = if (isHero) 6 else k
        val lag = k * 60.0
        val frames = arrayListOf(
            Triple(0.0, stack(k, cqw), Ease.Linear),
            Triple(T.DROP + lag, stack(k, cqw), Ease.Out),
            Triple(T.FAN + lag, fan(k), Ease.Linear),
            Triple((T.FAN + T.HOLD) / 2 + lag, fan(k).copy(up = -0.03), Ease.InOut),
            Triple(T.HOLD, fan(k), Ease.InOut),
            Triple(T.GATHER, stack(top, cqw), Ease.Linear),
        )
        if (cutOut != 0.0) frames.add(Triple((T.GATHER + T.CUT) / 2, DealPose(x = cutOut * 0.75, y = -0.04, z = 40.0, rz = cutOut * 10), Ease.InOut))
        frames.add(Triple(T.CUT, stack(top, cqw), if (isHero) LIFT else Ease.Linear))
        if (isHero) {
            frames.add(Triple(T.SHOOT, DealPose(y = -0.12, z = 140.0, rz = -2.0, scale = 1.04), SETTLE))
            frames.add(Triple(T.LAND, DealPose(), Ease.Linear))
            frames.add(Triple(T.END, DealPose(), Ease.Linear))
        } else {
            val gone = DealPose(x = k * 0.008, y = 0.34, z = -260.0, rz = (k - 2) * 1.5, opacity = 0.0)
            frames.add(Triple(T.SHOOT - 150, stack(top, cqw), SINK))
            frames.add(Triple(T.SHOOT + 450, gone, Ease.Linear))
            frames.add(Triple(T.END, gone, Ease.Linear))
        }
        return poseAt(frames, ms)
    }

    /** Face down, face up in the fan, down again; the drawn card turned over once more as it lands. */
    fun turn(k: Int, ms: Double): Double {
        val kk = k.toDouble()
        val frames = arrayListOf(
            at(0.0, 180.0),
            at(T.DROP + 300 + kk * 110, 180.0, Ease.InOut),
            at(T.DROP + 900 + kk * 110, 360.0),
            at(T.HOLD - 100 + kk * 50, 360.0, Ease.InOut),
            at(T.GATHER - 100 + kk * 50, 540.0),
        )
        if (k == hero) frames.addAll(listOf(at(T.SHOOT - 150, 540.0, Ease.InOut), at(T.LAND - 60, 720.0), at(T.END, 720.0)))
        else frames.add(at(T.END, 540.0))
        return Track(frames)(ms)
    }

    /** The whole deck: falls in, turns once in space as it gathers; and its opacity. */
    fun deck(ms: Double, h: Double): Pair<M4, Double> {
        val y = track(at(0.0, -0.7, Ease.Out), at(T.DROP, 0.0), at(T.END, 0.0))(ms)
        val rx = track(at(0.0, 55.0, Ease.Out), at(T.DROP, 0.0), at(T.HOLD, 0.0, Ease.InOut), at(T.GATHER, 8.0), at(T.END, 0.0))(ms)
        val ry = track(at(0.0, 0.0), at(T.HOLD, 0.0, Ease.InOut), at(T.GATHER, 360.0), at(T.END, 360.0))(ms)
        val opacity = track(at(0.0, 0.0, Ease.Out), at(T.DROP, 1.0), at(T.END, 1.0))(ms)
        return M4.translate(0.0, y * h) * M4.rotateX(rx) * M4.rotateY(ry) to opacity
    }

    /** The light over the drawn card's foil while it is turned over. */
    fun shine(ms: Double): Light {
        val mid = (T.SHOOT + T.LAND) / 2
        val mx = track(at(0.0, 50.0), at(T.CUT, 50.0, Ease.InOut), at(mid, 12.0, Ease.InOut), at(T.LAND, 50.0), at(T.END, 50.0))(ms)
        val my = track(at(0.0, 50.0), at(T.CUT, 50.0, Ease.InOut), at(mid, 78.0, Ease.InOut), at(T.LAND, 50.0), at(T.END, 50.0))(ms)
        val hyp = track(at(0.0, 0.3), at(T.CUT, 0.3, Ease.InOut), at(mid, 0.85, Ease.InOut), at(T.LAND, 0.3), at(T.END, 0.3))(ms)
        return Light(mx, my, hyp)
    }

    private companion object {
        val LIFT = Ease(0.33, 1.0, 0.68, 1.0)
        val SETTLE = Ease(0.25, 1.0, 0.5, 1.0)
        val SINK = Ease(0.4, 0.0, 0.2, 1.0)
    }
}

/** The light on the foil: where it falls (percent) and how strong. */
internal data class Light(val mx: Double = 50.0, val my: Double = 50.0, val hyp: Double = 0.3)

// ── The card's art ──────────────────────────────────────────────────────────

/** Everything a card is drawn with, read once: the pictures, the fonts, the pixel parts as paths in grid units. */
internal class CardArt private constructor(context: Context) {
    private val res = context.resources
    val serif: Typeface = runCatching { ResourcesCompat.getFont(context, R.font.young_serif) }.getOrNull() ?: Typeface.SERIF
    // The app's own logo at its full size, whatever the screen's density.
    val logo: Bitmap = BitmapFactory.decodeResource(res, R.drawable.pokyh_logo, BitmapFactory.Options().apply { inScaled = false })
    private val pictures = HashMap<StatusId, Bitmap>()
    private val holos = HashMap<StatusId, Bitmap>()

    fun picture(id: StatusId): Bitmap = pictures.getOrPut(id) { BitmapFactory.decodeResource(res, PICTURES.getValue(id).first) }
    fun holo(id: StatusId): Bitmap = holos.getOrPut(id) { BitmapFactory.decodeResource(res, PICTURES.getValue(id).second) }

    val marble: Bitmap = run {
        val w = 96
        val h = 122
        val bytes = RecapTypeCard.marble(w, h, 14)
        val pixels = IntArray(w * h) { i ->
            val o = i * 4
            (0xFF shl 24) or ((bytes[o].toInt() and 0xFF) shl 16) or ((bytes[o + 1].toInt() and 0xFF) shl 8) or (bytes[o + 2].toInt() and 0xFF)
        }
        Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private val px = RecapCardFrame.pixels
    val form = path(px.form)
    val formMirrored = path(px.form, mirrored = true)
    val outline = path(px.outline)
    val outlineMirrored = path(px.outline, mirrored = true)
    val picture = path(px.picture)
    val pictureGround = path(px.pictureGround)
    val brand = path(RecapPixelFont.rects("pokyh.com", 1.0).rects, dx = 27.0, dy = 13.0)
    val back = RecapPixelFont.rects("POKYH", 3.0).let { path(it.rects, dx = (RecapCardFrame.W - it.width) / 2, dy = 156.0) }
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
    private val ratings = HashMap<String, Path>()

    fun rating(text: String): Path = ratings.getOrPut(text) {
        val shape = RecapPixelFont.rects(text, 2.0)
        path(shape.rects, dx = RecapCardFrame.PICTURE_X1 - shape.width, dy = 10.0)
    }

    companion object {
        @Volatile private var shared: CardArt? = null
        fun of(context: Context): CardArt = shared ?: synchronized(this) { shared ?: CardArt(context.applicationContext).also { shared = it } }

        val PICTURES = mapOf(
            StatusId.Legend to (R.drawable.type_legend to R.drawable.type_legend_holo),
            StatusId.Ace to (R.drawable.type_ace to R.drawable.type_ace_holo),
            StatusId.Natural to (R.drawable.type_natural to R.drawable.type_natural_holo),
            StatusId.Unstoppable to (R.drawable.type_unstoppable to R.drawable.type_unstoppable_holo),
            StatusId.Rock to (R.drawable.type_rock to R.drawable.type_rock_holo),
            StatusId.Regular to (R.drawable.type_regular to R.drawable.type_regular_holo),
            StatusId.Steady to (R.drawable.type_steady to R.drawable.type_steady_holo),
            StatusId.Freespirit to (R.drawable.type_freespirit to R.drawable.type_freespirit_holo),
            StatusId.Monday to (R.drawable.type_monday to R.drawable.type_monday_holo),
            StatusId.Friday to (R.drawable.type_friday to R.drawable.type_friday_holo),
            StatusId.Fighter to (R.drawable.type_fighter to R.drawable.type_fighter_holo),
            StatusId.Dreamer to (R.drawable.type_dreamer to R.drawable.type_dreamer_holo),
            StatusId.Comeback to (R.drawable.type_comeback to R.drawable.type_comeback_holo),
            StatusId.Explorer to (R.drawable.type_explorer to R.drawable.type_explorer_holo),
        )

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

        fun saturation(s: Float, brightness: Float = 0f) = ColorMatrixColorFilter(ColorMatrix().apply {
            setSaturation(s)
            if (brightness != 0f) postConcat(ColorMatrix(floatArrayOf(1f, 0f, 0f, 0f, brightness * 255, 0f, 1f, 0f, 0f, brightness * 255, 0f, 0f, 1f, 0f, brightness * 255, 0f, 0f, 0f, 1f, 0f)))
        })
    }
}

/** The foil's two blends. BlendMode only exists from Android 10; before it, the nearest Porter-Duff mode. */
private enum class Foil { Color, SoftLight }

private fun Paint.blend(foil: Foil) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        blendMode = when (foil) {
            Foil.Color -> BlendMode.COLOR
            Foil.SoftLight -> BlendMode.SOFT_LIGHT
        }
    } else {
        xfermode = PorterDuffXfermode(if (foil == Foil.Color) PorterDuff.Mode.OVERLAY else PorterDuff.Mode.SCREEN)
    }
}

private fun fontOf(weight: Int): Typeface =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Typeface.create(Typeface.DEFAULT, weight, false)
    else Typeface.create(Typeface.DEFAULT, if (weight >= 700) Typeface.BOLD else Typeface.NORMAL)

/** A card's words laid out once for its width: what it means, the figures, the share chip. */
private class CardWords(info: CardInfo, w: Float) {
    val cqw = w / 100
    val text: StaticLayout
    val rows: List<Pair<StaticLayout, StaticLayout>>
    val share: StaticLayout?
    val width = ((RecapCardFrame.PICTURE_X1 - RecapCardFrame.PICTURE_X0) * w / RecapCardFrame.W).toFloat()

    init {
        val body = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = fontOf(600); textSize = 3.6f * cqw; color = 0xFFD4D4DE.toInt() }
        text = layout(info.text, body, width.toInt(), 2, 1.35f)
        val label = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = fontOf(600); textSize = 3.8f * cqw; color = 0xFF8D8D9C.toInt() }
        val value = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = fontOf(800); textSize = 3.8f * cqw; color = 0xFFECECF4.toInt(); fontFeatureSettings = "tnum" }
        rows = info.why.map { layout(it.label, label, width.toInt(), 1, 1.2f) to layout(it.value, value, width.toInt(), 1, 1.2f) }
        share = info.share?.let {
            val chip = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = fontOf(800); textSize = 3.1f * cqw; color = 0xFF1A1424.toInt() }
            layout(it, chip, width.toInt(), 1, 1.2f)
        }
    }

    private fun layout(s: String, paint: TextPaint, width: Int, lines: Int, spacing: Float): StaticLayout {
        val fits = min(width, max(1, kotlin.math.ceil(Layout.getDesiredWidth(s, paint)).toInt()))
        return StaticLayout.Builder.obtain(s, 0, s.length, paint, if (lines == 1) fits else width)
            .setMaxLines(lines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setLineSpacing(0f, spacing)
            .setIncludePad(false)
            .build()
    }
}

/** Draws cards flat, in dp, the card's top left at 0, 0. */
internal class CardPainter(private val art: CardArt) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val plain = Paint()
    private val image = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val layer = Paint()
    private val words = HashMap<Pair<CardInfo, Float>, CardWords>()
    private val nameFont = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    private fun wordsOf(info: CardInfo, w: Float) = words.getOrPut(info to w) {
        if (words.size > 24) words.clear()
        CardWords(info, w)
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
        canvas.scale(unit, unit)
        plain.color = CardArt.white(0.045)
        canvas.drawPath(art.lattice, plain)
        canvas.restore()
    }

    /** The holo over the card's outline: pastel marbling in crisp bands, a rainbow over it in the color blend and a sheen running with the light. */
    private fun holoEdge(canvas: Canvas, w: Float, h: Float, light: Light, mirrored: Boolean) {
        val unit = w / RecapCardFrame.W.toFloat()
        layer.colorFilter = CardArt.saturation(1.35f, ((0.98 + light.hyp * 0.22 - 1) * 0.5).toFloat())
        canvas.saveLayer(0f, 0f, w, h, layer)
        canvas.save()
        canvas.scale(unit, unit)
        canvas.clipPath(if (mirrored) art.outlineMirrored else art.outline)
        canvas.scale(1 / unit, 1 / unit)
        // The marbling, shifted a fifth as far as the light.
        val mw = w * 1.06f
        val mh = h * 1.06f
        val px = (0.5 + (light.mx / 100 - 0.5) * 0.2).toFloat()
        val py = (0.5 + (light.my / 100 - 0.5) * 0.2).toFloat()
        rect.set((w - mw) * px, (h - mh) * py, (w - mw) * px + mw, (h - mh) * py + mh)
        canvas.drawBitmap(art.marble, null, rect, plain.apply { color = android.graphics.Color.BLACK; isFilterBitmap = false })
        fill.blend(Foil.Color)
        CardArt.gradient(canvas, w, h, 120.0, CardArt.rainbow(), 4f, light.mx * 1.6, light.my * 1.6, fill)
        fill.blend(Foil.SoftLight)
        CardArt.gradient(canvas, w, h, 115.0, CardArt.sheen(0.25f, 0.33f, 0.41f, 0.62f, 0.69f, 0.76f, 0.6, 0.47), 3f, light.mx * 2.2, light.my * 2.2, fill)
        fill.xfermode = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) fill.blendMode = null
        canvas.restore()
        canvas.restore()
        layer.colorFilter = null
    }

    private fun logo(canvas: Canvas, x: Float, y: Float, side: Float) {
        canvas.save()
        val path = Path().apply { addRoundRect(x, y, x + side, y + side, side * 0.22f, side * 0.22f, Path.Direction.CW) }
        canvas.clipPath(path)
        rect.set(x, y, x + side, y + side)
        canvas.drawBitmap(art.logo, null, rect, image)
        canvas.restore()
    }

    fun front(canvas: Canvas, id: StatusId, info: CardInfo, light: Light, sweep: Double?, w: Float, h: Float) {
        val unit = w / RecapCardFrame.W.toFloat()
        grid(canvas, unit) {
            plain.color = RecapCardFrame.GROUND.toInt(); canvas.drawPath(art.form, plain)
            plain.color = RecapCardFrame.WELL.toInt(); canvas.drawPath(art.pictureGround, plain)
            plain.color = RecapCardFrame.INK.toInt()
            canvas.drawPath(art.outline, plain)
            canvas.drawPath(art.brand, plain)
            canvas.drawPath(art.rating(info.rating), plain)
        }
        depth(canvas, w, h, mirrored = false)
        picture(canvas, id, light, unit)
        grid(canvas, unit) {
            plain.color = RecapCardFrame.INK.toInt()
            canvas.drawPath(art.picture, plain)
        }
        holoEdge(canvas, w, h, light, mirrored = false)
        logo(canvas, w * 0.073f, h * 0.049f, w * 0.056f)
        name(canvas, info.name, light, w, h, unit)
        if (sweep != null) sweepBand(canvas, sweep, w, h, unit)
        words(canvas, info, light, w, h, unit)
    }

    /** The picture, under its frame; its foil only on the light purple swirls. */
    private fun picture(canvas: Canvas, id: StatusId, light: Light, unit: Float) {
        val x = ((RecapCardFrame.PICTURE_X0 + 1) * unit).toFloat()
        val y = ((RecapCardFrame.PICTURE_Y0 + 1) * unit).toFloat()
        val pw = ((RecapCardFrame.PICTURE_X1 - RecapCardFrame.PICTURE_X0 - 2) * unit).toFloat()
        val ph = ((RecapCardFrame.PICTURE_Y1 - RecapCardFrame.PICTURE_Y0 - 2) * unit).toFloat()
        canvas.save()
        canvas.translate(x, y)
        val cx = pw * 0.0185f
        val cy = ph * 0.0306f
        canvas.clipPath(Path().apply {
            moveTo(cx, 0f); lineTo(pw - cx, 0f); lineTo(pw, cy); lineTo(pw, ph - cy)
            lineTo(pw - cx, ph); lineTo(cx, ph); lineTo(0f, ph - cy); lineTo(0f, cy); close()
        })
        // Scaled to fill.
        val bitmap = art.picture(id)
        val s = max(pw / bitmap.width, ph / bitmap.height)
        val bw = bitmap.width * s
        val bh = bitmap.height * s
        rect.set((pw - bw) / 2, (ph - bh) / 2, (pw - bw) / 2 + bw, (ph - bh) / 2 + bh)
        canvas.drawBitmap(bitmap, null, rect, image)
        layer.alpha = (0.8 * 255).toInt()
        canvas.saveLayer(0f, 0f, pw, ph, layer)
        layer.alpha = 255
        fill.colorFilter = CardArt.saturation(1.3f)
        CardArt.gradient(canvas, pw, ph, 120.0, CardArt.rainbow(), 3f, light.mx * 1.6, light.my * 1.6, fill)
        CardArt.gradient(canvas, pw, ph, 115.0, CardArt.sheen(0.28f, 0.36f, 0.44f, 0.62f, 0.69f, 0.76f, 0.8, 0.6), 3f, light.mx * 2.2, light.my * 2.2, fill)
        fill.colorFilter = null
        image.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        rect.set(0f, 0f, pw, ph)
        canvas.drawBitmap(art.holo(id), null, rect, image)
        image.xfermode = null
        canvas.restore()
        canvas.restore()
    }

    /** The name in holo: the foil's colors in the letters, running with the light. */
    private fun name(canvas: Canvas, name: String, light: Light, w: Float, h: Float, unit: Float) {
        val size = (min(8.6, 74 / (max(1, name.length) * 0.62)) * w / 100).toFloat()
        val left = (RecapCardFrame.PICTURE_X0 * unit).toFloat()
        val top = (h * 29 / RecapCardFrame.H).toFloat()
        val bw = w - left
        val bh = size * 1.15f
        nameFont.typeface = art.serif
        nameFont.textSize = size
        nameFont.color = android.graphics.Color.WHITE
        canvas.save()
        canvas.translate(left, top)
        canvas.saveLayer(0f, -bh, bw, bh * 2, null)
        val fm = nameFont.fontMetrics
        canvas.drawText(name, 0f, bh / 2 - (fm.ascent + fm.descent) / 2, nameFont)
        fill.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        CardArt.gradient(canvas, bw, bh, 120.0, CardArt.rainbow(), 4f, light.mx * 1.6, light.my * 1.6, fill)
        fill.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        CardArt.gradient(canvas, bw, bh, 115.0, CardArt.sheen(0.25f, 0.33f, 0.41f, 0.62f, 0.69f, 0.76f, 0.8, 0.67), 3f, light.mx * 2.2, light.my * 2.2, fill)
        fill.xfermode = null
        canvas.restore()
        canvas.restore()
    }

    /** The light band of the lean, across the card once. */
    private fun sweepBand(canvas: Canvas, t: Double, w: Float, h: Float, unit: Float) {
        val opacity = if (t < 0.18) t / 0.18 else if (t > 0.8) (1 - t) / 0.2 else 1.0
        val bw = w * 0.55f
        canvas.save()
        canvas.scale(unit, unit)
        canvas.clipPath(art.form)
        canvas.scale(1 / unit, 1 / unit)
        canvas.translate((-bw + bw * 3 * SWEEP(t)).toFloat(), -h * 0.15f)
        canvas.skew(-tan(Math.toRadians(14.0)).toFloat(), 0f)
        fill.shader = LinearGradient(
            0f, 0f, bw, 0f,
            intArrayOf(CardArt.white(0.0), CardArt.white(0.07), CardArt.white(0.3), CardArt.white(0.07), CardArt.white(0.0)),
            floatArrayOf(0f, 0.3f, 0.5f, 0.7f, 1f), Shader.TileMode.CLAMP,
        )
        fill.alpha = (opacity * 255).toInt().coerceIn(0, 255)
        canvas.drawRect(0f, 0f, bw, h * 1.3f, fill)
        fill.shader = null
        fill.alpha = 255
        canvas.restore()
    }

    private fun words(canvas: Canvas, info: CardInfo, light: Light, w: Float, h: Float, unit: Float) {
        val c = wordsOf(info, w)
        val cqw = c.cqw
        canvas.save()
        canvas.translate((RecapCardFrame.PICTURE_X0 * unit).toFloat(), ((RecapCardFrame.PICTURE_Y1 + 6) * unit).toFloat())
        c.text.draw(canvas)
        var y = c.text.height + 1.8f * cqw
        if (c.rows.isNotEmpty()) {
            c.rows.forEachIndexed { i, (label, value) ->
                canvas.save()
                canvas.translate(0f, y)
                label.draw(canvas)
                canvas.translate(label.getLineWidth(0) + 2 * cqw, 0f)
                value.draw(canvas)
                canvas.restore()
                y += max(label.height, value.height) + if (i < c.rows.lastIndex) 0.6f * cqw else 0f
            }
            y += 1.8f * cqw
        }
        c.share?.let { share ->
            val pw = share.getLineWidth(0) + 4.8f * cqw
            val ph = share.height + 1f * cqw
            canvas.save()
            canvas.translate(0f, y)
            canvas.clipPath(Path().apply { addRoundRect(0f, 0f, pw, ph, 1.2f * cqw, 1.2f * cqw, Path.Direction.CW) })
            CardArt.gradient(canvas, pw, ph, 120.0, CardArt.rainbow(CardArt.HUES.copyOfRange(0, 6)), 4f, light.mx * 1.6, light.my * 1.6, fill)
            CardArt.gradient(canvas, pw, ph, 115.0, intArrayOf(CardArt.white(0.0), CardArt.white(0.6), CardArt.white(0.0)) to floatArrayOf(0.25f, 0.33f, 0.41f), 3f, light.mx * 2.2, light.my * 2.2, fill)
            canvas.translate(2.4f * cqw, 0.5f * cqw)
            share.draw(canvas)
            canvas.restore()
        }
        canvas.restore()
    }

    /** The back: the form mirrored (so it lies exactly on the edge), the logo, "POKYH" under it. */
    fun back(canvas: Canvas, light: Light, w: Float, h: Float) {
        val unit = w / RecapCardFrame.W.toFloat()
        grid(canvas, unit) {
            plain.color = RecapCardFrame.GROUND.toInt(); canvas.drawPath(art.formMirrored, plain)
            plain.color = RecapCardFrame.INK.toInt()
            canvas.drawPath(art.outlineMirrored, plain)
            canvas.drawPath(art.back, plain)
        }
        depth(canvas, w, h, mirrored = true)
        holoEdge(canvas, w, h, light, mirrored = true)
        logo(canvas, w * 0.28f, h * 0.26f, w * 0.44f)
    }

    private companion object {
        val SWEEP = Ease(0.45, 0.0, 0.55, 1.0)
    }
}

// ── The card on its stage ───────────────────────────────────────────────────

private const val GLEAM = 1.7
private const val PERSPECTIVE = 1100.0
private val LEAN_OUT = Ease(0.45, 0.0, 0.55, 1.0)
private val LEAN_BACK = Ease(0.4, 0.0, 0.3, 1.0)

@Composable
internal fun TypeCardView(id: StatusId, infoOf: (StatusId) -> CardInfo, run: CardRun, label: String, modifier: Modifier = Modifier, onLanded: (() -> Unit)? = null) {
    val context = LocalContext.current
    val reduced = rememberReducedMotion()
    val painter = remember { CardPainter(CardArt.of(context)) }
    val five = remember(id) { RecapTypeCard.deal(id) }
    val infos = remember(id, infoOf) { five.associateWith(infoOf) }
    // Seconds since the card came; every frame while it moves.
    val clock = remember { mutableDoubleStateOf(0.0) }
    var landed by remember { mutableStateOf(run == CardRun.Still || reduced) }
    var gleamAt by remember { mutableStateOf<Double?>(null) }
    var swayFrom by remember { mutableDoubleStateOf(0.0) }
    var flipped by remember { mutableStateOf(false) }
    var flipAt by remember { mutableStateOf<Double?>(null) }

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
            delay(RecapTypeCard.T.END.toLong())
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
        Canvas(Modifier.matchParentSize()) {
            val now = clock.doubleValue
            val w = (size.width / density).toDouble()
            val h = w * RecapCardFrame.H / RecapCardFrame.W
            drawIntoCanvas { c ->
                val canvas = c.nativeCanvas
                canvas.save()
                canvas.scale(density, density)
                stage(canvas, painter, now, w, h, id, five, infos, run, reduced, landed, gleamAt, swayFrom, flipped, flipAt)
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

private fun stage(
    canvas: Canvas, painter: CardPainter, now: Double, w: Double, h: Double, id: StatusId, five: List<StatusId>, infos: Map<StatusId, CardInfo>,
    run: CardRun, reduced: Boolean, landed: Boolean, gleamAt: Double?, swayFrom: Double, flipped: Boolean, flipAt: Double?,
) {
    val ms = now * 1000
    val tilt = tiltAt(now, landed, reduced, gleamAt, swayFrom)
    val flip = run {
        val target = if (flipped) 180.0 else 0.0
        if (flipAt == null) target else {
            val k = Ease.InOut(min(1.0, (now - flipAt) / 0.8))
            if (flipped) 180 * k else 180 * (1 - k)
        }
    }
    val thick = w * 0.03
    val cqw = w / 100
    val tiltM = M4.rotateX(tilt.rx) * M4.rotateY(tilt.ry + flip)
    val view = M4.translate(w / 2, h / 2) * M4.perspective(PERSPECTIVE)
    val center = M4.translate(-w / 2, -h / 2)

    // The card's shadow on the ground, following the tilt.
    val sw = (w * 0.76).toFloat()
    val sh = (h * 0.08).toFloat()
    val sx = (w / 2 + w * 0.76 * (-0.006 * tilt.ry)).toFloat()
    val sy = (h / 2 + h * 0.52).toFloat()
    shadowPaint.shader = RadialGradient(sx, sy, (w * 0.38).toFloat(), intArrayOf(android.graphics.Color.argb(115, 0, 0, 0), 0), null, Shader.TileMode.CLAMP)
    canvas.save()
    canvas.scale(1f, sh / sw, sx, sy)
    canvas.drawCircle(sx, sy, sw / 2, shadowPaint)
    canvas.restore()

    if (run == CardRun.Deal && !landed && !reduced) {
        val deal = Deal(five.indexOf(id).coerceAtLeast(0))
        val (deck, deckOpacity) = deal.deck(ms, h)
        val cards = five.mapIndexed { k, card ->
            val pose = deal.card(k, ms, cqw)
            val chain = tiltM * deck * pose.matrix(w, h) * M4.rotateY(deal.turn(k, ms))
            Triple(card, chain, pose.opacity * deckOpacity) to (if (k == deal.hero) deal.shine(ms) else Light(50.0, 50.0, 0.3))
        }
        // The cards in depth order too, the nearest on top.
        for ((c, light) in cards.sortedBy { it.first.second.depth }) {
            val (card, chain, opacity) = c
            if (opacity <= 0.003) continue
            layers(canvas, painter, card, infos.getValue(card), chain, view, center, w, h, thick, light, null, opacity)
        }
    } else if (run == CardRun.Reveal && !reduced && ms < 900) {
        val e = Ease.Out(ms / 900)
        val turn = M4.translate(0.0, 0.1 * h * (1 - e)) * M4.rotateY(-70 * (1 - e)) * M4.scale(0.9 + 0.1 * e)
        layers(canvas, painter, id, infos.getValue(id), tiltM * turn, view, center, w, h, thick, tilt.light, tilt.sweep, e)
    } else {
        layers(canvas, painter, id, infos.getValue(id), tiltM, view, center, w, h, thick, tilt.light, tilt.sweep, 1.0)
    }
}

/** One card's front, back and the layers of its thickness, in depth order, each drawn through its own place in space. */
private fun layers(
    canvas: Canvas, painter: CardPainter, card: StatusId, info: CardInfo, chain: M4, view: M4, center: M4,
    w: Double, h: Double, thick: Double, light: Light, sweep: Double?, opacity: Double,
) {
    val models = ArrayList<Pair<Int, M4>>(11)
    for (i in 0 until 9) models.add(i to chain * M4.translate(0.0, 0.0, thick * (i / 8.0 - 0.5)))
    models.add(9 to chain * M4.translate(0.0, 0.0, thick / 2))
    models.add(10 to chain * M4.rotateY(180.0) * M4.translate(0.0, 0.0, thick / 2))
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
        if (i >= 9 && !facing(full, w, h)) continue
        full.into(faceMatrix)
        canvas.save()
        canvas.concat(faceMatrix)
        when (i) {
            9 -> painter.front(canvas, card, info, light, sweep, fw, fh)
            10 -> painter.back(canvas, light, fw, fh)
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
