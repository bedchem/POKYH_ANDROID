package dev.plattnericus.pokyh.core.widgets

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.util.Fmt
import dev.plattnericus.pokyh.core.util.GradeScales
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.ui.theme.PokyhIcons

/** The average as a ring that fills up, with the latest marks beside or below it. */
class GradesWidget : PokyhWidget<GradesSnapshot>() {
    override suspend fun read(bridge: WidgetDataBridge) = bridge.readGrades()
    override fun ownerOf(data: GradesSnapshot) = data.owner

    @Composable
    override fun Content(data: GradesSnapshot, now: Long) {
        val size = LocalSize.current
        val tone = Tones.periwinkle
        val route = PokyhDestinations.GRADES
        if (data.generatedAtEpochMs == 0L) return NeverOpened(tone, route)
        if (!data.hasData) return Quiet(I18n.s.system.widgetNoGrades, tone, route, data.owner, Poses.calm)
        Tile(tone, route, data.owner, padding = 0.dp) {
            when (room()) {
                Room.Strip -> Row(GlanceModifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    val ring = minOf(size.height - 18.dp, 62.dp)
                    AverageRing(data.average, ring, tone, named = false)
                    Across(12.dp)
                    MarkStrip(data.recent, tone, size.width - 24.dp - ring - 12.dp)
                }
                Room.Small -> Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) { AverageRing(data.average, minOf(size.width, size.height) - 28.dp, tone) }
                Room.Wide -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    val ring = minOf(size.height - 28.dp, size.width * 0.38f, 136.dp)
                    Across(14.dp)
                    AverageRing(data.average, ring, tone)
                    Across(12.dp)
                    val list = size.width - ring - 34.dp
                    Box(GlanceModifier.width(list).fillMaxHeight().padding(vertical = 8.dp)) { MarkList(data, tone, list) }
                }
                Room.Tall, Room.Large -> Column(GlanceModifier.fillMaxSize()) {
                    val top = if (size.width < 230.dp) minOf(size.width - 48.dp, size.height * 0.5f) else 118.dp
                    Row(GlanceModifier.fillMaxWidth().height(top + 28.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (size.width < 230.dp) {
                            Box(GlanceModifier.fillMaxWidth(), contentAlignment = Alignment.Center) { AverageRing(data.average, top, tone) }
                        } else {
                            AverageRing(data.average, top, tone)
                            Across(18.dp)
                            Trend(data, tone, size.width - 32.dp - top - 18.dp)
                        }
                    }
                    Box(GlanceModifier.fillMaxWidth().defaultWeight().padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) { MarkList(data, tone, size.width - 16.dp) }
                }
            }
        }
    }
}

class GradesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GradesWidget()
}

/** Green when it passes, red when it doesn't, neither while the school's scale is only a guess. */
internal fun markHue(value: Double, unsure: Hue): Hue = if (!GradeScales.current.certain) unsure else if (GradeScales.current.passes(value)) Tones.good else Tones.alarm

@Composable
internal fun AverageRing(average: Double, size: Dp, tone: Tone, named: Boolean = true) {
    val px = (size.value * LocalLook.current.density).toInt()
    val line = px * if (named) 0.095f else 0.12f
    val hue = markHue(average, tone.ink)
    Box(GlanceModifier.size(size), contentAlignment = Alignment.Center) {
        Image(ImageProvider(WidgetPaint.ring(px, line, 1f)), null, GlanceModifier.size(size), colorFilter = ColorFilter.tint(tone.ink.alpha(0.14f).provider))
        Image(ImageProvider(WidgetPaint.ring(px, line, GradeScales.current.goodness(average).toFloat())), null, GlanceModifier.size(size), colorFilter = ColorFilter.tint(hue.provider))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val inside = size * if (named) 0.74f else 0.72f
            SayFitting(Fmt.num(average), if (named) listOf(size.value * 0.27f, size.value * 0.23f, size.value * 0.19f) else listOf(17f, 15f, 13f, 11f), tone.ink, 800, inside)
            if (named) Say(I18n.s.widget.average, (size.value * 0.1f).coerceIn(10.5f, 14f), tone.soft, 600, inside)
        }
    }
}

@Composable
private fun MarkList(data: GradesSnapshot, tone: Tone, width: Dp) {
    Panel(modifier = GlanceModifier.fillMaxSize()) {
        LazyColumn(GlanceModifier.fillMaxSize()) {
            items(data.recent, itemId = { it.id }) { mark ->
                Row(GlanceModifier.fillMaxWidth().padding(vertical = 3.5.dp).opens(PokyhDestinations.GRADES, data.owner), verticalAlignment = Alignment.CenterVertically) {
                    Box(GlanceModifier.defaultWeight()) { Say(mark.subject, 13.5f, tone.ink, 700, width - 20.dp - 52.dp) }
                    Mark(mark.value, tone)
                }
            }
        }
    }
}

/** A mark on a soft field in its own colour. */
@Composable
internal fun Mark(value: Double, tone: Tone, width: Dp = 44.dp, height: Dp = 25.dp) {
    val hue = markHue(value, tone.ink)
    Box(GlanceModifier.width(width).height(height).filled(hue.alpha(0.16f), 9.dp), contentAlignment = Alignment.Center) { Say(Fmt.num(value), 13.5f, hue, 800, width - 4.dp) }
}

@Composable
private fun MarkStrip(marks: List<GradeItemSnapshot>, tone: Tone, width: Dp) {
    val count = (width.value / 58).toInt().coerceIn(0, 5)
    val each = if (count == 0) 0.dp else width / count
    Row(GlanceModifier.width(width), verticalAlignment = Alignment.CenterVertically) {
        marks.take(count).forEach { mark ->
            Column(GlanceModifier.width(each), horizontalAlignment = Alignment.CenterHorizontally) {
                Mark(mark.value, tone)
                Gap(3.dp)
                Say(mark.subject, 10.5f, tone.soft, 600, each - 6.dp)
            }
        }
    }
}

/** The latest marks as bars, oldest first, and how many passed and failed. */
@Composable
private fun Trend(data: GradesSnapshot, tone: Tone, width: Dp) {
    val look = LocalLook.current
    val scale = GradeScales.current
    val bars = data.recent.reversed().map { mark ->
        val hue = markHue(mark.value, tone.ink)
        scale.goodness(mark.value).toFloat().coerceAtLeast(0.12f) to (if (look.dark) hue.night else hue.day)
    }
    Column(GlanceModifier.width(width)) {
        val high = 58.dp
        Image(ImageProvider(WidgetPaint.bars((width.value * look.density).toInt(), (high.value * look.density).toInt(), bars.map { (part, color) -> part to Color(color.value) })), null, GlanceModifier.width(width).height(high))
        if (scale.certain) {
            Gap(10.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Count(PokyhIcons.recapCheck, data.positive, Tones.good, tone)
                Across(8.dp)
                Count(PokyhIcons.sheetClose, data.negative, Tones.alarm, tone)
            }
        }
    }
}

@Composable
private fun Count(icon: androidx.compose.ui.graphics.vector.ImageVector, count: Int, hue: Hue, tone: Tone) {
    Row(GlanceModifier.filled(Tones.veil, 12.dp).padding(horizontal = 9.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(icon, hue, 12.dp)
        Across(5.dp)
        Say(count.toString(), 13f, tone.ink, 800, 40.dp)
    }
}
