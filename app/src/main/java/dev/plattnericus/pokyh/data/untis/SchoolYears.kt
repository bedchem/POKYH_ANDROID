package dev.plattnericus.pokyh.data.untis

import dev.plattnericus.pokyh.core.util.SchoolDates
import dev.plattnericus.pokyh.data.model.UserSession
import dev.plattnericus.pokyh.data.storage.OfflineStore
import dev.plattnericus.pokyh.state.AppState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

/**
 * The school years the pickers offer (timetable, grades, absences, class register): the running one
 * and those of the three before that hold something of the pupil ([SchoolYearData]). Looked at when
 * a screen with a picker opens, kept on the device per account and asked again at most once a day;
 * until then, and where WebUntis gave no clear answer, a year stays. The register has the running
 * year only.
 */
@Singleton
class SchoolYears @Inject constructor(
    private val appState: AppState,
    private val untisClient: UntisClient,
    private val offlineStore: OfflineStore,
) {
    @Serializable
    private data class Stored(val current: Int, val empty: Set<Int>)

    /** Per account and school, so another account's years never show. */
    private val empty = MutableStateFlow<Map<String, Set<Int>>>(emptyMap())
    private val askAgainAt = mutableMapOf<String, Long>()
    private val asking = Mutex()

    /** The years to offer, newest first; the one [showing] always among them. */
    fun years(showing: Flow<Int>): Flow<List<Int>> = combine(appState.session, empty, showing) { session, empty, shown ->
        offered(session, session?.let { empty[key(it)] }.orEmpty(), shown)
    }.distinctUntilChanged()

    /** What to offer before anything was looked at. */
    fun first(showing: Int): List<Int> {
        val session = appState.session.value
        return offered(session, session?.let { empty.value[key(it)] }.orEmpty(), showing)
    }

    private fun offered(session: UserSession?, empty: Set<Int>, shown: Int): List<Int> {
        val all = if (session?.isRegister == true) listOf(SchoolDates.currentSchoolYear) else SchoolDates.availableYears
        return (all.filter { it !in empty } + shown).distinct().sortedDescending()
    }

    /** Looks at the years, when that is due; a second screen meanwhile waits for the same answer. */
    suspend fun load() {
        val session = appState.session.value ?: return
        if (!session.hasUntis || session.isRegister || session.studentId <= 0) return
        val key = key(session)
        asking.withLock {
            if (System.currentTimeMillis() < (askAgainAt[key] ?: 0L)) return
            val current = SchoolDates.currentSchoolYear
            offlineStore.peek(key, Stored.serializer())?.takeIf { it.value.current == current }?.let { stored ->
                empty.update { it + (key to stored.value.empty) }
                if (System.currentTimeMillis() - stored.savedAt < DAY) {
                    askAgainAt[key] = stored.savedAt + DAY
                    return
                }
            }
            if (session.bearerToken.isEmpty()) return
            val found = try {
                untisClient.emptySchoolYears(session, SchoolDates.availableYears.filter { it < current })
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            // What was there stays without a clear answer, and it is asked again soon.
            askAgainAt[key] = System.currentTimeMillis() + if (found?.sure == true) DAY else SOON
            if (found == null) return
            empty.update { it + (key to if (found.sure) found.empty else it[key].orEmpty() + found.empty) }
            if (found.sure) offlineStore.save(key, Stored(current, found.empty), Stored.serializer())
        }
    }

    private companion object {
        const val DAY = 24 * 60 * 60 * 1000L
        const val SOON = 15 * 60 * 1000L

        fun key(s: UserSession) = "emptyyears-${s.studentId}-${s.schoolRef.loginName.lowercase()}"
    }
}
