package dev.plattnericus.pokyh.ui.clean

import dev.plattnericus.pokyh.core.util.Ease

// The motions of the scenes and icons — `cl-*` and `ci-*` in the website's app/stylized.css, by
// the same names, with the same numbers. Lengths are the drawings' units, times are seconds.

private val DROP = Ease(0.5, 0.0, 0.8, 0.6)
private val RISE = Ease(0.2, 0.5, 0.5, 1.0)
private val REACH = Ease(0.45, 0.0, 0.25, 1.0)

internal object Cl {
    /** The calendar keeps still; the cross fades in, stays and fades out. An answer in the chat does the same. */
    val cross = Motion(6f, fades = listOf(Fade(0f, 0f), Fade(0.04f, 0f), Fade(0.16f, 1f), Fade(0.86f, 1f), Fade(0.98f, 0f), Fade(1f, 0f)))

    val snow = Motion(
        8f, ease = Ease.Linear, rest = Key(y = 24f),
        keys = listOf(Key(0f, 0f, -4f), Key(0.5f, 2.5f, 34f), Key(1f, 0f, 72f)),
        fades = listOf(Fade(0f, 0f), Fade(0.12f, 1f), Fade(0.88f, 1f), Fade(1f, 0f)),
    )
    val flight = Motion(9f, listOf(Key(0f), Key(0.3f, -6f, 6f), Key(0.65f, 5f, 10f), Key(1f)))
    val wing = Motion(0.9f, listOf(Key(0f), Key(1f, sx = 0.55f, sy = 1f)), alternate = true)
    val shore = Motion(5f, listOf(Key(0f, sx = 0.97f, sy = 0.9f), Key(1f, sx = 1.05f, sy = 1.1f)), ox = 96f, oy = 90f, alternate = true)
    /** Summer: a breeze in the umbrella. */
    val breeze = Motion(4.2f, listOf(Key(0f, turn = -2.5f), Key(1f, turn = 3f)), ox = 86f, oy = 82f, alternate = true)
    val rays = Motion(40f, listOf(Key(0f), Key(1f, turn = 360f)), ease = Ease.Linear)
    val cloud = Motion(14f, listOf(Key(0f, -12f), Key(1f, 40f)), alternate = true)
    val leaf = Motion(
        8f, ease = Ease.Linear, rest = Key(y = 24f),
        keys = listOf(Key(0f, 0f, -6f), Key(0.35f, 5f, 14f), Key(0.62f, -3f, 32f), Key(1f, 3f, 56f)),
        fades = listOf(Fade(0f, 0f), Fade(0.12f, 1f), Fade(0.88f, 1f), Fade(1f, 0f)),
    )
    val fan = Motion(4.6f, listOf(Key(0f, turn = -4f), Key(1f, turn = 3f)), ox = 80f, oy = 70f, alternate = true)
    val there = Motion(4.8f, listOf(Key(0f, -6f), Key(1f, 6f)), alternate = true)
    val back = Motion(4.8f, listOf(Key(0f, 6f), Key(1f, -6f)), alternate = true)
    val breath = Motion(3.6f, listOf(Key(0f), Key(1f, sx = 1f, sy = 1.025f)), ox = 72f, oy = 90f, alternate = true)
    val z = Motion(
        5.1f, before = 0f,
        keys = listOf(Key(0f, -3f, 5f), Key(1f, 4f, -6f)),
        fades = listOf(Fade(0f, 0f), Fade(0.2f, 1f), Fade(0.6f, 1f), Fade(1f, 0f)),
    )
    val bell = Motion(5f, listOf(Key(0f), Key(0.06f, turn = 9f), Key(0.14f, turn = -8f), Key(0.22f, turn = 6f), Key(0.3f, turn = -4f), Key(0.38f, turn = 2f), Key(0.46f), Key(1f)), ox = 80f, oy = 12f)
    val clapper = Motion(5f, listOf(Key(0f), Key(0.09f, turn = -9f), Key(0.17f, turn = 8f), Key(0.25f, turn = -6f), Key(0.33f, turn = 4f), Key(0.41f, turn = -2f), Key(0.5f), Key(1f)), ox = 80f, oy = 30f)
    val plug = Motion(4.4f, listOf(Key(0f), Key(0.14f), Key(0.42f, 9f), Key(0.56f, 9f), Key(1f)), ease = REACH)
    val spark = Motion(4.4f, ease = Ease.EaseOut, before = 0f, fades = listOf(Fade(0f, 0f), Fade(0.38f, 0f), Fade(0.45f, 1f), Fade(0.54f, 1f), Fade(0.64f, 0f), Fade(1f, 0f)))
    val lens = Motion(9f, listOf(Key(0f, -6f, -8f), Key(0.28f, 26f, -10f), Key(0.52f, 22f, 6f), Key(0.76f, -4f, 7f), Key(1f, -6f, -8f)))
    /** What the glass shows, 1.6 times as large: it runs against the glass, so the writing in it stays over the writing on the page. */
    val under = Motion(9f, listOf(Key(0f, 9.6f, 12.8f), Key(0.28f, -41.6f, 16f), Key(0.52f, -35.2f, -9.6f), Key(0.76f, 6.4f, -11.2f), Key(1f, 9.6f, 12.8f)))
    val shackle = Motion(4.6f, listOf(Key(0f), Key(0.3f), Key(0.44f, 0f, -6f), Key(0.82f, 0f, -6f), Key(1f)))

    /** The tumbleweed crosses in nine seconds: in from the left, down at 30, 50 and 66 %, out to the right; it turns as far as it rolls. */
    val roll = Motion(9f, listOf(Key(0f, -28f), Key(0.82f, 182f), Key(1f, 182f)), ease = Ease.Linear, rest = Key(x = 40f))
    val hop = Motion(
        9f, ease = Ease.Css, oy = 88.5f,
        keys = listOf(
            Key(0f, 0f, -16f, ease = DROP),
            Key(0.09f, sx = 1.07f, sy = 0.92f, ease = RISE),
            Key(0.19f, 0f, -25f, ease = DROP),
            Key(0.3f, sx = 1.08f, sy = 0.9f, ease = RISE),
            Key(0.4f, 0f, -17f, ease = DROP),
            Key(0.5f, sx = 1.06f, sy = 0.93f, ease = RISE),
            Key(0.58f, 0f, -10f, ease = DROP),
            Key(0.66f, sx = 1.04f, sy = 0.95f, ease = RISE),
            Key(0.76f, 0f, -14f),
            Key(1f, 0f, -14f),
        ),
    )
    private val far = listOf(0f, 0.19f, 0.4f, 0.76f, 1f)
    private val shadeAt = listOf(0f, 0.09f, 0.19f, 0.3f, 0.4f, 0.5f, 0.66f, 0.76f, 1f)
    val shade = Motion(
        9f, oy = 84f,
        keys = shadeAt.map { Key(it, sx = if (it in far) 0.55f else 1f, sy = 1f) },
        fades = shadeAt.map { Fade(it, if (it in far) 0.5f else 1f) },
    )
    val dust = Motion(
        9f, ease = Ease.EaseOut, before = 0f, restAlpha = 0f,
        keys = listOf(Key(0f, -4f, 1f, sx = 0.5f), Key(0.09f, 8f, -4f, sx = 1.15f), Key(1f)),
        fades = listOf(Fade(0f, 1f), Fade(0.09f, 0f), Fade(1f, 0f)),
    )
    /** x is how far the dash is shifted along the line. */
    val gust = Motion(
        4.5f, ease = Ease(0.35, 0.0, 0.6, 1.0), before = 0f, restAlpha = 0f,
        keys = listOf(Key(0f, 57f), Key(0.46f, -102f), Key(1f, -102f)),
        fades = listOf(Fade(0f, 0f), Fade(0.06f, 0.75f), Fade(0.36f, 0.75f), Fade(0.46f, 0f), Fade(1f, 0f)),
    )
    val turn = Motion(9f, listOf(Key(0f), Key(0.82f, turn = 760f), Key(1f, turn = 760f)), ease = Ease.Linear)
    val dot = Motion(1.8f, fades = listOf(Fade(0f, 0.35f), Fade(0.25f, 1f), Fade(0.6f, 0.35f), Fade(1f, 0.35f)))
    val signal = Motion(7f, listOf(Key(0f, turn = 90f), Key(0.12f, turn = 90f), Key(0.26f), Key(0.84f), Key(1f, turn = 90f)), ease = REACH, ox = 100.5f, oy = 46f)
    val steam = Motion(
        3.2f, oy = 4f, alternate = true,
        keys = listOf(Key(0f, 0f, 1.5f, skew = -5f), Key(1f, 0f, -1.5f, skew = 6f, sx = 1f, sy = 1.06f)),
        fades = listOf(Fade(0f, 0.5f), Fade(1f, 1f)),
    )

    /** Icons keep still; now and then a light passes over them. */
    val sweep = Motion(8f, listOf(Key(0f, -34f), Key(0.82f, -34f), Key(0.96f, 52f), Key(1f, 52f)), ease = Ease(0.4, 0.0, 0.3, 1.0), restAlpha = 0f)

    /** A bubble appearing, from its tail. */
    fun pop(x: Float, y: Float) = Motion(0.32f, listOf(Key(0f, sx = 0.7f), Key(1f)), listOf(Fade(0f, 0f), Fade(1f, 1f)), Ease(0.2, 1.3, 0.4, 1.0), ox = x, oy = y, once = true)
}
