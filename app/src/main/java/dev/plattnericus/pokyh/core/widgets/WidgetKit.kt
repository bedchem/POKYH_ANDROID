package dev.plattnericus.pokyh.core.widgets

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.background
import androidx.glance.color.ColorProvider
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
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import dagger.hilt.android.EntryPointAccessors
import dev.plattnericus.pokyh.R
import dev.plattnericus.pokyh.core.art.ArtStyle
import dev.plattnericus.pokyh.core.notifications.NotificationRoute
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.DarkPokyhColors
import dev.plattnericus.pokyh.ui.theme.DecorativeTone
import dev.plattnericus.pokyh.ui.theme.LightPokyhColors
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.first

// What the home screen widgets are made of: the coloured tiles of Home and School, the app's neutral
// cards with their rows, the timetable's cells, its typeface and icons, and the mascot where there is
// nothing to show. Small ones are one of the app's tiles; with more room, a card with such a tile and
// the rows of the page on it. A launcher can't load an app's font, so the words are drawn (WidgetPaint)
// and tinted; that way they still follow the phone's light and dark by themselves.
//
// Nothing here has a height it was only guessed to need: what stands above and below each other shares
// out the height there is (highOf), so no size a widget can be pulled to makes two things meet. The
// debug gallery proves it (--ez check true).

internal fun Context.widgetGraph(): WidgetEntryPoint = EntryPointAccessors.fromApplication(applicationContext, WidgetEntryPoint::class.java)

/** What a widget draws with: the account's drawing style, and whether the phone is dark right now. */
internal class WidgetLook(val context: Context, val art: ArtStyle) {
    val density: Float = context.resources.displayMetrics.density
    val dark: Boolean = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
}

internal suspend fun Context.widgetLook(owner: String): WidgetLook =
    WidgetLook(this, widgetGraph().preferences().artMemory.first().shown(owner.ifEmpty { null }))

internal val LocalLook = staticCompositionLocalOf<WidgetLook> { error("no WidgetLook") }

@Composable
internal fun Widget(look: WidgetLook, content: @Composable () -> Unit) = CompositionLocalProvider(LocalLook provides look, content = content)

// ── Colours ─────────────────────────────────────────────────────────────────

/** A colour by day and by night, and how much of it. */
internal data class Hue(val day: Color, val night: Color, val part: Float = 1f) {
    val provider: ColorProvider = ColorProvider(day = day.copy(alpha = part), night = night.copy(alpha = part))

    /** For a white picture. Always in full, [part] goes into the picture's own alpha: a see-through tint would let the white under it through. */
    val tint: ColorFilter = ColorFilter.tint(ColorProvider(day = day, night = night))
    fun alpha(a: Float) = copy(part = part * a)
}

internal fun same(color: Color) = Hue(color, color)

/** A tile: what it is filled with, its words, and the softer ones. */
internal class Tone(val fill: Hue, val ink: Hue, val soft: Hue = ink.alpha(0.78f)) {
    /** What a button or a small word on it lies on: as on the app's tiles. */
    val button: Hue = ink.alpha(0.14f)
}

internal object Tones {
    fun of(tone: (Boolean) -> DecorativeTone) = Tone(Hue(tone(false).fill, tone(true).fill), Hue(tone(false).ink, tone(true).ink))

    val periwinkle = of(PokyhDecorative::periwinkle)
    val butter = of(PokyhDecorative::butter)
    val sage = of(PokyhDecorative::sage)
    val blush = of(PokyhDecorative::blush)

    /** A card of the app: rows and the timetable's cells lie on it. */
    val card = Tone(
        Hue(LightPokyhColors.card, DarkPokyhColors.card),
        Hue(LightPokyhColors.textPrimary, DarkPokyhColors.textPrimary),
        Hue(LightPokyhColors.textSecondary, DarkPokyhColors.textSecondary),
    )
    val faint = Hue(LightPokyhColors.textTertiary, DarkPokyhColors.textTertiary)

    /** The app's page, under tiles of their own. */
    val page = Hue(LightPokyhColors.bg, DarkPokyhColors.bg)

    val accent = same(Brand.accent)
    val good = Hue(Color(0xFF047857), Color(0xFF34D399))
    val bad = Hue(LightPokyhColors.dangerText, DarkPokyhColors.dangerText)
}

// ── Surfaces ────────────────────────────────────────────────────────────────

/** A tap opens the app on [route] in the account the widget shows, after the lock screen. */
@Composable
internal fun GlanceModifier.opens(route: String, owner: String): GlanceModifier =
    clickable(actionStartActivity(NotificationRoute.intent(LocalContext.current, route, owner.ifEmpty { null })))

/** Android 12 rounds a widget's parts itself; before it a drawn shape does. */
internal val ROUNDS: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

internal fun GlanceModifier.filled(hue: Hue, radius: Dp): GlanceModifier =
    if (ROUNDS) background(hue.provider).cornerRadius(radius)
    else background(ImageProvider(if (radius > 20.dp) R.drawable.widget_round_24 else if (radius > 11.dp) R.drawable.widget_round_16 else R.drawable.widget_round_8), hue.part, ContentScale.FillBounds, hue.tint)

/** The whole widget, its corners the launcher's own. */
internal fun GlanceModifier.outer(hue: Hue): GlanceModifier =
    if (ROUNDS) background(hue.provider).cornerRadius(android.R.dimen.system_app_widget_background_radius) else filled(hue, 24.dp)

/** The whole widget as one surface that opens [route]. What is in it reaches its edges. */
@Composable
internal fun Surface(tone: Tone, route: String, owner: String, content: @Composable () -> Unit) {
    Box(GlanceModifier.fillMaxSize().outer(tone.fill).opens(route, owner)) { content() }
}

/** Round what lies on a card, and between it; and how round that is, so that both curves run side by side. */
internal val EDGE = 8.dp
internal val BETWEEN = 6.dp
internal val INNER = 20.dp

/** From a tile's edge to its words: a little less where there is little of it. */
internal fun padOf(size: DpSize): Dp = if (size.width < 140.dp || size.height < 132.dp) 12.dp else 16.dp

internal val DISC = 30.dp
internal val TARGET = 48.dp

/** Whether a tile of [size] has room for its disc in the corner, beside what stands on its ground. */
internal fun hasDisc(size: DpSize): Boolean = size.width - padOf(size) * 2 >= 112.dp && size.height >= 118.dp

/** The disc in a tile's corner, a button of its own if it does something else than the tile. */
@Composable
internal fun Corner(size: DpSize, tone: Tone, icon: ImageVector = PokyhIcons.openTile, press: Press? = null) {
    val spare = if (press == null) 0.dp else (TARGET - DISC) / 2
    Box(GlanceModifier.fillMaxSize().padding(end = padOf(size) - 2.dp - spare, bottom = padOf(size) - 2.dp - spare), contentAlignment = Alignment.BottomEnd) {
        if (press == null) Disc(icon, tone.button, tone.ink) else Round(icon, tone.button, tone.ink, press)
    }
}

@Composable
private fun Disc(icon: ImageVector, fill: Hue, ink: Hue, says: String? = null) {
    Box(GlanceModifier.size(DISC).filled(fill, DISC / 2), contentAlignment = Alignment.Center) { Glyph(icon, ink, 15.dp, says = says) }
}

/** What a button says and opens. */
internal class Press(val says: String, val route: String, val owner: String)

/** A button: the disc, in a target one can hit. */
@Composable
internal fun Round(icon: ImageVector, fill: Hue, ink: Hue, press: Press) {
    Box(GlanceModifier.size(TARGET).opens(press.route, press.owner), contentAlignment = Alignment.Center) { Disc(icon, fill, ink, press.says) }
}

/**
 * The app's tile (PokyhFeatureTile) in [size]: what it is and how things stand on top, and on its
 * [ground], which is told how much room it has, what counts; the way on in the corner.
 */
@Composable
internal fun AppTile(
    title: String, note: String, tone: Tone, size: DpSize, icon: ImageVector = PokyhIcons.openTile, press: Press? = null,
    ground: @Composable (DpSize) -> Unit,
) {
    val pad = padOf(size)
    val inner = size.width - pad * 2
    val disc = hasDisc(size)
    Box(GlanceModifier.fillMaxSize()) {
        Column(GlanceModifier.fillMaxSize().padding(pad)) {
            SayFitting(title, listOf(17f, 15.5f, 14f, 12.5f), tone.ink, 700, inner)
            if (note.isNotEmpty()) Say(note, 12.5f, tone.soft, 500, inner)
            Spacer(GlanceModifier.defaultWeight())
            ground(DpSize(inner - if (disc) DISC + 6.dp else 0.dp, size.height - pad * 2 - highOf(17f) - (if (note.isEmpty()) 0.dp else highOf(12.5f)) - 4.dp))
        }
        if (disc) Corner(size, tone, icon, press)
    }
}

/** One row high: something at the start, and what is left for the words. */
@Composable
internal fun Strip(size: DpSize, start: Dp, content: @Composable (words: Dp) -> Unit) {
    val pad = if (size.height < 60.dp) 14.dp else 16.dp
    Row(GlanceModifier.fillMaxSize().padding(horizontal = pad), verticalAlignment = Alignment.CenterVertically) { content(size.width - pad * 2 - start) }
}

/** What a card lists and how things stand, as the headings on the app's pages, and one thing to do at the end. */
@Composable
internal fun Head(title: String, note: String, width: Dp, tone: Tone = Tones.card, act: (@Composable () -> Unit)? = null) {
    val words = width - PAD * 2 - if (act == null) 0.dp else TARGET - 6.dp
    Row(GlanceModifier.width(width).height(headHigh(act != null)).padding(start = PAD, end = 7.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(GlanceModifier.width(words)) {
            SayFitting(title, listOf(18f, 16f, 14f), tone.ink, 800, words)
            Say(note, 12.5f, tone.soft, 500, words)
        }
        Spacer(GlanceModifier.defaultWeight())
        act?.invoke()
    }
}

@Composable
internal fun headHigh(act: Boolean): Dp = maxOf(highOf(18f) + highOf(12.5f) + 6.dp, if (act) TARGET else 0.dp) + 8.dp

internal val PAD = 16.dp

/** How high each of [count] rows is in [high]: at least [least], at most [most], and always so that the last one seen ends where the room does. */
internal fun rowHigh(count: Int, high: Dp, least: Dp, most: Dp): Dp = (high / minOf((high / least).toInt().coerceAtLeast(1), count.coerceAtLeast(1))).coerceAtMost(most)

/** As many of [items] under each other as fit into [high]; the launcher takes no more than ten in one column. */
@Composable
internal fun <T> Stack(items: List<T>, high: Dp, least: Dp, most: Dp, row: @Composable (T, Dp) -> Unit) {
    val shown = items.take((high / least).toInt().coerceIn(1, 10))
    val each = rowHigh(shown.size, high, least, most)
    Column { shown.forEach { item -> Box(GlanceModifier.height(each), contentAlignment = Alignment.CenterStart) { row(item, each) } } }
}

/** [items] to scroll. */
@Composable
internal fun <T> Rows(items: List<T>, id: (T) -> Long, high: Dp, least: Dp, most: Dp, row: @Composable (T, Dp) -> Unit) {
    val each = rowHigh(items.size, high, least, most)
    // A little lower than its rows, which are rounded to pixels: nothing of the next one looks in from below.
    LazyColumn(GlanceModifier.fillMaxWidth().height(each * (high / each + 0.01f).toInt().coerceAtLeast(1) - 2.dp)) {
        items(items, itemId = id) { item -> Box(GlanceModifier.fillMaxWidth().height(each), contentAlignment = Alignment.CenterStart) { row(item, each) } }
    }
}

@Composable
internal fun Gap(height: Dp) = Spacer(GlanceModifier.height(height))

@Composable
internal fun Across(width: Dp) = Spacer(GlanceModifier.width(width))

// ── Words ───────────────────────────────────────────────────────────────────

/**
 * Words in the app's typeface, cut off with "…" at [width]. Emoji keep their colours: those lines are
 * left to the phone's own font, since a tinted picture would turn them into blots.
 */
@Composable
internal fun Say(
    text: String, size: Float, hue: Hue, weight: Int = 500, width: Dp, lines: Int = 1,
    modifier: GlanceModifier = GlanceModifier, struck: Boolean = false, silent: Boolean = false,
) {
    if (text.isEmpty() || width < 8.dp) return
    if (WidgetPaint.hasEmoji(text)) {
        Text(text, modifier, TextStyle(color = hue.provider, fontSize = size.sp, fontWeight = if (weight >= 650) FontWeight.Bold else FontWeight.Medium), maxLines = lines)
        return
    }
    val look = LocalLook.current
    val picture = WidgetPaint.words(look.context, text, size, weight, (width.value * look.density).toInt(), lines, struck)
    Image(
        ImageProvider(picture), if (silent) null else text, hue.part,
        modifier.size((picture.width / look.density).dp, (picture.height / look.density).dp),
        ContentScale.FillBounds, hue.tint,
    )
}

/** The largest of [sizes] at which [text] fits [lines] lines and into [high] without a word being broken. */
@Composable
internal fun SayFitting(
    text: String, sizes: List<Float>, hue: Hue, weight: Int, width: Dp, lines: Int = 1, high: Dp = 400.dp,
    modifier: GlanceModifier = GlanceModifier, struck: Boolean = false,
) {
    val look = LocalLook.current
    val size = fitting(text, sizes, weight, width, lines, high) ?: sizes.last()
    Say(text, size, hue, weight, width, lines.coerceAtMost((high / highOf(size)).toInt()).coerceAtLeast(1), modifier, struck)
}

/** The size [SayFitting] would take; null if even the smallest doesn't fit. */
@Composable
internal fun fitting(text: String, sizes: List<Float>, weight: Int, width: Dp, lines: Int, high: Dp): Float? = LocalLook.current.let {
    WidgetPaint.fitting(it.context, text, sizes, weight, (width.value * it.density).toInt(), lines, (high.value * it.density).toInt())
}

@Composable
internal fun widthOf(text: String, size: Float, weight: Int): Dp = LocalLook.current.let { (WidgetPaint.widthOf(it.context, text, size, weight) / it.density).dp }

/** How high one line of [size] is on this phone. */
@Composable
internal fun highOf(size: Float): Dp = LocalLook.current.let { (WidgetPaint.highOf(it.context, size) / it.density).dp }

/** What it is, and smaller under it what belongs to it; the second only where there is room for two. */
@Composable
internal fun Two(
    top: String, below: String, ink: Hue, soft: Hue, width: Dp, high: Dp, size: Float = 14.5f, weight: Int = 700, struck: Boolean = false, whole: Boolean = false,
) {
    // [whole]: a second line for a long [top], before anything else gets one.
    val lines = if (whole && high >= highOf(size) * 2 && widthOf(top, size, weight) > width) 2 else 1
    val second = below.isNotEmpty() && high >= highOf(size) * lines + highOf(SECOND)
    Column(GlanceModifier.width(width)) {
        Say(top, size, ink, weight, width, lines, struck = struck)
        if (second) Say(below, SECOND, soft, 500, width)
    }
}

private const val SECOND = 12.5f

@Composable
internal fun Glyph(icon: ImageVector, hue: Hue, size: Dp, modifier: GlanceModifier = GlanceModifier, says: String? = null) {
    val px = (size.value * LocalLook.current.density).toInt()
    Image(ImageProvider(WidgetPaint.icon(icon, px)), says, hue.part, modifier.size(size), ContentScale.Fit, hue.tint)
}

/** A small rounded word: "Jetzt", "+3". */
@Composable
internal fun Pill(text: String, fill: Hue, ink: Hue, most: Dp) {
    Box(GlanceModifier.filled(fill, 12.dp).padding(horizontal = 9.dp, vertical = 3.dp), contentAlignment = Alignment.Center) {
        Say(text, 11.5f, ink, 700, most - 18.dp)
    }
}

@Composable
internal fun pillWidth(text: String): Dp = widthOf(text, 11.5f, 700) + 18.dp

// ── Times ───────────────────────────────────────────────────────────────────

private val clock: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

internal fun clockOf(epochMs: Long): String = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(clock)

internal fun joined(vararg parts: String) = parts.filter { it.isNotEmpty() }.joinToString(" · ")
