package dev.plattnericus.pokyh.ui.clean

// The holidays through the year on 160 × 100 — the website's components/stylized/scenes/seasons.tsx:
// winter, spring, the beach in summer (a sun for a single day) and autumn.

private const val HAT = "M48 7.5Q48 5 50.5 5H69.5Q72 5 72 7.5L71.2 18.5H76Q78.5 18.5 78.5 21T76 23.5H44Q41.5 23.5 41.5 21T44 18.5H48.8Z"
private const val SCARF = "M47.5 44.5Q60 50.5 72.5 44.5Q75 43.5 75.8 46L76.3 48Q76.9 50.4 74.6 51.5Q73.5 52 72.3 52.5L74.3 63Q74.8 65.5 72.3 65.9L67.7 66.6Q65.2 67 64.8 64.5L63.2 54.7Q53.5 55.5 45.4 51.5Q43.1 50.4 43.7 48L44.2 46Q45 43.5 47.5 44.5Z"
private const val DRIFT = "M9 90C9 86 20 85 34 84C44 83.2 50 82.5 60 82.5C78 82.5 88 86 100 85.5C112 85 118 83 130 84C144 85 151 86.5 151 90C151 94.5 138 95 124 95H36C22 95 9 94.5 9 90Z"
/** x, how large, and how far on in its fall. */
private val FLAKES = listOf(
    Triple(14f, 1.9f, 0f), Triple(31f, 1.5f, 3.2f), Triple(89f, 1.9f, 1.7f), Triple(101f, 1.5f, 5.1f),
    Triple(149f, 1.7f, 2.5f), Triple(24f, 1.5f, 6.3f), Triple(94f, 1.4f, 6.9f),
)

/** A fir with snow on its twigs: four tiers, one outline around all of them; a tier is set off by a thin dark rim of the one above it. */
private fun Sketch.snowyFir() {
    solid("M119.2 70H124.8L125.6 84Q126 87 128 88.5H116Q118 87 118.4 84Z", WOOD) { fill("M118 70H126V78.6Q122 80 118 78.6Z", tone(0x6B442A)) }
    body(FIR_TIERS.joinToString("") { it.first }, GREEN.dark, 5.2f)
    for (i in FIR_TIERS.indices.reversed()) {
        val (twigs, snow) = FIR_TIERS[i]
        group(clip = twigs) {
            fill(twigs, GREEN.tone)
            group(y = 1.4f) { fill(snow, FOLD) }
            fill(snow, PAGE)
            if (i > 0) group(y = 0.4f) { body(FIR_TIERS[i - 1].first, GREEN.dark, 2.4f) }
        }
    }
}

/** A snowman with a hat and a scarf, a fir with snow on its branches, snow falling. */
internal val WINTER by lazy {
    drawing(160f, 100f) {
        pale(DRIFT)
        ground(60f, 87.4f, 38f)
        ground(122f, 88f, 20f)
        for ((x, r, late) in FLAKES) group(motion = Cl.snow.late(-late)) { fill(circle(x, 6f, r), FLAKE) }
        snowyFir()
        // Its arms: sticks with a twig.
        for ((tone, width) in listOf(WOOD.dark to 5.6f, WOOD.light to 1.8f)) {
            stroke("M44 61.5L25.5 50M31.7 53.9L30.5 45.5M76 61.5L94.5 50M88.3 53.9L89.5 45.5", tone, width)
        }
        val balls = circle(60f, 67f, 21f) + circle(60f, 34f, 14f)
        body(balls, PALE, 5.2f)
        group(clip = balls) {
            fill("M38 18H82V92H38Z", FOLD)
            fill(circle(57f, 64f, 21f), PAGE)
            fill(circle(58.5f, 32.5f, 14f), PAGE)
        }
        for ((x, y) in listOf(54.5f to 31.5f, 65.5f to 31.5f, 57f to 62f, 57f to 72f)) fill(circle(x, y, 2f), INK.dark)
        solid("M61 35L70.5 37.7Q71.7 38.2 70.5 38.7L60.8 39.8Q58.9 39.7 58.9 37.3T61 35Z", CARROT, line = 3f, edge = 1.1f)
        solid(SCARF, RED)
        solid(HAT, INK) { fill("M40 12.8H80V18.5H40Z", RED.tone) }
    }
}

private const val MEADOW = "M12 90C12 85 34 83 80 83S148 85 148 90C148 94.5 132 95 120 95H40C28 95 12 94.5 12 90Z"
private const val CUP = "M-11.5 -21.5Q-10.5 -23.5 -8.6 -22L-5.2 -18.8L-1.6 -24.2Q0 -26 1.6 -24.2L5.2 -18.8L8.6 -22Q10.5 -23.5 11.5 -21.5C15 -10 11 1 0 1S-15 -10 -11.5 -21.5Z"
/** A tulip's leaf: broad, wrapped round the foot of the stem, standing up, its tip leaning out. */
private const val LEAF = "M1 2C-8 1 -14 -7 -14.5 -18C-14.6 -23 -13.6 -26.5 -12.6 -27.5C-6.5 -22 -0.5 -12 1 2Z"

/** Where a tulip stands, the top of its stem, its foot on the meadow, the size of its leaves, its flower's colours. */
private class Tulip(val x: Float, val top: Float, val foot: Float, val size: Float, val flower: Tones)

/** From the back to the front. */
private val TULIPS = listOf(Tulip(71f, 38f, 85f, 1.12f, GOLD), Tulip(42f, 51f, 88f, 1f, RED), Tulip(100f, 55f, 88f, 0.95f, BLUE))

/** Three tulips on the meadow; stem and leaves of each are one green thing with one outline. */
private fun Sketch.tulips() {
    fun leaves(outline: Boolean) {
        for (t in TULIPS) for (side in listOf(-0.9f, 1f)) {
            group(t.x, t.foot - 1f, sx = t.size * side, sy = t.size * (if (side < 0) 0.82f else 1f)) {
                if (outline) body(LEAF, GREEN.dark, 5f) else fill(LEAF, if (side < 0) tone(0x48735D) else GREEN.tone)
            }
        }
    }
    val stems = TULIPS.joinToString("") { "M${it.x} ${it.top}V${it.foot}" }
    solid(MEADOW, GREEN)
    for (t in TULIPS) fill(oval(t.x, t.foot + 2f, 13f * t.size, 2.6f), GREEN.dark, alpha = 0.45f)
    leaves(outline = true)
    stroke(stems, GREEN.dark, 8.6f, round = false)
    stroke(stems, GREEN.tone, 3.6f, round = false)
    leaves(outline = false)
    for (t in TULIPS) group(t.x, t.foot - 1f, sx = t.size) { stroke("M-0.5 -1C-5 -9 -9 -17 -12 -24", GREEN.light, 1.5f) }
    for (t in TULIPS) {
        group(t.x, t.top) {
            // The petal in front.
            solid(CUP, t.flower, line = 5f) { fill("M0 -26C7 -18 7.5 -6 0 2C-7.5 -6 -7 -18 0 -26Z", t.flower.light, alpha = 0.75f) }
        }
    }
}

private const val WING = "M1 -1C2 -9 9 -15 14.5 -13.5C19 -12 17 -3 11 0C15.5 2 15 9 10.5 10.5C6 12 1.5 6 1 1Z"

/** Tulips on a meadow, a butterfly over them. */
internal val SPRING by lazy {
    drawing(160f, 100f) {
        tulips()
        group(motion = Cl.flight) {
            group(131f, 25f, turn = 14f) {
                for (side in listOf(1f, -1f)) group(sx = side, sy = 1f) { group(motion = Cl.wing) { solid(WING, ROSE, line = 4.6f, edge = 1.4f) } }
                rod("M0 -5.5V7", INK.tone, INK.dark, width = 1.6f, line = 2.4f)
                stroke("M0 -6C-1 -10 -3 -11.5 -5 -12M0 -6C1 -10 3 -11.5 5 -12", INK.dark, 1.5f)
            }
        }
    }
}

private const val CANOPY = "M-37 1C-37 -20 -20 -34 0 -34S37 -20 37 1Q29.6 -4.5 22.2 1Q14.8 -4.5 7.4 1Q0 -4.5 -7.4 1Q-14.8 -4.5 -22.2 1Q-29.6 -4.5 -37 1Z"

/** A sun around (0, 0), [r] its size, its rays turning slowly. */
private fun Sketch.sun(r: Float, long: Float) {
    group(motion = Cl.rays) {
        for (i in 0 until 8) group(turn = i * 45f) { rod("M0 ${-(r + long * 0.95f)}V${-(r + long * 1.55f)}", GOLD.tone, GOLD.dark, width = long * 0.36f, line = 4.6f) }
    }
    solid(circle(0f, 0f, r), GOLD)
}

/** The sun's smile and its sunglasses, for a sun of 26. */
private fun Sketch.sunglasses() {
    stroke("M-9.5 11.5Q0 19.5 9.5 11.5", tone(0x8A4B06), 3.4f)
    stroke("M-25.5 -5L-20 -5.5M25.5 -5L20 -5.5", INK.dark, 3f, round = false)
    solid("M-21 -8.5H-2.5Q0 -6.5 2.5 -8.5H21Q23 -8.5 22.6 -6C21.6 1.5 18 5 12.5 5C7 5 4 1.5 2.5 -2.5Q0 -4.5 -2.5 -2.5C-4 1.5 -7 5 -12.5 5C-18 5 -21.6 1.5 -22.6 -6Q-23 -8.5 -21 -8.5Z", INK, line = 3f, edge = 1.3f)
}

private const val SEA = "M6 85C6 80.5 12 79 20 79H140C148 79 154 80.5 154 85V87C154 92.5 147 96 138 96H22C13 96 6 92.5 6 87Z"
private const val ISLE = "M50 85C60 76.5 76 73 96 73C117 73 134 77 145 85C147.5 87 146.5 88.5 143.5 88.5H52C48.5 88.5 47.5 87 50 85Z"

/** The sun in sunglasses, a beach umbrella on a strip of sand in the sea. */
internal val HOLIDAY by lazy {
    drawing(160f, 100f) {
        group(26f, 26.5f) {
            sun(13f, 6.6f)
            group(sx = 0.51f) { sunglasses() }
        }
        // The shallows round the sand, rising and falling.
        solid(SEA, WATER) { group(motion = Cl.shore) { body(ISLE, tone(0xCFE6F3), 15f) } }
        // The sea's own line once more, over the hard edge of what moves in it.
        stroke(SEA, WATER.dark, 1.4f)
        solid(ISLE, SAND)
        group(motion = Cl.breeze) {
            group(93f, 46f, turn = 11f) {
                rod("M0 -36V35", WOOD.light, WOOD.dark, width = 2.8f, line = 4.4f)
                solid(CANOPY, RED, edge = 2f) {
                    fill("M0 -36C-13 -28 -21 -14 -22.2 3L-7.4 3C-7 -14 -4 -27 0 -36C4 -27 7 -14 7.4 3L22.2 3C21 -14 13 -28 0 -36Z", tone(0xFDF6EA))
                }
                solid(circle(0f, -37.5f, 2.2f), RED, line = 4f, edge = 0.9f)
            }
        }
    }
}

/** A day off in summer: the sun in sunglasses behind a passing cloud. */
internal val DAY_SUN by lazy {
    drawing(160f, 100f) {
        group(80f, 50f) {
            sun(26f, 11f)
            sunglasses()
        }
        group(motion = Cl.cloud) { pale(circle(30f, 76f, 9f) + circle(43f, 69f, 13f) + circle(58f, 74f, 10.5f) + box(21f, 74f, 47.5f, 11f, 5.5f), edge = 2.4f) }
    }
}

private val CROWN = circle(42f, 47f, 15f) + circle(74f, 47f, 15f) + circle(48f, 28f, 16f) + circle(69f, 29f, 15f) + circle(58f, 45f, 18f)
private val FALLING = listOf(Triple(31f, RED, 0f), Triple(92f, GOLD, 2.6f), Triple(103f, ORANGE, 5.2f), Triple(84f, RED, 6.7f))
private val BARK = tone(0xBD6420)

/** A tree in orange, a pumpkin beside it, leaves falling. */
internal val AUTUMN by lazy {
    drawing(160f, 100f) {
        solid(MEADOW, GREEN)
        solid("M53 56H63L64.5 80Q65.5 86 70 88H46Q50.5 86 51.5 80Z", WOOD)
        solid(CROWN, ORANGE, edge = 2.2f) {
            // The leaves below lie in the shade; a few marks for the others.
            fill("M20 54Q30 48 38 54T56 54T74 54T98 50V70H20Z", tone(0xCB6D28))
            stroke("M36 36q3 2.6 6 0M50 26q3 2.6 6 0M67 30q3 2.6 6 0M55 41q3 2.6 6 0M74 43q3 2.6 6 0M37 47q3 2.6 6 0", BARK, 2.4f)
        }
        for ((x, c, late) in FALLING) {
            val leaf = "M$x 22c3.6 2.2 4.6 6.4 0 10.4c-4.6 -4 -3.6 -8.2 0 -10.4Z"
            group(motion = Cl.leaf.late(-late)) {
                fill(leaf, c.tone)
                stroke(leaf, c.dark, 1.8f)
            }
        }
        rod("M117 66C116.5 62 118 59.5 121.5 58.5", GREEN.tone, GREEN.dark, width = 3.6f, line = 4.6f)
        solid("M117 67C121 64 128 64.5 132 68C138.5 73.5 137.5 84.5 131.5 88.5C128 90.5 123 90.5 117 89C111 90.5 106 90.5 102.5 88.5C96.5 84.5 95.5 73.5 102 68C106 64.5 113 64 117 67Z", ORANGE) {
            stroke("M110.5 66.5C105.5 72 105.5 84 110.5 89.5M123.5 66.5C128.5 72 128.5 84 123.5 89.5", BARK, 2f)
        }
        ground(117f, 91f, 36f)
    }
}
