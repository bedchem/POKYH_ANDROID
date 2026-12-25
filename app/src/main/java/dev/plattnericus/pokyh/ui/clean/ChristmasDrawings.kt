package dev.plattnericus.pokyh.ui.clean

// The Christmas theme in the clean art style — the website's components/stylized/season.tsx: the hat on
// the logo, Santa's sleigh with its two reindeer and the presents that drop out of the sack. In the
// units of their pixel originals (ui/pixel/Santa.kt), so both sit in the same places.

/** Santa's red: deeper than the red of the other drawings. */
private val SUIT = Tones(tone(0xCF1F2E), tone(0xE9524F), tone(0x6D0F1E))
private val SACK = Tones(tone(0xA9794C), tone(0xCFA276), tone(0x5B3A20))
private val LEAF = Tones(tone(0x4F9468), tone(0x8CC39C), tone(0x22503A))
private val INDIGO = Tones(tone(0x8F88F8), tone(0xC0BBFF), tone(0x3F36A8))
private val DEER = Tones(tone(0xA9764A), tone(0xCF9F72), tone(0x573420))
private val FAR = tone(0x875A37)
private val DOT = tone(0x2B2033)

/** A strip of fur: a bar whose edge runs in soft little bumps. */
private fun fur(x: Float, y: Float, w: Float, h: Float, bumps: Int): String {
    val step = w / bumps
    val side = h * 0.62f
    fun row(dir: Int) = "a${step * 0.7f} ${step * 0.62f} 0 0 1 ${step * dir} 0".repeat(bumps)
    return "M$x $y${row(1)}a$side ${side * 0.86f} 0 0 1 0 $h${row(-1)}a$side ${side * 0.86f} 0 0 1 0 ${-h}Z"
}

/** The hat, 17 × 12: its trim along the bottom, the tip fallen over to the right with the bobble on it. */
internal fun Sketch.santaHat() {
    solid("M1.3 8C1.1 3.9 4 0.4 8.5 0.4C13 0.4 15.8 3.6 15.7 8H12.8C12.9 7 12.5 6.3 11.6 6.2C11 6.5 10.8 7.2 10.9 8Z", SUIT, 1.3f, 0.7f) {
        fill("M11.6 6.2C11.2 4.5 9.9 3.3 8.3 2.9C11 2.7 13 4.5 12.8 8Z", tone(0xA51525))
    }
    pale(circle(14.3f, 8.4f, 1.95f), 1.3f, 0.8f)
    pale(fur(1.1f, 7.3f, 9.6f, 2.7f, 4), 1.3f, 0.8f)
}

/** The hat by itself, for a note or a logo. */
internal val HAT_ALONE by lazy { drawing(17f, 12f) { santaHat() } }

/** A present, its lower left corner at (x, y): a box with its lid, a gold ribbon both ways and a bow. */
private fun Sketch.present(x: Float, y: Float, w: Float, h: Float, paper: Tones) {
    val mx = x + w / 2
    val top = y - h
    val lid = h * 0.3f
    val k = w / 5
    solid(box(x + w * 0.05f, top + lid * 0.6f, w * 0.9f, h - lid * 0.6f, 0.5f), paper, 1f, 0f) {
        fill("M$x ${top}H${x + w}V${top + lid + 0.75f}H${x}Z", paper.dark, alpha = 0.35f)
        fill("M$x ${top + lid + (h - lid) * 0.44f}h${w}v${1.05f * k}h${-w}Z", GOLD.tone)
        fill("M${mx - 0.55f * k} ${top}h${1.1f * k}v${h}h${-1.1f * k}Z", GOLD.tone)
    }
    solid(box(x - w * 0.02f, top, w * 1.04f, lid, 0.45f), paper, 1f, 0.42f) {
        fill("M${mx - 0.55f * k} ${top}h${1.1f * k}v${lid}h${-1.1f * k}Z", GOLD.tone)
        fill("M${mx - 0.55f * k} ${top}h${1.1f * k}v.42h${-1.1f * k}Z", GOLD.light)
    }
    // One loop of the bow and the end of the ribbon under it, to the right of the knot; the left ones are their mirror image.
    val half: Sketch.() -> Unit = {
        solid("M.5 -.1Q1 .1 1.9 1L1.2 1.1L1.2 1.7Q.5 .9 0 .3Z", GOLD, 0.55f, 0.15f)
        solid("M.1 -.3C.5 -1.3 1.5 -2.1 2.2 -1.8C2.9 -1.4 2.5 -.2 1.5 0C.9 .1 .4 0 .1 -.3Z", GOLD, 0.7f, 0.28f) {
            fill("M.7 -.45C1.1 -1 1.6 -1.3 1.9 -1.15C2.15 -.95 1.9 -.5 1.4 -.4Q1 -.35 .7 -.45Z", GOLD.dark)
        }
    }
    group(mx, top - 0.15f, sx = k) {
        group(sx = -1f, sy = 1f, draw = half)
        half()
        solid(box(-0.5f, -0.75f, 1f, 0.95f, 0.35f), GOLD, 0.7f, 0.25f)
    }
}

/** The presents that fall, in the 5 × 5 of their pixel originals. */
internal val FALLING_PRESENTS by lazy {
    listOf(SUIT, LEAF, INDIGO).map { paper -> drawing(7f, 7f, -1f, -1f) { present(0.2f, 5f, 4.6f, 3.7f, paper) } }
}

private const val HULL = "M3.2 8.6C0.3 8.6-1.6 11-0.8 13.8C0.5 18 1.6 21.6 4.2 24.8C5.6 26.5 7.4 27.2 9.8 27.2H26.5C33 27.2 37.6 22.2 39 15.4C39.7 12 38.1 9.8 35.8 9.8C33.5 9.8 32.3 11.6 33 13.6C31.8 16.3 29.4 17.2 26 17.2H14.4C10.6 17.2 9 14.4 8.3 11.6C7.8 9.7 5.6 8.6 3.2 8.6Z"

private fun Sketch.rein(d: String) {
    stroke(d, tone(0x8A5305), 1.7f)
    stroke(d, tone(0xE3A52C), 0.8f)
}

private fun Sketch.sleigh() {
    present(1.2f, 3.5f, 5.2f, 5f, LEAF)
    present(7.4f, 2f, 4.6f, 5.4f, INDIGO)
    solid("M0.8 15C-2.2 7.6 1.2 0.8 7 0.8C13 0.8 16.2 7.6 14 15Z", SACK, 1.8f, 0.7f) {
        stroke("M2.8 5.2C5.4 6.4 9 6.4 11.8 5", SACK.dark, 0.9f)
    }
    solid("M10.4 21C9.6 11 12.6 5 19.4 5C26.2 5 28.8 11 28.2 21Z", SUIT, 1.8f, 0.7f)
    // The hat's cone streams back, the head and the beard in front of it.
    solid("M25.4-3.8C24.8-8.2 20-10.2 15.6-8.6C12.4-7.5 9.8-5.8 8.3-2.8L10.7-1.7C12-3.5 13.6-4 15.6-3.6Z", SUIT, 1.8f, 0.7f)
    pale(circle(8.7f, -1.5f, 1.9f), 1.6f, 0.8f)
    solid(circle(20.7f, 0f, 4.7f), SKIN, 1.8f, 0.7f) { fill(circle(22.7f, -0.9f, 0.85f), DOT) }
    pale("M15.6-1.2C14.9 3.8 17.6 9.4 22.6 9.4C27.2 9.4 28.7 5.4 27.3 2C26.3 2.8 25 2.7 24 1.9C22.4 3 19.6 2.6 18.6-1Z", 1.6f, 1f)
    pale("M19.9 2.4C21.3 1.1 24.4 1.2 26.9 2.6C26 4.7 22.2 5.2 19.9 2.4Z", 1.1f, 0.5f)
    fill(circle(25.2f, 0.9f, 1.35f), tone(0xEF9A8E))
    stroke(circle(25.2f, 0.9f, 1.35f), tone(0x96593C), 0.7f)
    pale(fur(15.5f, -5f, 9.8f, 2.4f, 4), 1.6f, 0.7f)
    // The sleigh with its gold rim, on its runner.
    rod("M-2.6 28.6C-1.4 30.9 0.8 31.4 4 31.4H33C39.2 31.4 43 29.2 42.7 25.9C42.5 24 40.7 23.7 39.8 25M10.5 27V31M27 27V31", GOLD.tone, GOLD.dark, 1.3f, 1.5f)
    solid(HULL, SUIT, 1.8f, 0.7f) {
        stroke(HULL, GOLD.tone, 3f)
        stroke("M11.8 22.2C15.5 24.6 20 19.6 23.6 21.6C26 23 28.4 22.4 30.4 20.6", GOLD.tone, 1.2f)
    }
    rein("M31.5 12.6C34 14.6 37.5 15.6 41 16")
    solid("M15.8 8.6C17.6 7 20 7.3 21.5 9L28 10.3C29.4 10.7 29.6 13.9 28 14H20C16.5 14 14 11.6 15.8 8.6Z", SUIT, 1.8f, 0.7f)
    solid(circle(31.5f, 12.1f, 2.1f), INK, 1.6f, 0.6f)
    pale(box(27.3f, 9.7f, 2.7f, 4.8f, 1.2f), 1.5f, 0.7f)
}

private const val REINDEER = "M0.3 8.4C0.6 5.6 3.6 4.9 7 5.3C10 5.7 12.8 5.5 14.8 4C16.6 2.6 16.8 0.3 17.6-1.5C18.5-3.5 20.4-4.5 22.7-4C24.3-3.7 25.2-2.5 26.5-1.7C28.2-0.7 29.5-0.4 29.3 1.2C29.1 2.9 27.2 3.4 25.4 3.2C23.7 3 22.7 3.4 22 4.8C21 6.9 21.5 9.3 19.9 11.6C18.3 13.9 15.6 14.1 12.8 13.6C9.5 13 7.9 13 5.3 13.7C1.9 14.5-0.1 12.3 0.3 8.4Z"

// The gallop (app/stylized.css, .sg-*): the body rides, each leg turns at its joint and again at its shin.
private val RIDE = Motion(0.72f, listOf(Key(0f, y = -0.7f), Key(1f, y = 0.7f)), alternate = true)
private val SLEIGH_RIDE = Motion(1.44f, listOf(Key(0f, y = -0.7f), Key(1f, y = 0.7f)), alternate = true)
private fun swing(from: Float, to: Float) = Motion(0.72f, listOf(Key(0f, turn = from), Key(1f, turn = to)), alternate = true)
private val FORE_LEG = swing(-62f, 26f)
private val HIND_LEG = swing(58f, -24f)
private val SHIN_FRONT = swing(14f, 62f)
private val SHIN_BACK = swing(6f, 30f)

private class Leg(val x: Float, val y: Float, val front: Boolean, val far: Boolean)

private val LEGS = listOf(Leg(14.2f, 11.3f, front = true, far = true), Leg(3.2f, 11.3f, front = false, far = true), Leg(17f, 11f, front = true, far = false), Leg(4.8f, 11f, front = false, far = false))

/** A leg in two parts; [ink] draws its outline. */
private fun Sketch.leg(l: Leg, late: Float, ink: Boolean) {
    val wide = if (ink) 1.9f else 0f
    val hide = if (ink) DEER.dark else if (l.far) FAR else DEER.tone
    group(l.x, l.y) {
        group(motion = (if (l.front) FORE_LEG else HIND_LEG).late(late)) {
            stroke("M0-1V4.3", hide, 2.3f + wide)
            group(y = 4.3f) {
                group(motion = (if (l.front) SHIN_FRONT else SHIN_BACK).late(late)) {
                    stroke("M0 0V4", hide, 1.5f + wide)
                    stroke("M0 4.2V4.7", DEER.dark, 1.7f + wide)
                }
            }
        }
    }
}

/** A reindeer at (x, y), galloping to the right; the leader's nose is red. */
private fun Sketch.reindeer(x: Float, y: Float, leader: Boolean) = group(x, y) {
    val begun = if (leader) -0.36f else 0f
    fun legs(far: Boolean, ink: Boolean) = LEGS.filter { it.far == far }.forEach { leg(it, begun - (if (far) 0.16f else 0f), ink) }
    group(motion = RIDE.late(begun)) {
        legs(far = true, ink = true)
        legs(far = true, ink = false)
        rod("M20.6-3.6C20-6.4 17.8-8 14.6-8.2M18.8-6.6C18.9-8.8 20-10.2 21.8-11M16.2-8C15.8-9.5 16.2-10.8 17.2-11.8", tone(0xD9B98C), tone(0x6B4A2C), 1.1f, 1.4f)
        pale(circle(-0.6f, 6.5f, 1.5f), 1.4f, 0.5f)
        legs(far = false, ink = true)
        solid(REINDEER, DEER, 1.8f, 0.7f) { fill("M4 14C7 11.7 12 11.7 16 14Z", DEER.light) }
        legs(far = false, ink = false)
        solid("M19.2-2.6C17.4-4.3 15.2-4.2 14.2-3.3C15 -1.8 17-0.9 19-1.2Z", DEER, 1.3f, 0.4f)
        fill(circle(22.9f, -1.2f, 0.85f), DOT)
        val nose = circle(28.8f, 0.3f, if (leader) 1.45f else 1.15f)
        fill(nose, if (leader) tone(0xEE3D3D) else DOT)
        if (leader) stroke(nose, SUIT.dark, 0.6f)
        // The harness: a red collar with a bell.
        stroke("M15.9 3.4C17.3 6.2 19 7.9 21.7 8.2", SUIT.dark, 2.9f)
        stroke("M15.9 3.4C17.3 6.2 19 7.9 21.7 8.2", SUIT.tone, 1.5f)
        solid(circle(19.3f, 9f, 1.2f), GOLD, 0.9f, 0.4f)
    }
}

/** Santa in his sleigh, pulled to the right: one drawing that gallops by itself, in its own box ([w] × [h] from [x0], [y0]). */
internal fun santaFlight(w: Float, h: Float, x0: Float, y0: Float) = drawing(w, h, x0, y0) {
    // From the mitten to the first reindeer's collar, and on to the leader's.
    rein("M31.5 12.6C41 18 53 18.6 60 15.5M61 14.5C72 18.5 85 17 91 13")
    reindeer(43.5f, 9f, leader = false)
    reindeer(74f, 7f, leader = true)
    group(motion = SLEIGH_RIDE) { sleigh() }
}
