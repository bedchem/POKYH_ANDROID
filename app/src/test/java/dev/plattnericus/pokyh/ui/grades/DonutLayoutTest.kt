package dev.plattnericus.pokyh.ui.grades

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DonutLayoutTest {
    // The tile at 2.75 px per dp: 148 x 90 dp.
    private val d = 2.75
    private val spacing = DonutLayout.Spacing(1.5 * d, 4.5 * d, 2 * d, 3 * d, 1 * d)

    /** The arcs as the dashboard builds them: best mark first, clockwise from the top. */
    private fun arcs(vararg counts: Pair<Int, Int>): List<DonutLayout.Arc> {
        val total = counts.sumOf { it.second }
        var start = -Math.PI / 2
        return counts.filter { it.second > 0 }.map { (grade, count) ->
            val sweep = maxOf(0.01, count.toDouble() / total * 2 * Math.PI - 0.035)
            DonutLayout.Arc(grade, count, start, sweep).also { start += sweep + 0.035 }
        }
    }

    private fun measure(scale: Double = 1.0): (Int) -> Pair<Double, Double> = { g ->
        ((if (g.toString().length == 1) 7.0 else 13.5) * d * scale) to (10.0 * d * scale)
    }

    private fun check(r: DonutLayout.Result, w: Double, h: Double) {
        val bounds = DonutLayout.Box(-0.5, -0.5, w + 1, h + 1)
        for (l in r.labels) {
            assertTrue("${l.grade} leaves the box: ${l.box}", bounds.contains(l.box))
            assertTrue("${l.grade} lies on the ring", hypot(l.box.centerX - r.centerX, l.box.centerY - r.centerY) > r.outer)
        }
        for ((i, a) in r.labels.withIndex()) for (b in r.labels.drop(i + 1)) {
            assertTrue("${a.grade} and ${b.grade} overlap", !a.box.intersects(b.box))
        }
        assertTrue(r.outer <= minOf(w, h) / 2)
    }

    @Test fun everyMarkOfATypicalYearIsNamed() {
        val w = 148 * d; val h = 90 * d
        val r = DonutLayout.make(w, h, arcs(10 to 1, 9 to 1, 8 to 1, 7 to 2, 6 to 1), spacing, labelSize = measure())
        check(r, w, h)
        assertEquals(setOf(10, 9, 8, 7, 6), r.labels.map { it.grade }.toSet())
        assertTrue("ring too small: ${r.outer / d} dp", r.outer >= 26 * d)
    }

    @Test fun oneMarkOnly() {
        val w = 148 * d; val h = 90 * d
        val r = DonutLayout.make(w, h, arcs(8 to 5), spacing, labelSize = measure())
        check(r, w, h)
        assertEquals(listOf(8), r.labels.map { it.grade })
    }

    @Test fun noGradesNoNumbers() {
        val r = DonutLayout.make(148 * d, 90 * d, emptyList(), spacing, labelSize = measure())
        assertTrue(r.labels.isEmpty())
        assertEquals(44 * d, r.outer, 1e-9)
    }

    @Test fun crowdedSlicesGiveWayToTheBiggerOnes() {
        val w = 148 * d; val h = 90 * d
        val a = arcs(15 to 1, 14 to 1, 13 to 1, 12 to 30, 11 to 1, 10 to 1, 9 to 20, 8 to 1, 7 to 1, 6 to 1, 5 to 1)
        val r = DonutLayout.make(w, h, a, spacing, labelSize = measure())
        check(r, w, h)
        assertTrue(r.labels.any { it.grade == 12 })
        assertTrue(r.labels.any { it.grade == 9 })
        assertTrue(r.labels.size < a.size)
    }

    @Test fun aTappedSliverShowsItsNumberAndTheRingStays() {
        val w = 148 * d; val h = 90 * d
        val a = arcs(10 to 1, 9 to 1, 8 to 40, 7 to 1, 6 to 1, 5 to 1)
        val plain = DonutLayout.make(w, h, a, spacing, labelSize = measure())
        val hidden = a.map { it.grade }.filter { g -> plain.labels.none { it.grade == g } }
        assertTrue(hidden.isNotEmpty())
        for (grade in hidden) {
            val r = DonutLayout.make(w, h, a, spacing, selected = grade, labelSize = measure())
            check(r, w, h)
            assertTrue(r.labels.any { it.grade == grade })
            assertEquals(plain.outer, r.outer, 0.0)
        }
    }

    @Test fun tapsFindTheirArc() {
        val w = 148 * d; val h = 90 * d
        val a = arcs(10 to 1, 9 to 1, 8 to 1, 7 to 2, 6 to 1)
        val r = DonutLayout.make(w, h, a, spacing, labelSize = measure())
        val slop = 8 * d
        for (arc in a) {
            val x = r.centerX + r.radius * cos(arc.mid)
            val y = r.centerY + r.radius * sin(arc.mid)
            assertEquals(arc.grade, DonutLayout.hit(x, y, r, a, spacing, slop))
        }
        for (l in r.labels) assertEquals(l.grade, DonutLayout.hit(l.box.centerX, l.box.centerY, r, a, spacing, slop))
        assertNull(DonutLayout.hit(r.centerX, r.centerY, r, a, spacing, slop))
        assertNull(DonutLayout.hit(1.0, 1.0, r, a, spacing, slop))
    }

    /** Any mix of marks in any box from a small phone to a tablet tile, large fonts included. */
    @Test fun neverOutsideAndNeverOverlapping() {
        val rng = Random(7)
        repeat(3000) {
            val w = rng.nextDouble(90.0, 260.0) * d
            val h = rng.nextDouble(60.0, 260.0) * d
            val lowest = listOf(0, 1, 1)[rng.nextInt(3)]
            val highest = if (lowest == 0) 15 else listOf(6, 10)[rng.nextInt(2)]
            val counts = (lowest..highest).map { it to if (rng.nextInt(4) == 0) rng.nextInt(31) else 0 }
            if (counts.none { it.second > 0 }) return@repeat
            val scale = rng.nextDouble(1.0, 1.8)
            val a = arcs(*counts.reversed().toTypedArray())
            val selected = if (rng.nextBoolean()) a.random(rng).grade else null
            val r = DonutLayout.make(w, h, a, spacing, selected, measure(scale))
            check(r, w, h)
            if (selected != null && h >= 80 * d && w >= 120 * d && scale <= 1.3) {
                assertTrue("$selected unnamed in ${w / d} x ${h / d} at $scale", r.labels.any { it.grade == selected })
            }
            assertTrue(r.outer >= (minOf(w, h) / 2 - spacing.edge) / 2 - 1e-9)
        }
    }
}
