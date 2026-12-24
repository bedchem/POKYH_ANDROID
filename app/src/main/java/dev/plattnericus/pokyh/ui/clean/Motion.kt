package dev.plattnericus.pokyh.ui.clean

import dev.plattnericus.pokyh.core.util.Ease

// How things in a clean drawing move: the CSS keyframes and transitions of the website
// (app/stylized.css), on soft curves, never in steps.

/** Where something is while it moves: shifted, turned, slanted and scaled about its origin, and how visible. */
internal class Placing {
    var ox = 0f; var oy = 0f
    var x = 0f; var y = 0f
    var turn = 0f; var skew = 0f
    var sx = 1f; var sy = 1f
    var alpha = 1f

    fun reset() {
        ox = 0f; oy = 0f; x = 0f; y = 0f; turn = 0f; skew = 0f; sx = 1f; sy = 1f; alpha = 1f
    }

    fun set(k: Key) { x = k.x; y = k.y; turn = k.turn; skew = k.skew; sx = k.sx; sy = k.sy }

    fun between(a: Key, b: Key, t: Float) {
        x = a.x + (b.x - a.x) * t
        y = a.y + (b.y - a.y) * t
        turn = a.turn + (b.turn - a.turn) * t
        skew = a.skew + (b.skew - a.skew) * t
        sx = a.sx + (b.sx - a.sx) * t
        sy = a.sy + (b.sy - a.sy) * t
    }
}

internal interface Mover {
    /**
     * Puts into [out] where it is at [now] (nanoseconds), having begun at [from]; [still] where it
     * stands when nothing may move. Returns when it changes next: [now] while it moves,
     * [Long.MAX_VALUE] once it never will.
     */
    fun move(now: Long, from: Long, still: Boolean, out: Placing): Long
}

/** A keyframe's transform, at [at] of the way; [ease] leads on to the next one. */
internal class Key(
    val at: Float = 0f, val x: Float = 0f, val y: Float = 0f, val turn: Float = 0f, val skew: Float = 0f,
    val sx: Float = 1f, val sy: Float = sx, val ease: Ease? = null,
) {
    fun same(o: Key) = x == o.x && y == o.y && turn == o.turn && skew == o.skew && sx == o.sx && sy == o.sy
}

/** A keyframe's opacity. */
internal class Fade(val at: Float, val alpha: Float)

/** A CSS animation: once (and it stays as it ended) or over and over. */
internal class Motion(
    private val seconds: Float,
    private val keys: List<Key> = emptyList(),
    private val fades: List<Fade> = emptyList(),
    private val ease: Ease = Ease.EaseInOut,
    private val ox: Float = 0f,
    private val oy: Float = 0f,
    private val alternate: Boolean = false,
    private val once: Boolean = false,
    /** Seconds until it starts; below zero it is already under way. */
    private val delay: Float = 0f,
    /** Its opacity before it starts. */
    private val before: Float = 1f,
    /** Where it stands when nothing may move. */
    private val rest: Key = NONE,
    private val restAlpha: Float = 1f,
) : Mover {
    fun late(seconds: Float) = Motion(this.seconds, keys, fades, ease, ox, oy, alternate, once, seconds, before, rest, restAlpha)

    override fun move(now: Long, from: Long, still: Boolean, out: Placing): Long {
        out.ox = ox
        out.oy = oy
        if (still) {
            out.set(rest)
            out.alpha = restAlpha
            return Long.MAX_VALUE
        }
        // A frame's time can lie a little before the moment it was asked for.
        val t = maxOf(0L, now - from) / 1e9 - delay
        if (t < 0) {
            // As `both` has it for what runs once: already where it will start.
            if (once) { keys.firstOrNull()?.let(out::set); out.alpha = fades.firstOrNull()?.alpha ?: 1f } else out.alpha = before
            return from + (delay * 1e9).toLong()
        }
        val rounds = t / seconds
        if (once && rounds >= 1) {
            keys.lastOrNull()?.let(out::set)
            out.alpha = fades.lastOrNull()?.alpha ?: 1f
            return Long.MAX_VALUE
        }
        val round = rounds.toLong()
        val back = alternate && round % 2 == 1L
        val p = (rounds - round).toFloat().let { if (back) 1 - it else it }
        // Standing still for a while: until where?
        var until = 1f
        if (keys.isNotEmpty()) {
            val i = segment(p) { keys.getOrNull(it)?.at }
            val a = keys[i]
            val b = keys.getOrElse(i + 1) { a }
            if (a.same(b)) { out.set(a); until = minOf(until, if (back) a.at else b.at) } else {
                out.between(a, b, (a.ease ?: ease)(((p - a.at) / (b.at - a.at)).toDouble()).toFloat())
                until = p
            }
        }
        if (fades.isNotEmpty()) {
            val i = segment(p) { fades.getOrNull(it)?.at }
            val a = fades[i]
            val b = fades.getOrElse(i + 1) { a }
            if (a.alpha == b.alpha) { out.alpha = a.alpha; until = minOf(until, if (back) a.at else b.at) } else {
                out.alpha = a.alpha + (b.alpha - a.alpha) * ease(((p - a.at) / (b.at - a.at)).toDouble()).toFloat()
                until = p
            }
        }
        if (back || until <= p) return now
        return from + (((round + until) * seconds + delay) * 1e9).toLong()
    }

    private inline fun segment(p: Float, at: (Int) -> Float?): Int {
        var i = 0
        while (true) {
            val next = at(i + 1) ?: return i
            if (p < next) return i
            i++
        }
    }

    companion object {
        val NONE = Key()
    }
}

/** A CSS transition: glides to wherever it is told to go next. [alpha] is its opacity there. */
internal class Joint(private val seconds: Float, private val ease: Ease) : Mover {
    private var a = Motion.NONE
    private var b: Key? = null
    private var alphaA = 1f
    private var alphaB = 1f
    private var began = 0L
    private val here = Placing()

    /** [glide] off: it is there at once. */
    fun go(to: Key, now: Long, glide: Boolean = true, alpha: Float = 1f) {
        val old = b
        if (old != null && old.same(to) && alphaB == alpha && glide) return
        if (old == null || !glide) {
            a = to
            alphaA = alpha
            began = 0L
        } else {
            here.reset()
            move(now, 0L, false, here)
            a = Key(x = here.x, y = here.y, turn = here.turn, sx = here.sx, sy = here.sy)
            alphaA = here.alpha
            began = now
        }
        b = to
        alphaB = alpha
    }

    override fun move(now: Long, from: Long, still: Boolean, out: Placing): Long {
        val to = b ?: return Long.MAX_VALUE
        val t = (now - began) / 1e9 / seconds
        if (still || began == 0L || t >= 1) {
            out.set(to)
            out.alpha = alphaB
            return Long.MAX_VALUE
        }
        val p = ease(t.coerceAtLeast(0.0)).toFloat()
        out.between(a, to, p)
        out.alpha = alphaA + (alphaB - alphaA) * p
        return now
    }
}
