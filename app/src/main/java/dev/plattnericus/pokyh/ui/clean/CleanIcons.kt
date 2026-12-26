package dev.plattnericus.pokyh.ui.clean

import dev.plattnericus.pokyh.ui.pixel.PixelIconName

// The small icons on 48 × 48 — the website's components/stylized/icons.tsx: the same things as the
// pixel ones. They keep still; now and then a light passes over them.

/** The size of an icon's drawing. */
internal const val ICON = 48f

private fun icon(draw: Sketch.() -> Unit) = drawing(ICON, ICON, draw = draw)

/** The light that passes over an icon now and then. */
private fun Sketch.sweep() = group(motion = Cl.sweep) { fill("M-4 -2H5L-5 50H-14Z", WHITE, alpha = 0.45f) }

// The key lies along the x axis, its ring at the left; its group turns it.
private const val KEY_SHAPE = "M-10.5-10.5A10.5 10.5 0 0 1-1.1-4.7L-.4-3.3H19.3A1.7 1.7 0 0 1 21-1.6V7A1.2 1.2 0 0 1 19.8 8.2H17.4A1.2 1.2 0 0 1 16.2 7V3.3H11.2V9A1.2 1.2 0 0 1 10 10.2H7.6A1.2 1.2 0 0 1 6.4 9V3.3H-.4L-1.1 4.7A10.5 10.5 0 1 1-10.5-10.5Z"
private const val KEY = KEY_SHAPE + "M-10.8-5.2A5.2 5.2 0 1 0-10.8 5.2A5.2 5.2 0 1 0-10.8-5.2Z"

/** Gold, built like the mascot in the logo: a thick darker body, the lighter shape in front of it, one light edge along the top. */
private val KEY_ICON by lazy {
    icon {
        group(24.2f, 24f, turn = -45f, sx = 0.93f) {
            body(KEY, tone(0xD98308), 4.4f, evenOdd = true)
            group(clip = KEY, evenOdd = true) {
                fill("M-24 -12H24V12H-24Z", GOLD.light)
                group(-1.5f, 1.5f) { fill(KEY_SHAPE, GOLD.tone) }
                group(motion = Cl.sweep) { fill("M-6-14H1L-3 14H-10Z", WHITE, alpha = 0.5f) }
            }
        }
    }
}

/** An envelope seen from the back, closed with a red seal. */
private val ENVELOPE by lazy {
    icon {
        pale(box(5.5f, 11f, 37f, 26.5f, 5f), line = 4.8f, edge = 1.8f) {
            val flap = "M4 12L20.5 25.5Q24 28.3 27.5 25.5L44 12V8H4Z"
            fill(flap, PAGE)
            stroke(flap, PALE, 2.4f)
            sweep()
        }
        solid(circle(24f, 26f, 3.9f), RED, line = 3.6f, edge = 1.2f)
    }
}

private const val SHIELD = "M22.5 6.3Q24 5.2 25.5 6.3C29.5 9 34 10.3 38 10.5Q40 10.6 40 12.5V23C40 33 33.5 39.3 25.2 42.5Q24 43 22.8 42.5C14.5 39.3 8 33 8 23V12.5Q8 10.6 10 10.5C14 10.3 18.5 9 22.5 6.3Z"

/** Two-factor sign-in: on, with a tick. */
private val SHIELD_ON by lazy {
    icon { solid(SHIELD, GREEN, line = 4.8f, edge = 1.6f) { stroke("M16.5 24.5L22 30L32 18.5", WHITE, 4.4f); sweep() } }
}

/** Two-factor sign-in: off, with an exclamation mark. */
private val SHIELD_OFF by lazy {
    icon { solid(SHIELD, GOLD, line = 4.8f, edge = 1.6f) { stroke("M24 16.5V25.5M24 32.5V32.6", tone(0x7D4304), 4.6f); sweep() } }
}

/** Signing in with the device's lock. */
private val FINGERPRINT by lazy {
    icon {
        solid(circle(24f, 24f, 18f), BLUE, line = 4.8f, edge = 1.6f) {
            stroke("M13.8 28.5V24A10.2 10.2 0 0 1 34.2 24V28.5M18.9 33.5V24A5.1 5.1 0 0 1 29.1 24V33.5M24 24.5V36", WHITE, 2.5f)
            sweep()
        }
    }
}

/** A monitor, a phone in front of it. */
private val DEVICES by lazy {
    icon {
        solid("M14.5 30H24.5L25.5 36H28Q29.5 36 29.5 38T28 40H11Q9.5 40 9.5 38T11 36H13.5Z", STEEL, line = 4.2f, edge = 1f)
        solid(box(4f, 8f, 33f, 23.5f, 4f), STEEL, line = 4.8f, edge = 1.4f) {
            fill(box(7.5f, 11.5f, 26f, 16.5f, 1.5f), WATER.tone)
            fill("M10 11H18L11.5 28H7Z", WATER.light, alpha = 0.7f)
            sweep()
        }
        solid(box(28f, 18f, 15f, 25f, 4f), BLUE, line = 4.4f, edge = 1.3f) {
            fill(box(30.7f, 21.7f, 9.6f, 15f, 1.5f), WATER.light)
            stroke("M34 40H37", WHITE, 1.6f)
        }
    }
}

/** Only the app has it: the code the website shows to sign in with the phone, on its card. */
private val QR by lazy {
    icon {
        pale(box(6.5f, 6.5f, 35f, 35f, 6f), line = 4.8f, edge = 1.8f) {
            for ((x, y) in listOf(12f to 11.4f, 26.4f to 11.4f, 12f to 25.8f)) {
                fill(box(x, y, 9.6f, 9.6f, 2.4f), INK.tone)
                fill(box(x + 2.9f, y + 2.9f, 3.8f, 3.8f, 1.1f), PAGE)
            }
            for ((x, y) in listOf(26.4f to 25.8f, 31.6f to 31f)) fill(box(x, y, 4.4f, 4.4f, 1.2f), INK.tone)
            for ((x, y) in listOf(32.4f to 26.2f, 26.8f to 31.8f)) fill(box(x, y, 3.2f, 3.2f, 1f), INK.light)
            sweep()
        }
    }
}

/** The timetable: a week's page, a lesson of each colour on it. */
private val TIMETABLE by lazy {
    icon {
        pale(box(6f, 8f, 36f, 33f, 6.5f), line = 4.8f, edge = 1.8f) {
            fill("M0 0H48V17.5H0Z", BLUE.tone)
            listOf(12f to 21.5f, 21f to 21.5f, 30f to 21.5f, 12f to 30.5f, 21f to 30.5f, 30f to 30.5f)
                .zip(listOf(BLUE.light, GOLD.tone, GREEN.light, CORAL.tone, BLUE.light, GOLD.tone))
                .forEach { (at, ink) -> fill(box(at.first, at.second, 6.5f, 6f, 2f), ink) }
            sweep()
        }
    }
}

/** The grades: a sheet with three bars that rise. */
private val GRADES by lazy {
    icon {
        pale(box(7f, 6f, 34f, 36f, 6.5f), line = 4.8f, edge = 1.8f) {
            fill(box(13f, 26f, 5.6f, 10f, 2f), GOLD.tone)
            fill(box(21.2f, 20f, 5.6f, 16f, 2f), BLUE.light)
            fill(box(29.4f, 13f, 5.6f, 23f, 2f), GREEN.tone)
            sweep()
        }
    }
}

private const val BUN = "M1.2 5.3C1.2 2.3 3.8 0.9 7 0.9S12.8 2.3 12.8 5.3C12.8 5.9 12.5 6.2 12 6.2H2C1.5 6.2 1.2 5.9 1.2 5.3Z"
private const val SALAD = "M0.6 6.5C0.9 5.8 1.6 5.7 2.2 5.7H11.8C12.4 5.7 13.1 5.8 13.4 6.5C13.7 7.3 12.9 7.8 12.2 7.4C11.5 7 11.1 8 10.3 8S9.4 7.3 8.6 7.3 7.8 8 7 8 6.2 7.3 5.4 7.3 4.5 8 3.7 8 2.5 7 1.8 7.4C1.1 7.8 0.3 7.3 0.6 6.5Z"
private const val MEAT = "M2.2 8.3H11.8C12.6 8.3 13 8.7 13 9.35S12.6 10.4 11.8 10.4H2.2C1.4 10.4 1 10 1 9.35S1.4 8.3 2.2 8.3Z"
private const val BASE = "M1.5 10.1H12.5V10.9C12.5 12.1 11.6 12.9 10.5 12.9H3.5C2.4 12.9 1.5 12.1 1.5 10.9Z"

/** What the canteen has today: the hamburger of the mascot's own drawings. */
private val MEAL by lazy {
    icon {
        group(2.6f, 3f, sx = 3.05f) {
            body(BUN + SALAD + MEAT + BASE, ORANGE.dark, 1.5f)
            fill(BASE, ORANGE.tone)
            group(clip = BASE) { fill("M1.5 11.7H12.5V13H1.5Z", tone(0xD98430)) }
            fill(MEAT, WOOD.tone)
            fill("M1.7 7.4H12.3L11.9 8.5L10.5 8.7L9 10L7.4 8.7L4.4 8.7L3.5 9.4L2.6 8.6Z", GOLD.tone)
            fill(SALAD, tone(0x7FB765))
            fill("M0.6 6.5C0.9 5.8 1.6 5.7 2.2 5.7H11.8C12.4 5.7 13.1 5.8 13.4 6.5C9 6.1 5 6.1 0.6 6.5Z", tone(0x5B9450))
            group(clip = BUN) {
                fill(BUN, ORANGE.light)
                group(y = 0.6f) { fill(BUN, tone(0xE9963F)) }
                stroke("M4.1 3.4L4.5 3.1M6.9 2.5H7.3M9.7 3.2L10 3.5M5.6 4.4L6 4.3M8.4 4.2L8.8 4.4M2.9 4.9L3.1 4.6M11.1 4.8L11.3 5", tone(0xFFF0CF), 0.62f)
            }
            // Over all of it, in the icon's own units: as wide and as fast as on the others.
            group(clip = BUN + SALAD + MEAT + BASE) { group(sx = 1 / 3.05f) { sweep() } }
        }
    }
}

internal fun cleanIcon(name: PixelIconName): Drawing = when (name) {
    PixelIconName.Timetable -> TIMETABLE
    PixelIconName.Grades -> GRADES
    PixelIconName.Meal -> MEAL
    PixelIconName.Mail -> ENVELOPE
    PixelIconName.Key -> KEY_ICON
    PixelIconName.ShieldOn -> SHIELD_ON
    PixelIconName.ShieldOff -> SHIELD_OFF
    PixelIconName.Fingerprint -> FINGERPRINT
    PixelIconName.Devices -> DEVICES
    PixelIconName.Qr -> QR
}
