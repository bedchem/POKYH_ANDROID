package dev.plattnericus.pokyh.core.images

/**
 * Dish photos at the size they are drawn, as the website asks for them (pokyh-frontend
 * lib/dish-image.ts). The API serves POKYH's own photos (GET /dishes/:id/image, 1254 px square)
 * also as smaller copies (?w=96, 192, 384, 768); loading the whole picture for every 36dp thumbnail
 * made the Mensa slow to fill. Photos from anywhere else are left as they are.
 * The API's links carry the photo's version (?v=…): the size goes after it.
 *
 * Preloading ([ImagePrefetcher]) must ask for the same address the screen draws, since the image
 * cache keeps a picture by its address: so both go through [url] with these sizes.
 */
object DishImages {
    private val own = Regex("""/dishes/[^/?#]+/image(?:\?v=\d+)?$""")
    private val widths = listOf(96, 192, 384, 768)

    /** A row in the plan, a chip, a thumbnail on Home. */
    const val PLATE = 192

    /** The large photo on Home and in the widgets. */
    const val CARD = 384

    /** The next dish, the dish page. */
    const val TABLE = 768

    /** The addresses of the photo's smaller copies than [px], the largest first: what a page may have drawn already. */
    fun smaller(url: String, px: Int): List<String> =
        if (own.containsMatchIn(url)) widths.filter { it < px }.asReversed().mapNotNull { url(url, it) } else emptyList()

    /** The photo at least [px] wide, as small as the API has it; the original past 768. */
    fun url(url: String?, px: Int): String? {
        if (url.isNullOrBlank() || !own.containsMatchIn(url)) return url
        val w = widths.firstOrNull { it >= px } ?: return url
        return "$url${if ('?' in url) '&' else '?'}w=$w"
    }
}
