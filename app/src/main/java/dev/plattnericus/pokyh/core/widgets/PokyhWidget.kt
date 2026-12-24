package dev.plattnericus.pokyh.core.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.ui.pixel.Mascot

/**
 * A home screen widget: it draws what the app stored last (WidgetDataBridge) and never asks the
 * network for it. It is drawn anew for every size it is pulled to, and while the launcher still
 * holds on to it, whenever something it shows has changed.
 */
abstract class PokyhWidget<T : Any> : GlanceAppWidget() {
    final override val sizeMode: SizeMode = SizeMode.Exact

    internal abstract suspend fun read(bridge: WidgetDataBridge): T
    internal abstract fun ownerOf(data: T): String

    @Composable
    internal abstract fun Content(data: T, now: Long)

    private class Shown<T>(val data: T, val look: WidgetLook, val now: Long)

    final override suspend fun provideGlance(context: Context, id: GlanceId) {
        val bridge = context.widgetGraph().widgetDataBridge()
        suspend fun shown() = read(bridge).let { Shown(it, context.widgetLook(ownerOf(it)), System.currentTimeMillis()) }
        val from = bridge.turn.value
        val first = shown()
        bridge.keepTime()
        provideContent {
            // This block outlives provideGlance: a change is read here, not only drawn again.
            val turn by bridge.turn.collectAsState()
            var now by remember { mutableStateOf(first) }
            LaunchedEffect(turn) { if (turn != from) now = shown() }
            Widget(now.look) { Content(now.data, now.now) }
        }
    }
}

/** How much room a widget was given: one row, a square, a square as wide as the screen, two squares on top of each other, or both. */
internal enum class Room { Strip, Small, Wide, Tall, Large }

@Composable
internal fun room(size: DpSize = LocalSize.current): Room = when {
    size.height < 108.dp -> Room.Strip
    size.width < 230.dp -> if (size.height < 240.dp) Room.Small else Room.Tall
    else -> if (size.height < 240.dp) Room.Wide else Room.Large
}

/** The mascot, standing on whatever is under it. */
@Composable
internal fun Mascot(pose: Mascot.Pose, width: Dp, modifier: GlanceModifier = GlanceModifier, shades: Boolean = false) {
    val look = LocalLook.current
    val picture = WidgetPaint.mascot(look.art, pose, look.dark, (width.value * look.density).toInt(), shades)
    Image(ImageProvider(picture), null, modifier.width(width).height(width * (picture.height / picture.width.toFloat())))
}

internal object Poses {
    val calm = Mascot.Pose(Mascot.Eyes.Open, -1 to -1, Mascot.Mouth.Smile, Mascot.Arms.Down)
    val wave = Mascot.Pose(Mascot.Eyes.Open, -1 to 0, Mascot.Mouth.Grin, Mascot.Arms.Wave)
    val nervous = Mascot.Pose(Mascot.Eyes.Wide, -1 to -1, Mascot.Mouth.Wobble, Mascot.Arms.Fists)
    val cheer = Mascot.Pose(Mascot.Eyes.Happy, 0 to 0, Mascot.Mouth.Grin, Mascot.Arms.Cheer)
    val happy = Mascot.Pose(Mascot.Eyes.Happy, 0 to 0, Mascot.Mouth.Smile, Mascot.Arms.Down)
    val thumb = Mascot.Pose(Mascot.Eyes.Open, -1 to 0, Mascot.Mouth.Smile, Mascot.Arms.Thumb)
}

/** A tile with nothing in it but a sentence and the mascot. */
@Composable
internal fun Quiet(text: String, tone: Tone, route: String, owner: String, pose: Mascot.Pose, shades: Boolean = false) {
    val size = LocalSize.current
    if (room() == Room.Strip) {
        Tile(tone, route, owner, padding = 0.dp) {
            Row(GlanceModifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Mascot(pose, 46.dp, shades = shades)
                Spacer(GlanceModifier.width(10.dp))
                Say(text, 14f, tone.ink, 700, size.width - 28.dp - 56.dp, lines = 2)
            }
        }
        return
    }
    val figure = minOf(size.width * 0.42f, size.height * 0.46f, 132.dp)
    Tile(
        tone, route, owner,
        behind = { Box(GlanceModifier.fillMaxSize().padding(end = 12.dp), contentAlignment = Alignment.BottomEnd) { Mascot(pose, figure, shades = shades) } },
    ) {
        SayFitting(text, if (room() == Room.Small) listOf(20f, 18f, 16f, 14f) else listOf(25f, 22f, 19f), tone.ink, 800, size.width - PAD * 2, lines = if (room() == Room.Small) 3 else 2)
    }
}

/** Nothing was ever stored for the widget. */
@Composable
internal fun NeverOpened(tone: Tone, route: String) = Quiet(I18n.s.widget.openApp, tone, route, "", Poses.wave)

/** A widget's name, with something at the end of its line. */
@Composable
internal fun Head(title: String, tone: Tone, width: Dp, size: Float = 19f, endWidth: Dp = 0.dp, end: @Composable () -> Unit = {}) {
    Row(GlanceModifier.width(width), verticalAlignment = Alignment.CenterVertically) {
        Box(GlanceModifier.defaultWeight(), contentAlignment = Alignment.CenterStart) { Say(title, size, tone.ink, 800, width - endWidth - 6.dp) }
        end()
    }
}

/** A field on a tile, for a list. */
@Composable
internal fun Panel(fill: Hue = Tones.veil, modifier: GlanceModifier = GlanceModifier, content: @Composable () -> Unit) {
    Box(modifier.filled(fill, 18.dp).padding(horizontal = 10.dp, vertical = 6.dp)) { content() }
}

@Composable
internal fun Gap(height: Dp) = Spacer(GlanceModifier.height(height))

@Composable
internal fun Across(width: Dp) = Spacer(GlanceModifier.width(width))

/** Up to ten things under each other; the launcher takes no more in one column. */
@Composable
internal fun <T> Stack(items: List<T>, most: Int, gap: Dp, line: @Composable (T) -> Unit) {
    Column(GlanceModifier.fillMaxWidth()) { items.take(most.coerceIn(0, 10)).forEachIndexed { i, item -> Box(GlanceModifier.fillMaxWidth().padding(top = if (i > 0) gap else 0.dp)) { line(item) } } }
}
