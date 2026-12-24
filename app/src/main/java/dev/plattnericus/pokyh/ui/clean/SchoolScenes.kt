package dev.plattnericus.pokyh.ui.clean

import dev.plattnericus.pokyh.ui.pixel.Mascot

// What happens to lessons, on 160 × 100 — the website's components/stylized/scenes/school.tsx.

private const val PAGE_FORM = "M44 29A13 13 0 0 1 57 16H103A13 13 0 0 1 116 29V70L99 87H57A13 13 0 0 1 44 74Z"
private const val CROSS = "M89.48 47.64Q90.54 46.58 91.6 47.64L93.86 49.9Q94.92 50.96 93.86 52.02L84.81 61.08Q84.38 61.5 84.81 61.92L93.86 70.98Q94.92 72.04 93.86 73.1L91.6 75.36Q90.54 76.42 89.48 75.36L80.42 66.31Q80 65.88 79.58 66.31L70.52 75.36Q69.46 76.42 68.4 75.36L66.14 73.1Q65.08 72.04 66.14 70.98L75.19 61.92Q75.62 61.5 75.19 61.08L66.14 52.02Q65.08 50.96 66.14 49.9L68.4 47.64Q69.46 46.58 70.52 47.64L79.58 56.69Q80 57.12 80.42 56.69Z"

/** Cancelled: a calendar page, its corner folded, with a red cross on it. */
internal val CANCELLED by lazy {
    drawing(160f, 100f) {
        body(PAGE_FORM, BLUE.dark, 9f)
        group(clip = PAGE_FORM) {
            fill("M44 16H116V87H44Z", PAGE)
            fill("M44 16H116V37H44Z", BLUE.tone)
            fill("M44 16H116V31C116 25 111 20.5 104 20.5H56C49 20.5 44 25 44 31Z", BLUE.light)
            fill("M116 70H105A6 6 0 0 0 99 76V87H116Z", FOLD)
        }
        for (x in listOf(63f, 97f)) {
            fill(box(x - 5, 4.5f, 10f, 20f, 5f), BLUE.dark)
            fill(box(x - 1.9f, 7.6f, 3.8f, 13.8f, 1.9f), tone(0xC9C5FF))
        }
        group(motion = Cl.cross) { solid(CROSS, RED, line = 4f) }
    }
}

private const val TICKET = "M-42 -24H42A5 5 0 0 1 47 -19V-8.5A8.5 8.5 0 0 0 47 8.5V19A5 5 0 0 1 42 24H-42A5 5 0 0 1 -47 19V8.5A8.5 8.5 0 0 0 -47 -8.5V-19A5 5 0 0 1 -42 -24Z"
private const val STAR_FORM = "M0 -10L2.8 -3.8L9.5 -3.1L4.5 1.5L5.9 8.1L0 4.7L-5.9 8.1L-4.5 1.5L-9.5 -3.1L-2.8 -3.8Z"

/** An event: two tickets for it, fanned out. */
internal val EVENT by lazy {
    drawing(160f, 100f) {
        group(motion = Cl.fan) { group(80f, 45f, turn = 13f) { solid(TICKET, GOLD, line = 7.4f, edge = 2.4f) } }
        group(80f, 54f, turn = -8f) {
            solid(TICKET, BLUE, line = 7.4f, edge = 2.4f) {
                stroke("M22 -21V24", BLUE.dark, 3f, dash = floatArrayOf(4.5f, 5f))
                group(-9f, 0.5f, sx = 1.15f) { body(STAR_FORM, WHITE, 3f) }
            }
        }
    }
}

private fun at(x: Float, y: Float, r: Float) = Triple(x, y, r)
private val THERE = polygon(at(36f, 25f, 5f), at(91f, 25f, 1.5f), at(91f, 13.5f, 5f), at(126f, 32f, 6f), at(91f, 50.5f, 5f), at(91f, 39f, 1.5f), at(36f, 39f, 5f))
private val BACK = polygon(at(124f, 61f, 5f), at(69f, 61f, 1.5f), at(69f, 49.5f, 5f), at(34f, 68f, 6f), at(69f, 86.5f, 5f), at(69f, 75f, 1.5f), at(124f, 75f, 5f))

/** A substitution: two arrows trading places. */
internal val SWAP by lazy {
    drawing(160f, 100f) {
        group(motion = Cl.there) { solid(THERE, BLUE, line = 7.6f, edge = 2.4f) }
        group(motion = Cl.back) { solid(BACK, GOLD, line = 7.6f, edge = 2.4f) }
    }
}

private val SLEEPING = Mascot.Pose(Mascot.Eyes.Closed, 0 to 0, Mascot.Mouth.O, Mascot.Arms.Down)

/** Excused: the mascot tucked up in bed, asleep. */
internal val EXCUSED by lazy {
    drawing(160f, 100f) {
        ground(72f, 94f, 90f)
        for (x in listOf(35f, 100f)) solid(box(x, 80f, 9f, 14f, 3f), WOOD, line = 6f)
        solid("M30 86V25Q30 14 40 12Q72 4 104 12Q114 14 114 25V86Z", WOOD, line = 7f, edge = 2.6f)
        pale(box(40f, 25f, 64f, 42f, 15f), line = 6f, edge = 3.2f)
        group(motion = Cl.breath) {
            group(45.4f, 16f, sx = 0.104f) { restingTorso(SLEEPING, away = true) }
            solid("M28 70Q28 62 36 62H108Q116 62 116 70V82Q116 90 108 90H36Q28 90 28 82Z", RED, line = 6.6f, edge = 0f)
            pale(box(25f, 58f, 94f, 11f, 5.5f), line = 6.6f, edge = 2.2f)
            for ((left, x) in listOf(true to 52f, false to 92f)) group(x, 58.5f, sx = 0.078f) { paw(left) }
        }
        for ((at, late) in listOf(Triple(125f, 44f, 0.9f) to 0f, Triple(133f, 29f, 1.15f) to 1.7f, Triple(142f, 11f, 1.45f) to 3.4f)) {
            group(motion = Cl.z.late(late)) {
                group(at.first, at.second, sx = at.third) { rod("M-3.5 -4H3.5L-3.5 4H3.5", GOLD.tone, GOLD.dark, width = 2.2f, line = 2.8f) }
            }
        }
    }
}

/** A reminder: a bell ringing. */
internal val BELL by lazy {
    drawing(160f, 100f) {
        ground(80f, 92.5f, 46f)
        group(motion = Cl.bell) {
            group(motion = Cl.clapper) { solid(circle(80f, 79f, 7.5f), ORANGE, line = 7.6f, edge = 2f) }
            solid(circle(80f, 14.5f, 5.5f), GOLD, line = 7.6f, edge = 1.8f)
            solid("M80 19C64.5 19 57.5 30.5 56.3 44C55.2 57 52.5 62.5 47 67.5C43 71.5 45 77 50 77H110C115 77 117 71.5 113 67.5C107.5 62.5 104.8 57 103.7 44C102.5 30.5 95.5 19 80 19Z", GOLD, line = 7.6f, edge = 2.6f) {
                fill("M40 66H120V69.5H40Z", tone(0xECA21C))
                stroke("M66.5 42C67.5 35 70 31 74 28.5", tone(0xFFF3CF), 4f)
            }
        }
    }
}
