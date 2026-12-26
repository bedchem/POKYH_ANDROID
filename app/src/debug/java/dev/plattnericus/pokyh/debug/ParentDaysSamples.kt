package dev.plattnericus.pokyh.debug

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.core.parentdays.ParentDaysStore
import dev.plattnericus.pokyh.core.parentdays.ParentDaysStore.Coming
import dev.plattnericus.pokyh.data.model.ParentDay
import dev.plattnericus.pokyh.data.model.ParentDayPhase
import dev.plattnericus.pokyh.data.model.ParentDayState
import dev.plattnericus.pokyh.ui.parentdays.ParentDaysNotice
import dev.plattnericus.pokyh.ui.parentdays.ParentDaysPage
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import kotlinx.coroutines.delay

private const val TODAY_PAGE = "https://lbs-brixen.webuntis.com/today?school=lbs-brixen"

private val soon = Coming(
    ParentDay(
        title = "Elternsprechtag für VOLLZEITKLASSEN (nicht für Lehrlinge)", start = "2027-01-25", end = "2027-01-26",
        opens = "2027-01-16T00:30", note = "Die Anmeldephase beginnt am 16.01.2027 00:30", url = TODAY_PAGE,
    ),
    ParentDayState.Before,
)
private val open = Coming(soon.day.copy(id = 42, until = "2027-01-22T12:00"), ParentDayState.Open)
private val registered = Coming(open.day.copy(phase = ParentDayPhase.Open, enrolled = 3), ParentDayState.Registered)
private val waiting = Coming(ParentDay(title = "Sprechtag für Lehrlinge", start = "2027-02-03", end = "2027-02-03", url = TODAY_PAGE), ParentDayState.Waiting)
private val spring = Coming(
    ParentDay(title = "Sprechtag im Frühling", start = "2027-04-12", end = "2027-04-12", note = "Die Termine werden noch bekannt gegeben.", url = TODAY_PAGE),
    ParentDayState.Note,
)

/** `--es store none|soon|open|registered|many`: sample days for Home, Schule and the search of the running app, until WebUntis says something else. */
internal fun sampleDays(which: String): List<ParentDay> = when (which) {
    "soon" -> listOf(soon)
    "open" -> listOf(open)
    "registered" -> listOf(registered)
    "many" -> listOf(open, waiting, spring)
    else -> emptyList()
}.map { if (it.state == ParentDayState.Waiting) it.day.copy(phase = ParentDayPhase.Waiting) else if (it.state == ParentDayState.Open) it.day.copy(phase = ParentDayPhase.Open) else it.day }

/** The parent-teacher days with sample data: `--es part home` the notice in every state, `page|one|empty|failed|loading` their page, `school<n>` Schule of a WebUntis account with n of them. */
@Composable
internal fun ParentDaysSamples(part: String) {
    val page: @Composable (ParentDaysStore.State) -> Unit = {
        Column(Modifier.fillMaxSize().background(PokyhTheme.colors.bg).statusBarsPadding()) { ParentDaysPage(it, false, {}, {}, {}) }
    }
    when (part) {
        "page" -> page(ParentDaysStore.State(listOf(open, waiting, spring), known = true))
        "one" -> page(ParentDaysStore.State(listOf(soon), known = true))
        "empty" -> page(ParentDaysStore.State(known = true))
        "failed" -> page(ParentDaysStore.State(failed = true))
        "registered" -> page(ParentDaysStore.State(listOf(registered), known = true))
        "loading" -> page(ParentDaysStore.State())
        "school0", "school1", "school3" -> Column(Modifier.fillMaxSize().background(PokyhTheme.colors.bg).statusBarsPadding()) {
            dev.plattnericus.pokyh.ui.school.SchoolHub(
                dev.plattnericus.pokyh.ui.school.SchoolHubViewModel.UiState(),
                dev.plattnericus.pokyh.core.bell.BellStore.Waiting(todos = 3, reminders = 1),
                unread = 2, parentDays = part.last().digitToInt(), onNavigate = {},
            )
        }
        else -> {
            // The last one arrives late, as the very first answer does.
            var late by remember { mutableStateOf(emptyList<Coming>()) }
            LaunchedEffect(Unit) { delay(2_500); late = listOf(spring) }
            BoxWithConstraints(Modifier.fillMaxSize().background(PokyhTheme.colors.bg).statusBarsPadding()) {
                val wide = maxWidth >= 680.dp
                Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = PokyhSpacing.screenH)) {
                    listOf(listOf(soon), listOf(open), listOf(registered), listOf(open, waiting, spring), emptyList(), late).forEach { days ->
                        ParentDaysNotice(days, gap = PokyhSpacing.lg) {}
                    }
                    Text("…", style = PokyhType.callout, color = PokyhTheme.colors.textTertiary, modifier = Modifier.padding(top = PokyhSpacing.section))
                }
            }
        }
    }
}
