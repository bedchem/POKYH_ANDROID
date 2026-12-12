package dev.plattnericus.pokyh.ui.grades

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.core.util.Fmt
import dev.plattnericus.pokyh.ui.components.PokyhCard
import dev.plattnericus.pokyh.ui.components.PokyhFittedText
import dev.plattnericus.pokyh.ui.components.PokyhLabel
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhFontFamily
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.PokyhType.monospacedDigits
import dev.plattnericus.pokyh.ui.theme.PokyhType.semibold
import dev.plattnericus.pokyh.ui.theme.bandColor
import dev.plattnericus.pokyh.ui.theme.distributionColor
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import dev.plattnericus.pokyh.ui.theme.PokyhType.bold
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width

/**
 * The four dashboard cards from the web app's Noten page, rebuilt for the phone.
 *
 * The *diagrams* are 1:1: the sparkline and the donut are drawn from the same geometry the web
 * SVG uses ([SparkGeometry], [DonutLayout] for the ring), scaled to the card. What changes is the styling —
 * the app's own [PokyhCard] surface, type scale, and the softer [distributionColor] palette
 * instead of the web's saturated iOS system colors — and the layout, which stacks into a single
 * column plus a 2-up row instead of the web's four-across grid.
 *
 * Every card renders with zeroed values when there are no grades yet, rather than being replaced
 * by an empty state: the screen should look like itself from the first launch of a school year.
 */

/** How many recent entries the card shows — the same three at either size. */
private const val RecentCount = 3

// ── The web's card pieces (grades/page.tsx, inline styles) ──────────────────

/**
 * The cards as square tiles, two to a row (GradesScreen's grid) — the pushed 2.1 sizes: 12dp in,
 * a one-line title with the pill beside it, a 28sp number, the diagram taking the middle and the
 * two foot facts stacked at the bottom, so everything fits the square at about 160dp.
 */
internal val LocalStatCompact = androidx.compose.runtime.staticCompositionLocalOf { false }

/** `.card`: the surface, 22dp in (12 as a tile), 26dp corners as a squircle. */
@Composable
private fun GradeCard(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = dev.plattnericus.pokyh.ui.theme.SmoothCornerShape(if (LocalStatCompact.current) 22.dp else 26.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(PokyhTheme.colors.card)
            .padding(if (LocalStatCompact.current) PokyhSpacing.md else 22.dp),
        content = content,
    )
}

/** A tile's middle: whatever the card is about, centred between header and foot (the pushed `CardBody`). */
@Composable
private fun ColumnScope.TileBody(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().weight(1f),
        verticalArrangement = Arrangement.Center,
        content = content,
    )
}

/** The web's `--g-good` (`--success-ink`): green text that reads on the page in both themes. */
@Composable
private fun goodInk(): Color = if (PokyhTheme.colors.isDark) Color(0xFF34D399) else Color(0xFF047857)

/** `.pill`: 12.5sp at 700, 4/10 in; the inset tone, or sage / blush for a trend. */
@Composable
private fun StatPill(
    text: String,
    color: Color = PokyhTheme.colors.textSecondary,
    fill: Color = PokyhTheme.colors.cardAlt,
) {
    val tile = LocalStatCompact.current
    Text(
        text = text,
        style = PokyhType.caption.copy(fontSize = if (tile) 11.sp else 12.5.sp, lineHeight = if (tile) 14.sp else 16.sp, fontWeight = FontWeight.Bold),
        color = color,
        maxLines = 1,
        modifier = Modifier
            .background(fill, PokyhShapes.pill)
            .padding(horizontal = if (tile) 8.dp else 10.dp, vertical = if (tile) 3.dp else 4.dp),
    )
}

/** `.card-hd`: the title (15 / 700) and the sub (13, ink-2) on the left, the pill on the right; 16dp under it. */
@Composable
private fun CardHeader(title: String, subtitle: String, pill: (@Composable () -> Unit)? = null) {
    if (LocalStatCompact.current) {
        // A tile (the pushed sizes): the title on one line, shrinking to fit, the pill beside it.
        // The sub only restates the title, so the square leaves it out.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm),
        ) {
            PokyhFittedText(
                text = title,
                style = PokyhType.footnote.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.015).em),
                color = PokyhTheme.colors.textPrimary,
                maxLines = 1,
                minScale = 0.68f,
                modifier = Modifier.weight(1f),
            )
            if (pill != null) pill()
        }
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = PokyhType.headline.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.015).em),
                color = PokyhTheme.colors.textPrimary,
            )
            Spacer(Modifier.size(2.dp))
            Text(subtitle, style = PokyhType.caption.copy(fontSize = 13.sp, lineHeight = 18.sp), color = PokyhTheme.colors.textSecondary)
        }
        if (pill != null) pill()
    }
}

/** `.kpi-value`: 46sp at 800, tight (34 when compact). */
private val KpiValueFull = PokyhType.statLarge.copy(fontSize = 46.sp, lineHeight = 46.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.05).em)
private val KpiValue: androidx.compose.ui.text.TextStyle
    @Composable get() = if (LocalStatCompact.current) KpiValueFull.copy(fontSize = 28.sp, lineHeight = 30.sp) else KpiValueFull

/** A size of the ratio's numbers, scaled down with the card. */
@Composable
private fun kpiSize(full: Int) = if (LocalStatCompact.current) (full * 0.61f).sp else full.sp

/** `.kpi-foot`: two facts at either end, 13sp in ink-2, 16dp above. */
@Composable
private fun KpiFoot(left: @Composable () -> Unit, right: @Composable () -> Unit) {
    if (LocalStatCompact.current) {
        // A tile: the two facts stacked at the bottom, label left and value right.
        Column(Modifier.fillMaxWidth().padding(top = PokyhSpacing.sm), verticalArrangement = Arrangement.spacedBy(PokyhSpacing.xxs)) {
            left()
            right()
        }
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        left()
        right()
    }
}

/** A fact of the foot: label then value (`Vormonat 6,98`), or value then label when [valueFirst]. */
@Composable
private fun FootFact(label: String, value: String, valueColor: Color = PokyhTheme.colors.textSecondary, valueBold: Boolean = false, valueFirst: Boolean = false) {
    if (LocalStatCompact.current) {
        val small = PokyhType.caption.copy(fontSize = 12.sp, lineHeight = 16.sp)
        // The label takes all the room the value leaves (no cut "Last mon…"), and every value
        // ends at the card's right edge in tabular digits, so the two stack in a clean column.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = small, color = PokyhTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(
                value,
                style = small.copy(fontWeight = if (valueBold) FontWeight.Bold else FontWeight.SemiBold, textAlign = TextAlign.End).monospacedDigits(),
                color = valueColor,
                maxLines = 1,
            )
        }
        return
    }
    val base = PokyhType.caption.copy(fontSize = 13.sp, lineHeight = 18.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (valueFirst) FootValue(value, base, valueColor, valueBold)
        Text(label, style = base, color = PokyhTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!valueFirst) FootValue(value, base, valueColor, valueBold)
    }
}

@Composable
private fun FootValue(value: String, base: TextStyle, color: Color, bold: Boolean) {
    Text(value, style = base.copy(fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal).monospacedDigits(), color = color, maxLines = 1)
}

// ── 1. Durchschnittsnote ────────────────────────────────────────────────────

/** The average in ink, the trend pill, Vormonat / Beste Note, then the sparkline in the accent. */
@Composable
internal fun AverageStatCard(dashboard: GradesDashboard, modifier: Modifier = Modifier) {
    val g = strings().grades
    val colors = PokyhTheme.colors
    val improving = if (dev.plattnericus.pokyh.core.util.GradeScales.current.higherIsBetter) dashboard.delta >= 0 else dashboard.delta <= 0
    val dark = colors.isDark
    GradeCard(modifier) {
        CardHeader(
            title = g.avgTitle,
            subtitle = g.avgSub,
            pill = {
                StatPill(
                    text = "${if (improving) "↗" else "↘"} ${Fmt.num(absDelta(dashboard.delta))}",
                    color = if (improving) goodInk() else colors.dangerText,
                    fill = if (improving) dev.plattnericus.pokyh.ui.theme.PokyhDecorative.sage(dark).fill else dev.plattnericus.pokyh.ui.theme.PokyhDecorative.blush(dark).fill,
                )
            },
        )
        val value: @Composable () -> Unit = {
            Text(
                text = if (dashboard.hasGrades) Fmt.num(dashboard.overallAvg) else "-",
                style = KpiValue.monospacedDigits(),
                color = colors.textPrimary,
            )
        }
        val foot: @Composable () -> Unit = {
            KpiFoot(
                left = { FootFact(g.prevMonth, if (dashboard.hasGrades) Fmt.num(dashboard.previousMonthAvg) else "-") },
                right = { FootFact(g.bestGrade, if (dashboard.bestGrade > 0) Fmt.num(dashboard.bestGrade) else "-") },
            )
        }
        if (LocalStatCompact.current) {
            // A tile: number and line in the middle, the facts at the bottom (pushed layout).
            TileBody {
                value()
                Spacer(Modifier.size(PokyhSpacing.sm))
                Sparkline(dashboard = dashboard, lineColor = Brand.accent, modifier = Modifier.fillMaxWidth().height(34.dp))
            }
            foot()
        } else {
            value()
            foot()
            Sparkline(dashboard = dashboard, lineColor = Brand.accent, modifier = Modifier.padding(top = 10.dp).fillMaxWidth().height(64.dp))
        }
    }
}

/**
 * The cumulative-average trend, drawn in the web's 200x60 coordinate space and scaled to the
 * available width: a filled gradient area under a 1.5-unit line, with a dot per month.
 *
 * With no data it draws the flat baseline the web draws for a single point, so the card keeps its
 * shape instead of collapsing.
 */
@Composable
private fun Sparkline(
    dashboard: GradesDashboard,
    lineColor: Color,
    modifier: Modifier = Modifier,
) {
    val points = dashboard.spark.points
    // A tap on the line shows that month and the average so far (web tooltip).
    var picked by androidx.compose.runtime.remember(dashboard) { androidx.compose.runtime.mutableStateOf<SparkPoint?>(null) }
    var boxPx by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val boxW = with(androidx.compose.ui.platform.LocalDensity.current) { boxPx.toDp() }
    Box(modifier.onSizeChanged { boxPx = it.width }) {
    Canvas(
        modifier = Modifier.matchParentSize().pointerInput(dashboard) {
            detectTapGestures { tap ->
                val sx = size.width / SparkGeometry.WIDTH
                val hit = dashboard.sparkPoints.minByOrNull { kotlin.math.abs(it.x * sx - tap.x) }
                picked = if (hit == picked) null else hit
            }
        },
    ) {
        val sx = size.width / SparkGeometry.WIDTH
        val sy = size.height / SparkGeometry.HEIGHT
        fun px(p: Pair<Float, Float>) = Offset(p.first * sx, p.second * sy)

        if (points.isEmpty()) {
            // Empty state: a flat hairline at the vertical middle, so the card still reads as
            // "a chart lives here" rather than as a gap.
            val y = size.height * 0.5f
            drawLine(
                color = lineColor.copy(alpha = 0.28f),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1.5f * sy,
                cap = StrokeCap.Round,
            )
            return@Canvas
        }

        val linePath = Path().apply {
            points.forEachIndexed { i, p ->
                val o = px(p)
                if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y)
            }
        }
        val areaPath = Path().apply {
            addPath(linePath)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }

        drawPath(
            path = areaPath,
            brush = Brush.verticalGradient(
                listOf(lineColor.copy(alpha = 0.18f), lineColor.copy(alpha = 0f)),
            ),
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 1.5f * sy, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round),
        )
        dashboard.sparkPoints.forEach { p ->
            drawCircle(color = lineColor.copy(alpha = if (p == picked) 1f else 0.45f), radius = (if (p == picked) 3.5f else 2f) * sy, center = Offset(p.x * sx, p.y * sy))
        }
    }
    picked?.let { p ->
        val x = boxW * (p.x / SparkGeometry.WIDTH)
        Text(
            p.label + " · Ø " + dev.plattnericus.pokyh.core.util.Fmt.num(p.avg),
            style = PokyhType.caption2.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
            color = PokyhTheme.colors.textPrimary,
            maxLines = 1,
            modifier = Modifier
                .offset(x = (x - 60.dp).coerceIn(0.dp, (boxW - 120.dp).coerceAtLeast(0.dp)), y = (-4).dp)
                .width(120.dp)
                .background(PokyhTheme.colors.nested, PokyhShapes.sm)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
    }
}

// ── 2. Notenverhältnis ──────────────────────────────────────────────────────

/** Passed over failed (`.ratio`), the bar (`.ratio-bar`) and how many either side of 6. */
@Composable
internal fun RatioStatCard(dashboard: GradesDashboard, modifier: Modifier = Modifier) {
    val g = strings().grades
    val colors = PokyhTheme.colors
    GradeCard(modifier) {
        CardHeader(title = g.ratioTitle, subtitle = g.ratioSub, pill = { StatPill("${dashboard.passRate.roundToInt()} %") })
        val tile = LocalStatCompact.current
        val numbers: @Composable () -> Unit = {
            Row(horizontalArrangement = Arrangement.spacedBy(if (tile) 6.dp else 10.dp)) {
                Text("${dashboard.pos}", style = KpiValue.monospacedDigits(), color = goodInk(), modifier = Modifier.alignByBaseline())
                Text("/", style = KpiValue.copy(fontSize = kpiSize(26), lineHeight = kpiSize(26), fontWeight = FontWeight.Normal, letterSpacing = 0.sp), color = colors.textTertiary, modifier = Modifier.alignByBaseline())
                Text("${dashboard.neg}", style = KpiValue.copy(fontSize = kpiSize(34), lineHeight = kpiSize(34)).monospacedDigits(), color = colors.dangerText, modifier = Modifier.alignByBaseline())
            }
        }
        if (tile) {
            // A tile: numbers and bar in the middle, the facts at the bottom (pushed layout).
            TileBody {
                numbers()
                RatioBar(passRate = dashboard.passRate, hasGrades = dashboard.hasGrades, modifier = Modifier.padding(top = PokyhSpacing.md))
            }
        } else {
            numbers()
            RatioBar(passRate = dashboard.passRate, hasGrades = dashboard.hasGrades, modifier = Modifier.padding(top = 18.dp))
        }
        KpiFoot(
            left = { FootFact(g.above6, "${dashboard.pos}", valueColor = goodInk(), valueBold = true, valueFirst = true) },
            right = { FootFact(g.below6, "${dashboard.neg}", valueColor = colors.dangerText, valueBold = true, valueFirst = true) },
        )
    }
}

/** `.ratio-bar`: 8dp, two rounded segments 3dp apart, success and danger. */
@Composable
private fun RatioBar(passRate: Double, hasGrades: Boolean, modifier: Modifier = Modifier) {
    val colors = PokyhTheme.colors
    Row(
        modifier = modifier.fillMaxWidth().height(8.dp).clip(PokyhShapes.pill),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (!hasGrades) {
            Box(Modifier.fillMaxSize().background(colors.cardAlt, PokyhShapes.pill))
            return@Row
        }
        val positive = (passRate / 100.0).toFloat().coerceIn(0f, 1f)
        if (positive > 0f) Box(Modifier.weight(positive).fillMaxSize().background(Brand.success, PokyhShapes.pill))
        if (positive < 1f) Box(Modifier.weight(1f - positive).fillMaxSize().background(Brand.danger, PokyhShapes.pill))
    }
}

// ── 3. Notenverteilung ──────────────────────────────────────────────────────

/** The donut with every mark named around it, Modus and Median under it. */
@Composable
internal fun DistributionStatCard(dashboard: GradesDashboard, modifier: Modifier = Modifier) {
    val g = strings().grades
    GradeCard(modifier) {
        CardHeader(title = g.distTitle, subtitle = g.distSub, pill = { StatPill("σ ${Fmt.num(dashboard.sigma)}") })
        // The ring takes the room between header and foot, its numbers the width beside it.
        val tile = LocalStatCompact.current
        DistributionDonut(
            dashboard = dashboard,
            modifier = if (tile) Modifier.fillMaxWidth().weight(1f).padding(top = 2.dp) else Modifier.fillMaxWidth().height(150.dp).padding(top = 4.dp),
        )
        KpiFoot(
            left = { FootFact(g.mode, if (dashboard.hasGrades) "${dashboard.mode}" else "-") },
            right = { FootFact(g.median, if (dashboard.hasGrades) Fmt.num(dashboard.median) else "-") },
        )
    }
}

/**
 * The web's donut, every mark named around it ([DonutLayout]), drawn the app's way: a slim ring of
 * rounded segments with clear gaps that sweeps in once, the number of marks in the hole. A tap on
 * a segment or its number lifts it out of the ring, fades the others and puts its count and mark
 * in the hole; tapping it again (or beside the ring) lets go. iOS draws the same.
 */
@Composable
private fun DistributionDonut(dashboard: GradesDashboard, modifier: Modifier = Modifier) {
    val colors = PokyhTheme.colors
    val g = strings().grades
    val measurer = rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val segments = dashboard.donutSegments
    val arcs = remember(segments) { segments.map { DonutLayout.Arc(it.grade, it.count, it.startAngle.toDouble(), it.sweep.toDouble()) } }
    var selected by remember(segments) { mutableStateOf<Int?>(null) }
    // The segment drawn lifted; it stays set while letting go animates.
    var lifted by remember(segments) { mutableStateOf<Int?>(null) }
    var box by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val reduced = dev.plattnericus.pokyh.ui.pixel.rememberReducedMotion()
    val lift = remember(segments) { androidx.compose.animation.core.Animatable(0f) }
    val sweep = remember { androidx.compose.animation.core.Animatable(if (reduced) 1f else 0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (sweep.value < 1f) sweep.animateTo(1f, androidx.compose.animation.core.tween(750, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    val spring = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.78f, stiffness = 420f)
    androidx.compose.runtime.LaunchedEffect(selected) {
        if (selected == null) {
            if (reduced) lift.snapTo(0f) else lift.animateTo(0f, spring)
        } else {
            // Another segment starts from the ring, so its lift is seen again.
            lift.snapTo(0f)
            if (reduced) lift.snapTo(1f) else lift.animateTo(1f, spring)
        }
    }

    val labelStyle = TextStyle(fontFamily = PokyhFontFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp)
    val spacing = with(density) {
        DonutLayout.Spacing(
            tickGap = 1.5.dp.toPx().toDouble(),
            tickLength = 4.5.dp.toPx().toDouble(),
            labelGap = 2.dp.toPx().toDouble(),
            between = 3.dp.toPx().toDouble(),
            edge = 1.dp.toPx().toDouble(),
        )
    }
    // The figures' own box: as wide as they are, as tall as a capital (figures are), plus a dp
    // either way. The line's ascent and descent would only push the ring smaller.
    val capHeight = with(density) { labelStyle.fontSize.toPx() * CAP_HEIGHT }
    val pad = with(density) { 1.dp.toPx() }
    val layout = remember(box, arcs, selected, density, labelStyle) {
        DonutLayout.make(box.width.toDouble(), box.height.toDouble(), arcs, spacing, selected) { grade ->
            val m = measurer.measure(grade.toString(), labelStyle)
            m.size.width.toDouble() to (capHeight + 2 * pad).toDouble()
        }
    }
    val slop = with(density) { 8.dp.toPx().toDouble() }
    val description = segments.joinToString(", ") { g.distCount(it.grade.toString(), it.count) }

    // The segment's colour as text: a shade darker on the light card, where the yellow and the
    // green would hardly read.
    fun ink(grade: Int): Color {
        val base = distributionColor(grade)
        return if (colors.isDark) base else androidx.compose.ui.graphics.lerp(base, Color.Black, 0.32f)
    }
    val total = arcs.sumOf { it.count }
    val holeValue = selected?.let { s -> arcs.firstOrNull { it.grade == s }?.let { g.distTimes(it.count) } } ?: "$total"
    val holeCaption = selected?.let { g.distGrade(it.toString()) } ?: g.distTotal(total)
    val holeColor = selected?.let { ink(it) } ?: colors.textPrimary

    Canvas(
        modifier = modifier
            .onSizeChanged { box = it }
            .semantics {
                contentDescription = if (segments.isEmpty()) g.distTitle else "${g.distTitle}: $description"
            }
            .pointerInput(layout, arcs) {
                detectTapGestures { pos ->
                    val hit = DonutLayout.hit(pos.x.toDouble(), pos.y.toDouble(), layout, arcs, spacing, slop)
                    val next = if (hit == null || hit == selected) null else hit
                    if (next != null) lifted = next
                    selected = next
                }
            },
    ) {
        val center = Offset(layout.centerX.toFloat(), layout.centerY.toFloat())
        val outer = layout.outer.toFloat()
        val inner = layout.inner.toFloat()
        if (segments.isEmpty()) {
            // No grades yet: the full ring in the inset tone, so the card keeps its silhouette.
            drawCircle(color = colors.cardAlt, radius = (outer + inner) / 2, center = center, style = Stroke(width = outer - inner))
            return@Canvas
        }
        val liftPx = 3.dp.toPx()
        val l = lift.value
        // The ring runs in clockwise from the top: each segment shows the part the sweep reached.
        val reach = -Math.PI / 2 + sweep.value * 2 * Math.PI
        for (arc in arcs) {
            val end = minOf(arc.start + arc.sweep, reach)
            if (end <= arc.start) continue
            val up = if (arc.grade == lifted) liftPx * l else 0f
            val dim = if (lifted != null && arc.grade != lifted) 0.65f * l else 0f
            drawPath(
                donutSector(center, inner, outer + up, arc.start, end, gap = 2.5.dp.toPx(), corner = 3.dp.toPx()),
                color = distributionColor(arc.grade).copy(alpha = 1f - dim),
            )
        }
        // The marks come in as the ring closes.
        val shown = ((sweep.value - 0.75f) / 0.25f).coerceIn(0f, 1f)
        if (shown <= 0f) return@Canvas
        for (label in layout.labels) {
            val dim = if (lifted != null && label.grade != lifted) 0.65f * l else 0f
            val alpha = shown * (1f - dim)
            // The lifted segment's leader line starts where the segment now ends.
            val up = if (label.grade == lifted) liftPx * l else 0f
            val dx = (label.tickToX - label.tickFromX).toFloat()
            val dy = (label.tickToY - label.tickFromY).toFloat()
            val length = maxOf(0.001f, kotlin.math.hypot(dx, dy))
            drawLine(
                color = distributionColor(label.grade).copy(alpha = 0.85f * alpha),
                start = Offset(label.tickFromX.toFloat() + dx / length * up, label.tickFromY.toFloat() + dy / length * up),
                end = Offset(label.tickToX.toFloat(), label.tickToY.toFloat()),
                strokeWidth = 1.2.dp.toPx(),
                cap = StrokeCap.Round,
            )
            val text = measurer.measure(label.grade.toString(), labelStyle.copy(color = ink(label.grade).copy(alpha = alpha)))
            // Set on its baseline, so the figures sit in the middle of their box.
            val baseline = label.box.centerY.toFloat() + capHeight / 2
            drawText(text, topLeft = Offset(label.box.centerX.toFloat() - text.size.width / 2f, baseline - text.firstBaseline))
        }
        // The hole: the number large, what it counts small under it, both inside the ring.
        val room = (inner * 2 - 6.dp.toPx()).toInt().coerceAtLeast(1)
        val big = minOf(22.sp.toPx(), inner * 0.62f)
        val small = minOf(10.5.sp.toPx(), inner * 0.3f)
        val value = measurer.measure(
            holeValue,
            TextStyle(fontFamily = PokyhFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = big.toSp(), color = holeColor.copy(alpha = shown)),
            constraints = androidx.compose.ui.unit.Constraints(maxWidth = room),
            maxLines = 1,
        )
        val caption = measurer.measure(
            holeCaption,
            TextStyle(fontFamily = PokyhFontFamily, fontWeight = FontWeight.SemiBold, fontSize = small.toSp(), color = colors.textSecondary.copy(alpha = shown)),
            constraints = androidx.compose.ui.unit.Constraints(maxWidth = room),
            maxLines = 1,
        )
        val withCaption = inner >= 17.dp.toPx() && !caption.hasVisualOverflow
        val height = value.size.height + if (withCaption) caption.size.height - 1.dp.toPx() else 0f
        val top = center.y - height / 2
        drawText(value, topLeft = Offset(center.x - value.size.width / 2f, top))
        if (withCaption) {
            drawText(caption, topLeft = Offset(center.x - caption.size.width / 2f, top + value.size.height - 1.dp.toPx()))
        }
    }
}

/**
 * One segment of the ring between two angles (radians, clockwise from three o'clock), its corners
 * rounded and a little shorter at both ends, so neighbours keep a clear gap.
 */
private fun donutSector(c: Offset, inner: Float, outer: Float, from: Double, to: Double, gap: Float, corner: Float): Path {
    fun p(r: Float, a: Double) = Offset(c.x + r * kotlin.math.cos(a).toFloat(), c.y + r * kotlin.math.sin(a).toFloat())
    fun deg(a: Double) = Math.toDegrees(a).toFloat()
    val mid = (inner + outer) / 2
    val trim = (gap / 2 / mid).toDouble()
    val start = from + trim
    val end = maxOf(from + trim + 0.002, to - trim)
    // Corners never larger than half the ring's width or half the segment's inner length.
    val cr = maxOf(0f, minOf(corner, (outer - inner) / 2, ((end - start) * inner / 2).toFloat()))
    val co = (cr / outer).toDouble()
    val ci = (cr / maxOf(inner, 1f)).toDouble()
    return Path().apply {
        val s0 = p(outer, start + co)
        moveTo(s0.x, s0.y)
        arcTo(androidx.compose.ui.geometry.Rect(c, outer), deg(start + co), deg(end - start - 2 * co), false)
        val a1 = p(outer, end); val b1 = p(outer - cr, end)
        quadraticTo(a1.x, a1.y, b1.x, b1.y)
        val c1 = p(inner + cr, end)
        lineTo(c1.x, c1.y)
        val a2 = p(inner, end); val b2 = p(inner, end - ci)
        quadraticTo(a2.x, a2.y, b2.x, b2.y)
        arcTo(androidx.compose.ui.geometry.Rect(c, inner), deg(end - ci), -deg(end - start - 2 * ci), false)
        val a3 = p(inner, start); val b3 = p(inner + cr, start)
        quadraticTo(a3.x, a3.y, b3.x, b3.y)
        val c3 = p(outer - cr, start)
        lineTo(c3.x, c3.y)
        val a4 = p(outer, start)
        quadraticTo(a4.x, a4.y, s0.x, s0.y)
        close()
    }
}

/** Plus Jakarta Sans' capital (and figure) height, as a share of the font size (OS/2 capHeight 745 of 1000). */
private const val CAP_HEIGHT = 0.745f

// ── 4. Kürzlich hinzugefügt ─────────────────────────────────────────────────

/** The web's tones for a recent mark: sage for a pass, butter below, blush when critical. */
@Composable
private fun recentTone(band: GradeBand): dev.plattnericus.pokyh.ui.theme.DecorativeTone {
    val dark = PokyhTheme.colors.isDark
    return when (band) {
        GradeBand.Excellent, GradeBand.Positive -> dev.plattnericus.pokyh.ui.theme.PokyhDecorative.sage(dark)
        GradeBand.Negative -> dev.plattnericus.pokyh.ui.theme.PokyhDecorative.butter(dark)
        GradeBand.Critical -> dev.plattnericus.pokyh.ui.theme.PokyhDecorative.blush(dark)
        GradeBand.Neutral -> dev.plattnericus.pokyh.ui.theme.DecorativeTone(PokyhTheme.colors.cardAlt, PokyhTheme.colors.textPrimary)
    }
}

/** The newest entries (`.recent`): subject and date, the mark in its tone. */
@Composable
internal fun RecentStatCard(dashboard: GradesDashboard, modifier: Modifier = Modifier) {
    val g = strings().grades
    val colors = PokyhTheme.colors
    GradeCard(modifier) {
        CardHeader(title = g.recentTitle, subtitle = g.recentSub(dashboard.recent.size))
        if (LocalStatCompact.current) {
            // A tile (pushed layout): three one-line rows sharing the height in equal bands, so
            // they reach the bottom edge and can never run past it.
            if (dashboard.recent.isEmpty()) {
                TileBody {
                    Text(g.recentEmpty, style = PokyhType.footnote, color = colors.textTertiary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
                return@GradeCard
            }
            val shown = dashboard.recent.take(RecentCount)
            Column(Modifier.fillMaxWidth().weight(1f).padding(top = PokyhSpacing.sm)) {
                // Keyed by the grade: a mark that just came in slides in on its own, the
                // others keep their state.
                shown.forEachIndexed { i, item ->
                    androidx.compose.runtime.key(item.id) { RecentTileRow(item, i, Modifier.weight(1f)) }
                }
                if (shown.size < RecentCount) Spacer(Modifier.weight((RecentCount - shown.size).toFloat()))
            }
            return@GradeCard
        }
        if (dashboard.recent.isEmpty()) {
            Text(g.recentEmpty, style = PokyhType.footnote.copy(fontSize = 14.sp), color = colors.textTertiary)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                dashboard.recent.take(RecentCount).forEach { item -> RecentRow(item) }
            }
        }
    }
}

/**
 * A tile's recent entry: the subject over its date ("18.11.26"), the mark in its tone on the
 * right. It eases in (fade and a short slide, one row after the other on the first show) and a
 * new mark arriving later does the same on its own.
 */
@Composable
private fun RecentTileRow(item: RecentGradeItem, index: Int, modifier: Modifier) {
    val colors = PokyhTheme.colors
    val reduced = dev.plattnericus.pokyh.ui.pixel.rememberReducedMotion()
    val appear = remember { androidx.compose.animation.core.Animatable(if (reduced) 1f else 0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        if (reduced) return@LaunchedEffect
        kotlinx.coroutines.delay(90L * index)
        appear.animateTo(1f, androidx.compose.animation.core.tween(560, easing = androidx.compose.animation.core.CubicBezierEasing(0.16f, 1f, 0.3f, 1f)))
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = appear.value
                translationX = (1f - appear.value) * 14.dp.toPx()
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                item.subject,
                style = PokyhType.footnote.copy(fontWeight = FontWeight(650), lineHeight = 17.sp),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(Fmt.dateShort(item.date), style = PokyhType.caption2.copy(lineHeight = 13.sp).monospacedDigits(), color = colors.textTertiary, maxLines = 1)
        }
        val tone = recentTone(gradeBand(item.numeric))
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 38.dp)
                .height(28.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(tone.fill)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                Fmt.num(item.numeric),
                style = PokyhType.footnote.copy(fontSize = 14.sp, fontWeight = FontWeight.ExtraBold).monospacedDigits(),
                color = tone.ink,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun RecentRow(item: RecentGradeItem) {
    val colors = PokyhTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                item.subject,
                style = PokyhType.headline.copy(fontSize = 14.5.sp, lineHeight = 19.sp, fontWeight = FontWeight(650)),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(Fmt.dateShort(item.date), style = PokyhType.caption.copy(fontSize = 12.5.sp, lineHeight = 16.sp).monospacedDigits(), color = colors.textTertiary)
        }
        val tone = recentTone(gradeBand(item.numeric))
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 44.dp)
                .height(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(tone.fill)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                Fmt.num(item.numeric),
                style = PokyhType.subheadline.copy(fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold).monospacedDigits(),
                color = tone.ink,
                maxLines = 1,
            )
        }
    }
}

/** A compact label for the screen header's eyebrow. */
@Composable
internal fun DashboardEyebrow(dashboard: GradesDashboard) {
    val g = strings().grades
    val text = if (dashboard.hasGrades) {
        val stand = if (dashboard.latestGradeDate > 0) formatUntisDateLong(dashboard.latestGradeDate) else "—"
        g.summary(stand, dashboard.subjectCount, dashboard.allCount)
    } else {
        g.noGradesYear
    }
    PokyhLabel(text)
}
