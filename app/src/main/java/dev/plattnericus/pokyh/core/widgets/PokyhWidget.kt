package dev.plattnericus.pokyh.core.widgets

import androidx.glance.appwidget.GlanceAppWidgetReceiver
import android.appwidget.AppWidgetManager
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
import androidx.glance.layout.fillMaxSize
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

/**
 * Android wants its widgets drawn: after an update of the app, after it was stopped, every now and
 * then. While the app is on the screen that waits until it isn't ([WidgetDataBridge.putOff]).
 */
abstract class PokyhWidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        if (!WidgetDataBridge.putOff(javaClass)) super.onUpdate(context, appWidgetManager, appWidgetIds)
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
    val cheer = Mascot.Pose(Mascot.Eyes.Happy, 0 to 0, Mascot.Mouth.Grin, Mascot.Arms.Cheer)
    val happy = Mascot.Pose(Mascot.Eyes.Happy, 0 to 0, Mascot.Mouth.Smile, Mascot.Arms.Down)
}

/** Nothing in it but a sentence and the mascot. */
@Composable
internal fun Quiet(text: String, tone: Tone, route: String, owner: String, pose: Mascot.Pose, shades: Boolean = false) =
    Surface(tone, route, owner) { QuietIn(text, tone, LocalSize.current, pose, shades) }

@Composable
internal fun QuietIn(text: String, tone: Tone, size: DpSize, pose: Mascot.Pose, shades: Boolean = false) {
    if (size.height < 132.dp) {
        val figure = if (size.width >= 150.dp) minOf(50.dp, size.height * 0.8f) else 0.dp
        Strip(size, start = if (figure > 0.dp) figure + 10.dp else 0.dp) { words ->
            if (figure > 0.dp) {
                Mascot(pose, figure, shades = shades)
                Across(10.dp)
            }
            SayFitting(text, listOf(17f, 16f, 15f, 14f, 13f, 12f), tone.ink, 700, words, lines = 3, high = size.height - 10.dp)
        }
        return
    }
    val pad = padOf(size)
    val figure = minOf(size.width * 0.46f, size.height * 0.46f, 140.dp)
    Box(GlanceModifier.fillMaxSize()) {
        Box(GlanceModifier.fillMaxSize().padding(end = pad - 4.dp), contentAlignment = Alignment.BottomEnd) { Mascot(pose, figure, shades = shades) }
        Box(GlanceModifier.padding(pad)) {
            val sizes = if (size.width < 230.dp) listOf(20f, 18f, 17f, 16f, 15f, 14f) else listOf(24f, 22f, 20f, 18f, 16f)
            SayFitting(text, sizes, tone.ink, 800, size.width - pad * 2, lines = 3, high = size.height - pad * 2 - figure * 0.88f)
        }
    }
}

/** Nothing was ever stored for the widget. */
@Composable
internal fun NeverOpened(tone: Tone, route: String) = Quiet(I18n.s.widget.openApp, tone, route, "", Poses.wave)
