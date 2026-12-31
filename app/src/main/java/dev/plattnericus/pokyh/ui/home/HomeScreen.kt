package dev.plattnericus.pokyh.ui.home

import dev.plattnericus.pokyh.ui.parentdays.ParentDaysNotice
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import kotlinx.datetime.number
import kotlinx.datetime.LocalDate
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.Brand
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Box
import dev.plattnericus.pokyh.ui.grades.MarkRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.i18n.HomeStrings
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.core.util.Fmt
import dev.plattnericus.pokyh.core.util.GradeScales
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.state.ModerationState
import dev.plattnericus.pokyh.ui.components.ErrorStateView
import dev.plattnericus.pokyh.ui.components.PixelState
import dev.plattnericus.pokyh.ui.components.PokyhCard
import dev.plattnericus.pokyh.ui.components.PokyhFeatureTile
import dev.plattnericus.pokyh.ui.components.PokyhPullRefresh
import dev.plattnericus.pokyh.ui.components.PokyhSection
import dev.plattnericus.pokyh.ui.components.PokyhTabHeader
import dev.plattnericus.pokyh.ui.components.TileRowSkeleton
import dev.plattnericus.pokyh.ui.components.headerScroll
import dev.plattnericus.pokyh.ui.mensa.MissingMensaCard
import dev.plattnericus.pokyh.ui.moderation.ModerationBanner
import dev.plattnericus.pokyh.core.calm.HoldOpening
import dev.plattnericus.pokyh.ui.moderation.rememberServerNow
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.ui.pixel.PixelSprite
import dev.plattnericus.pokyh.ui.theme.DecorativeTone
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.fadeIn
import dev.plattnericus.pokyh.ui.theme.wideContent
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Home: the two things one writes from here, the four places without a tab, the next exam, the
 * newest grades and messages, and the Mensa. The same for everyone and always in this order.
 */
@Composable
fun HomeScreen(
    onNavigate: (String) -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val parentDays by viewModel.parentDays.collectAsStateWithLifecycle()
    // The app opens with all of the page. Parent days are only WebUntis' to say.
    HoldOpening {
        val asksUntis = state.session?.let { it.hasUntis && !it.isRegister } == true
        state.whole && (state.error != null || !asksUntis || parentDays.known || parentDays.failed)
    }

    Column(Modifier.fillMaxSize().wideContent()) {
        // The greeting is the heading here, as on iOS; the bar only says whose app it is.
        PokyhTabHeader(title = "POKYH", onNavigate = onNavigate, scrolled = headerScroll(list), quiet = true)
        val error = state.error
        if (error != null) {
            ErrorStateView(message = error, onRetry = viewModel::retry)
        } else {
            PokyhPullRefresh(refreshing, viewModel::refresh) { HomeContent(state, list, onNavigate, viewModel) }
        }
    }
}

/** The greeting, the name in the accent, over the day and the class. */
@Composable
private fun HomeGreeting(session: UserSession?, now: LocalDate, wide: Boolean) {
    val t = strings().home
    val c = strings().common
    val colors = PokyhTheme.colors
    val name = remember(session, t) { if (session == null) t.welcome else firstNameOf(session) }
    val heading = buildAnnotatedString {
        append(currentGreeting(t))
        if (name.isNotEmpty()) {
            append(", ")
            withStyle(SpanStyle(color = if (colors.isDark) colors.accentText else Brand.accent)) { append(name) }
        }
    }
    val day = "${c.weekdays[now.dayOfWeek.ordinal]}, ${c.dayMonth(now.day, now.month.number)}"
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BoxWithConstraints {
            val style = if (wide) PokyhType.display.copy(fontSize = 44.sp, lineHeight = 48.sp) else PokyhType.display
            // One line where a slightly smaller size makes it one; a long name takes a second.
            val measurer = rememberTextMeasurer()
            val fits = remember(heading.text, style, constraints.maxWidth) {
                constraints.maxWidth / measurer.measure(heading.text, style, softWrap = false, maxLines = 1).size.width.toFloat()
            }
            val shown = if (fits < 1f && fits > 0.76f) style.copy(fontSize = style.fontSize * (fits * 0.99f)) else style
            Text(heading, style = shown, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
        }
        Text(listOf(day, session?.klasseName.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "), style = PokyhType.callout, color = colors.textSecondary)
    }
}

@Composable
private fun HomeContent(state: HomeViewModel.UiState, list: LazyListState, onNavigate: (String) -> Unit, viewModel: HomeViewModel) {
    // A mute or ban in force stands above everything; without one nothing does.
    val standing by ModerationState.standing.collectAsStateWithLifecycle()
    val restricted = ModerationState.restriction(standing, rememberServerNow()) != null
    val mensaMissing by viewModel.mensaMissing.collectAsStateWithLifecycle()

    // The second value: it stands beside another block and is as tall as that one.
    val exam: @Composable (Modifier, Boolean) -> Unit = { m, paired ->
        ExamBlock(
            exam = state.nextExam,
            loaded = state.examsLoaded,
            unknown = state.examsUnknown,
            onOpen = { state.nextExam?.let { viewModel.openTimetableAt(it.date, it.id) } },
            paired = paired,
            modifier = m,
        )
    }
    val grades: @Composable (Modifier, Boolean) -> Unit = { m, paired ->
        GradesSection(
            loading = state.loadingGrades,
            grades = state.recentGrades,
            unavailable = state.gradesUnavailable,
            onAll = viewModel::selectGradesTab,
            onOpen = { onNavigate(PokyhDestinations.gradeSubject(it.lessonId, dev.plattnericus.pokyh.core.util.SchoolDates.currentSchoolYear)) },
            paired = paired,
            modifier = m,
        )
    }
    val messages: @Composable (Modifier, Boolean) -> Unit = { m, paired ->
        MessagesBlock(
            loading = state.loadingMessages,
            messages = state.recentMessages,
            unavailable = state.messagesUnavailable,
            onAll = { onNavigate(PokyhDestinations.MESSAGES) },
            onOpen = { onNavigate(PokyhDestinations.messageDetail(it.id, reply = true)) },
            paired = paired,
            modifier = m,
        )
    }
    val mensa: @Composable (Modifier, Boolean) -> Unit = { m, paired ->
        if (mensaMissing) MissingMensaCard(onOpen = viewModel::selectMensaTab, modifier = m)
        else MensaBlock(
            loading = state.loadingMensa,
            week = state.mensaWeek,
            ratings = state.dishRatings,
            ratingsLoading = state.loadingDishRatings,
            ratingsUnavailable = state.dishRatingsUnavailable,
            onAll = viewModel::selectMensaTab,
            onOpen = { onNavigate(PokyhDestinations.dishDetail(it.id)) },
            paired = paired,
            modifier = m,
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // From an upright tablet on, the side bar already taken off.
        val wide = maxWidth >= 680.dp
        // The lists are wider than what stands beside them once there is room for it.
        val roomy = maxWidth >= 860.dp
        val (small, large) = if (roomy) 5f to 7f else 1f to 1f
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = PokyhSpacing.screenH,
                end = PokyhSpacing.screenH,
                top = PokyhSpacing.sm,
                bottom = PokyhSpacing.xxxl,
            ),
            verticalArrangement = Arrangement.spacedBy(PokyhSpacing.section),
        ) {
            item(key = "greeting") {
                val today by viewModel.day.collectAsStateWithLifecycle()
                val actions: @Composable () -> Unit = {
                    if (state.session?.hasUntis != false) {
                        HomeActions(
                            canReport = state.canReport,
                            wide = wide,
                            onWrite = { onNavigate(PokyhDestinations.messagesCompose()) },
                            onReport = { onNavigate(PokyhDestinations.absencesReport()) },
                        )
                    }
                }
                // The two actions beside the greeting where there is room, as on iOS, else under it.
                Column(Modifier.fadeIn(0)) {
                    if (roomy) {
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.xxl)) {
                            Box(Modifier.weight(1f)) { HomeGreeting(state.session, today.date, true) }
                            actions()
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(PokyhSpacing.lg)) {
                            HomeGreeting(state.session, today.date, wide)
                            actions()
                        }
                    }
                }
            }
            if (restricted) item(key = "standing") { ModerationBanner(Modifier.fadeIn(20)) }

            // Without WebUntis only what works without a school account.
            if (state.session?.hasUntis == false) {
                item(key = "nountis") {
                    NoUntisBlock(
                        onTodos = { onNavigate(PokyhDestinations.TODOS) },
                        onReminders = { onNavigate(PokyhDestinations.REMINDERS) },
                        modifier = Modifier.fadeIn(20),
                    )
                }
                item(key = "mensa") { mensa(Modifier.fadeIn(60), false) }
                return@LazyColumn
            }

            item(key = "places") {
                Column(Modifier.fadeIn(20)) {
                    PlacesGrid(columns = if (wide) 4 else 2, state = state, onGrades = viewModel::selectGradesTab, onNavigate = onNavigate)
                    // Part of this item, so what stands below never jumps when it comes or goes.
                    val parentDays by viewModel.parentDays.collectAsStateWithLifecycle()
                    ParentDaysNotice(parentDays.days, gap = PokyhSpacing.md) { onNavigate(PokyhDestinations.PARENT_DAYS) }
                }
            }
            if (wide) {
                // Side by side in pairs, each as tall as the other.
                item(key = "exam+grades") {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).fadeIn(60), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        exam(Modifier.weight(small).fillMaxHeight(), true)
                        grades(Modifier.weight(large).fillMaxHeight(), true)
                    }
                }
                item(key = "messages+mensa") {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).fadeIn(100), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        messages(Modifier.weight(large).fillMaxHeight(), true)
                        mensa(Modifier.weight(small).fillMaxHeight(), true)
                    }
                }
            } else {
                item(key = "exam") { exam(Modifier.fadeIn(60), false) }
                item(key = "grades") { grades(Modifier.fadeIn(100), false) }
                item(key = "messages") { messages(Modifier.fadeIn(140), false) }
                item(key = "mensa") { mensa(Modifier.fadeIn(180), false) }
            }
        }
    }
}

/** Morning until 11, the day until 17, the evening after. */
private fun currentGreeting(t: HomeStrings): String {
    val hour = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).hour
    return when {
        hour < 11 -> t.morning
        hour < 17 -> t.day
        else -> t.evening
    }
}

/**
 * The first name for the greeting, as the web finds it (components/app/hooks.ts, useFirstName):
 * WebUntis gives "Pfeifer Emanuel", surname first, so the word of the real name that a part of
 * the login name starts with — "pfei-eman" → "Emanuel" — the later parts first. A guardian is
 * greeted without a name; when nothing matches, the greeting has none either rather than the
 * login name. An account without WebUntis has only its login name. The Digitales Register gives
 * "Anna Muster", first name first.
 */
internal fun firstNameOf(session: UserSession?): String {
    if (session == null || session.isParent) return ""
    if (!session.hasUntis) return session.username
    val words = session.personName.orEmpty().trim().split(NameGaps).filter { it.isNotEmpty() }
    // The Digitales Register names the person "first names, surname" and its login names are
    // codes: the first word is the first name.
    if (session.isRegister) return words.firstOrNull().orEmpty()
    val parts = session.username.lowercase().split(LoginGaps).filter { it.length >= 2 }
    for (part in parts.reversed()) {
        words.firstOrNull { it.lowercase().startsWith(part) }?.let { return it }
    }
    return ""
}

private val NameGaps = Regex("\\s+")
private val LoginGaps = Regex("[-._\\s]+")

// ── The four places ─────────────────────────────────────────────────────────

private class Place(val title: String, val tone: DecorativeTone, val glyph: ImageVector, val note: String?, val onClick: () -> Unit)

/**
 * Four places, each with its own tone and always in the same corner, so one learns them by colour
 * as well as by name. The small print is what is waiting there.
 */
@Composable
private fun PlacesGrid(columns: Int, state: HomeViewModel.UiState, onGrades: () -> Unit, onNavigate: (String) -> Unit) {
    val dark = PokyhTheme.colors.isDark
    val t = strings().home
    val places = listOf(
        Place(
            strings().nav.grades, PokyhDecorative.periwinkle(dark), PokyhIcons.tileGrades,
            state.gradeAverage?.let { "Ø ${Fmt.fixed(it, 2)} · ${t.subjects(state.subjectCount)}" }, onGrades,
        ),
        Place(t.absences, PokyhDecorative.butter(dark), PokyhIcons.tileAbsences, state.absenceNote) { onNavigate(PokyhDestinations.ABSENCES) },
        Place(
            t.todos, PokyhDecorative.sage(dark), PokyhIcons.tileTodos,
            if (state.todosLoaded && !state.todosUnavailable) t.todosNote(state.openTodos.size) else null,
        ) { onNavigate(PokyhDestinations.TODOS) },
        Place(
            t.reminders, PokyhDecorative.blush(dark), PokyhIcons.tileReminders,
            if (state.remindersLoaded && !state.remindersUnavailable) t.remindersNote(state.upcomingReminders.size) else null,
        ) { onNavigate(PokyhDestinations.REMINDERS) },
    )
    Column(verticalArrangement = Arrangement.spacedBy(PokyhSpacing.md)) {
        places.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.md)) {
                row.forEach { place ->
                    PokyhFeatureTile(
                        title = place.title,
                        tone = place.tone,
                        glyph = place.glyph,
                        onClick = place.onClick,
                        // Its line is kept while the note is on its way: the tiles stay as high as each other.
                        subtitle = place.note.orEmpty(),
                        minHeight = 132.dp,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

// ── The newest grades ───────────────────────────────────────────────────────

/** The three grades entered last, each with its subject, the exam's date, and the mark in its tone. */
@Composable
private fun GradesSection(
    loading: Boolean,
    grades: List<HomeViewModel.RecentGrade>,
    unavailable: Boolean,
    onAll: () -> Unit,
    onOpen: (HomeViewModel.RecentGrade) -> Unit,
    modifier: Modifier = Modifier,
    paired: Boolean = false,
) {
    val t = strings().home
    val tall = if (paired) Modifier.fillMaxHeight() else Modifier
    PokyhSection(modifier = modifier, title = strings().grades.recentTitle, onOpen = onAll, paired = paired) {
        when {
            loading && grades.isEmpty() -> TileRowSkeleton(rows = 3)
            unavailable && grades.isEmpty() -> HomeStateCard(PixelSprite.Unplugged, t.gradesOffline, tall)
            // At the start of a school year there are none for weeks: say so rather than leave a hole.
            grades.isEmpty() -> HomeStateCard(PixelSprite.Empty, t.noGrades, tall)
            else -> PokyhCard(tall, padding = PokyhSpacing.sm) {
                Column(tall, verticalArrangement = Arrangement.SpaceEvenly) {
                    grades.forEach { grade -> MarkRow(grade.subject, Fmt.day(grade.date), grade.value) { onOpen(grade) } }
                }
            }
        }
    }
}

/** The web's mark tones (`MARK_TONE` by `gradeClass`): sage from 6, butter above 4, blush at 4 and below. */
@Composable
internal fun markTone(v: Double): DecorativeTone {
    val dark = PokyhTheme.colors.isDark
    val s = GradeScales.current
    return when {
        !s.certain -> DecorativeTone(PokyhTheme.colors.cardAlt, PokyhTheme.colors.textPrimary)
        s.passes(v) -> PokyhDecorative.sage(dark)
        !s.isCritical(v) -> PokyhDecorative.butter(dark)
        else -> PokyhDecorative.blush(dark)
    }
}

/** A block of Home with nothing to show, or that couldn't be loaded: a small scene and why. */
@Composable
internal fun HomeStateCard(sprite: PixelSprite, title: String, modifier: Modifier = Modifier) {
    PokyhCard(modifier = modifier, padding = 0.dp) {
        PixelState(title = title, sprite = sprite, compact = true)
    }
}

