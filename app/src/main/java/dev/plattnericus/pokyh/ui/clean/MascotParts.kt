package dev.plattnericus.pokyh.ui.clean

import dev.plattnericus.pokyh.ui.pixel.Mascot.Arms
import dev.plattnericus.pokyh.ui.pixel.Mascot.Eyes
import dev.plattnericus.pokyh.ui.pixel.Mascot.Mouth
import dev.plattnericus.pokyh.ui.pixel.Mascot.Pose

// The parts of POKYH's mascot in the clean art style — the website's components/stylized/Mascot.tsx:
// the one from the logo, shape for shape and colour for colour. The dark blue the logo has behind it
// belongs to it like an outer body, and its two hands are whole, in front of it; it has no arms and
// no legs. The drawing's own units are the logo's: 512 to a side, the hands reaching down to 551.
//
// Each part is drawn once and used in every pose, so its picture is kept (CleanPainter.kt).

private fun part(draw: Sketch.() -> Unit) = lazy { sketch(draw) }

private val VIOLET = tone(0x8983FC)
private val HAND_LIGHT = tone(0x8480FC)
private val GLOW = tone(0x3A28D8)
private val EYE_INK = tone(0x2D1C6A)
private val EYE_WHITE = tone(0xFEFEFE)
private val CHEEK = tone(0xFD98BA)
private val CHEEK_ANGRY = tone(0xFF6D92)
private val TONGUE = tone(0xFE88B9)
private val AMBER = tone(0xFFBF3A)
private val AMBER_LIGHT = tone(0xFFE9AD)
private val YOLK = tone(0xFFC93F)
private val YOLK_LIGHT = tone(0xFFE59A)

// The logo's body, cut back beside the hands; ROUND is the same with a full corner at the bottom
// right, for when that hand is somewhere else.
private const val BODY = "M254.4 87.4C316.2 87.4 339.6 73.8 379.4 73.8C457.1 73.8 484.3 156.2 484.3 300C484.3 335 483.4 358 480.4 378C476.4 402 414.4 418 388.4 439C371.4 454 352.4 474 274.4 475.2L234.4 475.2C156.4 474 137.4 454 120.4 439C94.4 418 32.4 402 28.4 378C25.4 358 24.5 335 24.5 300C24.5 156.2 51.7 73.8 129.4 73.8C169.2 73.8 192.6 87.4 254.4 87.4Z"
private const val ROUND = "M254.4 87.4C316.2 87.4 339.6 73.8 379.4 73.8C457.1 73.8 484.3 156.2 484.3 300C484.3 345 482.9 368 478.4 385C468.4 428 404.4 475.2 274.4 475.2L234.4 475.2C156.4 474 137.4 454 120.4 439C94.4 418 32.4 402 28.4 378C25.4 358 24.5 335 24.5 300C24.5 156.2 51.7 73.8 129.4 73.8C169.2 73.8 192.6 87.4 254.4 87.4Z"
private const val TOP = "M254.4 87.4C316.2 87.4 339.6 73.8 379.4 73.8C431.9 73.8 461.4 111.5 474.9 180.3C458.3 140 428.7 107.1 378.9 107.1C348.2 107.1 304 118 254.4 118C204.8 118 160.6 107.1 129.9 107.1C80.1 107.1 50.5 140 33.9 180.3C47.4 111.5 76.9 73.8 129.4 73.8C169.2 73.8 192.6 87.4 254.4 87.4Z"

private val TILE = box(0f, 0f, 512f, 512f, 82f)

/** The dark blue around it, lighter towards the top left. */
private val SKY = Linear(
    0f, 0f, 63.9f, 532.3f,
    listOf(33 to 0x6251FD, 63 to 0x604FFB, 81 to 0x5D4CFD, 101 to 0x5B4AFA, 131 to 0x5644FA, 161 to 0x5240F5, 201 to 0x4F3DF4, 241 to 0x4D39F1, 281 to 0x4B37F0, 351 to 0x4A36ED, 400 to 0x4934EA, 540 to 0x4833E9)
        .map { (at, c) -> at / 540f to tone(c) },
)
private fun down(vararg stops: Pair<Float, Int>) = Linear(0f, 0f, 0f, 1f, stops.map { (at, c) -> at to tone(c) }, box = true)
private val SKIN_INK = down(0.18f to 0x6156FC, 0.5f to 0x6359FC, 0.84f to 0x5C51FB, 0.96f to 0x6055FA)
private val PAW_INK = down(0.45f to 0x5C4FF3, 0.68f to 0x5747F3)

internal val BODY_BACK by part {
    group(clip = TILE) {
        fill("M0 0H512V512H0Z", SKY)
        // The darker glow close around the body, fading outwards.
        for (w in listOf(62f, 50f, 38f, 26f, 15f, 6f)) stroke(BODY, GLOW, w, alpha = 0.055f)
    }
}
internal val CORNER_RIGHT by part { fill(ROUND, SKIN_INK) }
internal val CORNER_LEFT by part { group(508.8f, sx = -1f, sy = 1f) { fill(ROUND, SKIN_INK) } }
internal val FRONT by part {
    fill(BODY, SKIN_INK)
    fill(TOP, VIOLET)
}

// ── The hands ────────────────────────────────────────────────────────────

/** Where a hand is. */
internal class Reach(val left: Key, val right: Key)

private val REST_LEFT = Key(x = 49.2f, y = 460.6f)
private val REST_RIGHT = Key(x = 459.6f, y = 460.6f)
private fun hand(x: Float, y: Float, size: Float = 1f, turn: Float = 0f) = Key(x = x, y = y, turn = turn, sx = size)

/** Where each hand is in a pose. */
internal fun reach(arms: Arms): Reach = when (arms) {
    Arms.Wave, Arms.Wave2, Arms.Wave3 -> Reach(REST_LEFT, hand(522f, 208f, 0.94f))
    Arms.Cheer -> Reach(hand(-12f, 196f, 0.94f, -10f), hand(524f, 196f, 0.94f, 10f))
    Arms.Fists -> Reach(hand(-2f, 336f, 0.9f), hand(514f, 336f, 0.9f))
    Arms.Thumb -> Reach(REST_LEFT, hand(536f, 372f))
    Arms.Lens -> Reach(REST_LEFT, hand(478f, 408f, 0.94f, -24f))
    Arms.Cover -> Reach(hand(160f, 254f, turn = 8f), hand(350f, 254f, turn = -8f))
    Arms.Peek -> Reach(hand(160f, 254f, turn = 8f), hand(412f, 420f, turn = -14f))
    Arms.Down -> Reach(REST_LEFT, REST_RIGHT)
}

internal fun Reach.awayLeft() = left !== REST_LEFT
internal fun Reach.awayRight() = right !== REST_RIGHT

private fun Sketch.egg() {
    fill(oval(0f, 0f, 71.8f, 90.4f), PAW_INK)
    fill("M-71.6-7.1A71.8 90.4 0 1 1 69.2 24.3A73.6 71.3 0 0 0-71.6-7.1Z", HAND_LIGHT)
}
internal val PAW_LEFT by part { egg() }
internal val PAW_RIGHT by part { group(sx = -1f, sy = 1f) { egg() } }
internal val THUMB by part {
    fill(box(-31f, -150f, 58f, 150f, 29f), PAW_INK)
    fill("M-31-112V-121A29 29 0 0 1 27-121V-112C20-134-24-134-31-112Z", HAND_LIGHT)
}

/** One hand around (0, 0), as in the logo: an egg with the light on its top. */
internal fun Sketch.paw(left: Boolean) = add(if (left) PAW_LEFT else PAW_RIGHT)

/** [swing]: how the hand moves about in its pose; [grow]: how the thumb comes up. */
internal fun Sketch.handAt(left: Boolean, arms: Arms, at: Key, joint: Mover?, swing: Mover?, grow: Mover?, since: Long?) {
    val inside: Sketch.() -> Unit = {
        group(motion = swing, since = since) {
            if (arms == Arms.Thumb && !left) group(motion = grow) { add(THUMB) }
            paw(left)
        }
    }
    if (joint != null) group(motion = joint, draw = inside) else group(at.x, at.y, at.turn, at.sx, at.sy, draw = inside)
}

// ── The face ─────────────────────────────────────────────────────────────

private const val EYE_LEFT = 163f
private const val EYE_RIGHT = 347f
private const val EYE_Y = 248f

private const val SMILE = "M225 316.6C235 318.5 245 321 255.5 321S276 318.5 286 316.6C292 315.5 296.5 320 296.5 327C296.5 356 278 386 255.5 386S214.5 356 214.5 327C214.5 320 219 315.5 225 316.6Z"
private const val STAR_EYE = "M0-74C5-74 9-71 12-65L30-28 70-22C82-20 86-8 77 1L48 29 55 70C57 82 46 89 36 84L0 64-36 84C-46 89-57 82-55 70L-48 29-77 1C-86-8-82-20-70-22L-30-28-12-65C-9-71-5-74 0-74Z"
private const val HEART_EYE = "M0 74C-10 74-74 26-74-20C-74-52-52-70-30-70C-16-70-5-62 0-50C5-62 16-70 30-70C52-70 74-52 74-20C74 26 10 74 0 74Z"

internal val WHITE_OF_EYE by part { fill(box(-66f, -80.5f, 132f, 161f, 66f), EYE_WHITE) }
// The logo's pupils: a pill with the round light bitten out of it, both turned in a little.
internal val PUPIL_LEFT by part { fill("M-5-48.7A36 36 0 0 1 36-13V14A36 36 0 0 1-36 14V-16.4A22.5 22.5 0 0 0-5-48.7Z", EYE_INK) }
internal val PUPIL_RIGHT by part { fill("M-7.9-48.6A37 37 0 0 1 37-12.5V15A37 37 0 0 1-37 15V-15A22.5 22.5 0 0 0-7.9-48.6Z", EYE_INK) }
internal val HAPPY_EYE by part { stroke("M-48 24C-37-28 37-28 48 24", EYE_INK, 23f) }
internal val CLOSED_EYE by part { stroke("M-48 0C-33 38 33 38 48 0", EYE_INK, 22f) }
/** A lid pressed down towards the middle, and the brow on it. */
internal val ANGRY_LID by part {
    fill("M-84-100H84V-8L-84-70Z", tone(0x6257FC))
    stroke("M-60-64L64-16", EYE_INK, 24f)
}
internal val STARS by part {
    group(sx = 1.04f) { fill(STAR_EYE, YOLK) }
    fill("M-12-62C-9-70 9-70 12-62L30-28 70-22C60-14 36-14 20-14C8-14 6-36 0-40C-6-36-8-14-20-14C-36-14-60-14-70-22L-30-28Z", YOLK_LIGHT)
}
internal val HEARTS by part {
    fill(HEART_EYE, tone(0xFF5474))
    fill("M-60-18C-60-42-46-56-30-56C-22-56-16-53-12-48C-28-50-44-36-46-12C-47-2-60-4-60-18Z", tone(0xFFB0BD))
}
internal val CHEEKS by part { cheeks(CHEEK) }
internal val CHEEKS_ANGRY by part { cheeks(CHEEK_ANGRY) }

private fun Sketch.cheeks(ink: Tone) {
    for ((x, turn) in listOf(115.3f to 6f, 396.4f to -6f)) group(x, 336.9f, turn = turn) { fill(box(-40.5f, -19.5f, 81f, 39f, 19.5f), ink) }
}

private fun Sketch.smile() {
    fill(SMILE, EYE_INK)
    group(clip = SMILE) { fill(oval(256f, 366f, 28f, 22f), TONGUE) }
}
private val MOUTHS = HashMap<Mouth, List<Node>>()
internal fun mouth(kind: Mouth): List<Node> = MOUTHS.getOrPut(kind) {
    sketch {
        when (kind) {
            Mouth.Flat -> stroke("M230 344H281", EYE_INK, 14f)
            Mouth.Wobble -> stroke("M212 350C222 329 235 329 243 344C250 359 262 359 269 344C277 329 289 329 299 348", EYE_INK, 14f)
            Mouth.Frown -> stroke("M220 364C231 333 280 333 291 364", EYE_INK, 14f)
            Mouth.O -> {
                fill(oval(255.5f, 350f, 25f, 30f), EYE_INK)
                fill("M235 361C242 349 269 349 276 361C271 376 240 376 235 361Z", TONGUE)
            }
            // The logo's open smile; a grin is the same, wider.
            Mouth.Smile -> smile()
            Mouth.Grin -> group(-40.9f, -50.6f, sx = 1.16f) { smile() }
        }
    }
}

/** What moves in the face; without it the face is drawn as it stands. */
internal class FaceJoints(val lean: Joint, val sizeLeft: Joint, val sizeRight: Joint, val pupilLeft: Joint, val pupilRight: Joint, val blink: Mover?, val beat: Mover)

/** The pupil of one eye when it looks to [look]: where it is and how large. */
internal fun pupilAt(left: Boolean, look: Pair<Int, Int>, kind: Eyes, big: Boolean) =
    Key(x = (if (left) 14f else -8f) + look.first * 9, y = look.second * 14f, sx = if (big) 1.16f else if (kind == Eyes.Wide) 0.8f else 1f)

internal fun eyeSize(kind: Eyes, big: Boolean) = Key(sx = if (big || kind == Eyes.Wide) 1.1f else 1f)

/** The whole face leans a little to where it looks. */
internal fun leaning(look: Pair<Int, Int>) = Key(x = look.first * 7f, y = look.second * 5f)

/** Behind the magnifier the right eye is larger. */
internal fun magnified(pose: Pose) = pose.arms == Arms.Lens && (pose.eyes == Eyes.Open || pose.eyes == Eyes.Wide)

private fun Sketch.moved(joint: Mover?, at: Key, draw: Sketch.() -> Unit) =
    if (joint != null) group(motion = joint, draw = draw) else group(at.x, at.y, at.turn, at.sx, at.sy, draw = draw)

private fun Sketch.eye(left: Boolean, pose: Pose, joints: FaceJoints?) = group(if (left) EYE_LEFT else EYE_RIGHT, EYE_Y) {
    when (pose.eyes) {
        Eyes.Happy -> add(HAPPY_EYE)
        Eyes.Closed, Eyes.Blink -> add(CLOSED_EYE)
        Eyes.Stars -> group(motion = joints?.beat) { add(STARS) }
        Eyes.Hearts -> group(motion = joints?.beat) { add(HEARTS) }
        Eyes.Open, Eyes.Wide, Eyes.Angry -> {
            val big = !left && magnified(pose)
            group(motion = joints?.blink) {
                moved(joints?.let { if (left) it.sizeLeft else it.sizeRight }, eyeSize(pose.eyes, big)) {
                    add(WHITE_OF_EYE)
                    moved(joints?.let { if (left) it.pupilLeft else it.pupilRight }, pupilAt(left, pose.look, pose.eyes, big)) { add(if (left) PUPIL_LEFT else PUPIL_RIGHT) }
                }
            }
            if (pose.eyes == Eyes.Angry) group(sx = if (left) 1f else -1f, sy = 1f) { add(ANGRY_LID) }
        }
    }
}

private fun Sketch.face(pose: Pose, joints: FaceJoints?) = moved(joints?.lean, leaning(pose.look)) {
    eye(left = true, pose, joints)
    eye(left = false, pose, joints)
    add(if (pose.eyes == Eyes.Angry) CHEEKS_ANGRY else CHEEKS)
    add(mouth(pose.mouth))
}

/** Everything but the hands: the dark blue, the body with its light edge, the face. Where a hand is away its corner is round. */
internal fun Sketch.torso(pose: Pose, joints: FaceJoints?, cornerLeft: Mover?, cornerRight: Mover?) {
    add(BODY_BACK)
    if (cornerLeft != null) group(motion = cornerLeft) { add(CORNER_LEFT) }
    if (cornerRight != null) group(motion = cornerRight) { add(CORNER_RIGHT) }
    add(FRONT)
    face(pose, joints)
}

/** The torso as it stands, for a picture. */
internal fun Sketch.restingTorso(pose: Pose, away: Boolean) = restingTorso(pose, away, away)

internal fun Sketch.restingTorso(pose: Pose, awayLeft: Boolean, awayRight: Boolean) {
    add(BODY_BACK)
    if (awayLeft) add(CORNER_LEFT)
    if (awayRight) add(CORNER_RIGHT)
    add(FRONT)
    face(pose, null)
}

/** The magnifier held to the right eye; its glass lets the eye through. */
internal val LENS by part {
    group(EYE_RIGHT, EYE_Y) {
        stroke("M76 86L126 146", tone(0xA86A3D), 34f)
        stroke("M82 82L122 130", tone(0xD99A63), 11f)
        fill(circle(0f, 0f, 102f), tone(0x9BD4FF), alpha = 0.28f)
        stroke(circle(0f, 0f, 104f), YOLK, 22f)
        stroke("M-91-50A104 104 0 0 1 50-91", YOLK_LIGHT, 9f)
        stroke("M-66-28A72 72 0 0 1-28-66", WHITE, 12f, alpha = 0.85f)
    }
}

internal val DROP_OF_SWEAT by part { fill("M0-34C4-34 28 0 28 20A28 28 0 0 1-28 20C-28 0-4-34 0-34Z", tone(0x8FD2FF)) }

/** Its soft shadow on the floor. */
internal val FLOOR by part {
    fill(oval(20f, 32.6f, 18.3f, 2.6f), Radial(listOf(0.55f to veil(0x2D1C6A, 0.2f, 0x000000, 0.5f), 1f to veil(0x2D1C6A, 0f, 0x000000, 0f))))
}

// ── Signs above the head (in the scene's units) ──────────────────────────

/** "!", a fat golden sign with a light side. */
internal val EXCLAIM by part {
    fill("M0-4.3C1.25-4.3 1.9-3.5 1.75-2.3L1.25 1.7C1.15 2.5 0.7 2.9 0 2.9S-1.15 2.5-1.25 1.7L-1.75-2.3C-1.9-3.5-1.25-4.3 0-4.3Z", AMBER)
    fill(circle(0f, 5.15f, 1.35f), AMBER)
    fill("M-.75-2.9C-.7-3.4-.3-3.6 0-3.5C-.2-2.4-.2-.6-.1 1.2C-.4 .6-.9-1.6-.75-2.9Z", AMBER_LIGHT)
}

internal val QUESTION by part {
    stroke("M-2.4-1.9C-2.4-3.6-1.2-4.5 0.2-4.5C1.7-4.5 2.7-3.5 2.7-2.2C2.7-.4 .1-.2 .1 1.7", AMBER, 2.3f)
    fill(circle(0.1f, 5.15f, 1.35f), AMBER)
    stroke("M-2.3-2.4C-2-3.7-1-4.4 0.1-4.4", AMBER_LIGHT, 0.7f)
}

private const val THOUGHT = "M3.2-3.6C4.3-5 6.6-5.3 8-4.2C9.7-5 11.9-4.1 12.3-2.3C14.2-1.9 14.9 0.2 13.9 1.7C13 3.2 11.3 3.5 10.1 2.9C8.9 4.3 6.7 4.4 5.5 3.3C3.6 4.1 1.5 3 1.3 1.2C-.3-.2 .6-3.3 3.2-3.6Z"
internal val THOUGHT_CLOUD by part {
    fill(circle(-2.2f, 7.4f, 0.9f), CLOUD_SHADE)
    fill(circle(-0.2f, 5.3f, 1.5f), CLOUD_SHADE)
    group(y = 0.75f) { fill(THOUGHT, CLOUD_SHADE) }
    fill(THOUGHT, CLOUD)
}
internal val THOUGHT_DOT by part { fill(circle(0f, 0f, 0.95f), BLUE.tone) }

/** A bolt of energy; its light edge on the left. */
internal val BOLT by part {
    fill("M2.4 0L-1.7 4.3C-2 4.7-1.8 5.1-1.3 5.1H.4L-1.1 8.5C-1.3 9.1-.7 9.4-.3 8.9L3.5 4.2C3.8 3.8 3.6 3.4 3.1 3.4H1.5L3.2 0.6C3.5 0 2.8-.4 2.4 0Z", AMBER)
    stroke("M2.1 0.9L-1 4.2", tone(0xFFF0C2), 0.6f)
}

private const val PUFF = "M0 0C1.5 -.5 2.5 -1.2 3 -2.2C3.5 -3.8 5.5 -4.1 6.5 -3C8 -3.5 9.3 -2.3 9 -.9C10.2 -.1 10 1.8 8.5 2.1C8 3.3 6.2 3.5 5.2 2.5C3.7 3 2.4 1.7 0 .7Z"
internal val PUFF_OF_STEAM by part {
    body(PUFF, PALE, 1.7f)
    fill(PUFF, PAGE)
    stroke("M4.6 -.6C4.7 -1.8 6.3 -2 6.7 -1M6.6 1.4C7.5 1.4 7.9 .6 7.5 0", PALE, 0.6f, alpha = 0.6f)
}

/** The anger sign of comics. */
internal val VEIN by part {
    stroke("M-1.1-3.6C-1-1.9-1.9-1-3.6-1.1M1.1-3.6C1-1.9 1.9-1 3.6-1.1M-1.1 3.6C-1 1.9-1.9 1-3.6 1.1M1.1 3.6C1 1.9 1.9 1 3.6 1.1", tone(0xFF5F6D), 1.3f)
}
