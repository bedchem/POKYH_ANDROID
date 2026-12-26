@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package dev.plattnericus.pokyh.ui.timetable

import kotlinx.coroutines.flow.filterNotNull
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import dev.plattnericus.pokyh.ui.theme.SubjectHues
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.calm.HoldCalm
import dev.plattnericus.pokyh.core.calm.Calm
import dev.plattnericus.pokyh.ui.components.PokyhPullRefresh
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhPage
import dev.plattnericus.pokyh.ui.theme.pressable
import dev.plattnericus.pokyh.ui.theme.pressHighlight
import dev.plattnericus.pokyh.ui.theme.floatingSurface
import dev.plattnericus.pokyh.ui.components.PokyhFittedText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.draw.clip
import dev.plattnericus.pokyh.ui.components.YearMenu
import dev.plattnericus.pokyh.ui.components.PageControls
import dev.plattnericus.pokyh.ui.theme.rememberHaptics
import dev.plattnericus.pokyh.ui.components.PokyhTabHeader
import dev.plattnericus.pokyh.ui.components.HeaderMenu
import dev.plattnericus.pokyh.ui.components.HeaderIcon
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState

import androidx.compose.material3.ExperimentalMaterial3Api

import androidx.compose.material3.Icon


import androidx.compose.material3.Text

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.util.Fmt
import dev.plattnericus.pokyh.data.model.AbsenceEntry
import dev.plattnericus.pokyh.data.untis.MergedSlot
import dev.plattnericus.pokyh.ui.components.AsOfLabel
import dev.plattnericus.pokyh.ui.components.ErrorStateView
import dev.plattnericus.pokyh.ui.components.OfflineStateView
import dev.plattnericus.pokyh.ui.components.WeekGridSkeleton
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType




import kotlin.math.abs
import kotlinx.coroutines.flow.drop
import kotlinx.datetime.LocalDate
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.ui.pixel.holidaySprite
import dev.plattnericus.pokyh.ui.components.PixelSpriteArt
import androidx.compose.foundation.layout.BoxWithConstraints
import dev.plattnericus.pokyh.ui.theme.wideContent
import kotlinx.datetime.number

/** So many weeks still slide past; what is further away is simply there. */
private const val QUICK_TAPS = 6

/**
 * The timetable. Under the header one line with everything the week can be set to: which one it is,
 * between the arrows to the ones beside it (a swipe does the same), the school year, the other
 * timetables and the export. Away from today a button over the week leads back ([TodayPill]).
 */
@Composable
fun TimetableScreen(onNavigate: (String) -> Unit, viewModel: TimetableViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val pages by viewModel.pages.collectAsStateWithLifecycle()
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    val absences by viewModel.absences.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptics = rememberHaptics()

    // Opens on the ViewModel's week, which is not always this week — "Im Stundenplan ansehen"
    // from the Abwesenheiten screen sets it before the screen is shown.
    val pagerState = rememberPagerState(
        initialPage = (ui.weekOffset + TIMETABLE_PAGE_SPAN).coerceIn(0, TIMETABLE_PAGE_COUNT - 1),
        pageCount = { TIMETABLE_PAGE_COUNT },
    )

    // Nothing new lands while a week slides under the finger.
    HoldCalm { pagerState.isScrollInProgress }

    // Who moved the weeks last, the finger or a button: only one of them may say which week it is. A second
    // tap on an arrow breaks off the slide of the first, and the week it stood at for that moment used to be
    // taken for the one that was wanted: the date jumped back and the tap was lost.
    var swiped by remember { mutableStateOf(false) }
    var sent by remember { mutableIntStateOf(0) }
    LaunchedEffect(pagerState) {
        pagerState.interactionSource.interactions.collect { if (it is DragInteraction.Start) swiped = true }
    }
    fun send(week: (Int) -> Unit) {
        // On from the week a swipe is still sliding to; else from the one the last tap asked for.
        val from = if (swiped && pagerState.isScrollInProgress) pagerState.targetPage - TIMETABLE_PAGE_SPAN else viewModel.ui.value.weekOffset
        swiped = false
        sent++
        week(from)
    }

    // The weeks stand still -> tell the ViewModel, which updates the header + (re)loads/prefetches that week.
    // The first emission is skipped: it is only the page the pager was restored at, and reporting
    // it would overwrite a week the ViewModel was sent to while this screen was not shown. The
    // effect below scrolls the pager to the ViewModel's week instead.
    LaunchedEffect(pagerState) {
        var told: Int? = null
        snapshotFlow { if (pagerState.isScrollInProgress) null else pagerState.currentPage }.drop(1).filterNotNull().collect { page ->
            val offset = page - TIMETABLE_PAGE_SPAN
            val wanted = viewModel.ui.value.weekOffset
            if (if (offset == wanted) offset == told else !swiped) return@collect
            told = offset
            viewModel.onWeekPageVisible(offset)
        }
    }
    // A tick under the finger as the next week takes over, as a wheel gives it.
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.drop(1).collect { if (pagerState.isScrollInProgress) haptics.picked() }
    }
    // Header chevrons / "Heute" change `ui.weekOffset` directly -> drive the pager to match.
    // Guarded to week-mode only: the pager isn't part of the tree while in day mode.
    LaunchedEffect(ui.weekOffset, ui.mode, sent) {
        if (ui.mode != TimetableMode.WEEK) return@LaunchedEffect
        val target = (ui.weekOffset + TIMETABLE_PAGE_SPAN).coerceIn(0, TIMETABLE_PAGE_COUNT - 1)
        // It says itself that it was swiped there.
        if (swiped && pagerState.currentPage == target) return@LaunchedEffect
        swiped = false
        // A year-picker jump spans hundreds of pages — animating that would load every week on
        // the way, so only a few steps (quick taps on an arrow) slide.
        when {
            pagerState.currentPage == target && abs(pagerState.currentPageOffsetFraction) < 0.001f -> Unit
            abs(pagerState.currentPage - target) > QUICK_TAPS -> pagerState.scrollToPage(target)
            else -> pagerState.animateScrollToPage(target)
        }
    }

    // A wide window has the week's figures above it too.
    val short = dev.plattnericus.pokyh.ui.theme.isShortWindow()
    val phone = short || dev.plattnericus.pokyh.ui.theme.widthClass() == dev.plattnericus.pokyh.ui.theme.WidthClass.Compact
    val source by viewModel.source.collectAsStateWithLifecycle()
    val years by viewModel.availableSchoolYears.collectAsStateWithLifecycle()
    var pickingSource by remember { mutableStateOf(false) }
    val shownYear = viewModel.schoolYearOf(ui.weekOffset)
    LaunchedEffect(ui.mode) { if (ui.mode != TimetableMode.WEEK) viewModel.setMode(TimetableMode.WEEK) }

    val shownPage = pages[ui.weekOffset] as? WeekPageState.Data
    val t = strings().timetable
    val currentYear = dev.plattnericus.pokyh.core.util.SchoolDates.currentSchoolYear
    // From Saturday on the first week shown is already the next one.
    val rolled = dev.plattnericus.pokyh.core.util.weekRolledOver()
    val note = when {
        shownYear != currentYear -> null
        ui.weekOffset == (if (rolled) -1 else 0) -> t.thisWeek
        ui.weekOffset == (if (rolled) 0 else 1) -> t.nextWeek
        else -> null
    }

    PokyhPage(
        modifier = Modifier.wideContent(),
        topBar = {
            PokyhTabHeader(title = strings().nav.timetable, onNavigate = onNavigate)
        },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            WeekControls(
                week = viewModel.rangeTitle(ui.weekOffset),
                detail = listOfNotNull(t.cw(viewModel.weekNumber(ui.weekOffset)), note).joinToString(" · "),
                year = shownYear,
                years = years,
                onYear = viewModel::selectSchoolYear,
                onPrev = { send { viewModel.setWeekOffset((it - 1).coerceAtLeast(-TIMETABLE_PAGE_SPAN)) } },
                onNext = { send { viewModel.setWeekOffset((it + 1).coerceAtMost(TIMETABLE_PAGE_SPAN)) } },
                // Not for the Digitales Register: it shows pupils their own timetable only.
                source = if (viewModel.otherTimetables) ({ m -> SourceSwitch(source, onOpen = { pickingSource = true }, onClear = { viewModel.chooseSource(null) }, m) }) else null,
                exporting = ui.exporting,
                onExportWeek = { viewModel.exportWeek(context) },
                onExportExams = if (source == null) ({ viewModel.exportExams(context) }) else null,
                figures = if (phone) null else shownPage?.let { page -> { m -> WeekFigures(page.entries, viewModel.todayDateNum(), m) } },
            )
            // Only over a week restored from the disk.
            AsOfLabel(savedAt = shownPage?.savedAt ?: 0L, stale = shownPage?.stale == true, modifier = Modifier.padding(horizontal = PokyhSpacing.screenH).padding(bottom = PokyhSpacing.sm))
            // The weeks beside the shown one are laid out ahead, so a swipe lands on a drawn week; not
            // while the page itself still slides in.
            var beside by remember { mutableIntStateOf(0) }
            LaunchedEffect(Unit) { Calm.awaitLong(200); beside = 1 }
            var room by rememberGridRoom()
            val density = LocalDensity.current
            val now = rememberSchoolNow(viewModel::todayDateNum)
            val apart = rememberApart()
            val refreshing by viewModel.pull.refreshing.collectAsStateWithLifecycle()
            PokyhPullRefresh(refreshing, viewModel.pull::down) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = beside,
                modifier = Modifier.fillMaxSize().onSizeChanged { size ->
                    val measured = GridRoom(size.width, size.height, density.density, density.fontScale)
                    room = measured
                    WeekPlans.tell(context, measured)
                },
            ) { page ->
                val offset = page - TIMETABLE_PAGE_SPAN
                WeekPageContent(
                    state = pages[offset] ?: WeekPageState.Loading,
                    monday = viewModel.mondayOf(offset),
                    room = room,
                    now = now,
                    apart = apart,
                    onTap = viewModel::showDetail,
                    onRetry = { viewModel.retryWeek(offset) },
                    // Another timetable shows nobody's absences.
                    absences = if (source != null) emptyList() else absences[viewModel.schoolYearOf(offset)].orEmpty(),
                )
            }
            TodayPill(ui.weekOffset, onToday = { send { viewModel.goToday() } }, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = PokyhSpacing.lg))
            }
        }
    }

    if (pickingSource) {
        OtherTimetableSheet(
            source = source,
            viewModel = viewModel,
            onPick = { viewModel.chooseSource(it); pickingSource = false },
            onDismiss = { pickingSource = false },
        )
    }

    detail?.let { slot ->
        val date = slot.display.date
        val schoolYear = if ((date / 100) % 100 >= 9) date / 10000 else date / 10000 - 1
        val lessonDetail by viewModel.lessonDetail.collectAsStateWithLifecycle()
        LessonDetailSheet(
            slot = slot,
            onDismiss = viewModel::dismissDetail,
            absences = if (source != null) emptyList() else absences[schoolYear].orEmpty(),
            detailLoading = lessonDetail.loading,
            detail = lessonDetail.detail,
            sentExcuses = viewModel.sentExcuses.collectAsStateWithLifecycle().value,
        )
    }
}

/** Everything the week can be set to, under the header. */
@Composable
private fun WeekControls(
    week: String,
    detail: String,
    year: Int,
    years: List<Int>,
    onYear: (Int) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    source: (@Composable (Modifier) -> Unit)?,
    exporting: Boolean,
    onExportWeek: () -> Unit,
    onExportExams: (() -> Unit)?,
    /** On a wide window: what of the week is out of the ordinary. */
    figures: (@Composable (Modifier) -> Unit)?,
) {
    val t = strings().timetable
    var exportOpen by remember { mutableStateOf(false) }
    val export: @Composable () -> Unit = {
        Box {
            HeaderIcon(PokyhIcons.share, t.export, enabled = !exporting) { exportOpen = true }
            HeaderMenu(exportOpen, onDismiss = { exportOpen = false }) {
                Choice(t.exportWeek, icon = PokyhIcons.timetable, onClick = onExportWeek)
                if (onExportExams != null) Choice(t.exportExams, icon = PokyhIcons.exam, onClick = onExportExams)
            }
        }
    }
    val name: @Composable (Modifier) -> Unit = { m ->
        Column(m.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
            PokyhFittedText(week, style = PokyhType.headline.copy(fontWeight = FontWeight.ExtraBold), color = PokyhTheme.colors.textPrimary, maxLines = 1, minScale = 0.8f)
            PokyhFittedText(detail, style = PokyhType.caption, color = PokyhTheme.colors.textSecondary, maxLines = 1, minScale = 0.8f)
        }
    }
    val under = Modifier.padding(horizontal = PokyhSpacing.screenH).padding(bottom = PokyhSpacing.md)
    // A window on its side has width to spend and little height: everything in one line, as the web's bar.
    // The arrows stay under the finger there too, the week between them has a width of its own.
    if (dev.plattnericus.pokyh.ui.theme.widthClass() == dev.plattnericus.pokyh.ui.theme.WidthClass.Expanded) {
        val all = LocalConfiguration.current.screenWidthDp >= 1160
        PageControls(Modifier.padding(horizontal = PokyhSpacing.screenH).padding(bottom = PokyhSpacing.sm)) {
            source?.invoke(Modifier.widthIn(max = 200.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                HeaderIcon(PokyhIcons.chevronLeft, t.prevWeek, onClick = onPrev)
                name(Modifier.width(176.dp))
                HeaderIcon(PokyhIcons.chevronRight, t.nextWeek, onClick = onNext)
            }
            Box(Modifier.weight(1f)) { if (all) figures?.invoke(Modifier.align(Alignment.Center)) }
            export()
            YearMenu(year, years, onYear, short = source != null || !all)
        }
        if (!all) figures?.invoke(under)
        return
    }
    // First what is shown, whose timetable and of which year, then when. The arrows stand at the edges, so
    // they stay under the finger however long the week's name is.
    Column(Modifier.padding(bottom = PokyhSpacing.sm)) {
        PageControls(Modifier.padding(horizontal = PokyhSpacing.screenH)) {
            Row(Modifier.weight(1f)) { source?.invoke(Modifier) }
            export()
            YearMenu(year, years, onYear, short = source != null)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = PokyhSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
            HeaderIcon(PokyhIcons.chevronLeft, t.prevWeek, onClick = onPrev)
            name(Modifier.weight(1f))
            HeaderIcon(PokyhIcons.chevronRight, t.nextWeek, onClick = onNext)
        }
        figures?.invoke(under.padding(top = PokyhSpacing.xs))
    }
}

/** The way back to this week: only while another one is shown, over its lower edge, pointing to where today lies. */
@Composable
private fun TodayPill(offset: Int, onToday: () -> Unit, modifier: Modifier = Modifier) {
    // Which way it points stays while it goes.
    var ahead by remember { mutableStateOf(true) }
    if (offset != 0) ahead = offset > 0
    val source = remember { MutableInteractionSource() }
    AnimatedVisibility(
        visible = offset != 0,
        modifier = modifier,
        enter = fadeIn(tween(160)) + scaleIn(tween(200), initialScale = 0.9f),
        exit = fadeOut(tween(120)) + scaleOut(tween(160), targetScale = 0.9f),
    ) {
        Row(
            Modifier
                // Room for the shadow, which the scaling layer would cut off.
                .padding(12.dp)
                .pressable(source)
                .floatingSurface(shape = PokyhShapes.pill)
                .clip(PokyhShapes.pill)
                .pressHighlight(source, PokyhShapes.pill)
                .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onToday)
                .height(44.dp)
                .padding(start = if (ahead) 14.dp else 20.dp, end = if (ahead) 20.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val ink = PokyhTheme.colors.accentText
            if (ahead) Icon(PokyhIcons.chevronLeft, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
            Text(strings().timetable.toToday, style = PokyhType.callout.copy(fontWeight = FontWeight.Bold), color = ink)
            if (!ahead) Icon(PokyhIcons.chevronRight, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
        }
    }
}

/** On a wide window: the day's lessons, and what of the week is out of the ordinary. */
@Composable
private fun WeekFigures(entries: List<dev.plattnericus.pokyh.data.model.TimetableEntry>, todayNum: Int, modifier: Modifier = Modifier) {
    val t = strings().timetable
    val dark = PokyhTheme.colors.isDark
    val todayActive = entries.filter { it.date == todayNum && !it.isCancelled }
    val todayLessons = dev.plattnericus.pokyh.data.untis.TIMETABLE_PERIODS.count { p ->
        todayActive.any { Fmt.minutes(it.startTime) <= p.startMinute && Fmt.minutes(it.endTime) >= p.endMinute }
    }
    val figures = listOf(
        Triple(todayLessons, "${t.hoursUnit} · ${strings().mensa.today}", PokyhTheme.colors.textPrimary),
        Triple(entries.count { it.isCancelled }, t.cancellations, dev.plattnericus.pokyh.ui.theme.PokyhDecorative.blush(dark).ink),
        Triple(entries.count { it.isExam }, t.examsLabel, dev.plattnericus.pokyh.ui.theme.PokyhDecorative.butter(dark).ink),
        Triple(entries.count { it.isSubstitution && !it.isCancelled }, t.substitutions, dev.plattnericus.pokyh.ui.theme.PokyhDecorative.periwinkle(dark).ink),
    )
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        figures.forEach { (count, label, ink) ->
            Row(
                Modifier.background(PokyhTheme.colors.card, PokyhShapes.pill).padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val color = if (count == 0) PokyhTheme.colors.textTertiary else ink
                Text("$count", style = PokyhType.callout.copy(fontWeight = FontWeight.ExtraBold), color = color, maxLines = 1)
                Text(label, style = PokyhType.footnote, color = color, maxLines = 1)
            }
        }
    }
}

// ── Week mode (one pager page) ───────────────────────────────────────────────

@Composable
private fun WeekPageContent(
    state: WeekPageState,
    monday: LocalDate,
    room: GridRoom?,
    now: State<SchoolNow>,
    apart: Boolean,
    onTap: (MergedSlot) -> Unit,
    onRetry: () -> Unit,
    absences: List<AbsenceEntry>,
) {
    when (state) {
        is WeekPageState.Loading -> WeekGridSkeleton(Modifier.fillMaxSize())
        is WeekPageState.Error -> ErrorStateView(message = state.message, onRetry = onRetry)
        is WeekPageState.Data -> {
            if (state.entries.isEmpty() && state.stale) {
                // An empty week off the disk is not proof of holidays — only a live answer is.
                OfflineStateView(title = strings().timetable.unknownTitle, message = strings().timetable.offlineUnknown, onRetry = onRetry)
            } else {
                val lang by I18n.lang.collectAsStateWithLifecycle()
                val hues = SubjectHues.version.intValue
                val plan = rememberWeekPlan(remember(state.entries, monday, room, lang, hues) { room?.let { WeekAsk(state.entries, monday, it, lang, hues) } })
                if (plan == null) WeekGridSkeleton(Modifier.fillMaxSize())
                else WeekGrid(
                    plan = plan,
                    now = now,
                    onTap = onTap,
                    apart = apart,
                    modifier = Modifier.fillMaxSize(),
                    absences = absences,
                    empty = if (state.entries.isNotEmpty()) null else ({ HolidayWeek(month = monday.month.number, name = dev.plattnericus.pokyh.core.util.holidayNameOn(plan.days.first().dayNum)) }),
                )
            }
        }
    }
}

/**
 * A week without school: the holiday scene of the time of year (the beach in summer, snow in winter…)
 * as large as its panel allows, with the holidays' name and "Kein Unterricht" under it.
 */
@Composable
private fun HolidayWeek(month: Int, name: String?) {
    val t = strings().timetable
    val ink = PokyhDecorative.periwinkle(PokyhTheme.colors.isDark).ink
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val scene = minOf(420.dp, maxWidth * 0.72f, maxHeight * 0.62f)
        Column(Modifier.padding(horizontal = PokyhSpacing.lg), horizontalAlignment = Alignment.CenterHorizontally) {
            PixelSpriteArt(holidaySprite(month), width = scene)
            Spacer(Modifier.size(PokyhSpacing.lg))
            Text(name ?: t.holiday, style = PokyhType.title1.copy(fontWeight = FontWeight.ExtraBold), color = ink, textAlign = TextAlign.Center)
            Text(t.noLessons, style = PokyhType.callout.copy(fontWeight = FontWeight.SemiBold), color = ink.copy(alpha = 0.75f), textAlign = TextAlign.Center, modifier = Modifier.padding(top = PokyhSpacing.xs))
        }
    }
}

