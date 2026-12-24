package dev.plattnericus.pokyh.core.util

import kotlin.math.abs

/** A CSS cubic-bezier easing, for motions worked out frame by frame. */
class Ease(private val x1: Double, private val y1: Double, private val x2: Double, private val y2: Double) {
    operator fun invoke(t: Double): Double {
        if (t <= 0) return 0.0
        if (t >= 1) return 1.0
        if (x1 == y1 && x2 == y2) return t
        // Solve x(s) = t for s, then y(s).
        fun coord(s: Double, a: Double, b: Double): Double {
            val u = 1 - s
            return 3 * u * u * s * a + 3 * u * s * s * b + s * s * s
        }
        var lo = 0.0
        var hi = 1.0
        var s = t
        repeat(24) {
            val x = coord(s, x1, x2)
            if (abs(x - t) < 1e-6) return coord(s, y1, y2)
            if (x < t) lo = s else hi = s
            s = (lo + hi) / 2
        }
        return coord(s, y1, y2)
    }

    companion object {
        val Out = Ease(0.16, 1.0, 0.3, 1.0)
        val In = Ease(0.22, 1.0, 0.36, 1.0)
        val Spring = Ease(0.34, 1.56, 0.64, 1.0)
        val Pop = Ease(0.34, 1.6, 0.64, 1.0)
        val InOut = Ease(0.65, 0.0, 0.35, 1.0)
        val Linear = Ease(0.0, 0.0, 1.0, 1.0)
        val Css = Ease(0.25, 0.1, 0.25, 1.0)
        /** CSS `ease-out` and `ease-in-out`. */
        val EaseOut = Ease(0.0, 0.0, 0.58, 1.0)
        val EaseInOut = Ease(0.42, 0.0, 0.58, 1.0)
    }
}
