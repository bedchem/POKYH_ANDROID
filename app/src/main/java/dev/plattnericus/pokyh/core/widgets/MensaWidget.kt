package dev.plattnericus.pokyh.core.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.util.Fmt
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import java.io.File
import java.time.LocalDate

/** The next menu, as the card on Home: the dish with its photo beside it, and what else there is as rows under it. */
class MensaWidget : PokyhWidget<MenuSnapshot>() {
    override suspend fun read(bridge: WidgetDataBridge) = bridge.readMenu()
    override fun ownerOf(data: MenuSnapshot) = data.owner

    @Composable
    override fun Content(data: MenuSnapshot, now: Long) {
        val size = LocalSize.current
        val t = I18n.s.widget
        val route = PokyhDestinations.MENSA
        if (data.generatedAtEpochMs == 0L) return NeverOpened(Tones.butter, route)
        val meal = WidgetRules.meal(data, WidgetRules.timeOf(now)) ?: return Quiet(t.noMenu, Tones.butter, route, data.owner, Poses.calm)
        val lead = WidgetRules.lead(meal)
        val others = meal.dishes.filter { it !== lead }
        val plates = others.any { it.photo != null }
        val day = dayLabel(LocalDate.parse(meal.date))
        val room = room()
        Surface(Tones.card, route, data.owner) {
            if (room == Room.Strip) {
                val side = minOf(size.height - 20.dp, 56.dp)
                Strip(size, start = side + 12.dp) { words ->
                    Plate(lead, side)
                    Across(12.dp)
                    Two(lead.name, day, Tones.card.ink, Tones.card.soft, words, size.height - 6.dp, size = 15f, weight = 800, whole = true)
                }
            } else {
                val pad = if (room == Room.Wide) 14.dp else padOf(size)
                val width = size.width - pad * 2
                val height = size.height - pad * 2
                when (room) {
                    Room.Small -> Box(GlanceModifier.fillMaxSize().padding(pad)) { Upright(day, lead, DpSize(width, height)) }
                    Room.Tall -> Column(GlanceModifier.fillMaxSize().padding(pad)) {
                        val low = if (others.isEmpty()) 0.dp else minOf(ROW * others.size, height * 0.44f)
                        Upright(day, lead, DpSize(width, height - low - if (others.isEmpty()) 0.dp else AIR))
                        if (others.isNotEmpty()) {
                            Gap(AIR)
                            Stack(others, low, LEAST, ROW) { dish, each -> Other(dish, plates, DpSize(width, each)) }
                        }
                    }
                    Room.Wide -> Column(GlanceModifier.fillMaxSize().padding(pad)) {
                        val under = others.isNotEmpty() && height >= 76.dp + AIR + LEAST
                        Lead(day, lead, DpSize(width, if (under) height - AIR - LEAST else height))
                        if (under) {
                            Gap(AIR)
                            // Side by side where one line has to do for all of them.
                            val beside = others.take(if (width >= 280.dp) 2 else 1)
                            val each = DpSize((width - 12.dp * (beside.size - 1)) / beside.size, LEAST)
                            Row { beside.forEachIndexed { i, dish -> if (i > 0) Across(12.dp); Other(dish, plates, each) } }
                        }
                    }
                    else -> Column(GlanceModifier.fillMaxSize()) {
                        val head = headHigh(false)
                        val free = size.height - head - 4.dp - pad
                        val top = if (others.isEmpty()) minOf(free, 150.dp) else minOf(maxOf(free - AIR - ROW * others.size, free * 0.42f), 128.dp)
                        Head(t.mensa, day, size.width)
                        Column(GlanceModifier.padding(start = PAD, top = 4.dp)) {
                            Lead("", lead, DpSize(size.width - PAD * 2, top))
                            if (others.isNotEmpty()) {
                                Gap(AIR)
                                Stack(others, free - top - AIR, LEAST, ROW) { dish, each -> Other(dish, plates, DpSize(size.width - PAD * 2, each)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Between the dish and the others; a row of them, and how low it may get. */
private val AIR = 8.dp
private val ROW = 52.dp
private val LEAST = 40.dp

class MensaWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MensaWidget()
}

/** The dish's photo once it is on this phone; it is fetched while the widget is already there without it. */
@Composable
internal fun dishPhoto(url: String?): File? {
    val context = LocalContext.current
    if (url == null) return null
    val photo by produceState(DishPhotos.kept(context, url), url) { if (value == null) value = DishPhotos.fetch(context, url) }
    return photo
}

/** A dish's photo, square and rounded; the canteen's sign until there is one. */
@Composable
internal fun Plate(dish: MenuDishSnapshot, side: Dp) {
    val radius = (side * 0.22f).coerceIn(9.dp, 20.dp)
    // A photo needs no more than two pixels per dp; a widget may only carry so much.
    val fine = minOf(LocalLook.current.density, 2f)
    val picture = dishPhoto(dish.photo)?.let { WidgetPaint.photo(it, (side.value * fine).toInt(), (side.value * fine).toInt(), radius.value * fine) }
    if (picture != null) Image(ImageProvider(picture), null, GlanceModifier.size(side), ContentScale.FillBounds)
    else Box(GlanceModifier.size(side).filled(Tones.butter.fill, radius), contentAlignment = Alignment.Center) { Glyph(PokyhIcons.mensa, Tones.butter.ink, side * 0.42f) }
}

/** The dish with its photo beside it. */
@Composable
private fun Lead(day: String, dish: MenuDishSnapshot, size: DpSize) {
    val side = minOf(size.height, size.width * 0.4f, 128.dp)
    val words = size.width - side - 14.dp
    val line = highOf(SMALL)
    // The name first, two lines of it; the rest as far as there is room.
    var free = size.height - highOf(15f) * 2
    fun room(wanted: Boolean, high: Dp): Boolean = (wanted && free >= high).also { if (it) free -= high }
    val first = room(day.isNotEmpty(), line)
    val stars = room(dish.ratings > 0, line + 5.dp)
    val extras = room(dish.extras.isNotEmpty(), line)
    Row(GlanceModifier.width(size.width).height(size.height), verticalAlignment = Alignment.CenterVertically) {
        Plate(dish, side)
        Across(14.dp)
        Column(GlanceModifier.width(words)) {
            if (first) Say(day, SMALL, Tones.card.soft, 500, words)
            SayFitting(dish.name, listOf(18f, 17f, 16f, 15f, 14f, 13f), Tones.card.ink, 800, words, lines = 2, high = highOf(15f) * 2 + free)
            if (extras) Say(dish.extras, SMALL, Tones.card.soft, 500, words)
            if (stars) {
                Gap(5.dp)
                Stars(dish)
            }
        }
    }
}

/** The same where there is no room beside the photo: the words under it. */
@Composable
private fun Upright(day: String, dish: MenuDishSnapshot, size: DpSize) {
    val line = highOf(SMALL)
    val side = minOf(size.height - line - highOf(16f) * 2 - 6.dp, size.width * 0.62f, 104.dp)
    val shown = side >= 30.dp
    Column(GlanceModifier.width(size.width).height(size.height)) {
        if (shown) Row(GlanceModifier.fillMaxWidth()) {
            Plate(dish, side)
            Spacer(GlanceModifier.defaultWeight())
            if (dish.ratings > 0 && size.width - side >= starsWidth(dish) + 6.dp) Stars(dish, votes = false)
        }
        Spacer(GlanceModifier.defaultWeight())
        Say(day, SMALL, Tones.card.soft, 500, size.width)
        SayFitting(dish.name, listOf(19f, 18f, 17f, 16f, 15f, 14f, 13f), Tones.card.ink, 800, size.width, lines = 2, high = size.height - line - if (shown) side + 4.dp else 0.dp)
    }
}

private const val SMALL = 12.5f
private val star = same(Brand.star)

@Composable
private fun starsWidth(dish: MenuDishSnapshot): Dp = widthOf(Fmt.fixed(dish.rating, 1), SMALL, 700) + 19.dp

@Composable
private fun Stars(dish: MenuDishSnapshot, votes: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Glyph(PokyhIcons.starFilled, star, 14.dp)
        Across(4.dp)
        Say(Fmt.fixed(dish.rating, 1), SMALL, Tones.card.ink, 700, 60.dp)
        if (votes) {
            Across(4.dp)
            Say("(${dish.ratings})", SMALL, Tones.card.soft, 500, 60.dp)
        }
    }
}

/** One of the others, as the rows on Home's card. */
@Composable
private fun Other(dish: MenuDishSnapshot, plates: Boolean, size: DpSize) {
    val side = minOf(size.height - 4.dp, 44.dp)
    val words = size.width - if (plates) side + 10.dp else 0.dp
    Row(GlanceModifier.width(size.width).height(size.height), verticalAlignment = Alignment.CenterVertically) {
        if (plates) {
            Plate(dish, side)
            Across(10.dp)
        }
        Two(dish.name, dish.extras, Tones.card.ink, Tones.card.soft, words, size.height, size = 14f, weight = 600, whole = true)
    }
}
