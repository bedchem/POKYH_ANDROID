package dev.plattnericus.pokyh.ui.grades

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * The grade distribution ring of the web's Noten page (grades/page.tsx), number for number: a
 * 110 x 110 view box, scaled as a whole to the room there is. Angles are radians, clockwise from
 * three o'clock (so -π/2 is the top).
 */
internal object DonutLayout {
    /** The view box's side; in dp also the size the web shows it at. */
    const val VIEW = 110.0
    const val CENTER = VIEW / 2
    const val RADIUS = 29.0
    const val STROKE = 16.0
    const val TICK_FROM = RADIUS + STROKE / 2 + 1
    const val TICK_TO = RADIUS + STROKE / 2 + 7
    const val LABEL_RADIUS = RADIUS + STROKE / 2 + 14
    const val TICK_WIDTH = 1.2
    const val LABEL_SIZE = 9.0
    const val COUNT_SIZE = 14.0

    /** A shorter arc has no number beside it: it would run into its neighbours'. */
    private const val LABEL_MIN_SWEEP = 0.18

    /** The web's hover stroke (24) inwards; outwards a tap counts up to and including the number. */
    private const val HIT_INNER = RADIUS - 12
    private const val HIT_OUTER = LABEL_RADIUS + LABEL_SIZE

    data class Arc(val grade: Int, val count: Int, val start: Double, val sweep: Double) {
        val mid: Double get() = start + sweep / 2
        val labelled: Boolean get() = sweep >= LABEL_MIN_SWEEP
    }

    fun x(radius: Double, angle: Double) = CENTER + radius * cos(angle)
    fun y(radius: Double, angle: Double) = CENTER + radius * sin(angle)

    /** Pixels per unit of the view box. */
    fun scale(width: Double, height: Double) = min(width, height) / VIEW

    /** The mark under a tap at ([px], [py]) in a box of [width] x [height], or null beside the ring. */
    fun hit(px: Double, py: Double, width: Double, height: Double, arcs: List<Arc>): Int? {
        val scale = scale(width, height)
        if (scale <= 0 || arcs.isEmpty()) return null
        val dx = (px - width / 2) / scale
        val dy = (py - height / 2) / scale
        if (hypot(dx, dy) !in HIT_INNER..HIT_OUTER) return null
        val angle = atan2(dy, dx)
        // The nearest arc, so a tap into the gap between two still finds one.
        return arcs.minBy { arc ->
            val away = abs((angle - arc.mid).mod(2 * PI).let { if (it > PI) it - 2 * PI else it })
            away - arc.sweep / 2
        }.grade
    }
}
