package dev.plattnericus.pokyh.core.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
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
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import java.io.File
import java.time.LocalDate

/** The next menu: its photo over the whole tile, the day and the dishes on it. */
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
        val others = meal.dishes.filter { it != lead }
        val day = dayLabel(LocalDate.parse(meal.date))
        val photo = dishPhoto(meal.photo)
        val listed = others.isNotEmpty() && (room() == Room.Wide || room() == Room.Large || room() == Room.Tall)
        when {
            // The photo over everything, white words where it is dark.
            photo != null && !listed -> Tile(Tones.butter, route, data.owner, padding = 0.dp, behind = { Photo(photo, size.width, size.height, Corners.All, shaded = true) }) {
                OnPhoto(day, lead, others.size, size.width, size.height)
            }
            photo != null && room() == Room.Wide -> Tile(Tones.butter, route, data.owner, padding = 0.dp) {
                val left = size.width * 0.5f
                Row(GlanceModifier.fillMaxSize()) {
                    Box(GlanceModifier.width(left).fillMaxHeight()) {
                        Photo(photo, left, size.height, Corners.Start, shaded = true)
                        OnPhoto(day, lead, 0, left, size.height)
                    }
                    Others(others, size.width - left, size.height)
                }
            }
            photo != null -> Tile(Tones.butter, route, data.owner, padding = 0.dp) {
                val top = (size.height * 0.58f).coerceAtMost(size.height - 74.dp)
                Column(GlanceModifier.fillMaxSize()) {
                    Box(GlanceModifier.fillMaxWidth().height(top)) {
                        Photo(photo, size.width, top, Corners.Top, shaded = true)
                        OnPhoto(day, lead, 0, size.width, top)
                    }
                    Others(others, size.width, size.height - top)
                }
            }
            room() == Room.Strip -> Tile(Tones.butter, route, data.owner, padding = 0.dp) {
                Row(GlanceModifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Round(PokyhIcons.mensa, Tones.butter, 42.dp)
                    Across(11.dp)
                    Column {
                        Say(day, 12f, Tones.butter.soft, 700, size.width - 81.dp)
                        Say(lead, 15f, Tones.butter.ink, 800, size.width - 81.dp)
                    }
                }
            }
            else -> Tile(
                Tones.butter, route, data.owner,
                behind = { Box(GlanceModifier.fillMaxSize().padding(end = 10.dp), contentAlignment = Alignment.BottomEnd) { Mascot(Poses.happy, minOf(size.width * 0.34f, size.height * 0.36f, 92.dp)) } },
            ) {
                val width = size.width - PAD * 2
                Column(GlanceModifier.fillMaxSize()) {
                    Pill(day, Tones.butter, width = width)
                    Gap(9.dp)
                    SayFitting(lead, if (room() == Room.Small) listOf(20f, 18f, 16f) else listOf(25f, 22f, 19f), Tones.butter.ink, 800, width, lines = 2)
                    Gap(5.dp)
                    val beside = width - minOf(size.width * 0.34f, 92.dp)
                    Stack(others, if (room() == Room.Small) 1 else 4, 3.dp) { Say(it, 12.5f, Tones.butter.soft, 600, beside) }
                }
            }
        }
    }
}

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

internal enum class Corners { All, Start, Top }

@Composable
internal fun Photo(file: File, width: Dp, height: Dp, corners: Corners, shaded: Boolean, radius: Dp = 28.dp) {
    val density = LocalLook.current.density
    val r = radius.value * density
    val radii = when (corners) {
        Corners.All -> FloatArray(8) { r }
        Corners.Start -> floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
        Corners.Top -> floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
    }
    // A photo needs no more than two pixels per dp; a widget may only carry so much.
    val fine = minOf(density, 2f) / density
    val picture = WidgetPaint.photo(file, (width.value * density * fine).toInt(), (height.value * density * fine).toInt(), FloatArray(8) { radii[it] * fine }, shaded) ?: return
    Image(ImageProvider(picture), null, GlanceModifier.width(width).height(height), ContentScale.FillBounds)
}

private val White = Tone(same(Color.Black), same(Color.White), same(Color.White.copy(alpha = 0.84f)))

@Composable
internal fun OnPhoto(day: String, dish: String, more: Int, width: Dp, height: Dp) {
    val low = height < 108.dp
    val pad = if (low) 12.dp else 14.dp
    val inner = width - pad * 2
    Column(GlanceModifier.fillMaxSize().padding(pad)) {
        if (!low) Pill(day, White, fill = same(Color.Black.copy(alpha = 0.42f)), width = inner)
        Spacer(GlanceModifier.defaultWeight())
        if (low) Say(day, 11.5f, White.soft, 700, inner)
        val sizes = if (width > 230.dp) listOf(24f, 21f, 18f) else if (low) listOf(16f, 14f) else listOf(19f, 17f, 15f)
        SayFitting(dish, sizes, White.ink, 800, inner, lines = if (low) 1 else 2)
        if (more > 0 && !low) Say(I18n.s.widget.more(more), 12f, White.soft, 600, inner)
    }
}

@Composable
private fun Others(dishes: List<String>, width: Dp, height: Dp) {
    val inner = width - 28.dp
    val lines = if (width < 200.dp && height > 130.dp) 2 else 1
    val each = if (lines == 2) 40.dp else 25.dp
    Box(GlanceModifier.width(width).height(height).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
        Stack(dishes, ((height - 20.dp).value / each.value).toInt().coerceAtLeast(1), 7.dp) { Say(it, 13.5f, Tones.butter.ink, 700, inner, lines = lines) }
    }
}
