package dev.plattnericus.pokyh.ui.clean

import android.os.Looper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tan

/** A [Still] as a picture, [scale] pixels to a unit; its top left at ([left], [top]) in pixels. */
private class Picture(val image: Bitmap, val left: Float, val top: Float, val scale: Float)

private class PictureKey(private val still: Still, private val scale: Float, private val dark: Boolean) {
    override fun hashCode() = (System.identityHashCode(still) * 31 + scale.toBits()) * 2 + (if (dark) 1 else 0)
    override fun equals(other: Any?) = other is PictureKey && other.still === still && other.scale == scale && other.dark == dark
}

/**
 * What stands still in the drawings, as pictures: painted once per size and theme, so a frame only
 * lays a few of them down. The curves, cut-outs and gradients of a drawing would be too much work
 * for a weak phone sixty times a second.
 */
private object Pictures {
    private val kept = object : LruCache<PictureKey, Picture>((Runtime.getRuntime().maxMemory() / 12).coerceIn(8L shl 20, 32L shl 20).toInt()) {
        override fun sizeOf(key: PictureKey, value: Picture) = value.image.byteCount
    }

    fun of(still: Still, scale: Float, dark: Boolean): Picture? {
        val key = PictureKey(still, scale, dark)
        kept.get(key)?.let { return it }
        val b = still.bounds
        if (b.isEmpty) return null
        // On whole pixels from the drawing's origin, with room for soft edges.
        val left = floor(b.left * scale) - 1
        val top = floor(b.top * scale) - 1
        val w = (ceil(b.right * scale) + 1 - left).toInt()
        val h = (ceil(b.bottom * scale) + 1 - top).toInt()
        if (w <= 0 || h <= 0 || w > 4096 || h > 4096) return null
        val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        canvas.translate(-left, -top)
        canvas.scale(scale, scale)
        CleanPainter(dark, pictures = false).draw(canvas, still.children)
        // Painted ahead: the graphics chip gets it now, between two frames, and not when it is first shown.
        if (Looper.myLooper() != Looper.getMainLooper()) image.prepareToDraw()
        return Picture(image, left, top, scale).also { kept.put(key, it) }
    }
}

/**
 * Paints a clean drawing onto a canvas that is already placed and scaled to the drawing's units.
 * With [pictures] what stands still comes from [Pictures] (for a screen); without, everything is
 * painted as curves, at rest (for a picture that is saved or shared).
 */
internal class CleanPainter(private val dark: Boolean, private val pictures: Boolean) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val image = Paint(Paint.FILTER_BITMAP_FLAG)
    private val cutOut = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
    private val matrix = Matrix()
    private val box = RectF()
    private val layer = RectF()

    private lateinit var canvas: Canvas
    private var now = 0L
    private var still = true
    /** When the drawing looks different next (nanoseconds); [Long.MAX_VALUE]: never. */
    private var next = Long.MAX_VALUE

    fun draw(canvas: Canvas, nodes: List<Node>, scale: Float = 1f, now: Long = 0L, from: Long = 0L, still: Boolean = true): Long {
        this.canvas = canvas
        this.now = now
        this.still = still
        next = Long.MAX_VALUE
        nodes(nodes, scale, from, 1f)
        return next
    }

    private fun nodes(nodes: List<Node>, scale: Float, from: Long, alpha: Float) {
        for (i in nodes.indices) node(nodes[i], scale, from, alpha)
    }

    private fun node(node: Node, scale: Float, from: Long, alpha: Float) {
        when (node) {
            is Shape -> shape(node, alpha)
            is Still -> still(node, scale, from, alpha)
            is Gust -> gust(node, from, alpha)
            is Group -> group(node, scale, node.since ?: from, alpha)
        }
    }

    private fun group(g: Group, scale: Float, from: Long, alpha: Float) {
        var a = alpha
        val save = canvas.save()
        canvas.translate(g.x, g.y)
        if (g.turn != 0f) canvas.rotate(g.turn)
        if (g.sx != 1f || g.sy != 1f) canvas.scale(g.sx, g.sy)
        g.mover?.let { mover ->
            val p = Placing()
            next = minOf(next, mover.move(now, from, still, p))
            a *= p.alpha
            if (a > 0.004f) {
                canvas.translate(p.ox + p.x, p.oy + p.y)
                if (p.turn != 0f) canvas.rotate(p.turn)
                if (p.skew != 0f) canvas.skew(tan(Math.toRadians(p.skew.toDouble())).toFloat(), 0f)
                canvas.scale(p.sx, p.sy)
                canvas.translate(-p.ox, -p.oy)
            }
        }
        if (a > 0.004f) {
            val inner = scale * sqrt(abs(g.sx * g.sy))
            val clip = g.clip
            when {
                clip == null -> nodes(g.children, inner, from, a)
                pictures -> {
                    canvas.clipPath(clip)
                    nodes(g.children, inner, from, a)
                }
                // Cut out softly: a clip's edge is not smooth everywhere.
                else -> {
                    layer.set(g.clipBounds!!)
                    layer.inset(-1f, -1f)
                    val at = canvas.saveLayer(layer, null)
                    nodes(g.children, inner, from, a)
                    canvas.drawPath(g.outside!!, cutOut)
                    canvas.restoreToCount(at)
                }
            }
        }
        canvas.restoreToCount(save)
    }

    private fun still(node: Still, scale: Float, from: Long, alpha: Float) {
        val picture = if (pictures) Pictures.of(node, scale, dark) else null
        if (picture == null) {
            nodes(node.children, scale, from, alpha)
            return
        }
        matrix.setTranslate(picture.left, picture.top)
        matrix.postScale(1 / picture.scale, 1 / picture.scale)
        image.alpha = (alpha * 255).roundToInt()
        canvas.drawBitmap(picture.image, matrix, image)
    }

    private fun shape(s: Shape, alpha: Float) {
        paint.style = s.style
        paint.strokeWidth = s.width
        paint.strokeCap = if (s.round && s.style == Paint.Style.STROKE) Paint.Cap.ROUND else Paint.Cap.BUTT
        paint.strokeJoin = if (s.round) Paint.Join.ROUND else Paint.Join.MITER
        paint.pathEffect = s.dash?.let { DashPathEffect(it, 0f) }
        ink(s, alpha * s.alpha)
        canvas.drawPath(s.path, paint)
        paint.shader = null
        paint.pathEffect = null
    }

    private fun ink(s: Shape, alpha: Float) {
        when (val ink = s.ink) {
            is Tone -> colour(ink, alpha)
            is Linear -> {
                paint.color = 0xFF shl 24
                paint.alpha = (alpha * 255).roundToInt()
                paint.shader = LinearGradient(ink.x0, ink.y0, ink.x1, ink.y1, tones(ink.stops), places(ink.stops), Shader.TileMode.CLAMP)
                    .apply { if (ink.box) setLocalMatrix(across(s)) }
            }
            is Radial -> {
                paint.color = 0xFF shl 24
                paint.alpha = (alpha * 255).roundToInt()
                paint.shader = RadialGradient(0.5f, 0.5f, 0.5f, tones(ink.stops), places(ink.stops), Shader.TileMode.CLAMP).apply { setLocalMatrix(across(s)) }
            }
        }
    }

    private fun colour(tone: Tone, alpha: Float) {
        val c = tone.at(dark)
        paint.color = c
        paint.alpha = ((c ushr 24) * alpha).roundToInt()
    }

    /** From 0…1 to the shape's own box. */
    private fun across(s: Shape): Matrix {
        box.set(boundsOf(s.path))
        return Matrix().apply { setScale(max(box.width(), 1e-3f), max(box.height(), 1e-3f)); postTranslate(box.left, box.top) }
    }

    private fun tones(stops: List<Pair<Float, Tone>>) = IntArray(stops.size) { stops[it].second.at(dark) }
    private fun places(stops: List<Pair<Float, Tone>>) = FloatArray(stops.size) { stops[it].first }

    private fun gust(g: Gust, from: Long, alpha: Float) {
        val p = Placing()
        next = minOf(next, g.motion.move(now, from, still, p))
        if (p.alpha * alpha <= 0.004f) return
        val unit = g.length / 100
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = g.width
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.pathEffect = DashPathEffect(floatArrayOf(55 * unit, 200 * unit), p.x * unit)
        colour(g.ink, p.alpha * alpha)
        canvas.drawPath(g.path, paint)
        paint.pathEffect = null
    }
}
