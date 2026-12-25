package dev.plattnericus.pokyh.ui.clean

import dev.plattnericus.pokyh.core.util.Ease

// What the clean mascot can wear — the website's components/stylized/wear.tsx: hats and sunglasses in
// the mascot's own units, in the same flat tones and with the same light top edge.

internal enum class Worn { PartyHat, GradCap, Crown, Headphones, Shades, SantaHat }

private const val EDGE_LINE = 1.3f
private const val EDGE = 0.55f

/** Sunglasses over both eyes, a band of light across each lens. */
internal val SUNGLASSES by lazy {
    sketch {
        val frame = tone(0x251C4D)
        stroke("M30 196L86 186M480 196L424 186", frame, 20f)
        for ((x, side) in listOf(163f to 1f, 347f to -1f)) {
            group(x, 246f, sx = side, sy = 1f) {
                fill("M-84-76H72C85-76 91-67 90-54C87 28 60 66 4 66C-52 66-86 32-95-52C-97-67-95-76-84-76Z", frame)
                fill("M-42-76H-10L-48 52C-62 44-73 28-81 6Z", WHITE, alpha = 0.16f)
                fill("M8-76H26L-16 64C-22 63-28 61-34 58Z", WHITE, alpha = 0.16f)
            }
        }
        stroke("M230 192C244 182 266 182 280 192", frame, 20f)
    }
}

/** A thing of 12 × 12 set on the head: its middle at x 256, [foot] of it on the line [y]. */
private fun Sketch.on(y: Float, foot: Float, size: Float, turn: Float = 0f, draw: Sketch.() -> Unit) =
    group(256f, y, turn, sx = size) { group(-6f, -foot, draw = draw) }

private val POMPON = Motion(1.7f, listOf(Key(0f, turn = -7f), Key(0.5f, turn = 7f), Key(1f, turn = -7f)), ox = 6f, oy = 2.6f)
private val TASSEL = Motion(2.2f, listOf(Key(0f, turn = -9f), Key(0.5f, turn = 9f), Key(1f, turn = -9f)), ease = Ease.EaseInOut, ox = 10.2f, oy = 6.2f)

private fun Sketch.partyHat() {
    solid("M5.3 2.2Q6 1 6.7 2.2L10.4 10.1Q10.8 11 9.9 11.2Q6 12.1 2.1 11.2Q1.2 11 1.6 10.1Z", CORAL, EDGE_LINE, EDGE) {
        fill("M2 7.2L10.5 4.7V7L.6 10ZM2.3 12.5L11.8 9.6V12.5Z", GOLD.tone)
        fill("M4 3.8L8 2.6V4.3L3 5.9Z", GOLD.tone)
    }
    group(motion = POMPON) { solid(circle(6f, 1.4f, 1.5f), LILAC, 1.1f, 0.45f) }
}

private fun Sketch.gradCap() {
    val night = tone(0x1C1838)
    solid("M3 6H9V9Q9 9.5 8.5 9.7Q6 10.7 3.5 9.7Q3 9.5 3 9Z", Tones(tone(0x3B3566), tone(0x3B3566), night), EDGE_LINE, EDGE) {
        fill("M0 5H12L6 8.6Z", night, alpha = 0.6f)
    }
    val board = polygon(Triple(6f, 2.2f, 0.7f), Triple(11.8f, 5f, 0.4f), Triple(6f, 7.8f, 0.7f), Triple(0.2f, 5f, 0.4f))
    solid(board, Tones(tone(0x4D4683), tone(0x7A72B8), night), EDGE_LINE, EDGE)
    stroke("M6 5L10.2 6.2", GOLD.dark, 1.1f)
    stroke("M6 5L10.2 6.2", GOLD.tone, 0.55f)
    group(motion = TASSEL) {
        stroke("M10.2 6.2V8.6", GOLD.dark, 1.1f, round = false)
        solid("M9.6 8.4H10.8L11.2 10.8H9.2Z", GOLD, 0.8f, 0.3f)
        stroke("M10.2 6.2V8.5", GOLD.tone, 0.55f)
    }
    fill(circle(6f, 4.9f, 0.7f), GOLD.tone)
}

private fun Sketch.crown() {
    solid("M.9 4.1Q.7 3 1.7 3.5L3.9 5.5L5.5 2.3Q6 1.5 6.5 2.3L8.1 5.5L10.3 3.5Q11.3 3 11.1 4.1L10.3 9.9Q10.2 10.7 9.4 10.7H2.6Q1.8 10.7 1.7 9.9Z", GOLD, EDGE_LINE, EDGE) {
        fill("M0 8.2H12V11H0Z", tone(0xEDA524))
    }
    for ((x, y, c) in listOf(Triple(1.3f, 3.3f, CORAL), Triple(6f, 1.7f, LILAC), Triple(10.7f, 3.3f, CORAL))) solid(circle(x, y, 0.75f), c, 0.8f, 0.25f)
    fill(circle(6f, 9.4f, 0.85f), RED.tone)
    for (x in listOf(3.5f, 8.5f)) fill(circle(x, 9.4f, 0.6f), WATER.tone)
}

private val PARTY_HAT by lazy { sketch { on(112f, 11.4f, 19f, 7f) { partyHat() } } }
private val GRAD_CAP by lazy { sketch { on(104f, 10f, 26f, -4f) { gradCap() } } }
private val CROWN_HAT by lazy { sketch { on(108f, 10.7f, 18.5f) { crown() } } }

/** Tilted onto the logo's top right corner: the trim's middle at 78 % and 7 % of it (the website's SeasonalLogo). */
internal val SANTA_HAT by lazy { sketch { group(HAT_X, HAT_Y, 18f, sx = 21.08f) { group(-5.5f, -8.5f) { santaHat() } } } }
internal const val HAT_X = 399f
internal const val HAT_Y = 36f

/** The band goes behind the head, the cups lie on its sides. */
private val HEADBAND by lazy {
    sketch {
        val band = "M22 262C14 96 118 18 255 18S496 96 488 262"
        stroke(band, tone(0x1D1A27), 50f, round = false)
        stroke(band, tone(0x57536A), 26f, round = false)
    }
}
private val EAR_CUPS by lazy {
    sketch {
        for (side in listOf(-1f, 1f)) {
            group(255f + side * 236f, 258f, sx = side, sy = 1f) {
                val arm = "M-34-50H-50V50H-34Z"
                body(arm, tone(0x1D1A27), 24f)
                fill(arm, tone(0x3B3846))
                solid("M-14-70H6A20 20 0 0 1 26-50V50A20 20 0 0 1 6 70H-14A20 20 0 0 1-34 50V-50A20 20 0 0 1-14-70Z", CORAL, line = 26f, edge = 11f)
            }
        }
    }
}

/** What of it is behind the head. */
internal fun Sketch.behindHead(item: Worn?) {
    if (item == Worn.Headphones) group(1f, -68f) { add(HEADBAND) }
}

/** Hats sit on the outer edge, which is higher and wider than the body. */
internal fun Sketch.hat(item: Worn?) {
    val hat = when (item) {
        Worn.PartyHat -> PARTY_HAT
        Worn.GradCap -> GRAD_CAP
        Worn.Crown -> CROWN_HAT
        Worn.Headphones -> {
            group(-20.4f, sx = 1.08f, sy = 1f) { add(EAR_CUPS) }
            return
        }
        Worn.SantaHat -> {
            add(SANTA_HAT)
            return
        }
        Worn.Shades, null -> return
    }
    group(1f, -78f) { add(hat) }
}

/** How far a hat pushes the signs above the head up (in the scene's units). */
internal fun hatTop(item: Worn?): Float = when (item) {
    Worn.Crown -> -7f
    Worn.PartyHat, Worn.GradCap -> -11f
    Worn.Headphones, Worn.SantaHat -> -4f
    Worn.Shades, null -> 0f
}
