package dev.plattnericus.pokyh.ui.timetable

import dev.plattnericus.pokyh.core.util.SchoolHolidays
import dev.plattnericus.pokyh.core.util.SchoolHoliday
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.plattnericus.pokyh.core.calm.Calm
import dev.plattnericus.pokyh.core.calm.Work
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.util.SchoolDates
import dev.plattnericus.pokyh.core.util.schoolWeekMonday
import dev.plattnericus.pokyh.data.model.AbsenceEntry
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.data.model.TimetableEntry
import dev.plattnericus.pokyh.data.storage.OfflineStore
import dev.plattnericus.pokyh.data.untis.UntisClient
import dev.plattnericus.pokyh.ui.theme.SubjectHues
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.builtins.ListSerializer

/** Where a pupil's own week is kept ([OfflineStore]). */
internal fun weekKey(studentId: Int, monday: LocalDate) = "tt-$studentId-$monday"
internal fun absencesKey(studentId: Int, year: Int) = "absences-$studentId-$year"

/**
 * The school's breaks by name, kept on the device for offline weeks. [anew]: asked for even if there is
 * a copy; without it only if there is none.
 */
internal suspend fun OfflineStore.schoolHolidays(session: UserSession, untis: UntisClient, anew: Boolean) {
    val key = "holidays-${session.schoolRef.loginName}"
    val serializer = ListSerializer(SchoolHoliday.serializer())
    try {
        val kept = peek(key, serializer)
        kept?.let { SchoolHolidays.set(it.value) }
        if (anew || kept == null) SchoolHolidays.set(load(key, serializer) { untis.holidays(session) }.value)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // Without them a break is called just that.
    }
}

/**
 * Has the timetable ready before anyone opens it: this week and the ones beside it read from the
 * disk (or asked for, where there is no copy yet), and worked out for the screen. All of it once the
 * app is open and nothing moves, so the tab's first frame is the finished week.
 */
@HiltViewModel
class WeekAhead @Inject constructor(
    @ApplicationContext private val context: Context,
    private val untis: UntisClient,
    private val store: OfflineStore,
) : ViewModel() {

    /** This week, as soon as it is worked out. */
    internal var first by mutableStateOf<WeekPlan?>(null)
        private set

    internal suspend fun keep(session: UserSession, around: WeekPlans.Around) {
        if (!session.hasUntis) return
        val lessons = ListSerializer(TimetableEntry.serializer())
        Calm.awaitLong(700)
        val mondays = schoolWeekMonday().let { now -> listOf(0, 7, -7).map { now.plus(DatePeriod(days = it)) } }
        store.peek(absencesKey(session.studentId, SchoolDates.currentSchoolYear), ListSerializer(AbsenceEntry.serializer()))
        store.schoolHolidays(session, untis, anew = false)
        for (monday in mondays) {
            val key = weekKey(session.studentId, monday)
            if (store.peek(key, lessons) != null) continue
            try {
                store.load(key, lessons) { untis.timetable(session, session.studentId, monday.toString()) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The page asks for it again, and says what is wrong.
            }
        }
        // Again whenever a week turns out to be different, or its colours are.
        val keys = mondays.map { weekKey(session.studentId, it) }
        merge(store.changed.filter { it in keys }, snapshotFlow { SubjectHues.version.intValue }.map { }, I18n.lang.map { }).conflate().collect {
            Calm.awaitLong(300)
            val room = withContext(Work.reading) { WeekPlans.lastRoom(context, around.density) } ?: return@collect
            for (monday in mondays) {
                val entries = store.now<List<TimetableEntry>>(weekKey(session.studentId, monday))?.value ?: continue
                val plan = WeekPlans.make(WeekAsk(entries, monday, room, I18n.lang.value, SubjectHues.version.intValue), around)
                if (first == null) first = plan
            }
        }
    }
}

/** In the open app: the timetable of whoever is signed in is kept ready. */
@Composable
internal fun KeepWeeksReady(session: UserSession?) {
    val ahead = hiltViewModel<WeekAhead>()
    val around = rememberAround()
    LaunchedEffect(session, around) { if (session != null) ahead.keep(session, around) }
    DrawnAhead(ahead.first)
}

@Composable
internal fun rememberAround(): WeekPlans.Around {
    val density = LocalDensity.current
    val fonts = LocalFontFamilyResolver.current
    val direction = LocalLayoutDirection.current
    return remember(density, fonts, direction) { WeekPlans.Around(density, fonts, direction) }
}

/** The week worked out: at once if it was already, else as soon as it is; the one before stays until then. */
@Composable
internal fun rememberWeekPlan(ask: WeekAsk?): WeekPlan? {
    val around = rememberAround()
    val ready = remember(ask) { ask?.let(WeekPlans::now) }
    var made by remember { mutableStateOf(ready) }
    LaunchedEffect(ask, around) { if (ask != null) made = WeekPlans.make(ask, around) }
    return ready ?: made
}

/** How much room the weeks have on this screen: as they had last time, until they are measured. */
@Composable
internal fun rememberGridRoom(): androidx.compose.runtime.MutableState<GridRoom?> {
    val context = LocalContext.current
    val density = LocalDensity.current
    return remember(density) { mutableStateOf(WeekPlans.lastRoom(context, density)) }
}
