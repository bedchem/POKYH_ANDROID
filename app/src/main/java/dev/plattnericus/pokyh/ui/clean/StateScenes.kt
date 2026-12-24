package dev.plattnericus.pokyh.ui.clean

// Nothing to show, or something wrong, on 160 × 100 — the website's components/stylized/scenes/states.tsx.

private const val SPARK = "M0 -8Q1.3 -1.3 8 0Q1.3 1.3 0 8Q-1.3 1.3 -8 0Q-1.3 -1.3 0 -8Z"

private fun scene(draw: Sketch.() -> Unit) = drawing(160f, 100f, draw = draw)

/** A plug that keeps reaching for its socket. */
internal val UNPLUGGED by lazy {
    scene {
        pale(box(114f, 23f, 30f, 54f, 9f), line = 7.6f) {
            fill("M108 34H122.5a4.5 4.5 0 0 1 0 9H108ZM108 57H122.5a4.5 4.5 0 0 1 0 9H108Z", INK.tone)
        }
        group(motion = Cl.plug) {
            rod("M32 50H24Q14 50 14 60V74Q14 84 4 84H-24", INK.tone, INK.dark, width = 5f, line = 5.6f)
            for (y in listOf(34f, 57f)) solid(box(78f, y, 21f, 9f, 3f), STEEL, line = 6.4f)
            solid(box(28f, 42f, 16f, 16f, 4f), INK, line = 7f)
            solid("M76 25Q80 25 80 29V71Q80 75 76 75H63C48 75 39 64 39 50S48 25 63 25Z", BLUE, line = 7.6f, edge = 2.6f) {
                fill("M68 22H72.5V78H68Z", BLUE.dark, alpha = 0.55f)
            }
        }
        for ((x, y) in listOf(107f to 17f, 106f to 84f)) {
            group(motion = Cl.spark) { group(x, y) { solid(SPARK, GOLD, line = 3.6f, edge = 1f) } }
        }
    }
}

private const val SHEET = "M27 21A9 9 0 0 1 36 12H112L128 28V79A9 9 0 0 1 119 88H36A9 9 0 0 1 27 79Z"

private fun Sketch.writing() {
    fill("M112 8V22A6 6 0 0 0 118 28H132V8Z", FOLD)
    fill(box(39f, 24f, 40f, 8f, 4f), BLUE.light)
    stroke("M42 43H59M67 43H89M97 43H113M42 55H72M80 55H99M42 67H54M62 67H84M92 67H113M42 78H60M68 78H80", LINE, 4f)
}

/**
 * A magnifier going over a page, finding nothing; what lies under the glass is drawn once more in
 * it, larger, and stays true to the page while the glass moves ([Cl.under] against [Cl.lens]).
 */
internal val SEARCH by lazy {
    scene {
        pale(SHEET, line = 7.6f) { writing() }
        group(motion = Cl.lens) {
            rod("M84 67L99 82", WOOD.tone, WOOD.dark, width = 7.5f, line = 6.4f)
            stroke("M85 66L99 80", WOOD.light, 2f)
            fill(circle(68f, 51f, 23.2f), BLUE.dark)
            fill(circle(68f, 51f, 20.6f), BLUE.tone)
            stroke("M49 45.5A19.6 19.6 0 0 1 80.5 36.2", BLUE.light, 1.8f)
            fill(circle(68f, 51f, 18.2f), BLUE.dark)
            group(clip = circle(68f, 51f, 17.2f)) {
                fill("M48 31H88V71H48Z", tone(0xDCEBF5))
                group(motion = Cl.under) {
                    group(-40.8f, -30.6f, sx = 1.6f) {
                        body(SHEET, PALE, 7.6f)
                        fill(SHEET, PAGE)
                        writing()
                    }
                }
                // The glass itself: a little blue, lit at the top left.
                fill(circle(68f, 51f, 17.2f), tone(0x8FC6EE), alpha = 0.16f)
                fill("M53 45.5A16 16 0 0 1 63 35.7L65.5 40.5A11 11 0 0 0 58 48Z", WHITE, alpha = 0.85f)
            }
            // The ring's inner line once more, over the hard edge of what moves behind the glass.
            stroke(circle(68f, 51f, 17.5f), BLUE.dark, 1.4f)
        }
    }
}

/** A padlock whose shackle won't stay shut. */
internal val LOCK by lazy {
    scene {
        ground(80f, 94f, 66f)
        group(motion = Cl.shackle) {
            rod("M63 54V34A17 17 0 0 1 97 34V54", STEEL.tone, STEEL.dark, width = 7f, line = 7.6f)
            stroke("M61.8 52V34A18.2 18.2 0 0 1 89.5 18.8", STEEL.light, 2.2f)
        }
        solid(box(48f, 43f, 64f, 46f, 12f), BLUE, line = 7.6f, edge = 2.8f) {
            fill("M80 57A6 6 0 0 1 83.2 68.2L84.5 76Q84.7 78 82.7 78H77.3Q75.3 78 75.5 76L76.8 68.2A6 6 0 0 1 80 57Z", tone(0x241A75))
        }
    }
}

private const val TRUNK = "M97 32A11 11 0 0 1 119 32V84Q119 88.5 115 88.5H101Q97 88.5 97 84Z" +
    "M103 56V68H91Q77 68 77 54V45a6 6 0 0 1 12 0V53Q89 56 92 56ZM113 46H124Q127 46 127 43V36a6 6 0 0 1 12 0V44Q139 58 125 58H113Z"

/** Where the tumbleweed comes down, and when in its nine seconds. */
private val LANDINGS = listOf(49f to 2.7f, 101f to 4.5f, 142f to 5.94f)
private val GUSTS = listOf(
    "M-6 34H52C66 34 69 20 59 18.5C52 17.5 50 25.5 56 27" to 0.3f,
    "M4 47H78" to 0.9f,
    "M40 16H88C99 16 101 5.5 93.5 4.5C88 4 87 10 91 11" to 2.5f,
    "M96 60H152" to 4.2f,
)

/** The wind blows a tumbleweed past a cactus; it bounces, turns as far as it rolls, and dust flies where it lands. */
internal val EMPTY by lazy {
    scene {
        solid("M10 90C10 86.5 26 86 48 84.5S88 82 108 82S150 85.5 150 90C150 94.5 138 95 126 95H34C22 95 10 94.5 10 90Z", SAND)
        fill(oval(110f, 90f, 18f, 2.8f), SAND.dark, alpha = 0.5f)
        solid(TRUNK, GREEN) {
            stroke("M108 30V84", GREEN.dark, 2.4f, alpha = 0.35f)
            stroke("M102 34V38M114 44V48M102 52V56M114 68V72M102 72V76M82.5 50V54M133 41V45", tone(0xF6F1DF), 2f)
        }
        solid(circle(102.5f, 18f, 4.2f) + circle(113.5f, 18f, 4.2f) + circle(108f, 13f, 4.4f), ROSE, line = 4.2f, edge = 1.3f) {
            fill(circle(108f, 17.5f, 2.4f), GOLD.tone)
        }
        // The wind: gusts that curl up at their end.
        for ((d, late) in GUSTS) gust(d, PALE, 2.6f, Cl.gust.late(late))
        group(motion = Cl.roll) { group(motion = Cl.shade) { fill(oval(0f, 91f, 13f, 1.9f), SHADOW) } }
        for ((x, late) in LANDINGS) {
            group(x, 90f) {
                for (side in listOf(-1f, 1f)) {
                    group(sx = side, sy = 1f) {
                        group(motion = Cl.dust.late(late)) {
                            for (puff in listOf(circle(9f, -1.5f, 3.6f), circle(14.5f, -0.5f, 2.5f))) {
                                fill(puff, SAND.tone)
                                stroke(puff, SAND.dark, 1.4f)
                            }
                        }
                    }
                }
            }
        }
        group(motion = Cl.roll) {
            group(motion = Cl.hop) {
                group(0f, 73f, sx = 0.86f) {
                    group(motion = Cl.turn) {
                        stroke(TWIGS_BACK + TWIGS, tone(0x5B3A20), 4.8f)
                        stroke(TWIGS_BACK, tone(0x93673F), 2f)
                        stroke(TWIGS, tone(0xCDA06C), 2f)
                    }
                }
            }
        }
    }
}

/** A speech bubble typing, an answer popping up. */
internal val CHAT by lazy {
    scene {
        pale("M42 12H104A20 20 0 0 1 124 32V44A20 20 0 0 1 104 64H60L45.5 77.5Q41.5 81 41 75.5L40 64A20 20 0 0 1 22 44V32A20 20 0 0 1 42 12Z", line = 7.6f, edge = 3.2f)
        listOf(52f, 73f, 94f).forEachIndexed { i, x ->
            group(motion = Cl.dot.late(i * 0.25f)) { fill(circle(x, 37.5f, 6f), BLUE.tone) }
        }
        group(motion = Cl.cross) {
            solid("M94 56H132A12 12 0 0 1 144 68V74A12 12 0 0 1 134.5 85.7L135.5 93Q135.6 96 133 94.5L120 86H94A12 12 0 0 1 82 74V68A12 12 0 0 1 94 56Z", BLUE, line = 7f, edge = 2.4f) {
                stroke("M94 67.5H130M94 75.5H117", WHITE, 3.6f)
            }
        }
    }
}

/** A mailbox, its flag going up and down. */
internal val MAIL by lazy {
    scene {
        solid("M38 90C38 85.5 52 84 80 84S122 85.5 122 90C122 94.5 112 95 104 95H56C48 95 38 94.5 38 90Z", GREEN, line = 6f)
        solid("M73 60H87V88H73Z", WOOD, line = 7f, edge = 0f)
        solid("M38 63V38A19 19 0 0 1 57 19H105A19 19 0 0 1 124 38V63Q124 66 121 66H41Q38 66 38 63Z", BLUE, line = 7.6f, edge = 2.8f) {
            // The door in front, with its slot.
            fill("M30 70V38A19 19 0 0 1 57 19A19 19 0 0 1 76 38V70Z", tone(0x7D74FD))
            stroke("M76 70V38A19 19 0 0 0 57 19", BLUE.dark, 3.4f, round = false)
            fill(box(46f, 41f, 22f, 6.5f, 3.25f), BLUE.dark)
        }
        group(motion = Cl.signal) {
            solid("M97 47V13.5Q97 11 99.5 11H115Q117.5 11 117.5 13.5V22.5Q117.5 25 115 25H104V47Q104 50 100.5 50T97 47Z", RED, line = 6f, edge = 2f)
        }
    }
}

/** A mug, steaming. */
internal val COFFEE by lazy {
    scene {
        pale("M38 88Q38 85 41 85H119Q122 85 122 88C119 93 112 94.5 104 94.5H56C48 94.5 41 93 38 88Z", line = 6.4f, edge = 2f)
        rod("M104 47H109A13 13 0 0 1 109 73H101", BLUE.tone, BLUE.dark, width = 6f, line = 7.6f)
        solid("M48 39H108V62Q108 85 86 85H70Q48 85 48 62Z", BLUE, line = 7.6f, edge = 0f) {
            fill("M78 77.5L67.8 67.2C61.5 60.5 70 51.8 76.3 57.3L78 59L79.7 57.3C86 51.8 94.5 60.5 88.2 67.2Z", WHITE)
        }
        val rim = oval(78f, 39.5f, 30f, 6.8f)
        fill(rim, BLUE.light)
        stroke(rim, BLUE.dark, 3.8f)
        fill(oval(78f, 40.5f, 24.5f, 4.2f), tone(0x7A4A2C))
        // Three soft wisps, the middle one the tallest.
        listOf(Triple(63f, 29f, 0.85f), Triple(78f, 26f, 1.15f), Triple(93f, 29f, 0.85f)).forEachIndexed { i, (x, y, size) ->
            group(x, y, sx = size) {
                group(motion = Cl.steam.late(-i * 1.3f)) { fill("M0 4C-6 -1 -4 -6 0 -9C3 -11.5 3 -15 0 -19C7 -15 8 -9 4 -5C1.5 -2 0 0 0 4Z", STEAM) }
            }
        }
    }
}
