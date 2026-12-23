package dev.plattnericus.pokyh.ui.grades

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DonutLayoutTest {
    /** A tile's donut box at 2 px per dp: wider than high, so the ring is centred in it. */
    private val w = 270.0
    private val h = 220.0

    /** The arcs as the dashboard builds them: best mark first, clockwise from the top. */
    private fun arcs(vararg counts: Pair<Int, Int>): List<DonutLayout.Arc> {
        val total = counts.sumOf { it.second }
        var start = -Math.PI / 2
        return counts.map { (grade, count) ->
            val sweep = maxOf(0.01, count.toDouble() / total * 2 * Math.PI - 0.035)
            DonutLayout.Arc(grade, count, start, sweep).also { start += sweep + 0.035 }
        }
    }

    private fun tap(radius: Double, angle: Double, arcs: List<DonutLayout.Arc>): Int? {
        val s = DonutLayout.scale(w, h)
        val px = w / 2 + (DonutLayout.x(radius, angle) - DonutLayout.CENTER) * s
        val py = h / 2 + (DonutLayout.y(radius, angle) - DonutLayout.CENTER) * s
        return DonutLayout.hit(px, py, w, h, arcs)
    }

    @Test fun everyArcAndItsNumberCanBeTapped() {
        val year = arcs(10 to 1, 9 to 2, 8 to 7, 7 to 11, 6 to 5, 5 to 2)
        for (arc in year) {
            assertEquals(arc.grade, tap(DonutLayout.RADIUS, arc.mid, year))
            assertEquals(arc.grade, tap(DonutLayout.LABEL_RADIUS, arc.mid, year))
            assertEquals(arc.grade, tap(DonutLayout.RADIUS, arc.start + 0.002, year))
            assertEquals(arc.grade, tap(DonutLayout.RADIUS, arc.start + arc.sweep - 0.002, year))
        }
    }

    @Test fun theHoleAndTheCornersSelectNothing() {
        val year = arcs(8 to 3, 6 to 2)
        assertNull(DonutLayout.hit(w / 2, h / 2, w, h, year))
        assertNull(DonutLayout.hit(0.0, 0.0, w, h, year))
        assertNull(tap(DonutLayout.RADIUS, 0.0, emptyList()))
    }

    @Test fun aSingleMarkIsTheWholeRing() {
        val one = arcs(8 to 5)
        for (i in 0 until 12) assertEquals(8, tap(DonutLayout.RADIUS, i * Math.PI / 6, one))
    }

    @Test fun onlySliversGoWithoutANumber() {
        val many = arcs(10 to 1, 7 to 60)
        assertFalse(many[0].labelled)
        assertTrue(many[1].labelled)
        // One of 28 still has its number, as on the web.
        assertTrue(arcs(10 to 1, 7 to 27)[0].labelled)
    }
}
