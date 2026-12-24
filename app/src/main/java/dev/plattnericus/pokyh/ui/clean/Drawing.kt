package dev.plattnericus.pokyh.ui.clean

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.PathParser

// A drawing as the website's SVG has it: shapes in groups that are placed, cut out and moved. The
// path data is the website's own, so a drawing here is the same one.

internal sealed class Node

/** One path, filled, stroked or (a body with its outline in one colour) both. */
internal class Shape(
    val path: Path,
    val ink: Ink,
    val style: Paint.Style,
    val width: Float = 0f,
    val round: Boolean = true,
    val dash: FloatArray? = null,
    val alpha: Float = 1f,
) : Node()

/** Nodes placed by [x], [y], [turn] and [sx], [sy] (applied in the SVG's order), cut out by [clip], moved by [mover]. */
internal class Group(
    val children: List<Node>,
    val x: Float, val y: Float, val turn: Float, val sx: Float, val sy: Float,
    val clip: Path?,
    val mover: Mover?,
    /** When what is in here began, if not with the drawing: its motions run from then. */
    val since: Long?,
) : Node() {
    /** Everything outside [clip]. */
    val outside: Path? = clip?.let { Path(it).apply { toggleInverseFillType() } }
    val clipBounds: RectF? = clip?.let { boundsOf(it) }

    fun place(m: Matrix) {
        m.preTranslate(x, y)
        if (turn != 0f) m.preRotate(turn)
        if (sx != 1f || sy != 1f) m.preScale(sx, sy)
    }
}

/** Neighbours that never move, put together: drawn once, then only laid down again (see [CleanPainter]). */
internal class Still(val children: List<Node>) : Node() {
    val bounds: RectF = RectF().also { all -> children.forEach { grow(all, it, Matrix(), null) } }

    private companion object {
        fun grow(all: RectF, node: Node, at: Matrix, within: RectF?) {
            when (node) {
                is Shape -> {
                    val b = boundsOf(node.path)
                    if (node.style != Paint.Style.FILL) b.inset(-node.width * 0.75f, -node.width * 0.75f)
                    at.mapRect(b)
                    if (within == null || b.intersect(within)) all.union(b)
                }
                is Group -> {
                    val m = Matrix(at).also(node::place)
                    val clip = node.clipBounds?.let { c -> RectF(c).also { m.mapRect(it) } }
                    val inner = when {
                        clip == null -> within
                        within == null -> clip
                        else -> RectF(clip).also { if (!it.intersect(within)) return }
                    }
                    node.children.forEach { grow(all, it, m, inner) }
                }
                is Still -> node.children.forEach { grow(all, it, at, within) }
                is Gust -> Unit
            }
        }
    }
}

/** A line that runs along its path, as the wind does: [motion]'s x is how far its dash is shifted, in hundredths of its length. */
internal class Gust(val path: Path, val ink: Tone, val width: Float, val motion: Motion) : Node() {
    val length: Float = android.graphics.PathMeasure(path, false).length
}

internal fun boundsOf(path: Path) = RectF().also { @Suppress("DEPRECATION") path.computeBounds(it, true) }

internal fun pathOf(d: String): Path = PathParser().parsePathString(d).toPath().asAndroidPath()

/** A drawing: its size and origin (the SVG's viewBox), and what is in it, back to front. */
internal class Drawing(val w: Float, val h: Float, val nodes: List<Node>, val x0: Float = 0f, val y0: Float = 0f)

internal fun drawing(w: Float, h: Float, x0: Float = 0f, y0: Float = 0f, draw: Sketch.() -> Unit) = Drawing(w, h, sketch(draw), x0, y0)

internal fun sketch(draw: Sketch.() -> Unit): List<Node> = Sketch().apply(draw).done()

/** Collects a drawing's nodes, back to front. */
internal class Sketch {
    private val nodes = ArrayList<Node>()

    fun fill(d: String, ink: Ink, alpha: Float = 1f, evenOdd: Boolean = false) =
        fill(pathOf(d).apply { if (evenOdd) fillType = Path.FillType.EVEN_ODD }, ink, alpha)

    fun fill(path: Path, ink: Ink, alpha: Float = 1f) {
        nodes += Shape(path, ink, Paint.Style.FILL, alpha = alpha)
    }

    fun stroke(d: String, ink: Ink, width: Float, alpha: Float = 1f, round: Boolean = true, dash: FloatArray? = null) {
        nodes += Shape(pathOf(d), ink, Paint.Style.STROKE, width, round, dash, alpha)
    }

    /** The shape and a line around it in one colour. */
    fun body(d: String, ink: Ink, width: Float, evenOdd: Boolean = false) {
        nodes += Shape(pathOf(d).apply { if (evenOdd) fillType = Path.FillType.EVEN_ODD }, ink, Paint.Style.FILL_AND_STROKE, width)
    }

    fun gust(d: String, ink: Tone, width: Float, motion: Motion) {
        nodes += Gust(pathOf(d), ink, width, motion)
    }

    fun group(
        x: Float = 0f, y: Float = 0f, turn: Float = 0f, sx: Float = 1f, sy: Float = sx,
        clip: String? = null, evenOdd: Boolean = false, motion: Mover? = null, since: Long? = null,
        draw: Sketch.() -> Unit,
    ) {
        val cut = clip?.let { pathOf(it).apply { if (evenOdd) fillType = Path.FillType.EVEN_ODD } }
        val children = sketch(draw)
        // Cut out one by one when only some of them move: what stands still is then a picture with
        // smooth edges, and the screen's own hard cut only meets what passes by (a light, a wave).
        if (cut != null && motion == null && children.size > 1) children.forEach { nodes += Group(listOf(it), x, y, turn, sx, sy, cut, null, since) }
        else nodes += Group(children, x, y, turn, sx, sy, cut, motion, since)
    }

    /** Something drawn elsewhere, once. */
    fun add(what: List<Node>) { nodes += what }

    /** The nodes, neighbours that never move put together. */
    fun done(): List<Node> {
        val out = ArrayList<Node>()
        val run = ArrayList<Node>()
        fun flush() {
            if (run.isEmpty()) return
            out += if (run.size == 1 && run[0] is Still) run[0] else Still(run.toList())
            run.clear()
        }
        for (node in nodes) {
            if (moves(node)) { flush(); out += node }
            // What was put together elsewhere stays as it is: it is known already.
            else if (node is Still) { flush(); out += node }
            else run += node
        }
        flush()
        return out
    }

    private fun moves(node: Node): Boolean = when (node) {
        is Shape, is Still -> false
        is Gust -> true
        is Group -> node.mover != null || node.children.any(::moves)
    }
}
