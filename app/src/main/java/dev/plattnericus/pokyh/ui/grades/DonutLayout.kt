package dev.plattnericus.pokyh.ui.grades

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Where the grade distribution ring and its grade numbers go in a given box. The web draws a
 * leader line and the mark outside every arc; here the numbers keep a readable size and the ring
 * takes the room they leave, as large as it can be without a number leaving the box or running
 * into another one. iOS has the same rules (PokyhCore/Grades/DonutLayout.swift).
 *
 * Plain numbers in the box's own units (pixels on the canvas), so it runs in a unit test.
 */
internal object DonutLayout {
    data class Arc(
        val grade: Int,
        val count: Int,
        /** Radians, clockwise from three o'clock (so -π/2 is the top). */
        val start: Double,
        val sweep: Double,
    ) {
        val mid: Double get() = start + sweep / 2
    }

    data class Box(val left: Double, val top: Double, val width: Double, val height: Double) {
        val right get() = left + width
        val bottom get() = top + height
        val centerX get() = left + width / 2
        val centerY get() = top + height / 2
        fun grown(by: Double) = Box(left - by, top - by, width + 2 * by, height + 2 * by)
        fun intersects(o: Box) = left < o.right && o.left < right && top < o.bottom && o.top < bottom
        fun contains(o: Box) = o.left >= left && o.top >= top && o.right <= right && o.bottom <= bottom
        fun contains(x: Double, y: Double) = x in left..right && y in top..bottom
    }

    data class Label(val grade: Int, val box: Box, val tickFromX: Double, val tickFromY: Double, val tickToX: Double, val tickToY: Double)

    data class Result(
        val centerX: Double,
        val centerY: Double,
        /** The ring's outer edge; the stroke lies inside it. */
        val outer: Double,
        val stroke: Double,
        val labels: List<Label>,
    ) {
        val radius get() = outer - stroke / 2
        val inner get() = outer - stroke
    }

    /** Distances around a number, in the units of the box (pass them scaled by the density). */
    data class Spacing(
        val tickGap: Double,
        val tickLength: Double,
        val labelGap: Double,
        val between: Double,
        /** Kept free along the box's edge. */
        val edge: Double,
    ) {
        /** From the ring's edge to the nearest point of a number. */
        val reach get() = tickGap + tickLength + labelGap
    }

    /** The ring's width as a share of its outer radius: slimmer than the web's 16 of 37, so the hole has room for the count it shows. */
    private const val STROKE_SHARE = 0.32

    /**
     * [labelSize] measures a grade's number (width, height) in the font it is drawn in.
     * [selected] gets its number even when it would not fit otherwise; numbers in its way step aside.
     */
    fun make(
        width: Double,
        height: Double,
        arcs: List<Arc>,
        spacing: Spacing,
        selected: Int? = null,
        labelSize: (Int) -> Pair<Double, Double>,
    ): Result {
        val bounds = Box(0.0, 0.0, width, height)
        val cx = width / 2
        val cy = height / 2
        val maxOuter = max(0.0, min(width, height) / 2 - spacing.edge)
        val minOuter = maxOuter / 2
        val sizes = arcs.associate { it.grade to labelSize(it.grade) }
        val reach = spacing.reach

        fun measured(arc: Arc) = sizes[arc.grade] ?: (0.0 to 0.0)
        fun clamp(v: Double) = v.coerceIn(minOuter, maxOuter)
        fun label(arc: Arc, outer: Double): Label {
            val (w, h) = measured(arc)
            val dx = cos(arc.mid)
            val dy = sin(arc.mid)
            val distance = outer + reach + extent(w, h, arc.mid)
            val mx = cx + distance * dx
            val my = cy + distance * dy
            return Label(
                grade = arc.grade,
                box = Box(mx - w / 2, my - h / 2, w, h),
                tickFromX = cx + (outer + spacing.tickGap) * dx,
                tickFromY = cy + (outer + spacing.tickGap) * dy,
                tickToX = cx + (outer + spacing.tickGap + spacing.tickLength) * dx,
                tickToY = cy + (outer + spacing.tickGap + spacing.tickLength) * dy,
            )
        }
        // The largest ring that still keeps this arc's number inside the box.
        fun limit(arc: Arc): Double {
            val (w, h) = measured(arc)
            val c = abs(cos(arc.mid))
            val s = abs(sin(arc.mid))
            val e = extent(w, h, arc.mid)
            var outer = maxOuter
            if (c > 1e-6) outer = min(outer, (width / 2 - w / 2) / c - reach - e)
            if (s > 1e-6) outer = min(outer, (height / 2 - h / 2) / s - reach - e)
            return outer
        }
        fun fits(l: Label) = bounds.grown(0.5).contains(l.box)
        fun clashes(l: Label, others: List<Label>) = others.any { it.box.grown(spacing.between / 2).intersects(l.box.grown(spacing.between / 2)) }

        if (arcs.isEmpty() || maxOuter <= 0.0) return Result(cx, cy, maxOuter, maxOuter * STROKE_SHARE, emptyList())

        // Most frequent marks first: when two numbers would touch, the bigger arc keeps its own.
        val byCount = arcs.withIndex().sortedWith(compareByDescending<IndexedValue<Arc>> { it.value.count }.thenBy { it.index }).map { it.value }

        // The ring leaves room for every number, also those that give way below, so a tapped
        // sliver can always show its own and the ring never changes size under a finger.
        val outer = clamp(arcs.minOf { limit(it) })
        val labels = ArrayList<Label>()
        for (arc in byCount) {
            val l = label(arc, outer)
            if (fits(l) && !clashes(l, labels)) labels += l
        }

        val chosen = arcs.firstOrNull { it.grade == selected }
        if (chosen != null && labels.none { it.grade == chosen.grade }) {
            val l = label(chosen, outer)
            val x = l.box.left.coerceIn(0.0, max(0.0, width - l.box.width))
            val y = l.box.top.coerceIn(0.0, max(0.0, height - l.box.height))
            val moved = l.copy(box = l.box.copy(left = x, top = y))
            // Pushed back into a box too small for it, it would lie on the ring: then the count
            // in the hole has to do.
            val nx = cx.coerceIn(moved.box.left, moved.box.right)
            val ny = cy.coerceIn(moved.box.top, moved.box.bottom)
            if (hypot(nx - cx, ny - cy) > outer + spacing.tickGap) {
                labels.removeAll { clashes(it, listOf(moved)) }
                labels += moved
            }
        }
        // Back in ring order, so drawing and reading follow the arcs.
        val order = arcs.withIndex().associate { it.value.grade to it.index }
        labels.sortBy { order[it.grade] ?: 0 }
        return Result(cx, cy, outer, outer * STROKE_SHARE, labels)
    }

    /** The arc under a tap: on the ring (a little wider than drawn), out to its number, or on a number. */
    fun hit(x: Double, y: Double, result: Result, arcs: List<Arc>, spacing: Spacing, slop: Double): Int? {
        result.labels.firstOrNull { it.box.grown(slop * 0.75).contains(x, y) }?.let { return it.grade }
        val dx = x - result.centerX
        val dy = y - result.centerY
        val distance = hypot(dx, dy)
        if (distance < result.inner - slop || distance > result.outer + spacing.reach + slop) return null
        var angle = atan2(dy, dx)
        if (angle < -Math.PI / 2) angle += 2 * Math.PI
        return arcs.firstOrNull { angle >= it.start - 0.02 && angle <= it.start + it.sweep + 0.02 }?.grade
    }

    /** From a box's centre to its edge, in the direction of [angle]. */
    private fun extent(width: Double, height: Double, angle: Double): Double {
        val c = abs(cos(angle))
        val s = abs(sin(angle))
        val x = if (c > 1e-6) width / 2 / c else Double.POSITIVE_INFINITY
        val y = if (s > 1e-6) height / 2 / s else Double.POSITIVE_INFINITY
        return min(x, y)
    }
}
