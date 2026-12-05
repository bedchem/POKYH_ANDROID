package dev.plattnericus.pokyh.core.recap

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

// The recap story's drawn parts, worked out the way the website's components/recap does it
// (terrain.ts, cardFrame.ts, pixelFont.ts, pixelWipe.ts, TypeCard.tsx), so both draw the same
// lines, the same card and the same deal. No UI here: the app draws what these give.

/** JavaScript's 32-bit hashing, as the website seeds its random numbers. */
internal object JsHash {
    /** FNV-1a over the UTF-16 units, as `Math.imul(h ^ s.charCodeAt(i), 16777619)`. */
    fun fnv(seed: String): Int {
        var h = 2166136261L.toInt()
        for (c in seed) h = (h xor c.code) * 16777619
        return h
    }

    private fun unsigned(h: Int) = (h.toLong() and 0xFFFFFFFFL).toDouble() / 4294967296.0

    /** terrain.ts and RecapStory.tsx `random(seed)`: three mixing steps per number. */
    fun mixed(seed: String): () -> Double {
        var h = fnv(seed)
        return {
            h = (h xor (h ushr 15)) * 2246822507L.toInt()
            h = (h xor (h ushr 13)) * 3266489909L.toInt()
            h = h xor (h ushr 16)
            unsigned(h)
        }
    }

    /** TypeCard.tsx `random(seed)`: two steps per number. */
    fun light(seed: String): () -> Double {
        var h = fnv(seed)
        return {
            h = (h xor (h ushr 15)) * 2246822507L.toInt()
            h = h xor (h ushr 13)
            unsigned(h)
        }
    }

    /**
     * V8's `Array.prototype.sort` for a short array (binary insertion after the first run), with a
     * comparator that ignores its arguments: the website's shuffles come out the same only so.
     */
    fun <T> sort(items: List<T>, compare: () -> Double): List<T> {
        val a = items.toMutableList()
        val n = a.size
        if (n < 2) return a
        var run = 2
        val descending = compare() < 0
        for (i in 2 until n) {
            val order = compare()
            if (if (descending) order >= 0 else order < 0) break
            run++
        }
        if (descending) a.subList(0, run).reverse()
        var start = run
        while (start < n) {
            var left = 0
            var right = start
            val pivot = a[start]
            while (left < right) {
                val mid = left + ((right - left) shr 1)
                if (compare() < 0) right = mid else left = mid + 1
            }
            var p = start
            while (p > left) { a[p] = a[p - 1]; p-- }
            a[left] = pivot
            start++
        }
        return a
    }
}

// ── The landscape behind the story (terrain.ts) ─────────────────────────────

object RecapTerrain {
    /** Size of a grid cell, in dp. */
    const val CELL = 8.0
    private const val LEVELS = 22
    // Round the finger the lines bend aside, as under a lens; the map remembers the bend a while.
    private const val LENS = 0.6
    private const val LENS_RADIUS = 80.0
    private const val REACH = LENS_RADIUS * 2.6
    private const val HOLD = 0.8
    private const val FADE = 1.1
    private const val WARP_CELL = 12.0

    data class Wave(val kx: Double, val ky: Double, val phase: Double, val speed: Double, val a: Double)

    /** The lens: x, y in the story's dp (pages one under another), s its strength 0…1. */
    data class Lens(val x: Double, val y: Double, val s: Double)

    /** Two broad hills, then finer and finer folds, each drifting at its own pace. */
    fun waves(seed: String): List<Wave> {
        val r = JsHash.mixed("pokyh-$seed")
        return List(9) { i ->
            val angle = r() * Math.PI * 2
            val k = if (i < 2) 0.02 + r() * 0.015 else if (i < 5) 0.05 + r() * 0.03 else 0.1 + r() * 0.06
            val speed = (0.06 + r() * 0.1) * (if (r() < 0.5) -1 else 1) * (if (i < 2) 0.5 else 1.0)
            Wave(cos(angle) * k, sin(angle) * k, r() * Math.PI * 2, speed, if (i < 2) 1.0 else if (i < 5) 0.42 else 0.14)
        }
    }

    private fun smooth(a: Double, b: Double, x: Double): Double {
        val t = min(1.0, max(0.0, (x - a) / (b - a)))
        return t * t * (3 - 2 * t)
    }

    /**
     * The bend of the map, in the story's own coordinates: per grid point how far it is read from
     * elsewhere (towards the lens) and how long ago the lens last held it.
     */
    class Warp {
        private val rows = HashMap<Int, FloatArray>()
        private var cols = 0
        private var x0 = 1
        private var x1 = 0
        private var y0 = 1
        private var y1 = 0

        /** The story's width: a new width forgets the bend. */
        fun resize(width: Double) {
            val c = ceil(width / WARP_CELL).toInt() + 2
            if (c == cols) return
            cols = c
            rows.clear()
            y0 = 1; y1 = 0
        }

        val isEmpty: Boolean get() = y0 > y1

        private fun row(y: Int): FloatArray = rows.getOrPut(y) {
            FloatArray(cols * 3).also { r -> for (i in 2 until r.size step 3) r[i] = 1e3f }
        }

        /** One frame of [dt] seconds: the bend follows the lens (null: none), elsewhere it holds, then lets go. */
        fun step(lens: Lens?, dt: Double) {
            if (cols == 0) return
            val live = lens?.takeIf { it.s > 0.005 }
            var x0 = this.x0; var x1 = this.x1; var y0 = this.y0; var y1 = this.y1
            if (live != null) {
                val lx0 = max(0, floor((live.x - REACH) / WARP_CELL).toInt())
                val lx1 = min(cols - 1, ceil((live.x + REACH) / WARP_CELL).toInt())
                val ly0 = max(0, floor((live.y - REACH) / WARP_CELL).toInt())
                val ly1 = ceil((live.y + REACH) / WARP_CELL).toInt()
                if (y0 > y1) { x0 = lx0; x1 = lx1; y0 = ly0; y1 = ly1 } else {
                    x0 = min(x0, lx0); x1 = max(x1, lx1); y0 = min(y0, ly0); y1 = max(y1, ly1)
                }
            }
            if (y0 > y1 || x0 > x1) return
            val frames = dt * 60
            var nx0 = Int.MAX_VALUE; var nx1 = Int.MIN_VALUE; var ny0 = Int.MAX_VALUE; var ny1 = Int.MIN_VALUE
            for (y in y0..y1) {
                val r = row(y)
                var used = false
                for (x in x0..x1) {
                    val o = x * 3
                    var dx = r[o].toDouble(); var dy = r[o + 1].toDouble(); var age = r[o + 2].toDouble() + dt
                    if (live != null) {
                        val px = x * WARP_CELL - live.x; val py = y * WARP_CELL - live.y
                        val q = 1 - (px * px + py * py) / (REACH * REACH)
                        if (q > 0) {
                            val f = LENS * live.s * q * q * q
                            val g = LENS * (1 - exp(-f / LENS))
                            val keep = (1 - min(0.95, live.s * q * q)).pow(frames)
                            dx = px * g + (dx - px * g) * keep
                            dy = py * g + (dy - py * g) * keep
                            age *= keep
                        }
                    }
                    val letGo = smooth(HOLD * 0.5, HOLD * 1.5, age)
                    if (letGo > 0) {
                        val k = exp((-dt / FADE) * letGo)
                        dx *= k; dy *= k
                    }
                    if (abs(dx) + abs(dy) < 0.02) { dx = 0.0; dy = 0.0 } else {
                        used = true
                        nx0 = min(nx0, x); nx1 = max(nx1, x)
                    }
                    r[o] = dx.toFloat(); r[o + 1] = dy.toFloat(); r[o + 2] = min(age, 1e3).toFloat()
                }
                if (used) { if (y < ny0) ny0 = y; ny1 = y }
            }
            if (ny0 > ny1) { this.y0 = 1; this.y1 = 0; rows.clear(); return }
            this.x0 = nx0; this.x1 = nx1; this.y0 = ny0; this.y1 = ny1
        }

        /** The box (story dp) outside which nothing is bent, as x0, x1, y0, y1; null if nothing is. */
        fun box(): DoubleArray? =
            if (isEmpty) null else doubleArrayOf((x0 - 1) * WARP_CELL, (x1 + 1) * WARP_CELL, (y0 - 1) * WARP_CELL, (y1 + 1) * WARP_CELL)

        /** How far the point is read from elsewhere, smoothly between the grid's points. */
        fun at(x: Double, y: Double, out: DoubleArray) {
            val gx = x / WARP_CELL; val gy = y / WARP_CELL
            val ix = floor(gx).toInt(); val iy = floor(gy).toInt()
            val fx = gx - ix; val fy = gy - iy
            var dx = 0.0; var dy = 0.0
            for (j in 0..1) {
                val r = rows[iy + j] ?: continue
                val wy = if (j == 1) fy else 1 - fy
                for (i in 0..1) {
                    val cx = ix + i
                    if (cx < 0 || cx >= cols) continue
                    val w = wy * (if (i == 1) fx else 1 - fx)
                    dx += r[cx * 3] * w
                    dy += r[cx * 3 + 1] * w
                }
            }
            out[0] = dx; out[1] = dy
        }
    }

    /** The contour lines of one page: segments as x1, y1, x2, y2; plain ones and every fifth level's stronger ones. */
    class Lines(val plain: FloatArray, val plainSize: Int, val strong: FloatArray, val strongSize: Int)

    // For each case of the four corners above the level, the edges a line crosses
    // (0 top, 1 right, 2 bottom, 3 left).
    private val CASES: Array<IntArray> = arrayOf(
        intArrayOf(), intArrayOf(3, 2), intArrayOf(2, 1), intArrayOf(3, 1), intArrayOf(0, 1), intArrayOf(0, 1, 3, 2), intArrayOf(0, 2), intArrayOf(0, 3),
        intArrayOf(0, 3), intArrayOf(0, 2), intArrayOf(0, 3, 1, 2), intArrayOf(0, 1), intArrayOf(3, 1), intArrayOf(2, 1), intArrayOf(3, 2), intArrayOf(),
    )

    private fun nonZero(x: Double) = if (x == 0.0) 1.0 else x

    /** Page [index]'s stretch of the landscape at moment [t] (seconds), bent by [warp]. */
    fun lines(waves: List<Wave>, width: Double, height: Double, index: Int, t: Double, warp: Warp? = null): Lines {
        val cols = ceil(width / CELL).toInt() + 1
        val rows = ceil(height / CELL).toInt() + 1
        val stride = cols + 1
        val unit = max(width, height * 1.6) / 160
        val top = index * height
        val total = waves.sumOf { it.a }
        val v = FloatArray(stride * (rows + 1)) { 0.5f }
        val sx = FloatArray(stride); val cx = FloatArray(stride)
        for (w in waves) {
            val amp = w.a / (2 * total)
            val phase = w.phase + w.speed * t
            for (x in 0..cols) {
                val p = (w.kx * x * CELL) / unit + phase
                sx[x] = (sin(p) * amp).toFloat()
                cx[x] = (cos(p) * amp).toFloat()
            }
            for (y in 0..rows) {
                val q = (w.ky * (y * CELL + top)) / unit
                val sy = sin(q); val cy = cos(q)
                val o = y * stride
                for (x in 0..cols) v[o + x] = (v[o + x].toDouble() + (sx[x].toDouble() * cy + cx[x].toDouble() * sy)).toFloat()
            }
        }
        val box = warp?.box()
        if (warp != null && box != null && box[3] > top && box[2] < top + height) {
            val amps = waves.map { it.a / (2 * total) }
            val phases = waves.map { it.phase + it.speed * t }
            val gy0 = max(0, floor((box[2] - top) / CELL).toInt()); val gy1 = min(rows, ceil((box[3] - top) / CELL).toInt())
            val gx0 = max(0, floor(box[0] / CELL).toInt()); val gx1 = min(cols, ceil(box[1] / CELL).toInt())
            val d = DoubleArray(2)
            for (y in gy0..gy1) {
                for (x in gx0..gx1) {
                    warp.at(x * CELL, y * CELL + top, d)
                    if (abs(d[0]) + abs(d[1]) < 0.01) continue
                    val wx = (x * CELL - d[0]) / unit
                    val wy = (y * CELL + top - d[1]) / unit
                    var sum = 0.5
                    for (i in waves.indices) sum += amps[i] * sin(waves[i].kx * wx + waves[i].ky * wy + phases[i])
                    v[y * stride + x] = sum.toFloat()
                }
            }
        }
        var plain = FloatArray(cols * rows * 2); var np = 0
        var strong = FloatArray(cols * rows); var ns = 0
        for (y in 0 until rows) {
            for (x in 0 until cols) {
                val o = y * stride + x
                val a = v[o].toDouble(); val b = v[o + 1].toDouble(); val c = v[o + stride + 1].toDouble(); val dd = v[o + stride].toDouble()
                val lo = minOf(a, b, c, dd); val hi = maxOf(a, b, c, dd)
                val from = max(1, floor(lo * LEVELS).toInt() + 1); val to = min(LEVELS - 1, floor(hi * LEVELS).toInt())
                for (level in from..to) {
                    val th = level.toDouble() / LEVELS
                    val code = (if (a > th) 8 else 0) or (if (b > th) 4 else 0) or (if (c > th) 2 else 0) or (if (dd > th) 1 else 0)
                    if (code == 0 || code == 15) continue
                    val isStrong = level % 5 == 0
                    val saddle = (code == 5 || code == 10) && (a + b + c + dd) / 4 > th
                    for (edge in if (saddle) CASES[15 - code] else CASES[code]) {
                        val px = when (edge) { 0 -> x + (th - a) / nonZero(b - a); 1 -> x + 1.0; 2 -> x + (th - dd) / nonZero(c - dd); else -> x.toDouble() }
                        val py = when (edge) { 0 -> y.toDouble(); 1 -> y + (th - b) / nonZero(c - b); 2 -> y + 1.0; else -> y + (th - a) / nonZero(dd - a) }
                        if (isStrong) {
                            if (ns + 2 > strong.size) strong = strong.copyOf(strong.size * 2)
                            strong[ns++] = (px * CELL).toFloat(); strong[ns++] = (py * CELL).toFloat()
                        } else {
                            if (np + 2 > plain.size) plain = plain.copyOf(plain.size * 2)
                            plain[np++] = (px * CELL).toFloat(); plain[np++] = (py * CELL).toFloat()
                        }
                    }
                }
            }
        }
        return Lines(plain, np, strong, ns)
    }
}

// ── The school type card's pixel form (cardFrame.ts) ────────────────────────

data class PixelRect(val x: Double, val y: Double, val w: Double, val h: Double)

object RecapCardFrame {
    /** The card on a grid of W × H units. */
    const val W = 192.0
    const val H = 243.0
    /** The picture's frame; inside its border of two the picture is 160 × 96 (5 : 3). */
    const val PICTURE_X0 = 14.0
    const val PICTURE_Y0 = 50.0
    const val PICTURE_X1 = 178.0
    const val PICTURE_Y1 = 150.0

    const val GROUND = 0xFF0B0B0F
    const val INK = 0xFFECECF4
    const val WELL = 0xFF000000
    val EDGE = longArrayOf(0xFF1C1C24, 0xFF2A2A34)

    /** The card's outline, clockwise from the top-left corner. */
    private val OUTLINE: List<Pair<Double, Double>> = listOf(0.0 to 17.0, 5.0 to 10.0, 14.0 to 4.5, 28.0 to 4.5, 32.0 to 0.0, 64.0 to 0.0, 68.0 to 4.0, 81.0 to 4.0, 87.0 to 10.0, 92.0 to 10.0, 94.0 to 12.0, 132.0 to 12.0, 134.0 to 10.0, 139.0 to 10.0, 145.0 to 4.0, 151.0 to 0.0, 178.0 to 0.0, 187.0 to 5.0, 192.0 to 13.0, 192.0 to 39.0, 188.0 to 45.0, 188.0 to 90.0, 184.0 to 95.0, 184.0 to 107.0, 190.0 to 113.0, 190.0 to 214.0, 188.0 to 217.0, 188.0 to 226.0, 181.0 to 233.0, 179.0 to 235.0, 162.0 to 235.0, 155.0 to 239.0, 155.0 to 241.0, 89.0 to 241.0, 85.0 to 238.0, 80.0 to 237.0, 77.0 to 233.5, 55.0 to 233.5, 51.0 to 237.0, 44.0 to 243.0, 14.0 to 243.0, 9.0 to 237.0, 5.0 to 235.0, 5.0 to 224.0, 0.0 to 220.0, 0.0 to 115.0, 2.5 to 113.0, 2.5 to 111.0, 6.5 to 106.0, 6.5 to 91.0, 3.5 to 87.0, 3.5 to 43.0, 0.0 to 39.0)

    /** The card's pixel parts, in grid units. */
    class Pixels(val form: List<PixelRect>, val outline: List<PixelRect>, val picture: List<PixelRect>, val pictureGround: List<PixelRect>)

    val pixels: Pixels by lazy {
        val c = 4.0
        val poly = listOf(
            PICTURE_X0 + c to PICTURE_Y0, PICTURE_X1 - c to PICTURE_Y0, PICTURE_X1 to PICTURE_Y0 + c, PICTURE_X1 to PICTURE_Y1 - c,
            PICTURE_X1 - c to PICTURE_Y1, PICTURE_X0 + c to PICTURE_Y1, PICTURE_X0 to PICTURE_Y1 - c, PICTURE_X0 to PICTURE_Y0 + c,
        )
        Pixels(cells(OUTLINE, 2.0), cells(OUTLINE, 2.0, 0.0, 2.2), cells(poly, 2.0, 0.0, 2.0), cells(poly, 2.0, 2.0))
    }

    private fun inside(p: List<Pair<Double, Double>>, x: Double, y: Double): Boolean {
        var hit = false
        var j = p.size - 1
        for (i in p.indices) {
            val (xi, yi) = p[i]; val (xj, yj) = p[j]
            if ((yi > y) != (yj > y) && x < ((xj - xi) * (y - yi)) / (yj - yi) + xi) hit = !hit
            j = i
        }
        return hit
    }

    private fun edgeDistance(p: List<Pair<Double, Double>>, x: Double, y: Double): Double {
        var best = Double.POSITIVE_INFINITY
        var j = p.size - 1
        for (i in p.indices) {
            val (ax, ay) = p[j]; val (bx, by) = p[i]
            val dx = bx - ax; val dy = by - ay
            val len = dx * dx + dy * dy
            val t = max(0.0, min(1.0, ((x - ax) * dx + (y - ay) * dy) / (if (len == 0.0) 1.0 else len)))
            best = min(best, hypot(x - ax - t * dx, y - ay - t * dy))
            j = i
        }
        return best
    }

    /** Runs of cells whose middle is inside [p] and [from]–[to] in from its edge. */
    private fun cells(p: List<Pair<Double, Double>>, cell: Double, from: Double = 0.0, to: Double = Double.POSITIVE_INFINITY): List<PixelRect> {
        val x0 = floor(p.minOf { it.first } / cell) * cell; val x1 = p.maxOf { it.first }
        val y0 = floor(p.minOf { it.second } / cell) * cell; val y1 = p.maxOf { it.second }
        val out = ArrayList<PixelRect>()
        var y = y0
        while (y < y1) {
            var run = -1.0
            var x = x0
            while (x <= x1 + cell) {
                val cx = x + cell / 2; val cy = y + cell / 2
                var on = x <= x1 && inside(p, cx, cy)
                if (on && (from > 0 || to < Double.POSITIVE_INFINITY)) {
                    val e = edgeDistance(p, cx, cy)
                    on = e >= from && e < to
                }
                if (on && run < 0) run = x
                if (!on && run >= 0) { out += PixelRect(run, y, x - run, cell); run = -1.0 }
                x += cell
            }
            y += cell
        }
        return out
    }
}

// ── The 5 × 7 pixel font (pixelFont.ts) ────────────────────────────────────

object RecapPixelFont {
    const val GLYPH_HEIGHT = 7
    private const val GAP = 1
    private const val LINE_GAP = 3

    private val GLYPHS: Map<String, List<String>> = mapOf(
        "0" to listOf(".###.", "#...#", "#..##", "#.#.#", "##..#", "#...#", ".###."),
        "1" to listOf(".#.", "##.", ".#.", ".#.", ".#.", ".#.", "###"),
        "2" to listOf(".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####"),
        "3" to listOf("####.", "....#", "....#", ".###.", "....#", "....#", "####."),
        "4" to listOf("...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#."),
        "5" to listOf("#####", "#....", "####.", "....#", "....#", "#...#", ".###."),
        "6" to listOf("..##.", ".#...", "#....", "####.", "#...#", "#...#", ".###."),
        "7" to listOf("#####", "....#", "...#.", "..#..", ".#...", ".#...", ".#..."),
        "8" to listOf(".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###."),
        "9" to listOf(".###.", "#...#", "#...#", ".####", "....#", "...#.", ".##.."),
        "A" to listOf(".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
        "B" to listOf("####.", "#...#", "#...#", "####.", "#...#", "#...#", "####."),
        "C" to listOf(".###.", "#...#", "#....", "#....", "#....", "#...#", ".###."),
        "D" to listOf("####.", "#...#", "#...#", "#...#", "#...#", "#...#", "####."),
        "E" to listOf("#####", "#....", "#....", "####.", "#....", "#....", "#####"),
        "F" to listOf("#####", "#....", "#....", "####.", "#....", "#....", "#...."),
        "G" to listOf(".###.", "#...#", "#....", "#.###", "#...#", "#...#", ".###."),
        "H" to listOf("#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#"),
        "I" to listOf("###", ".#.", ".#.", ".#.", ".#.", ".#.", "###"),
        "J" to listOf("..###", "...#.", "...#.", "...#.", "...#.", "#..#.", ".##.."),
        "K" to listOf("#...#", "#..#.", "#.#..", "##...", "#.#..", "#..#.", "#...#"),
        "L" to listOf("#....", "#....", "#....", "#....", "#....", "#....", "#####"),
        "M" to listOf("#...#", "##.##", "#.#.#", "#.#.#", "#...#", "#...#", "#...#"),
        "N" to listOf("#...#", "#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#"),
        "O" to listOf(".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
        "P" to listOf("####.", "#...#", "#...#", "####.", "#....", "#....", "#...."),
        "Q" to listOf(".###.", "#...#", "#...#", "#...#", "#.#.#", "#..#.", ".##.#"),
        "R" to listOf("####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#"),
        "S" to listOf(".####", "#....", "#....", ".###.", "....#", "....#", "####."),
        "T" to listOf("#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#.."),
        "U" to listOf("#...#", "#...#", "#...#", "#...#", "#...#", "#...#", ".###."),
        "V" to listOf("#...#", "#...#", "#...#", "#...#", "#...#", ".#.#.", "..#.."),
        "W" to listOf("#...#", "#...#", "#...#", "#.#.#", "#.#.#", "#.#.#", ".#.#."),
        "X" to listOf("#...#", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "#...#"),
        "Y" to listOf("#...#", "#...#", ".#.#.", "..#..", "..#..", "..#..", "..#.."),
        "Z" to listOf("#####", "....#", "...#.", "..#..", ".#...", "#....", "#####"),
        "\u00c4" to listOf(".#.#.", ".###.", "#...#", "#...#", "#####", "#...#", "#...#"),
        "\u00d6" to listOf(".#.#.", ".###.", "#...#", "#...#", "#...#", "#...#", ".###."),
        "\u00dc" to listOf(".#.#.", ".....", "#...#", "#...#", "#...#", "#...#", ".###."),
        "\u1e9e" to listOf(".##..", "#..#.", "#..#.", "#.##.", "#...#", "#...#", "#.##."),
        " " to listOf("...", "...", "...", "...", "...", "...", "..."),
        "." to listOf(".", ".", ".", ".", ".", ".", "#"),
        "," to listOf("..", "..", "..", "..", "..", ".#", "#."),
        ":" to listOf(".", ".", "#", ".", ".", "#", "."),
        ";" to listOf("..", "..", ".#", "..", "..", ".#", "#."),
        "!" to listOf("#", "#", "#", "#", "#", ".", "#"),
        "?" to listOf(".###.", "#...#", "....#", "...#.", "..#..", ".....", "..#.."),
        "%" to listOf("##..#", "##..#", "...#.", "..#..", ".#...", "#..##", "#..##"),
        "-" to listOf("...", "...", "...", "###", "...", "...", "..."),
        "+" to listOf(".....", "..#..", "..#..", "#####", "..#..", "..#..", "....."),
        "/" to listOf("....#", "...#.", "...#.", "..#..", ".#...", ".#...", "#...."),
        "'" to listOf("#", "#", ".", ".", ".", ".", "."),
        "\u0022" to listOf("#.#", "#.#", "...", "...", "...", "...", "..."),
        "(" to listOf(".#", "#.", "#.", "#.", "#.", "#.", ".#"),
        ")" to listOf("#.", ".#", ".#", ".#", ".#", ".#", "#."),
        "&" to listOf(".##..", "#..#.", "#.#..", ".#...", "#.#.#", "#..#.", ".##.#"),
        "#" to listOf(".#.#.", "#####", ".#.#.", ".#.#.", "#####", ".#.#.", "....."),
        "=" to listOf(".....", ".....", "#####", ".....", "#####", ".....", "....."),
        "_" to listOf(".....", ".....", ".....", ".....", ".....", ".....", "#####"),
        "\u00b7" to listOf(".", ".", ".", "#", ".", ".", "."),
        "*" to listOf("..#..", "..#..", "#####", ".###.", ".#.#.", "#...#", "....."),
        "\u2665" to listOf(".....", "##.##", "#####", "#####", ".###.", "..#..", "....."),
        ">" to listOf("#...", ".#..", "..#.", "...#", "..#.", ".#..", "#..."),
        "<" to listOf("...#", "..#.", ".#..", "#...", ".#..", "..#.", "...#"),
        "\u00d7" to listOf(".....", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "....."),
    )
    private val ALIASES: Map<String, String> = mapOf("\u2013" to "-", "\u2014" to "-", "\u2019" to "'", "\u2018" to "'", "\u201c" to "\u0022", "\u201d" to "\u0022", "\u201e" to "\u0022", "\u2026" to "...", "\u2605" to "*", "\u00a0" to " ", "\u202f" to " ")

    /** A text's characters as the font has them: capitals, other accents on their base letter. */
    private fun chars(text: String): List<String> {
        val out = ArrayList<String>()
        text.uppercase().codePoints().forEach { cp ->
            val raw = String(Character.toChars(cp))
            val c = ALIASES[raw] ?: raw
            if (c.codePointCount(0, c.length) > 1) {
                c.codePoints().forEach { out += String(Character.toChars(it)) }
                return@forEach
            }
            if (GLYPHS.containsKey(c)) { out += c; return@forEach }
            val base = Normalizer.normalize(c, Normalizer.Form.NFD).filter { it.code !in 0x300..0x36F }
            out += if (GLYPHS.containsKey(base)) base else "?"
        }
        return out
    }

    private fun glyphWidth(c: String) = GLYPHS.getValue(c)[0].length

    /** The width of a line in font pixels. */
    fun width(text: String): Int {
        val cs = chars(text)
        return cs.sumOf { glyphWidth(it) } + max(0, cs.size - 1) * GAP
    }

    /** A text broken into lines of at most [max] font pixels (a longer word keeps its own line). */
    fun lines(text: String, max: Int = Int.MAX_VALUE): List<String> {
        val lines = ArrayList<String>()
        for (paragraph in text.split("\n")) {
            var line = ""
            for (word in paragraph.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
                val next = if (line.isEmpty()) word else "$line $word"
                if (line.isNotEmpty() && width(next) > max) { lines += line; line = word } else line = next
            }
            lines += line
        }
        return lines
    }

    /** A line cut to [max] font pixels with "...", if it is longer. */
    fun clip(text: String, max: Int): String {
        if (width(text) <= max) return text
        var t = text
        while (t.length > 1 && width("$t...") > max) t = t.dropLast(1)
        return "${t.trimEnd()}..."
    }

    enum class Align { Left, Center, Right }

    class Shape(val rects: List<PixelRect>, val width: Double, val height: Double)

    /** The text as rectangles at [size] per font pixel, its lines aligned within the widest. */
    fun rects(lines: List<String>, size: Double = 1.0, align: Align = Align.Left): Shape {
        val widths = lines.map { width(it) }
        val widest = widths.maxOrNull() ?: 0
        val out = ArrayList<PixelRect>()
        lines.forEachIndexed { row, line ->
            val free = (widest - widths[row]).toDouble()
            // Math.round: halves up (the free room is never negative).
            var x = floor((if (align == Align.Center) free / 2 else if (align == Align.Right) free else 0.0) + 0.5).toInt()
            val top = row * (GLYPH_HEIGHT + LINE_GAP)
            for (c in chars(line)) {
                val glyph = GLYPHS.getValue(c)
                glyph.forEachIndexed { y, bits ->
                    var start = -1
                    for (i in 0..bits.length) {
                        val on = i < bits.length && bits[i] == '#'
                        if (on && start < 0) start = i
                        if (!on && start >= 0) {
                            out += PixelRect((x + start) * size, (top + y) * size, (i - start) * size, size)
                            start = -1
                        }
                    }
                }
                x += glyph[0].length + GAP
            }
        }
        return Shape(out, widest * size, (lines.size * (GLYPH_HEIGHT + LINE_GAP) - LINE_GAP) * size)
    }

    fun rects(text: String, size: Double = 1.0, align: Align = Align.Left) = rects(listOf(text), size, align)
}

// ── The school type card's deal and foil (TypeCard.tsx) ────────────────────

object RecapTypeCard {
    private typealias S = RecapStoryModel.StatusId

    /** The four types nearest each one, dealt with it. */
    val NEAR: Map<S, List<S>> = mapOf(
        S.Legend to listOf(S.Ace, S.Natural, S.Unstoppable, S.Rock), S.Ace to listOf(S.Legend, S.Natural, S.Rock, S.Steady),
        S.Natural to listOf(S.Ace, S.Freespirit, S.Legend, S.Regular), S.Unstoppable to listOf(S.Rock, S.Regular, S.Steady, S.Ace),
        S.Rock to listOf(S.Unstoppable, S.Steady, S.Regular, S.Ace), S.Regular to listOf(S.Rock, S.Steady, S.Unstoppable, S.Explorer),
        S.Steady to listOf(S.Rock, S.Regular, S.Fighter, S.Ace), S.Freespirit to listOf(S.Natural, S.Dreamer, S.Friday, S.Regular),
        S.Monday to listOf(S.Friday, S.Dreamer, S.Freespirit, S.Fighter), S.Friday to listOf(S.Monday, S.Freespirit, S.Dreamer, S.Explorer),
        S.Fighter to listOf(S.Steady, S.Comeback, S.Dreamer, S.Regular), S.Dreamer to listOf(S.Freespirit, S.Monday, S.Fighter, S.Friday),
        S.Comeback to listOf(S.Fighter, S.Explorer, S.Friday, S.Dreamer), S.Explorer to listOf(S.Regular, S.Comeback, S.Freespirit, S.Friday),
    )

    /** The five cards dealt for a type, in the order they lie: the same as on the website. */
    fun deal(id: S): List<S> {
        val r = JsHash.light(id.id)
        return JsHash.sort(listOf(id) + NEAR[id].orEmpty()) { r() - 0.5 }
    }

    /** The reveal's moments, in ms. The drawn card is down at LAND; END gives it a frame to rest. */
    object T {
        const val DROP = 450.0
        const val FAN = 1250.0
        const val HOLD = 2000.0
        const val GATHER = 2600.0
        const val CUT = 3000.0
        const val SHOOT = 3350.0
        const val LAND = 4000.0
        const val END = 4100.0
    }

    /** The foil's pastel hues, the first again at the end. */
    val HUES = longArrayOf(0xFFB49AF0, 0xFFF2A6D2, 0xFFFFE3C6, 0xFFB5E5D8, 0xFFA9C7F4, 0xFFD7B0F5, 0xFFFFD0E4, 0xFFB49AF0)

    /** The foil's marbling, w × h RGBA bytes in [bands] crisp bands, made the way the website makes it. */
    fun marble(w: Int = 96, h: Int = 122, bands: Int = 14): ByteArray {
        val r = JsHash.light("holo")
        val lattice = DoubleArray(256) { r() }
        fun at(x: Int, y: Int) = lattice[(y and 15) * 16 + (x and 15)]
        fun smooth(t: Double) = t * t * (3 - 2 * t)
        fun noise(x: Double, y: Double): Double {
            val xi = floor(x).toInt(); val yi = floor(y).toInt()
            val u = smooth(x - xi); val v = smooth(y - yi)
            val a = at(xi, yi) + (at(xi + 1, yi) - at(xi, yi)) * u
            val b = at(xi, yi + 1) + (at(xi + 1, yi + 1) - at(xi, yi + 1)) * u
            return a + (b - a) * v
        }
        val rgb = HUES.map { doubleArrayOf(((it shr 16) and 0xFF).toDouble(), ((it shr 8) and 0xFF).toDouble(), (it and 0xFF).toDouble()) }
        val data = ByteArray(w * h * 4)
        val k0 = 96.0 / w
        for (y in 0 until h) for (x in 0 until w) {
            val X = x * k0; val Y = y * k0
            val n = noise(X / 9 + noise(X / 5, Y / 5) * 1.6, Y / 7) * 0.7 + noise(X / 3, Y / 3) * 0.3
            val raw = (((n * 2.2 + (X / 96) * 0.6) % 1) + 1) % 1
            val t = (floor(raw * bands) / bands) * (rgb.size - 1)
            val k = floor(t).toInt(); val f = t - k
            val o = (y * w + x) * 4
            for (i in 0..2) {
                val c = rgb[k][i] + (rgb[k + 1][i] - rgb[k][i]) * f
                // Uint8ClampedArray rounds halves to even (Math.rint).
                data[o + i] = Math.rint(c.coerceIn(0.0, 255.0)).toInt().toByte()
            }
            data[o + 3] = 255.toByte()
        }
        return data
    }
}

// ── The story's small motions (RecapStory.tsx, pixelWipe.ts) ────────────────

object RecapMotion {
    /** How a page's figure or name comes in. */
    enum class Enter { Rise, Zoom, Flip, Swing }

    /** Each page its own way in, the same every time for the same page. */
    fun enter(id: String, index: Int): Enter {
        var h = 7
        for (c in id) h = h * 31 + c.code
        val unsigned = h.toLong() and 0xFFFFFFFFL
        return Enter.entries[((unsigned + index) % Enter.entries.size).toInt()]
    }

    /** The story's seeded numbers (particles), as RecapStory.tsx `seeded`. */
    fun seeded(seed: String): () -> Double = JsHash.mixed(seed)

    enum class WipePattern { Diagonal, Dissolve, Spiral, Iris, Blinds, Rain, Snake, Checker, Diamond }

    /** When each block of the pixel wipe turns, 0…1, in reading order. */
    fun wipeOrder(pattern: WipePattern, cols: Int, rows: Int, seed: Int = 7): DoubleArray {
        var h = if (seed == 0) 1 else seed
        fun r(): Double {
            h = h xor (h shl 13)
            h = h xor (h ushr 17)
            h = h xor (h shl 5)
            return (h.toLong() and 0xFFFFFFFFL).toDouble() / 4294967296.0
        }
        val cx = (cols - 1) / 2.0; val cy = (rows - 1) / 2.0
        val maxDist = hypot(cx, cy).let { if (it == 0.0) 1.0 else it }
        if (pattern == WipePattern.Spiral) {
            val order = HashMap<Int, Int>()
            var top = 0; var left = 0; var bottom = rows - 1; var right = cols - 1; var n = 0
            while (top <= bottom && left <= right) {
                for (c in left..right) order[top * cols + c] = n++
                for (y in top + 1..bottom) order[y * cols + right] = n++
                if (top < bottom) for (c in right - 1 downTo left) order[bottom * cols + c] = n++
                if (left < right) for (y in bottom - 1 downTo top + 1) order[y * cols + left] = n++
                top++; left++; bottom--; right--
            }
            return DoubleArray(cols * rows) { (order[it] ?: 0).toDouble() / max(1, n - 1) }
        }
        val colDelay = DoubleArray(cols) { r() }
        val out = DoubleArray(cols * rows)
        val c1 = max(1, cols - 1).toDouble(); val r1 = max(1, rows - 1).toDouble()
        for (y in 0 until rows) for (x in 0 until cols) {
            val v = when (pattern) {
                WipePattern.Diagonal -> (x / c1 + y / r1) / 2
                WipePattern.Dissolve -> r()
                WipePattern.Iris -> 1 - hypot(x - cx, (y - cy) * 0.9) / maxDist
                WipePattern.Blinds -> ((if (y % 2 == 1) x else cols - 1 - x) / c1) * 0.55 + (y / r1) * 0.45
                WipePattern.Rain -> colDelay[x] * 0.45 + (y / r1) * 0.55
                WipePattern.Snake -> (y * cols + (if (y % 2 == 1) cols - 1 - x else x)).toDouble() / max(1, cols * rows - 1)
                WipePattern.Checker -> ((x + y) % 2) * 0.5 + r() * 0.45
                WipePattern.Diamond -> (abs(x - cx) / max(1.0, cx) + abs(y - cy) / max(1.0, cy)) / 2
                WipePattern.Spiral -> 0.0
            }
            out[y * cols + x] = min(1.0, max(0.0, v))
        }
        return out
    }

    /** The figures' tiles in the overview: their heading per page kind. */
    val TILE_HEADING: Map<String, String> = mapOf(
        "hours" to "cardHours", "cancelled" to "cardCancelled", "subject" to "cardSubject", "teacher" to "tileTeacher",
        "rate" to "cardRate", "missed" to "cardMissed", "pattern" to "tilePattern", "grades" to "cardAverage",
        "best" to "cardBest", "homework" to "cardHomework", "classreg" to "cardClassreg", "days" to "cardDays",
        "time" to "tileTime", "made" to "tileMade", "status" to "tileStatus",
    )
}
