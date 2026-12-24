@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package dev.plattnericus.pokyh.ui.timetable

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api

import androidx.compose.material3.Icon

import androidx.compose.material3.Scaffold

import androidx.compose.material3.Text

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.util.Fmt
import dev.plattnericus.pokyh.data.model.AbsenceEntry
import dev.plattnericus.pokyh.data.untis.AbsenceMark
import dev.plattnericus.pokyh.data.untis.AbsenceMarks
import dev.plattnericus.pokyh.data.untis.DayKind
import dev.plattnericus.pokyh.data.untis.MergedSlot
import dev.plattnericus.pokyh.data.untis.SlotKind
import dev.plattnericus.pokyh.data.untis.TimetableSlots
import dev.plattnericus.pokyh.data.untis.changes
import dev.plattnericus.pokyh.ui.components.AsOfLabel
import dev.plattnericus.pokyh.ui.components.ErrorStateView
import dev.plattnericus.pokyh.ui.components.OfflineStateView
import dev.plattnericus.pokyh.ui.components.PokyhDayPills
import dev.plattnericus.pokyh.ui.components.PokyhIconButton
import dev.plattnericus.pokyh.ui.components.PokyhInlineNotice
import dev.plattnericus.pokyh.ui.components.PokyhMenuButton
import dev.plattnericus.pokyh.ui.components.PokyhSegmentedControl
import dev.plattnericus.pokyh.ui.components.PokyhTextButton
import dev.plattnericus.pokyh.ui.components.PokyhTileRow
import dev.plattnericus.pokyh.ui.components.PokyhTopBar
import dev.plattnericus.pokyh.ui.components.SpecialDayCard
import dev.plattnericus.pokyh.ui.components.TabRootActions
import dev.plattnericus.pokyh.ui.components.TagChip
import dev.plattnericus.pokyh.ui.components.TileRowSkeleton
import dev.plattnericus.pokyh.ui.components.TopBarNav
import dev.plattnericus.pokyh.ui.components.WeekGridSkeleton
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.ui.profile.CurrentUserAvatar
import dev.plattnericus.pokyh.ui.profile.rememberUnreadMessageCount
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType

import dev.plattnericus.pokyh.ui.theme.PokyhType.monospacedDigits

import dev.plattnericus.pokyh.ui.theme.appBackground

import dev.plattnericus.pokyh.ui.theme.fadeIn

import dev.plattnericus.pokyh.ui.theme.SubjectHues
import dev.plattnericus.pokyh.ui.theme.statusTone
import dev.plattnericus.pokyh.ui.theme.subjectTone
import kotlin.math.abs
import kotlinx.coroutines.flow.drop
import kotlinx.datetime.LocalDate
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.ui.pixel.holidaySprite
import dev.plattnericus.pokyh.ui.components.PixelSpriteArt
import androidx.compose.foundation.layout.BoxWithConstraints
import dev.plattnericus.pokyh.ui.theme.PokyhType.semibold
import dev.plattnericus.pokyh.ui.theme.wideContent
import kotlinx.datetime.number

/**
 * `TimetableView` (TimetableView.swift), ported. Week/day segmented control, a `HorizontalPager`
 * over the [TIMETABLE_PAGE_SPAN] window (mirroring iOS's `LazyHStack` paging ScrollView), a
 * day-mode list with a horizontal drag-to-change-day gesture, and the `.ics` export menu.
 */
@Composable
fun TimetableScreen(onNavigate: (String) -> Unit, viewModel: TimetableViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val pages by viewModel.pages.collectAsStateWithLifecycle()
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    val absences by viewModel.absences.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var menuExpanded by remember { mutableStateOf(false) }
    var yearMenuExpanded by remember { mutableStateOf(false) }

    // Opens on the ViewModel's week, which is not always this week — "Im Stundenplan ansehen"
    // from the Abwesenheiten screen sets it before the screen is shown.
    val pagerState = rememberPagerState(
        initialPage = (ui.weekOffset + TIMETABLE_PAGE_SPAN).coerceIn(0, TIMETABLE_PAGE_COUNT - 1),
        pageCount = { TIMETABLE_PAGE_COUNT },
    )

    // Pager settles on a page (swipe OR a programmatic animateScrollToPage below) -> tell the
    // ViewModel, which updates the header + (re)loads/prefetches that week.
    // The first emission is skipped: it is only the page the pager was restored at, and reporting
    // it would overwrite a week the ViewModel was sent to while this screen was not shown. The
    // effect below scrolls the pager to the ViewModel's week instead.
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.drop(1).collect { page ->
            viewModel.onWeekPageVisible(page - TIMETABLE_PAGE_SPAN)
        }
    }
    // Header chevrons / "Heute" change `ui.weekOffset` directly -> drive the pager to match.
    // Guarded to week-mode only: the pager isn't part of the tree while in day mode.
    LaunchedEffect(ui.weekOffset, ui.mode) {
        if (ui.mode != TimetableMode.WEEK) return@LaunchedEffect
        val target = (ui.weekOffset + TIMETABLE_PAGE_SPAN).coerceIn(0, TIMETABLE_PAGE_COUNT - 1)
        // A year-picker jump spans hundreds of pages — animating that would load every week on
        // the way, so only a step to a neighbouring week slides.
        when {
            pagerState.currentPage == target -> Unit
            abs(pagerState.currentPage - target) > 2 -> pagerState.scrollToPage(target)
            else -> pagerState.animateScrollToPage(target)
        }
    }

    // The web's timetable: on a phone only the app's header, the week switch and the week —
    // the title, the menus and the export stay on wider screens. One view, the week.
    // A phone on its side too, with the week switch in the header's own row: the week gets the height.
    val short = dev.plattnericus.pokyh.ui.theme.isShortWindow()
    val phone = short || dev.plattnericus.pokyh.ui.theme.widthClass() == dev.plattnericus.pokyh.ui.theme.WidthClass.Compact
    val source by viewModel.source.collectAsStateWithLifecycle()
    val years by viewModel.availableSchoolYears.collectAsStateWithLifecycle()
    var pickingSource by remember { mutableStateOf(false) }
    val shownYear = viewModel.schoolYearOf(ui.weekOffset)
    LaunchedEffect(ui.mode) { if (ui.mode != TimetableMode.WEEK) viewModel.setMode(TimetableMode.WEEK) }

    val shownPage = pages[ui.weekOffset] as? WeekPageState.Data
    val weekHeader: @Composable (Modifier) -> Unit = { place ->
        WeekHeader(
            modifier = place,
            low = short,
            offset = ui.weekOffset,
            rangeText = viewModel.rangeText(ui.weekOffset),
            weekNumber = viewModel.weekNumber(ui.weekOffset),
            savedAt = shownPage?.savedAt ?: 0L,
            stale = shownPage?.stale == true,
            onPrev = { viewModel.setWeekOffset((ui.weekOffset - 1).coerceIn(-TIMETABLE_PAGE_SPAN, TIMETABLE_PAGE_SPAN)) },
            onNext = { viewModel.setWeekOffset((ui.weekOffset + 1).coerceIn(-TIMETABLE_PAGE_SPAN, TIMETABLE_PAGE_SPAN)) },
            onToday = { viewModel.goToday() },
            // On a phone this week's place holds the school year (and the other timetables).
            yearMenu = if (phone) {
                {
                    YearMenu(
                        shownYear = shownYear,
                        years = years,
                        short = true,
                        onPick = viewModel::selectSchoolYear,
                        onOther = if (viewModel.otherTimetables) ({ pickingSource = true }) else null,
                    )
                }
            } else null,
            otherYear = shownYear.takeIf { phone && it != dev.plattnericus.pokyh.core.util.SchoolDates.currentSchoolYear }
                ?.let { "%02d/%02d".format(it % 100, (it + 1) % 100) },
        )
    }

    Scaffold(
        modifier = Modifier.wideContent(),
        containerColor = PokyhTheme.colors.bg,
        topBar = {
            PokyhTopBar(
                fillActions = true,
                title = if (phone) null else strings().nav.timetable,
                nav = TopBarNav.None,
                actions = {
                    if (!phone) {
                        if (viewModel.otherTimetables) SourceSwitch(source, onOpen = { pickingSource = true }, onClear = { viewModel.chooseSource(null) })
                        YearMenu(
                            shownYear = shownYear,
                            years = years,
                            short = false,
                            onPick = viewModel::selectSchoolYear,
                            onOther = if (viewModel.otherTimetables) ({ pickingSource = true }) else null,
                        )
                        Box {
                            PokyhIconButton(
                                icon = PokyhIcons.share,
                                contentDescription = strings().timetable.export,
                                onClick = { menuExpanded = true },
                                enabled = !ui.exporting,
                                tinted = true,
                            )
                            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                DropdownMenuItem(
                                    text = { Text(strings().timetable.exportWeek, style = PokyhType.body) },
                                    leadingIcon = { Icon(PokyhIcons.timetable, contentDescription = null) },
                                    onClick = { menuExpanded = false; viewModel.exportWeek(context) },
                                )
                                if (source == null) {
                                    DropdownMenuItem(
                                        text = { Text(strings().timetable.exportExams, style = PokyhType.body) },
                                        leadingIcon = { Icon(PokyhIcons.school, contentDescription = null) },
                                        onClick = { menuExpanded = false; viewModel.exportExams(context) },
                                    )
                                }
                            }
                        }
                    }
                    if (short) weekHeader(Modifier.weight(1f))
                    TabRootActions(
                        search = !short,
                        avatarContent = { CurrentUserAvatar() },
                        unreadMessages = rememberUnreadMessageCount(),
                        onMessages = { onNavigate(PokyhDestinations.MESSAGES) },
                        onProfile = { onNavigate(PokyhDestinations.PROFILE) },
                        onNavigate = onNavigate,
                    )
                },
            )
        },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            // On a phone, another timetable says so above the week switch.
            if (phone && source != null) {
                Row(Modifier.fillMaxWidth().padding(horizontal = PokyhSpacing.screenH).padding(bottom = PokyhSpacing.sm)) {
                    SourceSwitch(source, onOpen = { pickingSource = true }, onClear = { viewModel.chooseSource(null) })
                }
            }
            if (!short) weekHeader(Modifier)
            if (!phone) {
                shownPage?.let { WeekFigures(it.entries, viewModel.todayDateNum()) }
            }
            // The weeks beside the shown one are laid out ahead, so a swipe lands on a drawn week.
            HorizontalPager(state = pagerState, beyondViewportPageCount = 1, modifier = Modifier.fillMaxSize()) { page ->
                val offset = page - TIMETABLE_PAGE_SPAN
                WeekPageContent(
                    state = pages[offset] ?: WeekPageState.Loading,
                    dayLabels = viewModel.dayLabels,
                    dates = (0 until 6).map { viewModel.dateOf(offset, it) },
                    dayNums = (0 until 6).map { viewModel.dateNumOf(offset, it) },
                    todayNum = viewModel.todayDateNum(),
                    weekNumber = viewModel.weekNumber(offset),
                    onTap = viewModel::showDetail,
                    onRetry = { viewModel.retryWeek(offset) },
                    // Another timetable shows nobody's absences.
                    absences = if (source != null) emptyList() else absences[viewModel.schoolYearOf(offset)].orEmpty(),
                )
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

// ── Week header (chevrons / range / "Heute" · KW n) ─────────────────────────

/**
 * The week stepper. Its own quiet row under the screen title rather than part of it: the title
 * says where you are in the app, this says where you are in time, and the two change on
 * different schedules.
 */
@Composable
private fun WeekFigures(entries: List<dev.plattnericus.pokyh.data.model.TimetableEntry>, todayNum: Int) {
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
        Modifier.fillMaxWidth().padding(horizontal = PokyhSpacing.screenH).padding(bottom = PokyhSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        figures.forEach { (count, label, ink) ->
            Row(
                Modifier.background(PokyhTheme.colors.card, PokyhShapes.pill).padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val color = if (count == 0) PokyhTheme.colors.textTertiary else ink
                Text("$count", style = PokyhType.callout.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold), color = color)
                Text(label, style = PokyhType.footnote, color = color)
            }
        }
    }
}

@Composable
private fun WeekHeader(
    modifier: Modifier = Modifier,
    /** In the header's own row (a phone on its side): no margins, and one line less. */
    low: Boolean = false,
    offset: Int,
    rangeText: String,
    weekNumber: Int,
    savedAt: Long,
    stale: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit,
    /** On a phone: the school year beside this week (where "Zu heute" goes for another week). */
    yearMenu: (@Composable () -> Unit)? = null,
    /** "25/26" for a week of another school year, where the year menu gives way to "Zu heute". */
    otherYear: String? = null,
) {
    val t = strings().timetable
    // "Diese Woche" only under this week, as on the web.
    val note = when {
        offset != 0 -> otherYear
        dev.plattnericus.pokyh.core.util.weekRolledOver() -> t.nextWeek
        else -> t.thisWeek
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (low) 0.dp else PokyhSpacing.screenH)
            .padding(bottom = if (low) 0.dp else PokyhSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PokyhIconButton(
            icon = PokyhIcons.chevronLeft,
            contentDescription = strings().timetable.prevWeek,
            onClick = onPrev,
            tinted = true,
            iconSize = 18.dp,
        )
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(PokyhSpacing.xxs),
        ) {
            Text(rangeText, style = PokyhType.headline, color = PokyhTheme.colors.textPrimary, maxLines = 1)
            if (offset != 0 && yearMenu == null) {
                PokyhTextButton(text = strings().timetable.toToday, onClick = onToday)
            } else {
                Text(
                    text = listOfNotNull(t.cw(weekNumber), note).joinToString(" · "),
                    style = PokyhType.caption,
                    color = PokyhTheme.colors.textSecondary,
                )
            }
            // Only shows over a week restored from the disk — see [AsOfLabel].
            if (!low) AsOfLabel(savedAt = savedAt, stale = stale)
        }
        if (yearMenu != null) {
            if (offset != 0) PokyhTextButton(text = strings().timetable.toToday, onClick = onToday) else yearMenu()
        }
        PokyhIconButton(
            icon = PokyhIcons.chevronRight,
            contentDescription = strings().timetable.nextWeek,
            onClick = onNext,
            tinted = true,
            iconSize = 18.dp,
        )
    }
}

@Composable
private fun ModeSegmentedControl(mode: TimetableMode, onModeChange: (TimetableMode) -> Unit) {
    val t = strings().timetable
    PokyhSegmentedControl(
        options = TimetableMode.entries,
        selected = mode,
        onSelect = onModeChange,
        label = { if (it == TimetableMode.WEEK) t.modeWeek else t.modeDay },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PokyhSpacing.screenH)
            .padding(bottom = PokyhSpacing.lg),
    )
}

// ── Week mode (one pager page) ───────────────────────────────────────────────

@Composable
private fun WeekPageContent(
    state: WeekPageState,
    dayLabels: List<String>,
    dates: List<LocalDate>,
    dayNums: List<Int>,
    todayNum: Int,
    weekNumber: Int,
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
            } else if (state.entries.isEmpty()) {
                // A week without school: the holidays look like the time of year of the week shown.
                HolidayWeek(month = dates.firstOrNull()?.month?.number ?: 0, name = dev.plattnericus.pokyh.core.util.holidayNameOn(dayNums.firstOrNull() ?: 0))
            } else {
                val dayEntries = (0 until 6).map { d -> state.entries.filter { it.date == dayNums[d] } }
                val anyDayHasEntries = dayEntries.any { it.isNotEmpty() }
                WeekGrid(
                    dayEntries = dayEntries,
                    dayLabels = dayLabels,
                    dates = dates,
                    todayNum = todayNum,
                    dayNums = dayNums,
                    anyDayHasEntries = anyDayHasEntries,
                    onTap = onTap,
                    modifier = Modifier.fillMaxSize(),
                    weekNumber = weekNumber,
                    absences = absences,
                )
            }
        }
    }
}

// ── Day mode ─────────────────────────────────────────────────────────────────

@Composable
private fun DayModeContent(
    viewModel: TimetableViewModel,
    ui: TimetableUiState,
    pages: Map<Int, WeekPageState>,
    absences: List<AbsenceEntry>,
) {
    Column(Modifier.fillMaxSize()) {
        DayChipsRow(
            dayLabels = viewModel.dayLabels,
            selectedDay = ui.selectedDay,
            dates = (0 until 6).map { viewModel.dateOf(ui.weekOffset, it) },
            todayNum = viewModel.todayDateNum(),
            dayNums = (0 until 6).map { viewModel.dateNumOf(ui.weekOffset, it) },
            onSelect = viewModel::selectDay,
        )

        val pageState = pages[ui.weekOffset] ?: WeekPageState.Loading
        var dragAccumX by remember { mutableFloatStateOf(0f) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragAccumX = 0f },
                        onHorizontalDrag = { _, dragAmount -> dragAccumX += dragAmount },
                        onDragEnd = {
                            // iOS threshold: drag further than 48pt before switching day.
                            if (abs(dragAccumX) > 48f) {
                                if (dragAccumX < 0) viewModel.goNextDay() else viewModel.goPrevDay()
                            }
                        },
                    )
                },
        ) {
            when (pageState) {
                is WeekPageState.Loading -> TileRowSkeleton(
                    rows = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PokyhSpacing.screenH),
                )
                is WeekPageState.Error -> ErrorStateView(message = pageState.message, onRetry = { viewModel.retryWeek(ui.weekOffset) })
                is WeekPageState.Data if pageState.entries.isEmpty() && pageState.stale ->
                    OfflineStateView(title = strings().timetable.unknownTitle, message = strings().timetable.offlineUnknown, onRetry = { viewModel.retryWeek(ui.weekOffset) })
                is WeekPageState.Data -> {
                    val dayNum = viewModel.dateNumOf(ui.weekOffset, ui.selectedDay)
                    val dayEntries = pageState.entries.filter { it.date == dayNum }
                    val anyDayHasEntries = (0 until 6).any { d -> pageState.entries.any { it.date == viewModel.dateNumOf(ui.weekOffset, d) } }
                    val kind = TimetableSlots.dayKind(dayEntries, anyDayHasEntries, ui.selectedDay)
                    if (kind == DayKind.WEEKEND) {
                        // Not "Wochenende · Frei" on a card. A Saturday with no lessons is the
                        // absence of a timetable, not an entry in it, and dressing it up as one
                        // made an empty day the loudest thing on the screen.
                        PokyhInlineNotice(
                            icon = PokyhIcons.noExam,
                            text = strings().timetable.noLessons,
                            tint = Brand.success,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = PokyhSpacing.screenH),
                        )
                    } else if (kind != DayKind.NORMAL) {
                        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                            val first = remember(dayEntries) { TimetableSlots.buildSlots(dayEntries).firstOrNull() }
                            SpecialDayCard(
                                spec = specialDaySpecFor(kind, month = dayNum / 100 % 100, holidayName = dev.plattnericus.pokyh.core.util.holidayNameOn(dayNum)),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = PokyhSpacing.screenH),
                                plate = true,
                                onClick = if (kind != DayKind.ALL_CANCELLED && kind != DayKind.HOLIDAY) first?.let { s -> { viewModel.showDetail(s) } } else null,
                            )
                        }
                    } else {
                        // Colours for the day's subjects, handed out once per set of entries.
                        remember(pageState.entries) { SubjectHues.register(pageState.entries.map { it.subjectName }); pageState.entries }
                        val slots = TimetableSlots.buildSlots(dayEntries)
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = PokyhSpacing.screenH,
                                end = PokyhSpacing.screenH,
                                bottom = PokyhSpacing.xxxl,
                            ),
                            verticalArrangement = Arrangement.spacedBy(PokyhSpacing.rowGap),
                        ) {
                            itemsIndexed(slots, key = { _, s -> s.id }) { idx, slot ->
                                val shown = slot.replacement ?: slot.display
                                val absenceMark = if (shown.isCancelled) {
                                    null
                                } else {
                                    AbsenceMarks.markFor(
                                        absences = absences,
                                        dateNum = dayNum,
                                        startMinute = Fmt.minutes(shown.startTime),
                                        endMinute = Fmt.minutes(shown.endTime),
                                        nowDateNum = viewModel.todayDateNum(),
                                        nowMinute = schoolMinuteNow(),
                                    )
                                }
                                SlotRow(
                                    slot = slot,
                                    absenceMark = absenceMark,
                                    onClick = { viewModel.showDetail(slot) },
                                    modifier = Modifier.fadeIn(delayMillis = idx * 30),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayChipsRow(
    dayLabels: List<String>,
    selectedDay: Int,
    dates: List<LocalDate>,
    todayNum: Int,
    dayNums: List<Int>,
    onSelect: (Int) -> Unit,
) {
    PokyhDayPills(
        count = 6,
        selectedIndex = selectedDay,
        onSelect = onSelect,
        weekdayLabel = { dayLabels.getOrElse(it) { "" } },
        dayNumberLabel = { "${dates.getOrNull(it)?.day ?: ""}" },
        isToday = { dayNums.getOrNull(it) == todayNum },
        modifier = Modifier
            .padding(horizontal = PokyhSpacing.screenH)
            .padding(bottom = PokyhSpacing.lg),
    )
}

// ── Day-mode row ────────────────────────────────────────────────────────────

/**
 * A lesson in day mode. Same shape as Home's lesson row, so a lesson looks the same wherever it
 * appears — and the same *semantics* as the week grid: the leading stripe is the subject's
 * pastel bar, a changed field is a chip rather than prose, and a substitution shows both
 * lessons.
 *
 * Where the grid puts the cancelled original *beside* the replacement (it has no vertical room
 * to spend), the list puts it underneath: the row is already full-width, and reading "statt X"
 * as a second line is more direct than a second column two thumbs wide.
 */
@Composable
private fun SlotRow(slot: MergedSlot, onClick: () -> Unit, modifier: Modifier = Modifier, absenceMark: AbsenceMark? = null) {
    val colors = PokyhTheme.colors
    val isDark = colors.isDark
    // For a substitution the lesson that actually happens leads the row; `display` is then the
    // cancelled original, which becomes the "statt …" line under it.
    val shown = slot.replacement ?: slot.display
    val original = if (slot.replacement != null) slot.display else null
    val cancelled = shown.isCancelled
    val changes = shown.changes()
    val tone = when {
        cancelled -> statusTone(Brand.danger, isDark)
        shown.isExam -> statusTone(Brand.warning, isDark)
        slot.kind == SlotKind.EVENT -> statusTone(Brand.accentSoft, isDark)
        shown.subjectName.isEmpty() -> statusTone(Brand.accent, isDark)
        else -> subjectTone(shown.subjectName, isDark)
    }

    // The same wash the week grid lays over an absence, with the label as a chip in the title.
    val absenceWash = when (absenceMark) {
        null -> Color.Transparent
        AbsenceMark.ABSENT -> Brand.danger.copy(alpha = if (isDark) 0.16f else 0.08f)
        else -> colors.textSecondary.copy(alpha = if (isDark) 0.18f else 0.12f)
    }
    PokyhTileRow(
        modifier = modifier.drawWithContent {
            drawContent()
            if (absenceMark != null) drawOutline(PokyhShapes.lg.createOutline(size, layoutDirection, this), absenceWash)
        },
        onClick = onClick,
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.width(4.dp).height(44.dp).background(tone.bar, PokyhShapes.xs))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PokyhSpacing.xs)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm),
            ) {
                Text(
                    text = shown.subjectName.ifEmpty { shown.note ?: "—" },
                    style = PokyhType.headline,
                    color = if (cancelled) Brand.danger else colors.textPrimary,
                    textDecoration = if (cancelled) TextDecoration.LineThrough else TextDecoration.None,
                )
                slotBadge(slot)
                if (absenceMark != null) {
                    TagChip(
                        absenceMark.label,
                        if (absenceMark == AbsenceMark.ABSENT) Brand.danger else colors.textSecondary,
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.xs),
            ) {
                MetaField(shown.teacherName, changes.teacherChanged)
                if (shown.teacherName.isNotEmpty() && shown.roomName.isNotEmpty()) {
                    Text("·", style = PokyhType.footnote, color = colors.textTertiary)
                }
                MetaField(shown.roomName, changes.roomChanged)
            }
            if (original != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.xs),
                ) {
                    Icon(
                        imageVector = PokyhIcons.replacement,
                        contentDescription = null,
                        tint = colors.textTertiary,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = strings().timetable.insteadOf(original.subjectName.ifEmpty { original.note ?: "—" }),
                        style = PokyhType.caption,
                        color = colors.textTertiary,
                        textDecoration = TextDecoration.LineThrough,
                    )
                }
            }
        }
        Text(
            text = "${Fmt.time(shown.startTime)}\n${Fmt.time(shown.endTime)}",
            style = PokyhType.caption2.monospacedDigits(),
            color = colors.textTertiary,
            textAlign = TextAlign.End,
        )
    }
}

/** A teacher/room value, drawn as a filled accent chip when WebUntis says *this* is the field
 * that changed — the same highlight the week grid's cell uses, for the same reason. */
@Composable
private fun MetaField(text: String, changed: Boolean) {
    if (text.isEmpty()) return
    if (changed) {
        Text(
            text = text,
            style = PokyhType.caption,
            color = Brand.onAccent,
            modifier = Modifier
                .background(Brand.accent, PokyhShapes.xs)
                .padding(horizontal = PokyhSpacing.xs, vertical = 1.dp),
        )
    } else {
        Text(text, style = PokyhType.footnote, color = PokyhTheme.colors.textSecondary)
    }
}

@Composable
private fun slotBadge(slot: MergedSlot) {
    val d = slot.display
    when {
        d.isCancelled -> TagChip(strings().timetable.cancelled, Brand.danger)
        d.isExam -> TagChip(strings().timetable.exam, Brand.warning)
        slot.kind == SlotKind.REPLACEMENT -> TagChip(strings().timetable.substitution, Brand.orange)
        slot.kind == SlotKind.EVENT -> TagChip(strings().timetable.event, Brand.accent)
        else -> {}
    }
}

/** Shown for a week that is empty on the disk while offline — it could be holidays, or it could
 * be a week that was simply never loaded, and saying "Ferien" would be a guess. */
/**
 * A week without school, as on the web: the holiday scene of the time of year (the beach in
 * summer, snow in winter…), large, with "Ferien" and "Kein Unterricht" under it.
 */
@Composable
private fun HolidayWeek(month: Int, name: String? = null) {
    val t = strings().timetable
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = PokyhSpacing.lg, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (month in 1..12) {
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                PixelSpriteArt(holidaySprite(month), width = minOf(280.dp, maxWidth * 0.6f))
            }
        }
        Spacer(Modifier.size(28.dp))
        Text(name ?: t.holiday, style = PokyhType.largeTitle, color = PokyhTheme.colors.textPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.size(4.dp))
        Text(t.noLessons, style = PokyhType.callout.semibold(), color = PokyhTheme.colors.textSecondary, textAlign = TextAlign.Center)
    }
}

/** Minutes since midnight on the school's clock — the same zone the lesson times are in. */
private fun schoolMinuteNow(): Int =
    java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Europe/Rome"))
        .let { it.get(java.util.Calendar.HOUR_OF_DAY) * 60 + it.get(java.util.Calendar.MINUTE) }
