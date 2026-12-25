package dev.plattnericus.pokyh.ui.pixel

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

// The Christmas theme's sprites — the website's components/season/santa.ts and santaHat.ts: the hat on
// the logo, and Santa in his sleigh with two reindeer, flying to the right. In layers, so parts can
// move: the sleigh, each reindeer in the four frames of a gallop, and the reins that follow them.

private fun p(x: Int, y: Int) = Pt(x, y)
private fun at(x: Number, y: Number) = x.toDouble() to y.toDouble()

/** 17 × 12: the white trim along the bottom, the red cone flopping over to the right, the bobble at its tip. */
fun santaHatSprite(): Sprite {
    val cone = ArrayList<Pt>()
    fun row(y: Int, x0: Int, x1: Int) { for (x in x0..x1) cone += p(x, y) }
    row(1, 6, 10); row(2, 4, 12); row(3, 3, 13); row(4, 2, 14)
    row(5, 2, 9); row(5, 12, 14)
    row(6, 1, 9); row(6, 13, 14)
    row(7, 1, 9)
    return Sprite()
        .mass(cone, "rd", round = at(5, 2))
        .mass(rounded(0, 7, 11, 3, 1), "gh")
        .mass(disc(14.0, 8.0, 1.6), "gh", round = at(13, 7))
}

/** A present, 5 × 5, a gold ribbon round it. */
fun presentSprite(mat: String): Sprite {
    val s = Sprite().mass(rounded(0, 1, 5, 4, 0), mat)
    for (y in 1..4) s.set(2, y, "gd3")
    for (x in 0..4) s.set(x, 2, "gd3")
    return s.set(1, 0, "gd3").set(3, 0, "gd3").set(2, 1, "gd4")
}

/** Where the reindeer stand: the one by the sleigh, the leader ahead of it. */
private val DEER = listOf(p(44, 9), p(70, 7))

/** How high each gallop frame carries the body. */
private val BOB = intArrayOf(0, -1, 0, 1)

class SantaSprite(
    val sleigh: Sprite,
    /** For each reindeer, its four gallop frames. */
    val deer: List<List<Sprite>>,
    /** For each gallop frame, the reins. */
    val reins: List<Sprite>,
) {
    val x: Int
    val y: Int
    val w: Int
    val h: Int

    init {
        val all = (listOf(sleigh) + deer.flatten() + reins).mapNotNull { it.bounds() }
        x = all.minOf { it[0] }
        y = all.minOf { it[1] }
        w = all.maxOf { it[2] } - x + 1
        h = all.maxOf { it[3] } - y + 1
    }
}

/** A line of single pixels in one tone. */
private fun stroke(s: Sprite, from: Pt, to: Pt, tone: String) {
    val n = maxOf(abs(to.x - from.x), abs(to.y - from.y), 1)
    for (i in 0..n) s.set(jsRound(from.x + (to.x - from.x) * i / n.toDouble()), jsRound(from.y + (to.y - from.y) * i / n.toDouble()), tone)
}

/** A rope sagging a little between two points. */
private fun rope(s: Sprite, from: Pt, to: Pt, sag: Double, tone: String) {
    for (x in from.x..to.x) {
        val t = (x - from.x) / (to.x - from.x).coerceAtLeast(1).toDouble()
        s.set(x, jsRound(from.y + (to.y - from.y) * t + sag * sin(PI * t)), tone)
    }
}

private fun sleighSprite(): Sprite {
    val s = Sprite()
    // The sack behind Santa, two presents peeking out of it.
    s.mass(rounded(3, -2, 5, 5, 1), "gn", round = at(4, -1))
    for (y in -2..2) s.set(5, y, "gd3")
    for (x in 3..7) s.set(x, 0, "gd3")
    s.mass(rounded(8, -4, 4, 6, 1), "wt", round = at(9, -3))
    for (y in -4..1) s.set(10, y, "rd3")
    s.mass(ellipse(7.5, 7.0, 6.0, 6.5), "wd", round = at(5, 3), deep = true)
    stroke(s, p(4, 1), p(11, 1), "wd0")
    // Santa, sitting: a round red coat, the white fur down its front, a belt.
    s.mass(soft(11, 4, 15, 15, 5.0), "rd", round = at(14, 6), deep = true)
    s.mass(rect(22, 7, 3, 11), "gh", outline = false, round = at(22, 7))
    s.mass(rect(12, 14, 13, 2), "ik", outline = false)
    s.set(21, 14, "gd4").set(22, 14, "gd3").set(21, 15, "gd3").set(22, 15, "gd2")
    // The arm on the reins, reaching forward, a white cuff, a dark mitten.
    s.mass(limb(20.0, 9.0, 28.0, 10.0, 2.0), "rd", round = at(22, 8))
    s.mass(rect(28, 8, 2, 4), "gh", outline = false)
    s.mass(disc(31.0, 10.0, 1.8), "ik", round = at(30.5, 9.5))
    // His head: the face, a big white beard and moustache, a rosy nose.
    s.mass(disc(20.0, 0.5, 3.6), "sn", round = at(19, -1))
    s.mass(ellipse(20.5, 4.5, 4.6, 4.0), "gh", round = at(19, 3))
    s.mass(ellipse(22.5, 2.6, 2.4, 1.1), "gh", outline = false)
    s.set(23, 1, "pk2").set(24, 1, "pk3").set(24, 2, "pk2")
    s.set(21, -1, "ik2").set(21, -2, "ik3")
    s.set(20, -2, "gh3").set(21, -3, "gh3").set(22, -3, "gh3")
    // The hat: a red cone falling back, a white brim, the bobble.
    s.mass(limb(18.0, -4.0, 12.0, -6.0, 2.4), "rd", round = at(16, -6))
    s.mass(limb(12.0, -6.0, 9.0, -3.0, 1.4), "rd", round = at(11, -6))
    s.mass(disc(8.5, -2.0, 1.9), "gh", round = at(8, -3))
    s.mass(rounded(14, -4, 10, 3, 1), "gh", round = at(16, -4))
    // His other arm resting on his knee.
    s.mass(limb(14.0, 8.0, 15.0, 13.0, 2.0), "rd", round = at(13, 8))
    s.mass(disc(15.5, 14.5, 1.7), "ik", round = at(15, 14))
    // The sleigh: a high curled back, a deep body, the front curling up.
    s.mass(
        soft(0, 10, 9, 17, 3.0) + disc(3.0, 10.0, 3.4) + soft(4, 16, 30, 11, 4.0) + limb(31.0, 24.0, 36.0, 13.0, 2.6) + disc(35.5, 11.5, 2.8),
        "rd", round = at(10, 12), deep = true,
    )
    // The curls' inner turns.
    s.set(3, 10, "rd1").set(35, 11, "rd1")
    // A gold rim along the top and a band of gold down the side.
    stroke(s, p(9, 16), p(31, 16), "gd3")
    for (x in 6..31) s.set(x, 21, if (x % 6 == 0) "gd4" else "gd2")
    for (x in 6..31 step 6) s.set(x, 20, "gd3").set(x, 22, "gd1")
    // Runners on three struts, curling up at the front.
    for (x in listOf(8, 19, 30)) stroke(s, p(x, 27), p(x, 29), "st1")
    stroke(s, p(-1, 30), p(36, 30), "st2")
    stroke(s, p(0, 31), p(35, 31), "st1")
    for ((x, y) in listOf(p(37, 29), p(38, 28), p(39, 27), p(39, 26), p(38, 25))) s.set(x, y, "st2")
    return s.set(-2, 29, "st2")
}

// The four frames of a flying gallop, for a front and a back leg: from its root to the knee, to the
// hoof. The far legs run a frame behind the near ones.
private val FRONT = listOf(p(4, 3) to p(8, 4), p(3, 4) to p(1, 7), p(0, 5) to p(-2, 7), p(4, 2) to p(7, 1))
private val BACK = listOf(p(-3, 3) to p(-8, 5), p(-2, 4) to p(-5, 7), p(1, 4) to p(2, 7), p(-1, 4) to p(-4, 6))

private fun leg(s: Sprite, root: Pt, joints: Pair<Pt, Pt>, far: Boolean) {
    fun of(q: Pt) = p(root.x + q.x, root.y + q.y)
    val k = of(joints.first)
    val h = of(joints.second)
    fun part(a: Pt, b: Pt, r: Double) = limb(a.x.toDouble(), a.y.toDouble(), b.x.toDouble(), b.y.toDouble(), r)
    val all = part(root, k, 1.1) + part(k, h, 0.8)
    s.mass(all, "wd", outline = false, round = at(root.x - 1, root.y - 1))
    // The far legs are in shadow.
    if (far) s.fill(all, "wd1")
    s.set(h.x, h.y, "ik2")
}

/** A reindeer in gallop frame [f]. */
private fun deerSprite(ox: Int, oy0: Int, f: Int): Sprite {
    val s = Sprite()
    val oy = oy0 + BOB[f]
    // The far legs first, a frame behind.
    val g = (f + 3) % 4
    leg(s, p(ox + 13, oy + 12), FRONT[g], far = true)
    leg(s, p(ox + 4, oy + 12), BACK[g], far = true)
    // Body, chest and haunch; a lighter belly.
    s.mass(ellipse(ox + 9.0, oy + 9.5, 9.0, 4.2) + disc(ox + 16.0, oy + 8.5, 4.0) + disc(ox + 3.0, oy + 9.0, 3.8), "wd", round = at(ox + 7, oy + 6), deep = true)
    stroke(s, p(ox + 5, oy + 13), p(ox + 14, oy + 13), "sd2")
    // Neck and head, held high, the muzzle lighter, a dark nose.
    s.mass(limb(ox + 16.0, oy + 7.0, ox + 20.0, oy + 1.0, 2.4), "wd", round = at(ox + 17, oy + 2))
    s.mass(ellipse(ox + 22.0, oy + 0.0, 3.4, 2.4), "wd", round = at(ox + 21, oy - 1.5))
    s.mass(limb(ox + 23.5, oy + 1.0, ox + 26.5, oy + 1.8, 1.5), "sd", round = at(ox + 24, oy))
    s.mass(disc(ox + 27.4, oy + 1.6, 1.1), "ik", outline = false)
    s.set(ox + 22, oy - 1, "ik2")
    s.mass(limb(ox + 19.5, oy - 1.5, ox + 17.5, oy - 3.0, 0.9), "wd", outline = false)
    // Antlers sweeping back, two tines each.
    for ((a, b) in listOf(
        p(21, -2) to p(19, -6), p(19, -6) to p(16, -8), p(20, -4) to p(22, -7), p(18, -7) to p(19, -10),
        p(22, -2) to p(21, -5), p(21, -5) to p(19, -7), p(21, -4) to p(24, -6),
    )) stroke(s, p(ox + a.x, oy + a.y), p(ox + b.x, oy + b.y), "sd1")
    // A short white tail.
    s.mass(disc(ox - 0.5, oy + 6.5, 1.3), "gh", outline = false, round = at(ox - 1, oy + 6))
    // The harness: a red collar with gold bells, a band round the belly.
    stroke(s, p(ox + 15, oy + 5), p(ox + 17, oy + 12), "rd2")
    stroke(s, p(ox + 16, oy + 5), p(ox + 18, oy + 12), "rd3")
    for (y in listOf(7, 10)) s.set(ox + 18, oy + y, "gd4").set(ox + 19, oy + y, "gd2")
    stroke(s, p(ox + 8, oy + 5), p(ox + 8, oy + 13), "rd2")
    // The near legs on top.
    leg(s, p(ox + 15, oy + 12), FRONT[f], far = false)
    leg(s, p(ox + 5, oy + 12), BACK[f], far = false)
    return s
}

private fun reinSprite(f: Int): Sprite {
    val s = Sprite()
    val (a, b) = DEER
    val ya = a.y + BOB[f]
    val yb = b.y + BOB[(f + 2) % 4]
    // Mitten to the near reindeer's collar, collar to the leader's: gold, so they show on a dark page as on a light one.
    rope(s, p(32, 10), p(a.x + 16, ya + 8), 2.0, "gd2")
    rope(s, p(a.x + 18, ya + 7), p(b.x + 16, yb + 8), 1.5, "gd2")
    return s
}

val SANTA by lazy {
    // The leader gallops half a stride apart from the other.
    SantaSprite(sleighSprite(), DEER.mapIndexed { i, d -> List(4) { f -> deerSprite(d.x, d.y, (f + i * 2) % 4) } }, List(4, ::reinSprite))
}
