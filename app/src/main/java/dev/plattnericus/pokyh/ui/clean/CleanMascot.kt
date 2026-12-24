package dev.plattnericus.pokyh.ui.clean

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.plattnericus.pokyh.core.util.Ease
import dev.plattnericus.pokyh.ui.pixel.Mascot
import dev.plattnericus.pokyh.ui.pixel.Mascot.Arms
import dev.plattnericus.pokyh.ui.pixel.Mascot.Eyes
import dev.plattnericus.pokyh.ui.pixel.Mascot.Pose
import dev.plattnericus.pokyh.ui.pixel.MascotLook
import dev.plattnericus.pokyh.ui.pixel.MascotMotion

// The clean mascot as it lives — the website's components/stylized/Mascot.tsx and motions.ts. It
// stands in the same 40 × 37 box as the pixel one, so every screen places both the same way. It is a
// jointed figure, not a set of frames: the hands, the pupils and the lids move, so one pose glides
// into the next. What it does once (a hop, a jump, a shake) plays on the figure as it stands.

/** The drawing's own units are the logo's; this is one of them in the scene's. */
private const val SCALE = 0.06f

private fun Sketch.placed(draw: Sketch.() -> Unit) = group(20f - 256f * SCALE, 0.94f, sx = SCALE, draw = draw)

// ── Its motions (the website's .cm-* and motions.ts) ─────────────────────────

private fun sway(seconds: Float, a: Key, b: Key, ox: Float = 0f, oy: Float = 0f, delay: Float = 0f) =
    Motion(seconds, listOf(a, Key(0.5f, b.x, b.y, b.turn, b.skew, b.sx, b.sy), Key(1f, a.x, a.y, a.turn, a.skew, a.sx, a.sy)), ox = ox, oy = oy, delay = delay)

private val BREATHE = sway(3.4f, Key(), Key(sx = 1.012f, sy = 0.978f), 256f, 512f)
/** A blink now and then, the second one double. */
private val BLINK = Motion(
    6.8f, delay = 1.2f,
    keys = listOf(0f to 1f, 0.38f to 1f, 0.395f to 0.06f, 0.415f to 1f, 0.9f to 1f, 0.915f to 0.06f, 0.932f to 1f, 0.948f to 0.06f, 0.966f to 1f, 1f to 1f)
        .map { (at, open) -> Key(at, sx = 1f, sy = open) },
)
/** The hand swings about where its arm would begin. */
private val WAVE = sway(0.92f, Key(turn = 13f), Key(turn = -13f), -40f, 170f)
private val CHEER = sway(0.6f, Key(turn = 7f), Key(turn = -7f))
private val FISTS = sway(0.34f, Key(turn = 7f), Key(turn = -7f))
private val SPRINGY = Ease(0.3, 1.7, 0.5, 1.0)
private val THUMB_UP = Motion(0.5f, listOf(Key(0f, sx = 1f, sy = 0f), Key(1f)), ease = SPRINGY, oy = -20f, once = true, delay = 0.12f)
private val BEAT = sway(1.1f, Key(), Key(sx = 1.09f))
private val FUME = sway(0.24f, Key(x = -0.35f, turn = -0.5f), Key(x = 0.35f, turn = 0.5f), 20f, 33f)
private val BUZZ = sway(0.36f, Key(x = -0.5f, sx = 1.03f, sy = 0.97f), Key(x = 0.5f, y = -2.6f, sx = 0.98f, sy = 1.03f), 20f, 33f)
private val DRIP = Motion(
    1.5f, ease = Ease(0.5, 0.0, 0.8, 0.6),
    keys = listOf(Key(0f, 0f, -14f, sx = 0.2f), Key(0.28f, ease = Ease(0.6, 0.0, 0.9, 0.5)), Key(1f, 0f, 120f, sx = 0.92f)),
    fades = listOf(Fade(0f, 0f), Fade(0.28f, 1f), Fade(0.8f, 1f), Fade(1f, 0f)),
)
private val APPEAR = Motion(0.42f, listOf(Key(0f, 0f, 2.5f, sx = 0.4f), Key(1f)), listOf(Fade(0f, 0f), Fade(1f, 1f)), SPRINGY, once = true)
private val NOD = sway(1.6f, Key(turn = -6f), Key(turn = 6f), oy = 6f)
private val THINK_DOT = Motion(1.3f, listOf(Key(0f), Key(0.28f, 0f, -1.1f), Key(0.6f), Key(1f)), listOf(Fade(0f, 0.45f), Fade(0.28f, 1f), Fade(0.6f, 0.45f), Fade(1f, 0.45f)))
private val THROB = sway(0.56f, Key(sx = 0.86f), Key(sx = 1.14f))
private val ZAP = Motion(0.5f, fades = listOf(Fade(0f, 1f), Fade(0.5f, 0.1f), Fade(1f, 1f)))
private val STEAMING = Motion(
    1.1f, ease = Ease(0.15, 0.7, 0.4, 1.0),
    keys = listOf(Key(0f, sx = 0.15f), Key(0.45f, 1.5f, sx = 0.95f), Key(1f, 5f, -1.5f, sx = 1.05f)),
    fades = listOf(Fade(0f, 1f), Fade(0.45f, 1f), Fade(1f, 0f)),
)

// What it does once: weight first — it crouches before it leaves the ground and gives a little when
// it lands. The origin is between its feet; its shadow is smaller while it is in the air.
private val UP = Ease(0.2, 0.8, 0.4, 1.0)
private val DOWN = Ease(0.55, 0.0, 0.9, 0.45)
private val SETTLE = Ease(0.3, 1.5, 0.5, 1.0)

private fun act(seconds: Float, vararg keys: Key) = Motion(seconds, keys.toList(), ox = 20f, oy = 33f, once = true)
private fun shade(seconds: Float, vararg sizes: Pair<Float, Float>) =
    Motion(seconds, sizes.map { (at, size) -> Key(at, sx = size) }, ease = Ease.Linear, ox = 20f, oy = 33.2f, once = true)

private val HOP = act(0.34f, Key(0f, sx = 1.03f, sy = 0.95f, ease = UP), Key(0.4f, 0f, -3f, sx = 0.98f, sy = 1.03f, ease = DOWN), Key(0.75f, sx = 1.03f, sy = 0.96f, ease = SETTLE), Key(1f))
private val HOP_SHADE = shade(0.34f, 0f to 1f, 0.4f to 0.84f, 1f to 1f)
private val JUMP = act(
    0.78f, Key(0f, ease = Ease.EaseOut), Key(0.16f, sx = 1.08f, sy = 0.88f, ease = UP), Key(0.46f, 0f, -7.5f, sx = 0.95f, sy = 1.07f, ease = DOWN),
    Key(0.74f, sx = 1.09f, sy = 0.88f, ease = SETTLE), Key(1f),
)
private val JUMP_SHADE = shade(0.78f, 0f to 1f, 0.16f to 1.06f, 0.46f to 0.66f, 0.74f to 1.06f, 1f to 1f)
private val SHAKE = act(0.56f, *listOf(0f, -2.4f, 2.2f, -1.6f, 1.1f, -0.5f, 0f).mapIndexed { i, x -> Key(i / 6f, x, turn = x * 1.1f) }.toTypedArray())

/** A somersault: up, once round its own middle, and down. */
private val FLIP = Motion(1f, listOf(Key(0f), Key(0.16f, ease = UP), Key(0.36f, 0f, -13f), Key(0.68f, 0f, -13f, ease = DOWN), Key(0.84f), Key(1f)), once = true)
private val FLIP_TURN = Motion(1f, listOf(Key(0f), Key(0.36f), Key(0.68f, turn = -360f), Key(1f, turn = -360f)), ease = Ease(0.45, 0.0, 0.55, 1.0), ox = 20f, oy = 18f, once = true)
private val FLIP_WEIGHT = act(
    1f, Key(0f, ease = Ease.EaseOut), Key(0.16f, sx = 1.1f, sy = 0.84f, ease = UP), Key(0.36f, sx = 0.96f, sy = 1.05f), Key(0.68f, sx = 0.96f, sy = 1.05f, ease = DOWN),
    Key(0.84f, sx = 1.1f, sy = 0.86f, ease = SETTLE), Key(1f),
)
private val FLIP_SHADE = shade(1f, 0f to 1f, 0.36f to 0.55f, 0.68f to 0.55f, 0.84f to 1f, 1f to 1f)

// ── The living figure ────────────────────────────────────────────────────────

/** Its joints glide from one pose to the next, a touch past it and back. */
private fun joint() = Joint(0.46f, Ease(0.3, 1.35, 0.5, 1.0))
private fun glance() = Joint(0.28f, Ease(0.22, 1.0, 0.36, 1.0))
private fun corner() = Joint(0.16f, Ease.Linear)

/** One mascot on the screen: where its joints are, and since when it does what it does. */
internal class MascotRig {
    private val handLeft = joint()
    private val handRight = joint()
    private val eyeLeft = joint()
    private val eyeRight = joint()
    private val pupilLeft = glance()
    private val pupilRight = glance()
    private val lean = glance()
    private val cornerLeft = corner()
    private val cornerRight = corner()

    private var last: MascotLook? = null
    private var lastKey: Any? = null
    private var movedAt = 0L
    private var posedAt = 0L
    private var markedAt = 0L
    private var thoughtAt = 0L
    private var angryAt = 0L
    private var sweatAt = 0L

    /**
     * The figure in this [look], gliding there from the one before. A new [motionKey] lets it do its
     * motion again (a hop per key). [beside] puts the signs beside its head instead of above it.
     */
    fun show(look: MascotLook, motionKey: Any, beside: Boolean, wear: Worn?, now: Long): List<Node> {
        val before = last
        val pose = look.pose
        if (before?.motion != look.motion || lastKey != motionKey) movedAt = now
        if (before?.pose?.arms != pose.arms) posedAt = now
        if (before?.mark == null) markedAt = now
        if (before?.think != true) thoughtAt = now
        if (before?.anger != true) angryAt = now
        if (before?.sweat != true) sweatAt = now
        last = look
        lastKey = motionKey

        val to = reach(pose.arms)
        handLeft.go(to.left, now)
        handRight.go(to.right, now)
        cornerLeft.go(Motion.NONE, now, alpha = if (to.awayLeft()) 1f else 0f)
        cornerRight.go(Motion.NONE, now, alpha = if (to.awayRight()) 1f else 0f)
        lean.go(leaning(pose.look), now)
        // Eyes that were shut or smiling open where they look.
        val open = before != null && before.pose.eyes.hasPupils() && pose.eyes.hasPupils()
        val big = magnified(pose)
        eyeLeft.go(eyeSize(pose.eyes, false), now, glide = open)
        eyeRight.go(eyeSize(pose.eyes, big), now, glide = open)
        pupilLeft.go(pupilAt(true, pose.look, pose.eyes, false), now, glide = open)
        pupilRight.go(pupilAt(false, pose.look, pose.eyes, big), now, glide = open)

        val face = FaceJoints(lean, eyeLeft, eyeRight, pupilLeft, pupilRight, BLINK.takeIf { look.blink && pose.eyes == Eyes.Open }, BEAT)
        val (act, shade) = when (look.motion) {
            MascotMotion.Hop -> HOP to HOP_SHADE
            MascotMotion.Jump -> JUMP to JUMP_SHADE
            MascotMotion.Shake -> SHAKE to null
            MascotMotion.Flip -> FLIP_WEIGHT to FLIP_SHADE
            else -> null to null
        }
        val always = when (look.motion) {
            MascotMotion.Fume -> FUME
            MascotMotion.Buzz -> BUZZ
            else -> null
        }
        return sketch {
            group(motion = shade, since = movedAt) { add(FLOOR) }
            val whole: Sketch.() -> Unit = {
                group(motion = act, since = movedAt) {
                    group(motion = always) {
                        placed { figure(pose, to, wear, look.sweat, face) }
                        signs(look, hatTop(wear), beside)
                    }
                }
            }
            if (look.motion == MascotMotion.Flip) group(motion = FLIP, since = movedAt) { group(motion = FLIP_TURN, draw = whole) } else whole()
        }
    }

    private fun Sketch.figure(pose: Pose, to: Reach, wear: Worn?, sweat: Boolean, face: FaceJoints) {
        group(motion = BREATHE) {
            behindHead(wear)
            torso(pose, face, cornerLeft, cornerRight)
            if (wear == Worn.Shades && showsShades(pose)) add(SUNGLASSES)
            hat(wear)
            if (sweat) group(456f, 92f) { group(motion = DRIP, since = sweatAt) { add(DROP_OF_SWEAT) } }
        }
        handAt(true, pose.arms, to.left, handLeft, swing(pose.arms, left = true), null, posedAt)
        if (pose.arms == Arms.Lens) add(LENS)
        handAt(false, pose.arms, to.right, handRight, swing(pose.arms, left = false), THUMB_UP, posedAt)
    }

    private fun swing(arms: Arms, left: Boolean): Mover? = when (arms) {
        Arms.Wave, Arms.Wave2, Arms.Wave3 -> if (left) null else WAVE
        Arms.Cheer -> if (left) CHEER.late(-0.3f) else CHEER
        Arms.Fists -> if (left) FISTS.late(-0.17f) else FISTS
        else -> null
    }

    private fun Sketch.signs(look: MascotLook, top: Float, beside: Boolean) {
        look.mark?.let { mark ->
            group(if (beside) 44f else 20f, if (beside) 7f else -6 + top) {
                group(motion = APPEAR, since = markedAt) { group(motion = NOD) { add(if (mark == '!') EXCLAIM else QUESTION) } }
            }
        }
        if (look.think) {
            group(if (beside) 41f else 28f, if (beside) 4f else -5 + top) {
                group(motion = APPEAR, since = thoughtAt) {
                    add(THOUGHT_CLOUD)
                    listOf(4.3f, 7.4f, 10.5f).forEachIndexed { i, x -> group(x, -0.3f) { group(motion = THINK_DOT.late(i * 0.16f)) { add(THOUGHT_DOT) } } }
                }
            }
        }
        if (look.zap) {
            fun bolt(x: Float, y: Float, turn: Float): Sketch.() -> Unit = { group(x, y, turn) { add(BOLT) } }
            for (draw in listOf(bolt(-4f, 1f, -14f), bolt(43f, 15f, 12f))) group(motion = ZAP, draw = draw)
            for (draw in listOf(bolt(-4f, 16f, -22f), bolt(42f, -1f, 18f))) group(motion = ZAP.late(-0.25f), draw = draw)
        }
        if (look.anger) {
            // Steam shoots out on both sides of its head.
            group(35.2f, 8f, turn = -9f, since = angryAt) { steam() }
            group(4.8f, 8f, sx = -1f, sy = 1f) { group(turn = -9f, since = angryAt) { steam() } }
            group(22f, -4.5f + top) { group(motion = THROB, since = angryAt) { add(VEIN) } }
        }
    }

    /** Two bursts of steam, one after the other, blown out to the right. */
    private fun Sketch.steam() {
        group(motion = STEAMING) { add(PUFF_OF_STEAM) }
        group(motion = STEAMING.late(-0.55f)) { group(0f, 0.8f, sx = 0.72f, sy = -0.72f) { add(PUFF_OF_STEAM) } }
    }
}

private fun Eyes.hasPupils() = this == Eyes.Open || this == Eyes.Wide || this == Eyes.Angry

private fun showsShades(pose: Pose) = pose.eyes != Eyes.Closed && pose.eyes != Eyes.Happy && pose.arms != Arms.Cover && pose.arms != Arms.Peek && pose.arms != Arms.Lens

/** The figure as it ends up in [pose], for a picture (the recap's poster). */
internal fun restingMascot(pose: Pose, wear: Worn? = null): List<Node> = sketch {
    placed {
        val to = reach(pose.arms)
        behindHead(wear)
        restingTorso(pose, to.awayLeft(), to.awayRight())
        if (wear == Worn.Shades && showsShades(pose)) add(SUNGLASSES)
        hat(wear)
        handAt(true, pose.arms, to.left, null, null, null, null)
        if (pose.arms == Arms.Lens) add(LENS)
        handAt(false, pose.arms, to.right, null, null, null, null)
    }
}

/** The living mascot's nodes at (0, 0), [Mascot.W] × [Mascot.H]; see [MascotRig.show]. */
@Composable
internal fun rememberCleanMascot(look: MascotLook, motionKey: Any, beside: Boolean = true, wear: Worn? = null): List<Node> {
    val rig = remember { MascotRig() }
    return remember(look, motionKey, beside, wear) { rig.show(look, motionKey, beside, wear, System.nanoTime()) }
}
