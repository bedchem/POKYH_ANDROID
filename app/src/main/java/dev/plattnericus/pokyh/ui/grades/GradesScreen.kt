@file:OptIn(ExperimentalMaterial3Api::class)

package dev.plattnericus.pokyh.ui.grades

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.rememberCoroutineScope
import dev.plattnericus.pokyh.ui.theme.PokyhPage
import dev.plattnericus.pokyh.ui.components.YearMenu
import dev.plattnericus.pokyh.ui.components.PageControls
import dev.plattnericus.pokyh.core.util.todayLocalDate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.core.util.GradeScales
import dev.plattnericus.pokyh.data.model.GradeEntry
import dev.plattnericus.pokyh.data.model.SubjectGrades
import dev.plattnericus.pokyh.ui.components.AsOfLabel
import dev.plattnericus.pokyh.ui.components.ErrorStateView
import dev.plattnericus.pokyh.ui.components.LoadingFade
import dev.plattnericus.pokyh.ui.components.PokyhCard
import dev.plattnericus.pokyh.ui.components.PokyhPullRefresh
import dev.plattnericus.pokyh.ui.components.PokyhSectionHeader
import dev.plattnericus.pokyh.ui.components.PokyhTabHeader
import dev.plattnericus.pokyh.ui.components.SkeletonBlock
import dev.plattnericus.pokyh.ui.components.headerScroll
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.fadeIn
import dev.plattnericus.pokyh.ui.theme.wideContent

/**
 * Noten: how one stands, then what came in last, then every subject. The average is the page's one
 * large number; a subject opens in place with its marks ([SubjectList]).
 * The school year is in the header, behind the title.
 *
 * The figures agree with the web app's for the same account ([buildGradesDashboard]). With no
 * grades at all the cards stand there with empty values, so the page looks like itself at the
 * start of a school year.
 */
@Composable
fun GradesScreen(
    onSubjectClick: (lessonId: Int, year: Int) -> Unit,
    onNavigate: (String) -> Unit,
    viewModel: GradesViewModel = hiltViewModel(),
) {
    val year by viewModel.year.collectAsStateWithLifecycle()
    val years by viewModel.availableYears.collectAsStateWithLifecycle()
    val sort by viewModel.sort.collectAsStateWithLifecycle()
    val subjects by viewModel.subjects.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val freshness by viewModel.freshness.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    val g = strings().grades
    val dashboard = remember(subjects, g, GradeScales.current) { buildGradesDashboard(subjects, todayLocalDate()) }

    PokyhPage(
        modifier = Modifier.wideContent(),
        topBar = {
            PokyhTabHeader(
                title = strings().nav.grades,
                onNavigate = onNavigate,
                scrolled = headerScroll(listState),
            )
        },
    ) { innerPadding ->
        PokyhPullRefresh(refreshing, viewModel::refresh, Modifier.padding(innerPadding)) {
            when {
                loading -> Unit
                // With grades on screen a failed refresh takes nothing away.
                error != null && subjects.isEmpty() -> ErrorStateView(message = error!!, onRetry = viewModel::retry)
                else -> GradesContent(
                    listState = listState,
                    dashboard = dashboard,
                    freshness = freshness,
                    subjects = subjects,
                    sort = sort,
                    onSortChange = viewModel::selectSort,
                    year = year,
                    years = years,
                    onYearChange = viewModel::selectYear,
                    onSubjectClick = onSubjectClick,
                )
            }
            LoadingFade(loading) { GradesSkeleton() }
        }
    }
}

@Composable
private fun GradesContent(
    listState: LazyListState,
    dashboard: GradesDashboard,
    freshness: GradesViewModel.Freshness,
    subjects: List<SubjectGrades>,
    sort: GradesViewModel.SortMode,
    year: Int,
    years: List<Int>,
    onYearChange: (Int) -> Unit,
    onSortChange: (GradesViewModel.SortMode) -> Unit,
    onSubjectClick: (lessonId: Int, year: Int) -> Unit,
) {
    val g = strings().grades
    val onSubject = { lessonId: Int -> onSubjectClick(lessonId, year) }
    val wide = LocalConfiguration.current.screenWidthDp >= 720
    val side = Modifier.padding(horizontal = PokyhSpacing.screenH)
    val listed = remember { SubjectListState() }
    val scope = rememberCoroutineScope()
    // Room for the header's edge over the subject one is brought to.
    val above = with(LocalDensity.current) { 12.dp.roundToPx() }
    val onMarks = { marks: List<RecentGradeItem> ->
        scope.launch { listed.reveal(marks, listState, item = 2 + (if (freshness.stale) 1 else 0) + (if (dashboard.recent.isNotEmpty()) 1 else 0), above) }
        Unit
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = PokyhSpacing.xs, bottom = PokyhSpacing.xxxl),
    ) {
        item(key = "controls") {
            PageControls(side.padding(bottom = PokyhSpacing.md)) { YearMenu(year, years, onYearChange) }
        }
        if (freshness.stale) item(key = "asOf") { AsOfLabel(savedAt = freshness.savedAt, stale = true, modifier = side.padding(bottom = PokyhSpacing.sm)) }
        item(key = "cards") {
            if (wide) {
                // Beside each other both are as tall as the taller one.
                Row(side.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.md)) {
                    AverageCard(dashboard, onMarks, Modifier.weight(1f).fillMaxHeight().fadeIn())
                    DistributionCard(dashboard, Modifier.weight(1f).fillMaxHeight().fadeIn(40))
                }
            } else {
                Column(side, verticalArrangement = Arrangement.spacedBy(PokyhSpacing.md)) {
                    AverageCard(dashboard, onMarks, Modifier.fadeIn())
                    DistributionCard(dashboard, Modifier.fadeIn(40))
                }
            }
        }
        if (dashboard.recent.isNotEmpty()) {
            item(key = "recent") {
                Column(Modifier.padding(top = PokyhSpacing.section).fadeIn(80)) {
                    PokyhSectionHeader(g.recentTitle, side)
                    RecentStrip(dashboard.recent, onOpen = { onSubject(it.lessonId) }, Modifier.padding(top = PokyhSpacing.headerContent))
                }
            }
        }
        item(key = "subjects") {
            SubjectList(listed, subjects, sort, year, onSortChange, onSubjectClick, side.padding(top = PokyhSpacing.xxxl).fadeIn(120))
        }
    }
}

/** While the marks load: the average with its line, the two ends and the subjects, in outline. */
@Composable
private fun GradesSkeleton() {
    Column(
        Modifier.fillMaxSize().padding(horizontal = PokyhSpacing.screenH).padding(top = PokyhSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(PokyhSpacing.lg),
    ) {
        PokyhCard {
            Column(verticalArrangement = Arrangement.spacedBy(PokyhSpacing.lg)) {
                SkeletonBlock(height = 16.dp, width = 130.dp)
                SkeletonBlock(height = 52.dp, width = 150.dp)
                SkeletonBlock(height = 76.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.xl)) { repeat(2) { SkeletonBlock(height = 38.dp, width = 130.dp) } }
            }
        }
        PokyhCard(padding = 0.dp) {
            repeat(4) {
                Row(Modifier.fillMaxWidth().height(62.dp).padding(horizontal = PokyhSpacing.card), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { SkeletonBlock(height = 18.dp, width = 140.dp) }
                    SkeletonBlock(height = 32.dp, width = 56.dp)
                }
            }
        }
    }
}

@Composable
internal fun sortLabel(mode: GradesViewModel.SortMode): String {
    val g = strings().grades
    return when (mode) {
        GradesViewModel.SortMode.NAME -> g.sortName
        GradesViewModel.SortMode.AVG_DESC -> g.sortBest
        GradesViewModel.SortMode.AVG_ASC -> g.sortWorst
        GradesViewModel.SortMode.RECENT -> g.sortRecent
    }
}

/**
 * `gradeDisplay(_:)` — falls back through text -> markName -> examType -> "Prüfung", and treats a
 * label that's really just the mark again ("7", "6.5", "7/10") as no label at all, matching the
 * web's `isGradeLike` guard.
 */
fun gradeDisplay(g: GradeEntry): String {
    val raw = g.text.ifEmpty { g.markName.ifEmpty { g.examType } }.trim()
    if (raw.isEmpty()) return I18n.s.grades.exam
    val normalized = raw.replace(',', '.').replace(LongDash, "-").trim()
    return if (GradeLike.matches(normalized)) I18n.s.grades.exam else raw
}

private val LongDash = Regex("[−–—]")
private val GradeLike = Regex("""^(?:\d{1,2}(?:\.\d{1,2})?[+\-]?|\d{1,2}/\d{1,2})$""")
