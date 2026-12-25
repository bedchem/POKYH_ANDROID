package dev.plattnericus.pokyh.ui.grades

import androidx.compose.ui.graphics.graphicsLayer
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import kotlinx.coroutines.delay
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.Stable
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.animation.animateColorAsState
import dev.plattnericus.pokyh.core.util.weighted
import dev.plattnericus.pokyh.ui.theme.pressable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn as animateFadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.core.util.Fmt
import dev.plattnericus.pokyh.core.util.GradeMath
import dev.plattnericus.pokyh.data.model.GradeEntry
import dev.plattnericus.pokyh.data.model.SubjectGrades
import dev.plattnericus.pokyh.ui.components.PixelState
import dev.plattnericus.pokyh.ui.components.PokyhCard
import dev.plattnericus.pokyh.ui.pixel.PixelSprite
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhMotion
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.PokyhType.monospacedDigits
import dev.plattnericus.pokyh.ui.theme.pressHighlight
import dev.plattnericus.pokyh.ui.theme.subjectTone

/** Which subjects are open, and the marks somebody was just brought to. */
@Stable
internal class SubjectListState {
    var open by mutableStateOf(emptySet<Int>())
    var found by mutableStateOf(emptySet<Long>())
        private set
    /** Where each row is within the list, in pixels. */
    internal val rows = mutableMapOf<Int, Float>()
    /** The subjects as they are listed now. */
    internal var order = emptyList<Int>()

    /**
     * Opens the subjects [marks] are from and scrolls [list] to the first of them; the marks light up.
     * [item] is the subjects' place in it.
     */
    suspend fun reveal(marks: List<RecentGradeItem>, list: LazyListState, item: Int, above: Int) {
        val lessons = marks.map { it.lessonId }.toSet()
        val first = order.firstOrNull { it in lessons } ?: lessons.firstOrNull() ?: return
        open = open + lessons
        found = emptySet()
        list.animateScrollToItem(item, ((rows[first] ?: 0f).toInt() - above).coerceAtLeast(0))
        // Not laid out before, so its place was not known until now.
        list.animateScrollToItem(item, ((rows[first] ?: 0f).toInt() - above).coerceAtLeast(0))
        found = marks.map { it.id }.toSet()
        delay(1800)
        found = emptySet()
    }
}

/**
 * "Fächer", as the web lists them: the sort and "Alle" under the heading, then every subject on its
 * colour with its average. A row opens in place and shows its marks; "Details" leads to its page.
 */
@Composable
internal fun SubjectList(
    state: SubjectListState,
    subjects: List<SubjectGrades>,
    sort: GradesViewModel.SortMode,
    year: Int,
    onSortChange: (GradesViewModel.SortMode) -> Unit,
    onSubjectClick: (lessonId: Int, year: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Same ordering the web applies, including "Letzte Note" (by each subject's newest date).
    //
    // One addition the web doesn't need: subjects with no grades yet are always sorted LAST,
    // whatever the direction. Their average is 0, so "Schlechtester ⌀" would otherwise put every
    // ungraded subject above a genuine 4 — ranking by a number that doesn't exist.
    val sortedSubjects = remember(subjects, sort) {
        val withMeta = subjects.map { s ->
            Triple(s, GradeMath.averageOf(s.grades.weighted()), s.grades.maxOfOrNull { it.date } ?: 0)
        }
        val ungradedLast = compareBy<Triple<SubjectGrades, Double, Int>> { it.second <= 0 }
        // Best and worst follow the scale: where 1 is best, the lowest average leads.
        val better = if (dev.plattnericus.pokyh.core.util.GradeScales.current.higherIsBetter) 1 else -1
        when (sort) {
            GradesViewModel.SortMode.NAME ->
                // By the language's alphabet (Ä with A, accents ignored), as the web's localeCompare.
                java.text.Collator.getInstance(dev.plattnericus.pokyh.core.i18n.I18n.lang.value.locale).let { c -> withMeta.sortedWith { a, b -> c.compare(a.first.subjectName, b.first.subjectName) } }
            GradesViewModel.SortMode.AVG_DESC ->
                withMeta.sortedWith(ungradedLast.thenByDescending { it.second * better })
            GradesViewModel.SortMode.AVG_ASC ->
                withMeta.sortedWith(ungradedLast.thenBy { it.second * better })
            GradesViewModel.SortMode.RECENT ->
                withMeta.sortedWith(ungradedLast.thenByDescending { it.third })
        }.map { it.first to it.second }
    }

    val g = strings().grades
    val allExpanded = sortedSubjects.isNotEmpty() && sortedSubjects.all { it.first.lessonId in state.open }
    val colors = PokyhTheme.colors
    var place by remember { mutableStateOf<LayoutCoordinates?>(null) }
    SideEffect { state.order = sortedSubjects.map { it.first.lessonId } }
    Column(modifier.onPlaced { place = it }) {
        // `.timeline-head`, stacked on phones: "Fächer" at 22, then the sort and expand buttons.
        Text(
            g.subjects,
            style = PokyhType.title2.copy(fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.035).em),
            color = colors.textPrimary,
        )
        Spacer(Modifier.size(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val modes = GradesViewModel.SortMode.entries
            WebSelect(
                label = sortLabel(sort),
                options = modes.map { sortLabel(it) to (it == sort) },
                onPick = { i -> onSortChange(modes[i]) },
                minWidth = 150.dp,
            )
            WebButton(
                text = if (allExpanded) g.collapseAll else g.expandAll,
                onClick = {
                    state.open = if (allExpanded) emptySet() else sortedSubjects.map { it.first.lessonId }.toSet()
                },
            )
        }
        Spacer(Modifier.size(14.dp))

        if (sortedSubjects.isEmpty()) {
            // Only reachable when WebUntis returns no lessons at all for the year — a
            // subject with zero grades is still listed (see UntisClient.grades).
            PokyhCard {
                PixelState(title = g.emptyTitle, note = g.noSubjects, sprite = PixelSprite.Empty, compact = true)
            }
        } else {
            // `.timeline-list`: the surface, 26dp corners, 8dp in; rows of 18dp corners with
            // thin rules between them, inset 14dp.
            // On a wide window in two columns, read down the first and then the second.
            val twoColumns = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 1000 && sortedSubjects.size > 1
            val columns = if (twoColumns) sortedSubjects.chunked((sortedSubjects.size + 1) / 2) else listOf(sortedSubjects)
            Row(horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.md)) { columns.forEach { part -> Column(
                Modifier
                    .weight(1f)
                    .clip(PokyhShapes.xl)
                    .background(colors.card)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                part.forEachIndexed { index, (subject, avg) ->
                    if (index > 0) {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp).background(colors.separator))
                    }
                    val id = subject.lessonId
                    SubjectExpandableRow(
                        subject = subject,
                        average = avg,
                        isExpanded = id in state.open,
                        found = state.found,
                        onToggle = { state.open = if (id in state.open) state.open - id else state.open + id },
                        modifier = Modifier.onPlaced { row -> place?.takeIf { it.isAttached }?.let { state.rows[id] = it.localPositionOf(row).y } },
                        onOpenDetails = { onSubjectClick(subject.lessonId, year) },
                    )
                }
            } } }
        }
    }
}

/** The web's select button (grades/page.tsx, `.sort-select`): 40dp, the surface, 12dp corners, 14sp, a caret. */
@Composable
private fun WebSelect(label: String, options: List<Pair<String, Boolean>>, onPick: (Int) -> Unit, minWidth: androidx.compose.ui.unit.Dp) {
    var open by remember { mutableStateOf(false) }
    val caret by animateFloatAsState(if (open) 180f else 0f, tween(200), label = "selectCaret")
    Box {
        WebButton(
            text = label,
            onClick = { open = true },
            modifier = Modifier.widthIn(min = minWidth),
            trailing = { Icon(PokyhIcons.expandMenu, contentDescription = null, tint = PokyhTheme.colors.textPrimary, modifier = Modifier.size(14.dp).graphicsLayer { rotationZ = caret }) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEachIndexed { i, (text, selected) ->
                val tone = dev.plattnericus.pokyh.ui.theme.PokyhDecorative.periwinkle(PokyhTheme.colors.isDark)
                DropdownMenuItem(
                    text = { Text(text, style = PokyhType.callout.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold), color = if (selected) tone.ink else PokyhTheme.colors.textPrimary) },
                    // The chosen option on the periwinkle tone, as the web's `.custom-select-item.selected`.
                    modifier = Modifier.padding(horizontal = 6.dp).clip(PokyhShapes.xs).background(if (selected) tone.fill else Color.Transparent),
                    onClick = { onPick(i); open = false },
                )
            }
        }
    }
}

/** The web's `.expand-all` / `.details-btn`: 40dp, the surface, 14sp at 650, round as every button here. */
@Composable
private fun WebButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fill: Color = PokyhTheme.colors.card,
    trailing: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = PokyhShapes.pill
    Row(
        modifier = modifier
            .height(40.dp)
            .pressable(interaction)
            .clip(shape)
            .background(fill)
            .pressHighlight(interaction, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        // The web's `justify-content: space-between; gap: 8px`.
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text,
            style = PokyhType.callout.copy(fontSize = 14.sp, fontWeight = FontWeight(650)),
            color = PokyhTheme.colors.textPrimary,
            maxLines = 1,
        )
        if (trailing != null) {
            Box(Modifier.padding(start = 8.dp)) { trailing() }
        }
    }
}

/** The tone of a grade band, as the web colours averages (`.timeline-avg.v-*`): sage, butter, blush. */
@Composable
private fun bandTone(band: GradeBand) = when (band) {
    GradeBand.Excellent, GradeBand.Positive -> dev.plattnericus.pokyh.ui.theme.PokyhDecorative.sage(PokyhTheme.colors.isDark)
    GradeBand.Negative -> dev.plattnericus.pokyh.ui.theme.PokyhDecorative.butter(PokyhTheme.colors.isDark)
    GradeBand.Critical -> dev.plattnericus.pokyh.ui.theme.PokyhDecorative.blush(PokyhTheme.colors.isDark)
    GradeBand.Neutral -> dev.plattnericus.pokyh.ui.theme.DecorativeTone(PokyhTheme.colors.cardAlt, PokyhTheme.colors.textPrimary)
}

/**
 * A subject row that expands in place to list its grades — the web's `timeline-item`.
 *
 * **The subject's name is the coloured block, and the row is one line.** The name sits on its
 * own [subjectTone] fill — the same tint the Stundenplan gives that subject's cells, so a
 * subject is recognisable by the same colour in both places — with its grade count beside it.
 *
 * Two earlier attempts are worth not repeating. A leading badge held an abbreviation of the name
 * while the full name sat right next to it: the same word twice, once truncated. Stacking the
 * tinted name over its count then left every row with a chip floating above a caption, each chip
 * a different width, and the value and chevron stranded across a wide gap — a list that looked
 * like scattered labels rather than rows. On one line the chips share a baseline, the counts
 * line up behind them, and the row has a single centre.
 *
 * The average is coloured by its [bandColor] band, like every grade value on the screen.
 */
@Composable
private fun SubjectExpandableRow(
    subject: SubjectGrades,
    average: Double,
    isExpanded: Boolean,
    /** The marks to light up. */
    found: Set<Long>,
    onToggle: () -> Unit,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PokyhTheme.colors
    val tone = subjectTone(subject.subjectName, colors.isDark)
    val interactionSource = remember { MutableInteractionSource() }
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = tween(PokyhMotion.durationFast),
        label = "subjectChevron",
    )

    val rowShape = PokyhShapes.lg
    Column(modifier = modifier.fillMaxWidth()) {
        // `.timeline-row`: 64dp, 12dp in, the subject on its tone, the average in a band-toned pill.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(rowShape)
                .pressHighlight(interactionSource, rowShape)
                .clickable(interactionSource = interactionSource, indication = null, onClick = onToggle)
                .heightIn(min = 64.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.weight(1f)) {
                Text(
                    text = subject.subjectName,
                    style = PokyhType.callout.copy(fontSize = 14.5.sp, fontWeight = FontWeight.Bold),
                    color = tone.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(PokyhShapes.xs)
                        .background(tone.fill)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
            val band = if (average > 0) bandTone(gradeBand(average)) else null
            Box(
                Modifier
                    .widthIn(min = 58.dp)
                    .height(36.dp)
                    .clip(PokyhShapes.sm)
                    .background(band?.fill ?: colors.cardAlt)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (average > 0) Fmt.num(average) else "-",
                    style = PokyhType.headline.copy(fontSize = 15.5.sp, fontWeight = FontWeight.ExtraBold).monospacedDigits(),
                    color = band?.ink ?: colors.textSecondary,
                )
            }
            Icon(
                imageVector = PokyhIcons.expandMenu,
                contentDescription = if (isExpanded) strings().grades.collapse else strings().grades.expand,
                tint = colors.textTertiary,
                modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = chevronRotation },
            )
        }

        AnimatedVisibility(
            visible = isExpanded,
            enter = animateFadeIn(tween(PokyhMotion.durationFast)) +
                expandVertically(tween(PokyhMotion.durationStandard)),
            exit = fadeOut(tween(PokyhMotion.durationFast)) +
                shrinkVertically(tween(PokyhMotion.durationStandard)),
        ) {
            // `.timeline-panel`: the inset tone, 18dp corners, the grades and "Details" on the surface.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 8.dp)
                    .clip(PokyhShapes.lg)
                    .background(colors.cardAlt)
                    .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 14.dp),
            ) {
                if (subject.grades.isEmpty()) {
                    Text(
                        text = strings().grades.noSingleGrades,
                        style = PokyhType.footnote.copy(fontSize = 14.sp),
                        color = colors.textTertiary,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                } else {
                    subject.grades.sortedByDescending { it.date }.forEach { grade ->
                        GradeDetailRow(grade, found = grade.id in found)
                    }
                }
                Spacer(Modifier.size(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    WebButton(
                        text = strings().grades.openDetails,
                        onClick = onOpenDetails,
                        trailing = { Icon(PokyhIcons.chevronRight, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(14.dp)) },
                    )
                }
            }
        }
    }
}

/** One grade inside an expanded subject: date, what it was, value. */
@Composable
private fun GradeDetailRow(grade: GradeEntry, found: Boolean) {
    val colors = PokyhTheme.colors
    val light by animateColorAsState(if (found) colors.accentTint else colors.accentTint.copy(alpha = 0f), tween(if (found) 220 else 600), label = "foundMark")
    // `.grade-row` on phones: 60dp date, the name, the mark; 12dp apart, 9dp above and below.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind { val out = 8.dp.toPx(); drawRoundRect(light, Offset(-out, 0f), Size(size.width + 2 * out, size.height), CornerRadius(10.dp.toPx())) }
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = Fmt.dateShort(grade.date),
            style = PokyhType.caption.copy(fontSize = 13.sp).monospacedDigits(),
            color = colors.textSecondary,
            modifier = Modifier.width(60.dp),
        )
        Text(
            text = gradeDisplay(grade),
            style = PokyhType.footnote.copy(fontSize = 14.5.sp, fontWeight = FontWeight(550)),
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = Fmt.num(grade.markDisplayValue),
            style = PokyhType.headline.copy(fontSize = 15.5.sp, fontWeight = FontWeight.ExtraBold).monospacedDigits(),
            color = valueInk(gradeBand(grade.markDisplayValue)),
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.widthIn(min = 48.dp),
        )
    }
}

/** The web's `.grade-value` inks: `--success-ink`, `--warning-ink`, `--danger-ink`. */
@Composable
private fun valueInk(band: GradeBand): Color {
    val dark = PokyhTheme.colors.isDark
    return when (band) {
        GradeBand.Excellent, GradeBand.Positive -> if (dark) Color(0xFF34D399) else Color(0xFF047857)
        GradeBand.Negative -> if (dark) Color(0xFFFBBF24) else Color(0xFFA15C07)
        GradeBand.Critical -> PokyhTheme.colors.dangerText
        GradeBand.Neutral -> PokyhTheme.colors.textPrimary
    }
}
