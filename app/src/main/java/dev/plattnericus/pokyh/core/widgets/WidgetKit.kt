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
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import dagger.hilt.android.EntryPointAccessors
import dev.plattnericus.pokyh.R
import dev.plattnericus.pokyh.core.art.ArtStyle
import dev.plattnericus.pokyh.core.notifications.NotificationRoute
import dev.plattnericus.pokyh.ui.theme.DarkPokyhColors
import dev.plattnericus.pokyh.ui.theme.DecorativeTone
import dev.plattnericus.pokyh.ui.theme.LightPokyhColors
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.first

// What the home screen widgets are made of: the website's pastel tiles, its typeface, its icons and
// the mascot. A launcher can't load an app's font, so the words are drawn (WidgetPaint) and tinted;
// that way they still follow the phone's light and dark by themselves.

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

/** A colour by day and by night. */
internal data class Hue(val day: Color, val night: Color) {
    val provider: ColorProvider = ColorProvider(day = day, night = night)
    fun alpha(a: Float) = Hue(day.copy(alpha = day.alpha * a), night.copy(alpha = night.alpha * a))
}

internal fun same(color: Color) = Hue(color, color)

/** A tile: what it is filled with, its words, and the softer ones. */
internal class Tone(val fill: Hue, val ink: Hue, val soft: Hue = ink.alpha(0.74f))

internal object Tones {
    private fun of(tone: (Boolean) -> DecorativeTone) = Tone(Hue(tone(false).fill, tone(true).fill), Hue(tone(false).ink, tone(true).ink))

    val periwinkle = of(PokyhDecorative::periwinkle)
    val butter = of(PokyhDecorative::butter)
    val sage = of(PokyhDecorative::sage)
    val blush = of(PokyhDecorative::blush)
    val paper = Tone(
        Hue(LightPokyhColors.bg, DarkPokyhColors.card),
        Hue(LightPokyhColors.textPrimary, DarkPokyhColors.textPrimary),
        Hue(LightPokyhColors.textSecondary, DarkPokyhColors.textSecondary),
    )

    /** The field on paper. */
    val sheet = Hue(LightPokyhColors.card, Color(0xFF27272C))

    /** A lighter field on a tile, for a list in it. */
    val veil = Hue(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.07f))
    val accent = Hue(LightPokyhColors.accentText, DarkPokyhColors.accentText)
    val alarm = Hue(LightPokyhColors.dangerText, DarkPokyhColors.dangerText)
    val good = Hue(Color(0xFF0B7A55), Color(0xFF5FD3A4))
}

// ── Surfaces ────────────────────────────────────────────────────────────────

/** A tap opens the app on [route] in the account the widget shows, after the lock screen. */
@Composable
internal fun GlanceModifier.opens(route: String, owner: String): GlanceModifier =
    clickable(actionStartActivity(NotificationRoute.intent(LocalContext.current, route, owner.ifEmpty { null })))

/** Filled and rounded, before Android 12 by a drawn shape: there a widget can't round its parts itself. */
internal fun GlanceModifier.filled(hue: Hue, radius: Dp): GlanceModifier = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> background(hue.provider).cornerRadius(radius)
    else -> background(ImageProvider(if (radius > 20.dp) R.drawable.widget_round_24 else if (radius > 11.dp) R.drawable.widget_round_16 else R.drawable.widget_round_8), ContentScale.FillBounds, ColorFilter.tint(hue.provider))
}

/** The whole widget, its corners the launcher's own. */
internal fun GlanceModifier.outer(hue: Hue): GlanceModifier = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> background(hue.provider).cornerRadius(android.R.dimen.system_app_widget_background_radius)
    else -> filled(hue, 24.dp)
}

/** A widget's tile. What is in it reaches its edges; [padding] is for the words. */
@Composable
internal fun Tile(
    tone: Tone, route: String, owner: String, padding: Dp = PAD, align: Alignment = Alignment.TopStart,
    behind: (@Composable () -> Unit)? = null, content: @Composable () -> Unit,
) {
    Box(GlanceModifier.fillMaxSize().outer(tone.fill).opens(route, owner)) {
        behind?.invoke()
        Box(GlanceModifier.fillMaxSize().padding(padding), contentAlignment = align) { content() }
    }
}

internal val PAD = 16.dp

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
        ImageProvider(picture), if (silent) null else text,
        modifier.size((picture.width / look.density).dp, (picture.height / look.density).dp),
        ContentScale.FillBounds, ColorFilter.tint(hue.provider),
    )
}

/** The largest of [sizes] at which [text] fits [lines] lines without a word being broken. */
@Composable
internal fun SayFitting(text: String, sizes: List<Float>, hue: Hue, weight: Int, width: Dp, lines: Int = 1, modifier: GlanceModifier = GlanceModifier) {
    val look = LocalLook.current
    Say(text, WidgetPaint.fitting(look.context, text, sizes, weight, (width.value * look.density).toInt(), lines), hue, weight, width, lines, modifier)
}

@Composable
internal fun widthOf(text: String, size: Float, weight: Int): Dp = LocalLook.current.let { (WidgetPaint.widthOf(it.context, text, size, weight) / it.density).dp }

@Composable
internal fun Glyph(icon: ImageVector, hue: Hue, size: Dp, modifier: GlanceModifier = GlanceModifier, says: String? = null) {
    val px = (size.value * LocalLook.current.density).toInt()
    Image(ImageProvider(WidgetPaint.icon(icon, px)), says, modifier.size(size), ContentScale.Fit, ColorFilter.tint(hue.provider))
}

/** A small rounded word on a tile: "Jetzt", "3 offen". */
@Composable
internal fun Pill(text: String, tone: Tone, fill: Hue = Tones.veil, modifier: GlanceModifier = GlanceModifier, width: Dp = 140.dp, ink: Hue = tone.ink) {
    Box(modifier.filled(fill, 12.dp).padding(horizontal = 9.dp, vertical = 3.dp), contentAlignment = Alignment.Center) {
        Say(text, 11.5f, ink, 700, width - 18.dp)
    }
}

/** An icon in a circle: the tile's sign, or a button when it [says] what it does. */
@Composable
internal fun Round(icon: ImageVector, tone: Tone, size: Dp = 36.dp, modifier: GlanceModifier = GlanceModifier, says: String? = null, fill: Hue = Tones.veil, ink: Hue = tone.ink) {
    Box(modifier.size(size).filled(fill, size / 2), contentAlignment = Alignment.Center) { Glyph(icon, ink, size * 0.5f, says = says) }
}

// ── Times ───────────────────────────────────────────────────────────────────

private val clock: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

internal fun clockOf(epochMs: Long): String = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(clock)
