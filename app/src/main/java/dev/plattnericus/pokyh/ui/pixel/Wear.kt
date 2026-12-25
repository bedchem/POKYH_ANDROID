package dev.plattnericus.pokyh.ui.pixel

import kotlin.math.floor

/**
 * What the mascot wears — the web frontend's `components/pixel/collectibles.ts` (WEAR_ART): hats
 * and shades in the mascot's own 40 × 37 pixels, drawn over it. The head's top is near row 1, so
 * a hat reaches up into negative rows. Each one is drawn once and kept.
 */
object Wear {
    enum class Item { PartyHat, GradCap, Crown, Shades, SantaHat }

    private fun p(x: Int, y: Int) = Pt(x, y)

    private val cache = HashMap<Item, Sprite>()

    fun sprite(item: Item): Sprite = cache.getOrPut(item) {
        val s = Sprite()
        when (item) {
            Item.PartyHat -> {
                val cone = ArrayList<Pt>()
                for (y in -11..1) {
                    val half = floor((y + 12) / 2.4).toInt()
                    val cx = 21 - jsRound(y * 0.09)
                    for (x in cx - half..cx + half) cone.add(p(x, y))
                }
                s.mass(cone, "ld", deep = true)
                for (c in cone) if ((c.x - c.y) % 4 == 0) s.set(c.x, c.y, "lb2")
                s.mass(disc(22.5, -12.0, 1.8), "gd")
            }
            Item.GradCap -> {
                s.mass(rect(14, -2, 13, 4), "ik", deep = true)
                val board = ArrayList<Pt>()
                for (y in -6..-3) for (x in 9 - (y + 6)..31 - (y + 6)) board.add(p(x, y + if (x > 24) 0 else if (x < 16) 1 else 0))
                s.mass(board, "ik", deep = true)
                s.set(20, -5, "gd3")
                s.fill(listOf(p(21, -5), p(24, -4), p(27, -4), p(29, -3), p(30, -2), p(30, -1), p(30, 0), p(30, 1)), "gd2")
                    .fill(listOf(p(29, 2), p(30, 2), p(31, 2), p(30, 3)), "gd3")
            }
            Item.Crown -> {
                val band = rect(13, -3, 15, 4).map { (x, y) -> p(x, y + if (x < 17) 1 else if (x > 24) -1 else 0) }
                val points = listOf(
                    p(13, -5), p(13, -4), p(14, -4), p(19, -7), p(20, -7), p(20, -6), p(19, -6), p(19, -5), p(20, -5),
                    p(19, -4), p(20, -4), p(26, -7), p(27, -7), p(27, -6), p(26, -6), p(26, -5), p(27, -5),
                )
                s.mass(band + points, "gd", deep = true)
                s.set(16, -1, "rd3").set(20, -2, "wt3").set(24, -3, "lc3").set(19, -7, "gd4")
            }
            Item.SantaHat -> s.paste(santaHatSprite(), 21, -7)
            Item.Shades -> {
                s.fill(line(5, 15, 11, 13) + line(29, 11, 35, 9), "ik2")
                s.mass(soft(10, 9, 9, 6, 2.0), "ik", outline = false)
                s.mass(soft(20, 8, 9, 6, 2.0), "ik", outline = false)
                s.fill(rect(18, 10, 3, 1), "ik2")
                s.fill(listOf(p(12, 10), p(13, 10), p(12, 11)), "pp4").fill(listOf(p(22, 9), p(23, 9), p(22, 10)), "pp4")
            }
        }
        s
    }
}
