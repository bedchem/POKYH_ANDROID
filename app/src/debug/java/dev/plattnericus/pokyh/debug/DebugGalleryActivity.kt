package dev.plattnericus.pokyh.debug

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import dev.plattnericus.pokyh.core.art.ArtStyle
import dev.plattnericus.pokyh.core.art.LocalArtStyle
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.i18n.LocalStrings
import dev.plattnericus.pokyh.core.i18n.stringsFor
import dev.plattnericus.pokyh.core.recap.RecapStoryModel
import dev.plattnericus.pokyh.data.model.Dish
import dev.plattnericus.pokyh.data.model.DishRatingsData
import dev.plattnericus.pokyh.data.model.MessagePreview
import dev.plattnericus.pokyh.data.model.TimetableEntry
import dev.plattnericus.pokyh.ui.components.SpecialDayCard
import dev.plattnericus.pokyh.ui.home.ExamBlock
import dev.plattnericus.pokyh.ui.home.HomeViewModel
import dev.plattnericus.pokyh.ui.home.MensaBlock
import dev.plattnericus.pokyh.ui.home.MessagesBlock
import dev.plattnericus.pokyh.ui.mensa.DishPhoto
import dev.plattnericus.pokyh.ui.recap.RecapSlidePreview
import dev.plattnericus.pokyh.ui.theme.PokyhAppTheme
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhThemeMode
import dev.plattnericus.pokyh.ui.timetable.specialDaySpecFor
import dev.plattnericus.pokyh.data.untis.DayKind

/**
 * Debug builds only: the app's new pieces with sample data, to look at them without signing in
 * — the account menu (tap the picture), the bell, the Home blocks, the tile of a
 * dish without a photo, the special days' scenes and recap pages. Started with
 * `adb shell am start -n dev.plattnericus.project.debug/dev.plattnericus.pokyh.debug.DebugGalleryActivity`
 * (`--ez dark true` for the dark theme; `--es recap summary` shows only the recap's last page,
 * full screen, as the story has it; `--es art scenes` every drawing, see [ArtGallery], in the art style
 * `--es style pixel|clean`; `--es form report|reminder|rows|delete|licenses|comments|blocked|parentdays|notes` a form or dialog; `--es motion opening|page|unlock`, see [MotionGallery]).
 */
@AndroidEntryPoint
class DebugGalleryActivity : FragmentActivity() {
    @javax.inject.Inject lateinit var parentDays: dev.plattnericus.pokyh.core.parentdays.ParentDaysStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val dark = intent.getBooleanExtra("dark", false)
        val recap = intent.getStringExtra("recap")
        val art = intent.getStringExtra("art")
        val motion = intent.getStringExtra("motion")
        val form = intent.getStringExtra("form")
        intent.getStringExtra("store")?.let { which -> parentDays.show(sampleDays(which)) }
        val asked = ArtStyle.of(intent.getStringExtra("style")) ?: ArtStyle.Clean
        setContent {
            val lang by I18n.lang.collectAsStateWithLifecycle()
            var style by remember { mutableStateOf(asked) }
            CompositionLocalProvider(LocalStrings provides stringsFor(lang), LocalArtStyle provides style) {
                PokyhAppTheme(if (dark) PokyhThemeMode.Dark else PokyhThemeMode.Light) {
                    when {
                        motion != null -> MotionGallery(motion, intent.getIntExtra("busy", 500), intent.getIntExtra("page", 0), intent.getIntExtra("accounts", 1))
                        form == "parentdays" -> ParentDaysSamples(intent.getStringExtra("part") ?: "home")
                        form == "notes" -> FeedbackSamples()
                        form != null -> FormGallery(form)
                        art != null -> ArtGallery(art, style, onStyle = { style = it })
                        recap == "summary" -> RecapLastPage()
                        else -> Gallery()
                    }
                }
            }
        }
    }
}

/** A form or dialog that otherwise needs an account, with sample data; nothing is sent. */
@androidx.compose.runtime.Composable
private fun FormGallery(form: String) {
    var open by remember { mutableStateOf(true) }
    var blocked by remember { mutableStateOf(emptySet<String>()) }
    Column(Modifier.fillMaxSize().background(PokyhTheme.colors.bg).verticalScroll(rememberScrollState()).statusBarsPadding().padding(16.dp)) {
        when (form) {
            // A class's reminders as their list has them: someone else's with three dots, one's own without.
            "rows" -> androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(androidx.compose.ui.unit.Dp(12f))) {
                fun sample(title: String, body: String, hours: Long, by: String) = dev.plattnericus.pokyh.data.model.ApiReminder(
                    id = title, classId = "4a", title = title, body = body, remindAt = java.time.Instant.now().plusSeconds(hours * 3600).toString(),
                    createdBy = by, createdByName = by, createdByUsername = by, createdAt = "",
                )
                var reported by remember { mutableStateOf(false) }
                dev.plattnericus.pokyh.ui.reminders.ReminderRow(sample("Mathe-Schularbeit", "Kapitel 4 und 5, Taschenrechner und Geodreieck nicht vergessen", 75, "KimLee"), mine = false, overdue = false, onClick = {}, onShare = {}, reported = reported, onReport = { reported = true }.takeIf { !reported }, onBlock = {})
                dev.plattnericus.pokyh.ui.reminders.ReminderRow(sample("Zettel abgeben", "", -2, "KimLee"), mine = false, overdue = true, onClick = {}, onShare = {}, onReport = {}, onBlock = {})
                dev.plattnericus.pokyh.ui.reminders.ReminderRow(sample("Meine eigene", "Ohne Punkte", 5, "ich"), mine = true, overdue = false, onClick = {}, onShare = {})
            }
            "blocked" -> {
                var people by remember { mutableStateOf(listOf("KimLee", "MüllerAnnaMagdalena", null).mapIndexed { i, n -> dev.plattnericus.pokyh.state.AppState.BlockedPerson("p$i", n) }) }
                androidx.compose.foundation.layout.Box(Modifier.height(androidx.compose.ui.unit.Dp(700f))) {
                    dev.plattnericus.pokyh.ui.profile.BlockedPeopleList(people, onUnblock = { people = people - it }, onUnblockAll = { people = emptyList() })
                }
            }
            "licenses" -> dev.plattnericus.pokyh.ui.components.SettingsCard { dev.plattnericus.pokyh.ui.settings.LicenseItems() }
            "comments" -> dev.plattnericus.pokyh.ui.components.CommentSection(
                title = "Kommentare",
                comments = listOf("eva" to "Mega gut heute!", "tom" to "Zu salzig.", "ich" to "Fand ich auch.").mapIndexed { i, (who, text) ->
                    dev.plattnericus.pokyh.ui.components.CommentUiItem(id = "c$i", authorId = who, authorName = who, body = text, createdAtEpochMs = System.currentTimeMillis() - 3_600_000L * (i + 1))
                },
                currentUserId = "ich",
                blocked = blocked,
                onBlock = { blocked = blocked + it.authorId },
                onReport = { _, _, _, _ -> dev.plattnericus.pokyh.ui.components.CommentOutcome.Ok },
                onDelete = {},
            )
        }
        if (open) when (form) {
            "report", "reminder" -> dev.plattnericus.pokyh.ui.components.ReportDialog(
                if (form == "report") dev.plattnericus.pokyh.ui.components.Reportable.Comment else dev.plattnericus.pokyh.ui.components.Reportable.Reminder,
                onDismiss = { open = false },
                onSend = { _, _, _ -> true },
            )
            "delete" -> dev.plattnericus.pokyh.ui.profile.DeleteAccountDialog(onDismiss = { open = false }, onConfirm = { open = false })
        }
    }
}

private fun entry(date: Int, subject: String, start: Int, end: Int, exam: Boolean = false) = TimetableEntry(
    id = date + start, lessonId = 1, date = date, startTime = start, endTime = end,
    subjectName = subject, subjectLong = subject, teacherName = "Huber", roomName = "A2.05",
    isExam = exam, isCancelled = false, isSubstitution = false, isAdditional = false,
)

private fun dish(id: String, name: String, tags: List<String> = emptyList()) =
    Dish(id = id, name = name, date = java.time.LocalDate.now().toString(), allergens = emptyList(), tags = tags)

/** The recap's last page on its own, with as many figures as a full school year has. */
@androidx.compose.runtime.Composable
private fun RecapLastPage() {
    RecapSlidePreview(
        RecapStoryModel.Slide("summary", RecapStoryModel.Theme.Night, RecapStoryModel.Mood.Party, RecapStoryModel.Layout.Summary, RecapStoryModel.Place.Corner, value = RecapStoryModel.Value.Words("Schuljahr 2025/26")),
        summary = listOf(
            RecapStoryModel.SummaryItem("hours", "cardHours", "1.024"),
            RecapStoryModel.SummaryItem("rate", "cardRate", "4,2 %"),
            RecapStoryModel.SummaryItem("average", "cardAverage", "7,85"),
            RecapStoryModel.SummaryItem("days", "cardDays", "143"),
            RecapStoryModel.SummaryItem("rank", "cardRank", "Top 12 %"),
            RecapStoryModel.SummaryItem("subject", "cardSubject", "Mathematik"),
            RecapStoryModel.SummaryItem("best", "cardBest", "Sport"),
            RecapStoryModel.SummaryItem("homework", "cardHomework", "86"),
            RecapStoryModel.SummaryItem("missed", "cardMissed", "41"),
            RecapStoryModel.SummaryItem("cancelled", "cardCancelled", "27"),
            RecapStoryModel.SummaryItem("teacher", "cardTeacher", "Huber Anna"),
            RecapStoryModel.SummaryItem("streak", "cardStreak", "19"),
        ),
        modifier = Modifier.fillMaxSize(),
        firstName = "Emma",
        full = true,
    )
}

@androidx.compose.runtime.Composable
private fun Gallery() {
    val today = java.time.LocalDate.now()
    val tomorrow = today.plusDays(2)
    val examDate = tomorrow.year * 10000 + tomorrow.monthValue * 100 + tomorrow.dayOfMonth
    val dishes = listOf(dish("d1", "Spaghetti Carbonara", listOf("pasta")), dish("d2", "Gemüselasagne", listOf("vegetarisch")), dish("d3", "Wiener Schnitzel"))
    val week = listOf(
        HomeViewModel.MensaWeekDay(
            date = kotlinx.datetime.LocalDate(today.year, today.monthValue, today.dayOfMonth),
            weekday = "", dateLabel = "", isToday = true, isPast = false, dishes = dishes,
        ),
    )
    val messages = listOf(
        MessagePreview(1, "Elternsprechtag am Donnerstag", "", "Maria Gruber", 1, java.time.LocalDateTime.now().toString(), false, false),
        MessagePreview(2, "Ausflug nach Bozen", "", "Thomas Pichler", 2, java.time.LocalDateTime.now().minusDays(1).toString(), true, true),
    )
    Column(
        Modifier.fillMaxSize().background(PokyhTheme.colors.bg).verticalScroll(rememberScrollState()).statusBarsPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        dev.plattnericus.pokyh.ui.components.PokyhTabHeader(title = "Anna", onNavigate = {})
        ExamBlock(exam = entry(examDate, "Mathematik", 800, 850, exam = true), loaded = true, unknown = false, onOpen = {})
        ExamBlock(exam = null, loaded = true, unknown = false, onOpen = {})
        MessagesBlock(loading = false, messages = messages, unavailable = false, onAll = {}, onOpen = {})
        MensaBlock(
            loading = false, week = week,
            ratings = mapOf("d1" to DishRatingsData(mapOf("a" to 4.0, "b" to 5.0))),
            ratingsLoading = false, ratingsUnavailable = false, onAll = {}, onOpen = {},
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DishPhoto(null, Modifier.width(72.dp))
        }
        Row(Modifier.fillMaxWidth().height(260.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(DayKind.HOLIDAY to 12, DayKind.HOLIDAY to 4, DayKind.ALL_CANCELLED to 10, DayKind.ALL_REPLACEMENT to 10, DayKind.FULL_DAY_EVENT to 10).forEach { (kind, month) ->
                SpecialDayCard(spec = specialDaySpecFor(kind, month), modifier = Modifier.weight(1f).height(260.dp), compact = true, plate = true)
            }
        }
        RecapSlidePreview(
            RecapStoryModel.Slide(
                "rate", RecapStoryModel.Theme.Mint, RecapStoryModel.Mood.Great, RecapStoryModel.Layout.Number, RecapStoryModel.Place.Bottom,
                lead = RecapStoryModel.Text("rateLead"),
                value = RecapStoryModel.Value.Count(3.4, decimals = 1, suffix = " %"),
                unit = RecapStoryModel.Text("rateUnit"),
                meter = RecapStoryModel.Meter(3.4, 25.0),
                body = listOf(RecapStoryModel.Text("rateBodyGood", mapOf("hours" to "12", "left" to "150"))),
                quip = RecapStoryModel.Text("quipGood"),
            ),
            modifier = Modifier.fillMaxWidth().height(640.dp),
        )
        RecapSlidePreview(
            RecapStoryModel.Slide("summary", RecapStoryModel.Theme.Night, RecapStoryModel.Mood.Party, RecapStoryModel.Layout.Summary, RecapStoryModel.Place.Corner, value = RecapStoryModel.Value.Words("Dein Schuljahr"), quip = RecapStoryModel.Text("summaryQuip")),
            summary = listOf(RecapStoryModel.SummaryItem("hours", "cardHours", "812"), RecapStoryModel.SummaryItem("rate", "cardRate", "3,4 %"), RecapStoryModel.SummaryItem("average", "cardAverage", "7,85")),
            modifier = Modifier.fillMaxWidth().height(640.dp),
        )
        Text("End of gallery", color = PokyhTheme.colors.textTertiary)
    }
}
