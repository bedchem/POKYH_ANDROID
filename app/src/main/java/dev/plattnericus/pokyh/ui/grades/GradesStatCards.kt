package dev.plattnericus.pokyh.ui.grades

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import dev.plattnericus.pokyh.ui.components.onTapElsewhere
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.core.util.Fmt
import dev.plattnericus.pokyh.core.util.GradeScales
import dev.plattnericus.pokyh.ui.components.PokyhCard
import dev.plattnericus.pokyh.ui.components.PokyhFittedText
import dev.plattnericus.pokyh.ui.home.markTone
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhFontFamily
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.PokyhType.monospacedDigits
import dev.plattnericus.pokyh.ui.theme.cardSurface
import dev.plattnericus.pokyh.ui.theme.distributionColor
import dev.plattnericus.pokyh.ui.theme.pressHighlight
import dev.plattnericus.pokyh.ui.theme.pressable
import dev.plattnericus.pokyh.ui.theme.rememberEntrance
import dev.plattnericus.pokyh.ui.theme.rememberHaptics
import dev.plattnericus.pokyh.ui.theme.revealFromStart
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What Noten says beside the list of subjects: the average with where it is heading, how the marks
 * are spread, and what came in last.
 *
 * The diagrams are the web's, drawn from the same numbers and in the same colours ([SparkGeometry],
 * [DonutLayout]). Every card renders with empty values when there are no grades yet, so the page
 * looks like itself from the first day of a school year.
 */

/** A card's title, quiet: the number under it is what one looks for. */
@Composable
private fun CardTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = PokyhType.callout.copy(fontWeight = FontWeight.SemiBold), color = PokyhTheme.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

/** The web's `--g-good` (`--success-ink`): green text that reads on the page in both themes. */
@Composable
private fun goodInk(): Color = if (PokyhTheme.colors.isDark) Color(0xFF34D399) else Color(0xFF047857)

/** A figure in a small capsule: the inset tone, or sage and blush for the trend. */
@Composable
private fun StatPill(text: String, modifier: Modifier = Modifier, color: Color = PokyhTheme.colors.textSecondary, fill: Color = PokyhTheme.colors.cardAlt) {
    Text(
        text = text,
        style = PokyhType.footnote.copy(fontWeight = FontWeight.Bold).monospacedDigits(),
        color = color,
        maxLines = 1,
        modifier = modifier.background(fill, PokyhShapes.pill).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/**
 * A figure over its name, one of a few beside each other in columns of the same width.
 * One with an [onClick] has more behind it, which its small arrow says.
 */
@Composable
private fun RowScope.Fact(value: String, name: String, onClick: (() -> Unit)? = null) {
    val colors = PokyhTheme.colors
    val source = remember { MutableInteractionSource() }
    Column(
        Modifier
            .weight(1f)
            .then(
                if (onClick == null) Modifier
                else Modifier.pressable(source).clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick),
            )
            .padding(vertical = PokyhSpacing.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.xs)) {
            Text(value, style = PokyhType.title3.copy(fontWeight = FontWeight.Bold).monospacedDigits(), color = colors.textPrimary, maxLines = 1)
            if (onClick != null) Icon(PokyhIcons.expandMenu, contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(13.dp))
        }
        PokyhFittedText(name, style = PokyhType.footnote, color = colors.textSecondary, maxLines = 1, minScale = 0.8f)
    }
}

// ── The average ─────────────────────────────────────────────────────────────

/**
 * The average as the page's one large number, whether it is rising, and its line over the year.
 * Under it the month before, and the best and the worst mark: a tap leads to where they were given ([onMarks]).
 */
@Composable
internal fun AverageCard(dashboard: GradesDashboard, onMarks: (List<RecentGradeItem>) -> Unit, modifier: Modifier = Modifier) {
    val g = strings().grades
    val colors = PokyhTheme.colors
    // With a single value the best mark is the worst one too.
    val worst = dashboard.worst.ifEmpty { dashboard.best }
    val improving = if (GradeScales.current.higherIsBetter) dashboard.delta >= 0 else dashboard.delta <= 0
    var read by remember(dashboard) { mutableStateOf<SparkPoint?>(null) }
    PokyhCard(modifier) {
        CardTitle(read?.let { "${g.average} · ${it.label}" } ?: g.avgTitle)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.md)) {
            Text(
                text = read?.let { Fmt.num(it.avg) } ?: if (dashboard.hasGrades) Fmt.num(dashboard.overallAvg) else "–",
                style = PokyhType.numeral(56.sp).copy(lineHeight = 62.sp),
                color = colors.textPrimary,
                maxLines = 1,
            )
            if (read == null && dashboard.hasGrades && absDelta(dashboard.delta) >= 0.005) {
                StatPill(
                    text = "${if (dashboard.delta >= 0) "+" else "−"}${Fmt.num(absDelta(dashboard.delta))}",
                    color = if (improving) goodInk() else colors.dangerText,
                    fill = if (improving) PokyhDecorative.sage(colors.isDark).fill else PokyhDecorative.blush(colors.isDark).fill,
                )
            }
        }
        Spacer(Modifier.size(PokyhSpacing.md))
        TrendLine(dashboard, read, onRead = { read = it }, Modifier.fillMaxWidth().height(72.dp))
        Spacer(Modifier.size(PokyhSpacing.lg))
        // Beside a taller card the facts stand at the bottom; alone this takes no room.
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm)) {
            Fact(if (dashboard.hasGrades) Fmt.num(dashboard.previousMonthAvg) else "–", g.prevMonth)
            Fact(
                if (dashboard.hasGrades) Fmt.num(dashboard.bestGrade) else "–", g.bestGrade,
                onClick = if (dashboard.best.isEmpty()) null else ({ onMarks(dashboard.best) }),
            )
            Fact(
                worst.firstOrNull()?.let { Fmt.num(it.numeric) } ?: "–", g.worstGrade,
                onClick = if (worst.isEmpty()) null else ({ onMarks(worst) }),
            )
        }
    }
}

/**
 * The web's line: the average month by month, its colour fading out under it, and a dot where it
 * stands. A finger on it reads a month ([onRead]): the card's number becomes the average of then, and
 * goes back when the finger lifts. With no marks a quiet line keeps the place.
 */
@Composable
private fun TrendLine(dashboard: GradesDashboard, read: SparkPoint?, onRead: (SparkPoint?) -> Unit, modifier: Modifier = Modifier) {
    val color = Brand.accent
    val ground = PokyhTheme.colors.card
    val points = dashboard.spark.points
    val haptics = rememberHaptics()
    val report by rememberUpdatedState(onRead)
    Canvas(
        modifier.revealFromStart().pointerInput(dashboard) {
            var last: SparkPoint? = null
            fun at(x: Float) {
                val hit = dashboard.sparkPoints.minByOrNull { abs(it.x / SparkGeometry.WIDTH * size.width - x) } ?: return
                if (hit != last) {
                    last = hit
                    haptics.picked()
                    report(hit)
                }
            }
            fun release() {
                last = null
                report(null)
            }
            awaitEachGesture {
                val down = awaitFirstDown()
                // Up or down it is still the page that scrolls; sideways, or held, the finger reads.
                val start = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis / 2) {
                    awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                }
                val holding = start ?: currentEvent.changes.firstOrNull { it.id == down.id && it.pressed && !it.isConsumed } ?: return@awaitEachGesture
                at(holding.position.x)
                horizontalDrag(down.id) { change ->
                    change.consume()
                    at(change.position.x)
                }
                release()
            }
        },
    ) {
        val sx = size.width / SparkGeometry.WIDTH
        val sy = size.height / SparkGeometry.HEIGHT
        val stroke = 2.5.dp.toPx()
        if (points.isEmpty()) {
            drawLine(color.copy(alpha = 0.28f), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), stroke, StrokeCap.Round)
            return@Canvas
        }
        val line = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(p.first * sx, p.second * sy) else lineTo(p.first * sx, p.second * sy) } }
        val area = Path().apply {
            addPath(line)
            lineTo(points.last().first * sx, size.height)
            lineTo(points.first().first * sx, size.height)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.18f), color.copy(alpha = 0f))))
        drawPath(line, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val dot = read?.let { it.x to it.y } ?: points.last()
        // Whole at both ends too, where half of it would lie outside.
        val at = Offset((dot.first * sx).coerceIn(5.dp.toPx(), size.width - 5.dp.toPx()), dot.second * sy)
        if (read != null) drawLine(color.copy(alpha = 0.35f), Offset(at.x, 0f), Offset(at.x, size.height), 1.5.dp.toPx(), StrokeCap.Round)
        drawCircle(ground, 7.dp.toPx(), at)
        drawCircle(color, 5.dp.toPx(), at)
    }
}

// ── How the marks are spread ────────────────────────────────────────────────

/**
 * The web's ring of the marks; beside it how many are enough and how many aren't, the mark given
 * most and the one in the middle. In the corner how many of a hundred are enough.
 */
@Composable
internal fun DistributionCard(dashboard: GradesDashboard, modifier: Modifier = Modifier) {
    val g = strings().grades
    fun shown(text: String) = if (dashboard.hasGrades) text else "–"
    PokyhCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CardTitle(g.distTitle, Modifier.weight(1f))
            if (dashboard.hasGrades) StatPill("${dashboard.passRate.roundToInt()} %")
        }
        Spacer(Modifier.size(PokyhSpacing.sm))
        // Beside a taller card the ring stands in the middle of the room; alone these take none.
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.xl)) {
            DistributionDonut(dashboard = dashboard, modifier = Modifier.size(148.dp))
            Column(Modifier.weight(1f)) {
                Ratio(dashboard.pos, dashboard.neg)
                RatioBar(passRate = dashboard.passRate, hasGrades = dashboard.hasGrades, Modifier.padding(top = PokyhSpacing.sm, bottom = PokyhSpacing.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm)) {
                    PokyhFittedText(g.above6, style = PokyhType.footnote, color = PokyhTheme.colors.textSecondary, maxLines = 1, modifier = Modifier.weight(1f))
                    PokyhFittedText(g.below6, style = PokyhType.footnote, color = PokyhTheme.colors.textSecondary, maxLines = 1)
                }
                Row(Modifier.padding(top = PokyhSpacing.lg), horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm)) {
                    Fact(shown("${dashboard.mode}"), g.mode)
                    Fact(shown(Fmt.num(dashboard.median)), g.median)
                }
            }
        }
        Spacer(Modifier.weight(1f))
    }
}

/** "20 / 2", as on the web: how many marks are enough, and how many aren't. */
@Composable
private fun Ratio(enough: Int, not: Int) {
    val counted by rememberEntrance()
    Row(horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm)) {
        Text("${(enough * counted).roundToInt()}", style = PokyhType.numeral(42.sp).copy(lineHeight = 46.sp), color = goodInk(), maxLines = 1, modifier = Modifier.alignByBaseline())
        Text("/", style = PokyhType.title1.copy(fontWeight = FontWeight.Normal), color = PokyhTheme.colors.textTertiary, modifier = Modifier.alignByBaseline())
        Text("${(not * counted).roundToInt()}", style = PokyhType.numeral(30.sp).copy(lineHeight = 34.sp), color = PokyhTheme.colors.dangerText, maxLines = 1, modifier = Modifier.alignByBaseline())
    }
}

/** `.ratio-bar`: 8dp, two rounded segments 3dp apart, success and danger. */
@Composable
private fun RatioBar(passRate: Double, hasGrades: Boolean, modifier: Modifier = Modifier) {
    val colors = PokyhTheme.colors
    Row(
        modifier = modifier.fillMaxWidth().height(8.dp).clip(PokyhShapes.pill).revealFromStart(),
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

/**
 * The web's donut, drawn from the same numbers ([DonutLayout]). What hovering an arc does there, a
 * tap does here: the others fade and the hole says how often the mark was given ("5×"). Tapping it
 * again, or anywhere else, lets go.
 */
@Composable
private fun DistributionDonut(dashboard: GradesDashboard, modifier: Modifier = Modifier) {
    val g = strings().grades
    val emptyRing = PokyhTheme.colors.cardAlt
    val measurer = rememberTextMeasurer()
    val segments = dashboard.donutSegments
    val arcs = remember(segments) { segments.map { DonutLayout.Arc(it.grade, it.count, it.startAngle.toDouble(), it.sweep.toDouble()) } }
    var selected by remember(segments) { mutableStateOf<Int?>(null) }
    val alphas = arcs.map { arc ->
        androidx.compose.runtime.key(arc.grade) {
            androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (selected == null || selected == arc.grade) 1f else 0.35f,
                animationSpec = androidx.compose.animation.core.tween(150),
                label = "donutArc",
            )
        }
    }
    // The ring draws itself once round, clockwise, and its numbers come up with it.
    val drawn = rememberEntrance()
    val description = segments.joinToString(", ") { g.distCount(it.grade.toString(), it.count) }

    Canvas(
        modifier = modifier
            .onTapElsewhere(selected != null) { selected = null }
            .semantics {
                contentDescription = if (segments.isEmpty()) g.distTitle else "${g.distTitle}: $description"
            }
            .pointerInput(arcs) {
                detectTapGestures { pos ->
                    val hit = DonutLayout.hit(pos.x.toDouble(), pos.y.toDouble(), size.width.toDouble(), size.height.toDouble(), arcs)
                    selected = if (hit == selected) null else hit
                }
            },
    ) {
        val unit = DonutLayout.scale(size.width.toDouble(), size.height.toDouble())
        fun px(units: Double) = (units * unit).toFloat()
        fun at(radius: Double, angle: Double) = Offset(
            center.x + px(DonutLayout.x(radius, angle) - DonutLayout.CENTER),
            center.y + px(DonutLayout.y(radius, angle) - DonutLayout.CENTER),
        )
        val ring = Stroke(width = px(DonutLayout.STROKE), cap = StrokeCap.Butt)
        if (arcs.isEmpty()) {
            // No grades yet: the full ring in the inset tone, so the card keeps its silhouette.
            drawCircle(color = emptyRing, radius = px(DonutLayout.RADIUS), center = center, style = ring)
            return@Canvas
        }
        // Part of the drawing, so it scales with the ring and not with the system font size.
        fun centered(text: String, units: Double, color: Color, middle: Offset) {
            val style = TextStyle(fontFamily = PokyhFontFamily, fontWeight = FontWeight.Bold, fontSize = px(units).toSp(), color = color)
            val measured = measurer.measure(text, style, maxLines = 1, softWrap = false)
            // The figures' own middle, not the line's: half a capital above the baseline.
            val baseline = middle.y + px(units) * CAP_HEIGHT / 2
            drawText(measured, topLeft = Offset(middle.x - measured.size.width / 2f, baseline - measured.firstBaseline))
        }
        val bounds = androidx.compose.ui.geometry.Rect(center, px(DonutLayout.RADIUS))
        val end = arcs.first().start + 2 * Math.PI * drawn.value
        arcs.forEachIndexed { i, arc ->
            val sweep = if (drawn.value >= 1f) arc.sweep else minOf(arc.sweep, end - arc.start)
            if (sweep <= 0) return@forEachIndexed
            val color = distributionColor(arc.grade)
            val alpha = alphas[i].value
            drawArc(
                color = color.copy(alpha = alpha),
                startAngle = Math.toDegrees(arc.start).toFloat(),
                sweepAngle = Math.toDegrees(sweep).toFloat(),
                useCenter = false,
                topLeft = bounds.topLeft,
                size = bounds.size,
                style = ring,
            )
            if (arc.labelled) {
                val labelAlpha = alpha * drawn.value
                drawLine(
                    color = color.copy(alpha = 0.8f * labelAlpha),
                    start = at(DonutLayout.TICK_FROM, arc.mid),
                    end = at(DonutLayout.TICK_TO, arc.mid),
                    strokeWidth = px(DonutLayout.TICK_WIDTH),
                )
                centered(arc.grade.toString(), DonutLayout.LABEL_SIZE, color.copy(alpha = labelAlpha), at(DonutLayout.LABEL_RADIUS, arc.mid))
            }
        }
        arcs.firstOrNull { it.grade == selected }?.let {
            centered(g.distTimes(it.count), DonutLayout.COUNT_SIZE, distributionColor(it.grade), center)
        }
    }
}

/** Plus Jakarta Sans' capital (and figure) height, as a share of the font size (OS/2 capHeight 745 of 1000). */
private const val CAP_HEIGHT = 0.745f

// ── Marks, one by one ───────────────────────────────────────────────────────

/** A mark in its tone. */
@Composable
internal fun MarkBox(value: Double, modifier: Modifier = Modifier) {
    val tone = markTone(value)
    Box(modifier.defaultMinSize(minWidth = 48.dp).height(38.dp).clip(PokyhShapes.sm).background(tone.fill).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        Text(Fmt.num(value), style = PokyhType.callout.copy(fontWeight = FontWeight.Bold).monospacedDigits(), color = tone.ink, maxLines = 1)
    }
}

/** A mark as a line: its subject, what it was for and when, and the mark itself. Opens the subject. */
@Composable
internal fun MarkRow(subject: String, detail: String, value: Double, modifier: Modifier = Modifier, more: String? = null, onClick: () -> Unit) {
    val colors = PokyhTheme.colors
    val source = remember { MutableInteractionSource() }
    Row(
        modifier
            .fillMaxWidth()
            .clip(PokyhShapes.md)
            .pressHighlight(source, PokyhShapes.md)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = PokyhSpacing.md, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(subject.ifEmpty { "–" }, style = PokyhType.callout.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = PokyhType.footnote, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (more != null) Text(more, style = PokyhType.footnote, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MarkBox(value)
    }
}

// ── What came in last ───────────────────────────────────────────────────────

/** The newest marks side by side, sliding under the edge of the screen: the mark in its tone, the subject, the day. */
@Composable
internal fun RecentStrip(items: List<RecentGradeItem>, onOpen: (RecentGradeItem) -> Unit, modifier: Modifier = Modifier) {
    val colors = PokyhTheme.colors
    LazyRow(modifier, contentPadding = PaddingValues(horizontal = PokyhSpacing.screenH), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(items, key = { it.id }) { item ->
            val source = remember { MutableInteractionSource() }
            Column(
                Modifier
                    .width(124.dp)
                    .pressable(source)
                    .cardSurface(PokyhShapes.lg)
                    .clip(PokyhShapes.lg)
                    .pressHighlight(source, PokyhShapes.lg)
                    .clickable(interactionSource = source, indication = null, onClick = { onOpen(item) })
                    .padding(PokyhSpacing.md),
            ) {
                MarkBox(item.numeric)
                Spacer(Modifier.size(PokyhSpacing.md))
                Text(item.subject, style = PokyhType.callout.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(Fmt.day(item.date), style = PokyhType.footnote, color = colors.textSecondary, maxLines = 1)
            }
        }
    }
}
