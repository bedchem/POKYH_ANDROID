package dev.plattnericus.pokyh.core.widgets

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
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
import dev.plattnericus.pokyh.core.util.GradeScales
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.ui.theme.Brand
import kotlinx.datetime.number

/** The average as the app's tile for the grades, with the latest marks beside or below it. */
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
        when (room()) {
            Room.Strip -> Surface(tone, route, data.owner) { AverageStrip(data, tone, size) }
            Room.Small -> Surface(tone, route, data.owner) { Average(data, tone, size) }
            else -> Surface(Tones.card, route, data.owner) {
                val width = size.width - EDGE * 2
                val height = size.height - EDGE * 2
                Box(GlanceModifier.fillMaxSize().padding(EDGE)) {
                    if (room() == Room.Wide) {
                        val left = (width * 0.46f).coerceIn(100.dp, 176.dp)
                        Row(GlanceModifier.fillMaxSize()) {
                            AverageCell(data, tone, DpSize(left, height))
                            Marks(data, DpSize(width - left, height))
                        }
                    } else {
                        val top = (height * 0.42f).coerceIn(112.dp, 150.dp)
                        val beside = room() == Room.Large && GradeScales.current.certain && data.positive + data.negative > 0
                        val left = if (beside) width * 0.5f else width
                        Column(GlanceModifier.fillMaxSize()) {
                            Row(GlanceModifier.fillMaxWidth().height(top)) {
                                AverageCell(data, tone, DpSize(left, top))
                                if (beside) Passed(data, DpSize(width - left, top))
                            }
                            Gap(BETWEEN)
                            Marks(data, DpSize(width, height - top - BETWEEN))
                        }
                    }
                }
            }
        }
    }
}

class GradesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = GradesWidget()
}

/** The app's tones for a mark: sage when it passes, butter when only just not, blush below. */
private fun toneOf(value: Double): Tone {
    val scale = GradeScales.current
    return if (!scale.certain) Tones.periwinkle else if (scale.passes(value)) Tones.sage else if (!scale.isCritical(value)) Tones.butter else Tones.blush
}

private val NUMBER = listOf(44f, 40f, 36f, 32f, 28f, 25f, 22f, 19f, 16f)

/** The app's tile: what it is on top, the number large on the ground. */
@Composable
private fun Average(data: GradesSnapshot, tone: Tone, size: DpSize) =
    AppTile(I18n.s.widget.grades, I18n.s.widget.average, tone, size) { room -> SayFitting(Fmt.num(data.average), NUMBER, tone.ink, 800, room.width, high = room.height) }

@Composable
private fun AverageCell(data: GradesSnapshot, tone: Tone, size: DpSize) =
    Box(GlanceModifier.width(size.width).height(size.height).filled(tone.fill, INNER)) { Average(data, tone, size) }

/** One row high: the number, then the latest marks as far as the width goes. */
@Composable
private fun AverageStrip(data: GradesSnapshot, tone: Tone, size: DpSize) {
    val number = Fmt.num(data.average)
    val high = size.height - 6.dp - highOf(12.5f)
    val left = maxOf(widthOf(number, 28f, 800), widthOf(I18n.s.widget.average, 12.5f, 500)).coerceAtMost(size.width - 32.dp)
    Strip(size, start = left + 16.dp) { rest ->
        Column(GlanceModifier.width(left)) {
            Say(I18n.s.widget.average, 12.5f, tone.soft, 500, left)
            SayFitting(number, NUMBER.filter { it <= 28f }, tone.ink, 800, left, high = high)
        }
        Across(16.dp)
        val count = (rest.value / 62).toInt().coerceIn(0, minOf(4, data.recent.size))
        val named = size.height >= CHIP + highOf(11f) + 10.dp
        data.recent.take(count).forEach { mark ->
            Column(GlanceModifier.width(rest / count), horizontalAlignment = Alignment.CenterHorizontally) {
                Chip(mark.value)
                if (named) {
                    Gap(2.dp)
                    Say(mark.subject, 11f, tone.soft, 500, rest / count - 6.dp)
                }
            }
        }
    }
}

/** The latest marks under each other, as many as fit. */
@Composable
private fun Marks(data: GradesSnapshot, size: DpSize) {
    val width = size.width - 18.dp
    Box(GlanceModifier.width(size.width).height(size.height).padding(start = 12.dp, end = 6.dp)) {
        Stack(data.recent, size.height, 34.dp, 46.dp) { mark, _ ->
            Row(GlanceModifier.width(width), verticalAlignment = Alignment.CenterVertically) {
                Box(GlanceModifier.width(width - CHIP_WIDE)) { SayFitting(mark.subject, listOf(14f, 13f, 12f), Tones.card.ink, 600, width - CHIP_WIDE - 8.dp) }
                Chip(mark.value)
            }
        }
    }
}

private val CHIP = 27.dp
private val CHIP_WIDE = 48.dp

/** A mark in its tone, as under "Kürzlich hinzugefügt". */
@Composable
private fun Chip(value: Double) {
    val tone = toneOf(value)
    Box(GlanceModifier.width(CHIP_WIDE).height(CHIP).filled(tone.fill, 10.dp), contentAlignment = Alignment.Center) { Say(Fmt.num(value), 13.5f, tone.ink, 700, CHIP_WIDE - 4.dp) }
}

/** How many passed and failed, as on the app's page. */
@Composable
private fun Passed(data: GradesSnapshot, size: DpSize) {
    val pad = 16.dp
    val width = size.width - pad * 2
    val part = data.positive / (data.positive + data.negative).toFloat()
    val names = I18n.s.grades
    Column(GlanceModifier.width(size.width).height(size.height).padding(horizontal = pad), verticalAlignment = Alignment.CenterVertically) {
        Row(GlanceModifier.width(width), verticalAlignment = Alignment.Bottom) {
            Say("${data.positive}", 30f, Tones.good, 800, width * 0.44f)
            Across(5.dp)
            Say("/", 20f, Tones.card.soft, 500, 14.dp)
            Across(5.dp)
            Say("${data.negative}", 25f, Tones.bad, 800, width * 0.34f)
        }
        Gap(6.dp)
        Row {
            val bar = width - 3.dp
            if (part > 0f) Box(GlanceModifier.width(bar * part).height(7.dp).filled(same(Brand.success), 4.dp)) {}
            if (part > 0f && part < 1f) Across(3.dp)
            if (part < 1f) Box(GlanceModifier.width(bar * (1f - part)).height(7.dp).filled(same(Brand.danger), 4.dp)) {}
        }
        Gap(5.dp)
        val half = width / 2 - 3.dp
        Row(GlanceModifier.width(width)) {
            SayFitting(names.above6, listOf(12.5f, 11.5f, 10.5f), Tones.card.soft, 500, half)
            Spacer(GlanceModifier.defaultWeight())
            SayFitting(names.below6, listOf(12.5f, 11.5f, 10.5f), Tones.card.soft, 500, half)
        }
    }
}
