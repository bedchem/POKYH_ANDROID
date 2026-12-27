package dev.plattnericus.pokyh.ui.mensa

import dev.plattnericus.pokyh.state.Feedback
import dev.plattnericus.pokyh.state.Pull
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.plattnericus.pokyh.core.util.todayLocalDate
import dev.plattnericus.pokyh.data.backend.BackendClient
import dev.plattnericus.pokyh.data.backend.DishRatingsLive
import dev.plattnericus.pokyh.data.backend.SseClient
import dev.plattnericus.pokyh.data.model.ApiComment
import dev.plattnericus.pokyh.data.model.Dish
import dev.plattnericus.pokyh.data.model.DishRatingsData
import dev.plattnericus.pokyh.data.model.MenuBreak
import dev.plattnericus.pokyh.state.AppState
import dev.plattnericus.pokyh.ui.components.CommentOutcome
import dev.plattnericus.pokyh.ui.components.PENDING_COMMENT_PREFIX
import dev.plattnericus.pokyh.ui.components.CommentUiItem
import dev.plattnericus.pokyh.ui.components.withBrokenHeart
import dev.plattnericus.pokyh.ui.components.withEmoji
import dev.plattnericus.pokyh.ui.components.withHeart
import dev.plattnericus.pokyh.ui.components.withMarksOf
import javax.inject.Inject
import kotlin.time.Clock
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlin.time.Instant

/**
 * Gemeinsame Mensa-Datums-Logik (`MensaSchedule` in MensaView.swift): ab dem aktuellen Datum
 * (heute) alle Tage aufsteigend. Liegen keine heutigen/zukünftigen Gerichte vor, bleibt es leer
 * (kein Rückfall auf alte Tage).
 */
object MensaSchedule {
    data class DayGroup(val date: LocalDate, val label: String, val dishes: List<Dish>) {
        /** The own school has no lessons that day. */
        val noSchool: Boolean get() = dishes.any { it.noSchool }
    }

    fun days(dishes: List<Dish>): List<DayGroup> {
        val today = todayLocalDate()
        val byDay = LinkedHashMap<LocalDate, MutableList<Dish>>()
        for (dish in dishes) {
            val date = parseDishDate(dish.date) ?: continue
            byDay.getOrPut(date) { mutableListOf() }.add(dish)
        }
        return byDay.keys.sorted()
            .filter { it >= today }
            .map { date -> DayGroup(date, label(date, today), byDay.getValue(date)) }
    }

    private fun parseDishDate(raw: String): LocalDate? =
        runCatching { LocalDate.parse(raw.take(10)) }.getOrNull()

    private val namedBreaks = setOf("summer", "allSaints", "christmas", "winter", "easter")

    /**
     * The breaks worth a word (web lib/mensa.ts `breaksFrom`): the named ones, and days the school
     * or the canteen is closed when they last at least three days; a single holiday is just a day
     * without a menu.
     */
    fun breaks(raw: List<MenuBreak>): List<MenuBreak> = raw.filter { b ->
        val start = parseDishDate(b.start) ?: return@filter false
        val end = parseDishDate(b.end) ?: return@filter false
        b.reason in namedBreaks || ((b.reason == "school" || b.reason == "closed") && end.toEpochDays() - start.toEpochDays() >= 2)
    }

    /** The break [today] falls in, if any. */
    fun breakOn(breaks: List<MenuBreak>, today: LocalDate = todayLocalDate()): MenuBreak? =
        today.toString().let { key -> breaks.firstOrNull { it.start <= key && key <= it.end } }

    /** The breaks that lie after [after] and end before [before]. */
    fun breaksBetween(breaks: List<MenuBreak>, after: LocalDate, before: LocalDate): List<MenuBreak> =
        breaks.filter { it.start > after.toString() && it.end < before.toString() }

    /** A break's name ("Herbstferien"), named by when it is, as the web's `holidayKey`. */
    fun breakName(b: MenuBreak): String =
        dev.plattnericus.pokyh.core.util.SchoolHolidays.nameOf(dev.plattnericus.pokyh.core.util.SchoolHoliday(b.start, b.end))

    /** "8. November" in the language in use. */
    fun breakDate(key: String): String {
        val d = parseDishDate(key) ?: return key
        return dev.plattnericus.pokyh.core.i18n.I18n.s.common.dayMonth(d.day, d.month.number)
    }

    /** "Heute", "Morgen", or "Donnerstag, 30. Oktober" ("Do, 30. Okt." when short) in the language in use (the web's dayLabel). */
    fun label(date: LocalDate, today: LocalDate = todayLocalDate(), short: Boolean = false): String {
        val tomorrow = today.plus(1, DateTimeUnit.DAY)
        val t = dev.plattnericus.pokyh.core.i18n.I18n.s
        return when (date) {
            today -> t.mensa.today
            tomorrow -> t.mensa.tomorrow
            else -> if (short) {
                "${t.common.weekdaysShort[date.dayOfWeek.ordinal]}, ${t.common.dayMonthShort(date.day, date.month.number)}"
            } else {
                "${t.common.weekdays[date.dayOfWeek.ordinal]}, ${t.common.dayMonth(date.day, date.month.number)}"
            }
        }
    }

}

/** MensaView.swift, ported — the list of upcoming days + dishes, plus a shared ratings map
 * (`ratings: [String: DishRatingsData]`) so cards can show [dev.plattnericus.pokyh.ui.components.
 * MiniStars] without a per-card network call. */
@HiltViewModel
class MensaViewModel @Inject constructor(
    private val appState: AppState,
    private val backendClient: BackendClient,
    private val dishRatingsLive: DishRatingsLive,
    private val imagePrefetcher: dev.plattnericus.pokyh.core.images.ImagePrefetcher,
) : ViewModel() {

    /** The days with every dish's comments as many as they are now. */
    private fun counted(groups: List<MensaSchedule.DayGroup>): List<MensaSchedule.DayGroup> {
        val counts = dishRatingsLive.commentCounts.value
        return groups.map { g -> g.copy(dishes = g.dishes.map { counts.on(it) }) }
    }

    /** The photos load as soon as the menu is in, not one by one as the plates scroll into view. */
    private fun preload(groups: List<MensaSchedule.DayGroup>) {
        val photos = groups.flatMap { g -> g.dishes }.mapNotNull { it.imageUrl }
        imagePrefetcher.prefetch(photos.mapNotNull { dev.plattnericus.pokyh.core.images.DishImages.url(it, dev.plattnericus.pokyh.core.images.DishImages.PLATE) })
        groups.firstOrNull()?.dishes?.mapNotNull { dev.plattnericus.pokyh.core.images.DishImages.url(it.imageUrl, dev.plattnericus.pokyh.core.images.DishImages.TABLE) }?.let { imagePrefetcher.prefetch(it) }
        // And those of the other days, for the page of a dish.
        imagePrefetcher.prefetch(photos.mapNotNull { dev.plattnericus.pokyh.core.images.DishImages.url(it, dev.plattnericus.pokyh.core.images.DishImages.TABLE) }, large = true)
    }
    val mensaAvailable: StateFlow<Boolean?> = backendClient.mensaAvailable

    data class UiState(
        val loading: Boolean = true,
        val error: String? = null,
        val groups: List<MensaSchedule.DayGroup> = emptyList(),
        val ratings: Map<String, DishRatingsData> = emptyMap(),
        /**
         * True until the first ratings answer for the dishes on screen has landed.
         *
         * Drives the star placeholder: without it the cards render with no stars and the stars
         * then pop in a beat later, which reads as a glitch rather than as loading. Separate
         * from [loading], because dishes and ratings are two round trips and the dishes always
         * win — the cards are on screen while the stars are still coming.
         */
        val ratingsLoading: Boolean = true,
        /** Ratings could not be fetched — a dish without one is unknown, not unrated. */
        val ratingsUnavailable: Boolean = false,
        /** The breaks the plan waits out that are worth a word ([MensaSchedule.breaks]). */
        val breaks: List<MenuBreak> = emptyList(),
    )

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    init {
        // The breaks come with the menu, from the network or from the copy on disk.
        viewModelScope.launch {
            backendClient.mensaBreaks.collect { raw -> _ui.update { it.copy(breaks = MensaSchedule.breaks(raw)) } }
        }
        // Whatever is on disk from last time, on screen before the first request finishes.
        viewModelScope.launch {
            backendClient.cachedDishesOrNull()?.let { cached ->
                _ui.update { state ->
                    if (state.groups.isNotEmpty()) {
                        state
                    } else {
                        state.copy(groups = counted(MensaSchedule.days(cached)), loading = false, ratings = state.ratings).also { preload(it.groups) }
                    }
                }
                seedRatingsFromCache(cached.map { it.id })
            }
        }
        load()
        // Reload on every background -> foreground return, the same way HomeViewModel does.
        // A menu that was loaded yesterday is no longer today's.
        viewModelScope.launch {
            var seen = appState.resumeSignal.value
            appState.resumeSignal.collect { signal ->
                if (signal != seen) {
                    seen = signal
                    load()
                }
            }
        }
        // A server that gave no answer does again.
        viewModelScope.launch { appState.serverBack.collect { load(force = true) } }
        // The school got a menu while the page asking for one was open.
        viewModelScope.launch {
            var before = mensaAvailable.value
            mensaAvailable.collect { now ->
                if (before == false && now == true && _ui.value.groups.isEmpty()) load()
                before = now
            }
        }
        // A vote cast on the detail page (or taken back) shows here the moment it happens.
        viewModelScope.launch {
            backendClient.ratingUpdates.collect { updates ->
                if (updates.isNotEmpty()) _ui.update { it.copy(ratings = it.ratings + updates) }
            }
        }
        // Votes from anyone else — browser or another phone — arrive through the same map.
        viewModelScope.launch { dishRatingsLive.updates.collect { } }
        // So do comments: how many each dish has.
        viewModelScope.launch {
            dishRatingsLive.commentCounts.collect { _ui.update { it.copy(groups = counted(it.groups)) } }
        }
        // Ratings need a backend token. On a cold start the session often resolves *after* the
        // dishes do, so fetching once on load would leave the stars permanently empty.
        viewModelScope.launch {
            appState.session.collectLatest { session ->
                if (session?.apiToken == null) return@collectLatest
                val ids = _ui.value.groups.flatMap { it.dishes }.map { it.id }
                if (ids.isEmpty()) return@collectLatest
                loadRatings(ids)
            }
        }
    }

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    /** Pulled down: read again, with what is on screen left there meanwhile. */
    fun pull() {
        if (_refreshing.value) return
        _refreshing.value = true
        viewModelScope.launch {
            try {
                appState.reconnect()
                load(force = true).join()
            } finally {
                _refreshing.value = false
            }
        }
    }

    fun load(force: Boolean = false): Job =
        viewModelScope.launch {
            _ui.update { it.copy(loading = it.groups.isEmpty(), error = null) }
            runCatching { backendClient.dishes(force) }
                .onSuccess { dishes ->
                    _ui.update { it.copy(loading = false, error = null, groups = counted(MensaSchedule.days(dishes))) }
                    preload(_ui.value.groups)
                    loadRatings(dishes.map { it.id })
                }
                .onFailure { e ->
                    _ui.update {
                        // Only surface the failure when there is nothing to show. With cached
                        // days on screen a dropped request is not the user's problem.
                        if (it.groups.isNotEmpty()) {
                            it.copy(loading = false)
                        } else {
                            it.copy(loading = false, error = e.message ?: dev.plattnericus.pokyh.core.i18n.I18n.s.common.unknownError)
                        }
                    }
                    // The stored menu is on screen — give it its stored stars, or say they are
                    // unknown, instead of leaving every dish at "Noch keine Bewertung".
                    val ids = _ui.value.groups.flatMap { it.dishes }.map { it.id }
                    if (ids.isNotEmpty()) loadRatings(ids)
                }
        }

    /**
     * Called when the Mensa tab comes back into view.
     *
     * Belt and braces for the case this screen used to fail at: coming back from another tab
     * with an empty list and no request in flight, and simply sitting there. If there is
     * nothing on screen, load; if there is, the TTL cache makes this close to free.
     */
    fun onAppear() {
        if (_ui.value.groups.isEmpty()) load()
    }

    private fun seedRatingsFromCache(ids: List<String>) {
        val cached = backendClient.cachedRatings(ids)
        if (cached.isEmpty()) return
        _ui.update { it.copy(ratings = it.ratings + cached, ratingsLoading = false) }
    }

    private suspend fun loadRatings(ids: List<String>) {
        if (ids.isEmpty()) {
            _ui.update { it.copy(ratingsLoading = false) }
            return
        }
        seedRatingsFromCache(ids)
        val token = appState.session.value?.apiToken
        if (token == null) {
            // No backend token: stop the placeholder rather than shimmering forever. Offline,
            // show the stars stored last time and mark the rest unknown rather than unrated.
            val offline = appState.isOffline.value
            val stored = if (appState.onStoredCopy) backendClient.storedRatings(ids) else emptyMap()
            _ui.update {
                it.copy(ratings = stored + it.ratings, ratingsLoading = false, ratingsUnavailable = offline)
            }
            return
        }
        runCatching { backendClient.dishRatingsBatch(ids, token) }
            .onSuccess { batch ->
                _ui.update { it.copy(ratings = it.ratings + batch, ratingsLoading = false, ratingsUnavailable = false) }
            }
            .onFailure {
                val stored = backendClient.storedRatings(ids)
                _ui.update { it.copy(ratings = stored + it.ratings, ratingsLoading = false, ratingsUnavailable = true) }
            }
    }

    /** Retry button / pull-to-refresh. */
    fun refresh() { load() }
}

/** DishDetailView.swift, ported — one dish (fetched from the same cached [BackendClient.dishes]
 * list the list screen uses, keyed by the `dishId` nav arg), its rating, and its comment thread.
 * Ratings/comments go live via SSE when a POKYH backend token is available; otherwise they stay
 * at whatever a one-shot fetch returned (or empty, for a token-less offline session). */
@HiltViewModel
class DishDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val appState: AppState,
    private val backendClient: BackendClient,
    private val sseClient: SseClient,
) : ViewModel() {

    private val dishId: String = savedStateHandle.get<String>("dishId").orEmpty()

    data class UiState(
        val loading: Boolean = true,
        val dish: Dish? = null,
        val ratings: DishRatingsData = DishRatingsData(emptyMap(), null),
        /** Offline and nothing stored for this dish — the rating is unknown, not zero. */
        val ratingsUnavailable: Boolean = false,
        /** Rating and commenting need the POKYH server. */
        val canInteract: Boolean = true,
        /** Also while the sign-in is still on its way: sending waits for it, typing doesn't. */
        val canComment: Boolean = true,
        val comments: List<CommentUiItem> = emptyList(),
        val commentsLoading: Boolean = true,
        /** They could not be read and nothing is known of them. */
        val commentsUnread: Boolean = false,
        /** May delete anyone's comment (moderation). */
        val isAdmin: Boolean = false,
        val error: String? = null,
    )

    // The dish and its stars as the list has shown them a moment ago, from the first frame on.
    private val _ui = MutableStateFlow(
        UiState().let { blank ->
            val dish = backendClient.knownDish(dishId)
            val said = backendClient.knownComments(dishId)
            blank.copy(
                loading = dish == null, dish = dish,
                ratings = backendClient.cachedRatings(listOf(dishId))[dishId] ?: blank.ratings,
                comments = said.orEmpty().map { it.toUi() }, commentsLoading = said == null,
            )
        },
    )
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    /** [dev.plattnericus.pokyh.ui.components.CommentSection]'s `currentUserId` — the POKYH
     * `stableUid` comments are keyed by; empty (no delete button ever matches) without one. */
    val currentUserId: String get() = appState.session.value?.stableUid ?: appState.session.value?.username.orEmpty()

    private var liveJob: Job? = null

    init {
        viewModelScope.launch { loadDish() }
        // A server that gave no answer does again.
        viewModelScope.launch { appState.serverBack.collect { read() } }
        viewModelScope.launch {
            appState.session.collectLatest { s ->
                liveJob?.cancel()
                val token = s?.apiToken
                if (token == null) {
                    val connecting = appState.isConnecting
                    // No server to ask: stored stars if this dish was ever rated-loaded here,
                    // otherwise "unknown" — never a confident 0,0 (0).
                    val offline = s != null && appState.isOffline.value
                    val stored = if (s != null && appState.onStoredCopy) backendClient.storedRatings(listOf(dishId))[dishId] else null
                    _ui.update {
                        it.copy(
                            ratings = stored ?: it.ratings,
                            ratingsUnavailable = offline && stored == null,
                            canInteract = false,
                            canComment = connecting,
                            commentsLoading = connecting && it.commentsLoading && it.comments.isEmpty(),
                            commentsUnread = !connecting && (it.commentsLoading || it.commentsUnread) && it.comments.isEmpty(),
                        )
                    }
                    if (connecting) {
                        // Ends when the session changes; else the spinner does not turn forever.
                        appState.awaitApiToken()
                        _ui.update { it.copy(commentsLoading = false, commentsUnread = it.commentsLoading && it.comments.isEmpty()) }
                    }
                    return@collectLatest
                }
                _ui.update { it.copy(ratingsUnavailable = false, canInteract = true, canComment = true, commentsLoading = (it.commentsLoading || it.commentsUnread) && it.comments.isEmpty(), commentsUnread = false) }
                liveJob = launch { runLive(token) }
            }
        }
    }

    private suspend fun runLive(token: String) {
        coroutineScope {
            launch { loadRatingsAndComments(token) }
            launch {
                sseClient.sseDishRatings(dishId, token)
                    .catch { /* stream dropped for good — last fetched state stays */ }
                    .collect { dto -> applyServerRatings(DishRatingsData(dto.ratings, dto.myRating)) }
            }
            launch {
                sseClient.sseDishComments(dishId, token)
                    .catch { }
                    .collect { list -> _ui.update { it.copy(comments = list.map { c -> c.toUi() }, commentsLoading = false, commentsUnread = false) } }
            }
        }
    }

    val pull = Pull(viewModelScope, appState) { read() }

    /** All of the page again. */
    private suspend fun read() {
        loadDish(force = true)
        appState.session.value?.apiToken?.let { loadRatingsAndComments(it) }
    }

    private suspend fun loadDish(force: Boolean = false) {
        _ui.update { it.copy(loading = it.dish == null, error = null) }
        // Opened from a notification: the menu this phone kept, before the server answers.
        if (_ui.value.dish == null) {
            val kept = runCatching { backendClient.cachedDishesOrNull() }.getOrNull()?.firstOrNull { it.id == dishId }
            if (kept != null) _ui.update { it.copy(loading = false, dish = kept) }
        }
        runCatching { backendClient.dishes(force) }
            .onSuccess { list ->
                val dish = list.firstOrNull { it.id == dishId }
                _ui.update { it.copy(loading = false, dish = dish, error = if (dish == null) dev.plattnericus.pokyh.core.i18n.I18n.s.mensa.dishNotFound else null) }
            }
            .onFailure { e -> _ui.update { it.copy(loading = false, error = e.message ?: dev.plattnericus.pokyh.core.i18n.I18n.s.common.unknownError) } }
    }

    /** All at once: the comments don't wait for the stars. */
    private suspend fun loadRatingsAndComments(token: String) = coroutineScope {
        launch { runCatching { backendClient.dishRatings(dishId, token, force = true) }.onSuccess { r -> applyServerRatings(r) } }
        launch {
            runCatching { backendClient.dishComments(dishId, token) }
                .onSuccess { list -> _ui.update { it.copy(comments = list.map { c -> c.toUi() }, commentsLoading = false, commentsUnread = false) } }
                .onFailure { e -> if (e !is kotlin.coroutines.cancellation.CancellationException) _ui.update { it.copy(commentsLoading = false, commentsUnread = it.commentsLoading && it.comments.isEmpty()) } }
        }
        // Admins may remove anyone's comment, as on the web.
        launch { runCatching { backendClient.me(token) }.onSuccess { me -> _ui.update { it.copy(isAdmin = me.isAdmin) } } }
        Unit
    }

    /**
     * Rate the dish. The stars, the average and the count all move **on tap**; the request
     * follows.
     *
     * Before, only `myRating` was applied locally, so the filled stars changed instantly while
     * the average next to them kept the old value until a round trip finished — the one number
     * the tap was supposed to change was the last to move. Writing the vote into the local
     * ratings map fixes the average and the count too, and mirrors it into the shared cache so
     * the Mensa list and Home show the same thing without refetching.
     *
     * **Until the server has answered, the vote stays on screen.** A server answer that arrives
     * in the meantime — the stream's push, the first load finishing late — was taken from before
     * the vote and used to wipe it, which is why the count sometimes did not go up. While a vote
     * is in flight, [applyServerRatings] lays it over whatever comes in. Once the request
     * returns the server is the source of truth again: accepted, the refetch shows the real
     * numbers; rejected, the vote is taken back.
     */
    fun rate(stars: Int) {
        if (appState.session.value?.apiToken == null) return
        val seq = ++voteSeq
        val before = _ui.value.ratings
        pendingVote = stars
        val optimistic = withVote(before, stars)
        _ui.update { it.copy(ratings = optimistic) }
        backendClient.publishRating(dishId, optimistic)
        viewModelScope.launch {
            // The access token lasts an hour: an expired one is renewed once instead of the vote failing.
            val vote = runCatching { appState.withFreshApiToken { t -> backendClient.rateDish(dishId, stars, t) } }
            val sent = vote.isSuccess
            if (seq != voteSeq) return@launch // a newer tap owns the screen now
            if (sent) Feedback.done { it.rated(stars) } else Feedback.failed(vote.exceptionOrNull()) { it.notRated }
            pendingVote = null
            val fresh = runCatching { appState.withFreshApiToken { t -> backendClient.dishRatings(dishId, t, force = true) } }.getOrNull()
            when {
                fresh != null -> applyServerRatings(fresh)
                // Not counted and no truth to show: back to how it was before the tap.
                !sent -> {
                    _ui.update { it.copy(ratings = before) }
                    backendClient.publishRating(dishId, before)
                }
            }
        }
    }

    /** The vote currently on its way to the server, if any — see [rate]. */
    private var pendingVote: Int? = null
    private var voteSeq = 0

    private val userKey: String get() = currentUserId.ifEmpty { LOCAL_VOTE_KEY }

    /** Server ratings, with an in-flight vote laid over them. Also published for the list screens. */
    private fun applyServerRatings(server: DishRatingsData) {
        val shown = pendingVote?.let { withVote(server, it) } ?: server
        _ui.update { it.copy(ratings = shown) }
        backendClient.publishRating(dishId, shown)
    }

    /**
     * [data] with the current user's vote set to [stars].
     *
     * If the server already counts a vote from this user ([DishRatingsData.myRating] set), that
     * vote is *replaced* — found by the user's key, or failing that by its value — so changing a
     * rating moves the average without adding a phantom vote to the count.
     */
    private fun withVote(data: DishRatingsData, stars: Int): DishRatingsData {
        val ratings = data.ratings.toMutableMap()
        val existingKey = when {
            userKey in ratings -> userKey
            data.myRating != null -> ratings.entries.firstOrNull { it.value == data.myRating!!.toDouble() }?.key
            else -> null
        }
        ratings[existingKey ?: userKey] = stars.toDouble()
        return data.copy(ratings = ratings, myRating = stars)
    }


    /**
     * Post a comment. It appears in the thread immediately, under the current user's name, and
     * is replaced by the server's copy when the request returns.
     *
     * The pending row carries a [PENDING_COMMENT_PREFIX] id so a failed post can be rolled back
     * without touching anything real, and so the refetch (which brings the server's own id)
     * doesn't leave a duplicate behind.
     */
    fun addComment(body: String, parentId: String?, done: (CommentOutcome) -> Unit) {
        if (appState.session.value?.apiToken == null && !appState.isConnecting) return done(CommentOutcome.Failed)
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return done(CommentOutcome.Failed)

        val pendingId = PENDING_COMMENT_PREFIX + Clock.System.now().toEpochMilliseconds()
        val pending = CommentUiItem(
            id = pendingId,
            authorId = currentUserId,
            authorName = appState.session.value?.username.orEmpty(),
            body = trimmed,
            parentId = parentId,
            createdAtEpochMs = Clock.System.now().toEpochMilliseconds(),
        )
        _ui.update { it.copy(comments = it.comments + pending) }

        viewModelScope.launch {
            appState.awaitApiToken()
            val posted = runCatching { appState.withFreshApiToken { t -> backendClient.createDishComment(dishId, trimmed, parentId, t) } }
            done(CommentOutcome.of(posted))
            if (posted.isSuccess) Feedback.done { it.commentSent }
            if (posted.isFailure) {
                _ui.update { it.copy(comments = it.comments.filterNot { c -> c.id == pendingId }) }
                return@launch
            }
            // The server's own copy at once; the live stream may have brought it already.
            posted.getOrNull()?.toUi()?.let { real ->
                _ui.update { state ->
                    val others = state.comments.filterNot { c -> c.id == pendingId }
                    state.copy(comments = if (others.any { c -> c.id == real.id }) others else others + real)
                }
            }
            runCatching { appState.withFreshApiToken { t -> backendClient.dishComments(dishId, t) } }
                .onSuccess { list -> _ui.update { it.copy(comments = list.map { c -> c.toUi() }) } }
        }
    }

    fun editComment(item: CommentUiItem, body: String, done: (CommentOutcome) -> Unit) {
        if (appState.session.value?.apiToken == null) return done(CommentOutcome.Failed)
        viewModelScope.launch {
            val saved = runCatching { appState.withFreshApiToken { t -> backendClient.updateDishComment(dishId, item.id, body, t) } }
            done(CommentOutcome.of(saved))
            if (saved.isSuccess) {
                Feedback.done { it.saved }
                runCatching { appState.withFreshApiToken { t -> backendClient.dishComments(dishId, t) } }
                    .onSuccess { list -> _ui.update { it.copy(comments = list.map { c -> c.toUi() }) } }
            }
        }
    }

    /** A heart for a comment, shown at once and put back when the backend did not take it. */
    fun likeComment(item: CommentUiItem, liked: Boolean) {
        if (appState.session.value?.apiToken == null) return
        fun show(value: CommentUiItem) = _ui.update { it.copy(comments = it.comments.map { c -> if (c.id == item.id) c.withMarksOf(value) else c }) }
        show(item.withHeart(liked))
        viewModelScope.launch {
            runCatching { appState.withFreshApiToken { t -> backendClient.likeDishComment(dishId, item.id, liked, t) } }.onFailure { e ->
                show(item)
                Feedback.failed(e) { it.notSaved }
            }
        }
    }

    /** A broken heart for a comment, as the heart. */
    fun dislikeComment(item: CommentUiItem, disliked: Boolean) = mark(item, item.withBrokenHeart(disliked)) { t -> backendClient.dislikeDishComment(dishId, item.id, disliked, t) }

    /** An emoji for a comment, or none any more, as the heart. */
    fun reactToComment(item: CommentUiItem, emoji: String?) = mark(item, item.withEmoji(emoji)) { t -> backendClient.reactToDishComment(dishId, item.id, emoji, t) }

    private fun mark(item: CommentUiItem, after: CommentUiItem, send: suspend (String) -> Unit) {
        if (appState.session.value?.apiToken == null) return
        fun show(value: CommentUiItem) = _ui.update { it.copy(comments = it.comments.map { c -> if (c.id == item.id) c.withMarksOf(value) else c }) }
        show(after)
        viewModelScope.launch {
            runCatching { appState.withFreshApiToken { t -> send(t) } }.onFailure { e ->
                show(item)
                Feedback.failed(e) { it.notSaved }
            }
        }
    }

    val blockedPeople = appState.blockedPeople

    fun blockPerson(comment: CommentUiItem) = appState.blockPerson(comment.authorId, comment.authorName)

    /** Reports a comment, or the person who wrote it, to the moderators and says how it went. */
    suspend fun reportComment(item: CommentUiItem, category: String, reason: String, person: Boolean): CommentOutcome =
        CommentOutcome.of(runCatching { appState.withFreshApiToken { t -> backendClient.reportDishComment(dishId, item.id, category, reason, person, t) } })

    fun deleteComment(item: CommentUiItem) {
        if (appState.session.value?.apiToken == null) return
        val before = _ui.value.comments
        _ui.update { it.copy(comments = it.comments.filterNot { c -> c.id == item.id }) }
        viewModelScope.launch {
            val deleted = runCatching { appState.withFreshApiToken { t -> backendClient.deleteDishComment(dishId, item.id, t) } }
            if (deleted.isFailure) {
                // Put it back — a comment that silently vanished and then reappeared on the next
                // visit is worse than one that never left.
                _ui.update { it.copy(comments = before) }
                Feedback.failed(deleted.exceptionOrNull()) { it.commentNotDeleted }
                return@launch
            }
            Feedback.done { it.commentDeleted }
            runCatching { appState.withFreshApiToken { t -> backendClient.dishComments(dishId, t) } }
                .onSuccess { list -> _ui.update { it.copy(comments = list.map { c -> c.toUi() }) } }
        }
    }
}

/** Map key for an optimistic vote when the session has no stable user id to key it by. */
private const val LOCAL_VOTE_KEY = "__local__"

private fun ApiComment.toUi(): CommentUiItem = CommentUiItem(
    id = id,
    authorId = stableUid,
    authorName = username,
    body = body,
    parentId = parentId,
    likes = likes,
    liked = liked,
    dislikes = dislikes,
    disliked = disliked,
    reactions = reactions,
    reaction = reaction,
    createdAtEpochMs = parseEpochMs(createdAt) ?: 0L,
    editedAtEpochMs = updatedAt?.takeIf { it != createdAt }?.let(::parseEpochMs),
    stars = stars,
)

private fun parseEpochMs(raw: String): Long? = runCatching { Instant.parse(raw).toEpochMilliseconds() }.getOrNull()
