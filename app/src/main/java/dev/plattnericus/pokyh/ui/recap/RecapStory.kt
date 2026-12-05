package dev.plattnericus.pokyh.ui.recap

import android.app.Activity
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.i18n.Lang
import dev.plattnericus.pokyh.core.i18n.recapText
import dev.plattnericus.pokyh.core.recap.RecapCardFrame
import dev.plattnericus.pokyh.core.recap.RecapFigures
import dev.plattnericus.pokyh.core.recap.RecapMotion
import dev.plattnericus.pokyh.core.recap.RecapStore
import dev.plattnericus.pokyh.core.recap.RecapStoryModel
import dev.plattnericus.pokyh.core.recap.RecapStoryModel.Mood
import dev.plattnericus.pokyh.core.recap.RecapStoryModel.Page
import dev.plattnericus.pokyh.core.recap.RecapTerrain
import dev.plattnericus.pokyh.data.backend.BackendClient
import dev.plattnericus.pokyh.state.AppState
import dev.plattnericus.pokyh.ui.pixel.Mascot
import dev.plattnericus.pokyh.ui.pixel.MascotMotion
import dev.plattnericus.pokyh.ui.pixel.PixelArt
import dev.plattnericus.pokyh.ui.pixel.PixelScene
import dev.plattnericus.pokyh.ui.pixel.mascotLayers
import dev.plattnericus.pokyh.ui.pixel.rememberReducedMotion
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import java.math.RoundingMode
import java.text.NumberFormat
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// A recap as a story, as the website tells it (components/recap/RecapStory.tsx); the pages come
// from RecapStoryModel, which the website's own figures are tested against.
//   - One thing per page, in the middle: one large figure, a name or a top five, one line that
//     says what it is and at most one small line more.
//   - Each topic is announced first, on a page of its own, its key words marked as with a
//     highlighter. At three moments it is a guess instead: three answers, answered at once.
//   - The pages lie one below the other and move on only when scrolled, each snapping into
//     place. A page's own bar at its foot fills while it is read, then turns into the arrow to the
//     next one. A guess is answered, and the school type's cards are dealt, before it goes on.
//   - A page's content comes in each time the page has snapped into place, each page in its own
//     way: rising out of a line, zooming in out of focus, unfolding, swinging in.
//   - Behind it all one landscape of contour lines runs through the story, bending round the
//     finger on the page in place.
// Opened again after it was watched to its end, the story starts on an overview: the card to share
// and a tile for every figure. Where it was left, and the guesses, are kept with the account.

@HiltViewModel
class RecapViewModel @Inject constructor(val store: RecapStore, val appState: AppState) : ViewModel()

/** How long a page takes to read, in ms: its bar fills in this time, then the arrow comes. */
private fun durationOf(page: Page): Double = when (page.kind) {
    Page.Kind.Announce -> 1200.0
    Page.Kind.Guess -> 700.0
    else -> when (page.slide.layout) {
        RecapStoryModel.Layout.Status -> 2800.0
        RecapStoryModel.Layout.List -> 2400.0
        RecapStoryModel.Layout.Thanks -> 2200.0
        else -> 1800.0
    }
}

// ── Formatting in the reader's language (the web's useFmt) ──────────────────

private fun fmtFor(lang: Lang): RecapStoryModel.Fmt = object : RecapStoryModel.Fmt {
    private val c = dev.plattnericus.pokyh.core.i18n.stringsFor(lang).common
    override fun date(n: Int): String {
        val d = RecapFigures.dateOfNum(n)
        return "${c.weekdays[d.dayOfWeek.ordinal]}, ${c.dayMonth(d.dayOfMonth, d.monthValue)}"
    }
    override fun day(iso: String): String {
        val d = java.time.LocalDate.parse(iso)
        return c.dateLong(d.dayOfMonth, d.monthValue, d.year)
    }
    override fun weekday(i: Int): String = c.weekdays[i.coerceIn(0, 6)]
    override fun time(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)
    override fun num(n: Double, digits: Int): String = NumberFormat.getInstance(lang.locale).apply {
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }.format(n)
    override fun dish(name: BackendClient.RecapDishName): String = when (lang) {
        Lang.It -> name.it.ifEmpty { name.de }
        Lang.En -> name.en.ifEmpty { name.de }
        Lang.De -> name.de
    }
}

/** A percentage as the story writes it: one decimal below ten, none above ("6,4 %", "12 %"). */
internal fun percentOf(n: Double, lang: Lang): String = NumberFormat.getInstance(lang.locale).apply {
    minimumFractionDigits = 0
    maximumFractionDigits = if (n < 10 && n % 1 != 0.0) 1 else 0
    roundingMode = RoundingMode.HALF_UP
}.format(n) + " %"

/** A count as the story writes it: in the reader's language, with its decimals, prefix and suffix. */
private fun storyCount(n: Double, decimals: Int, prefix: String, suffix: String, f: RecapStoryModel.Fmt) =
    prefix + f.num(if (decimals == 0) n.roundToInt().toDouble() else n, decimals) + suffix

// ── The host: on screen while a recap is open ───────────────────────────────

/**
 * Recaps in the app frame (the web's `RecapHost`): starts the store, loads the WebUntis figures of
 * a recap still waiting a moment after it is there, and shows the story while one is open.
 */
@Composable
fun RecapHost(viewModel: RecapViewModel = hiltViewModel()) {
    val store = viewModel.store
    LaunchedEffect(Unit) { store.start() }
    val state by store.state.collectAsStateWithLifecycle()
    val session by viewModel.appState.session.collectAsStateWithLifecycle()
    // The figures of the newest recap not watched to its end, ahead of time.
    val waiting = state.recaps?.firstOrNull { it.finishedAt == null }
    LaunchedEffect(waiting?.id, session?.studentId) {
        val w = waiting ?: return@LaunchedEffect
        if ((session?.studentId ?: 0) <= 0 || w.sections.none { it != "pokyh" }) return@LaunchedEffect
        delay(3000)
        runCatching { store.loadUntis(w) }
    }
    val current = state.open?.let { id -> state.recaps?.firstOrNull { it.id == id } } ?: return
    key(current.id) { RecapStoryView(current, store, viewModel.appState) }
}

/** The recap in a tab's header (the web's `RecapBanner` on phones): a round button, its ring turning while it is new. */
@Composable
fun RecapHeaderButton(viewModel: RecapViewModel = hiltViewModel()) {
    val state by viewModel.store.state.collectAsStateWithLifecycle()
    val recap = state.recaps?.firstOrNull() ?: return
    val isNew = recap.finishedAt == null
    val lang by I18n.lang.collectAsStateWithLifecycle()
    val label = "${recapText(lang, if (isNew) "bannerNew" else "bannerSeen")}: ${recap.title}"
    val colors = PokyhTheme.colors
    val accent = dev.plattnericus.pokyh.ui.theme.Brand.accent
    val spin = rememberInfiniteTransition(label = "recapRing")
    val angle by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(6000, easing = LinearEasing), RepeatMode.Restart), label = "recapRingAngle")
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(colors.cardAlt)
            .clickable(onClickLabel = label) { viewModel.store.open(recap.id) },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 3.dp.toPx()
            rotate(if (isNew) angle else 0f) {
                drawCircle(
                    color = accent,
                    radius = size.minDimension / 2 - stroke / 2,
                    style = Stroke(
                        width = stroke,
                        pathEffect = if (isNew) androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null,
                    ),
                )
            }
        }
        PixelArt(
            scene = PixelScene(Mascot.W + 4, Mascot.H + 6, mascotLayers(lookOf(Mood.Wave).copy(motion = MascotMotion.Bob), "banner", marksBeside = true), x0 = -2, y0 = -6),
            modifier = Modifier.width(26.dp),
            clip = false,
        )
    }
}

// ── The story ───────────────────────────────────────────────────────────────

/** The answers of one try ([attempt]). */
private class Loaded(
    val attempt: Int,
    val untis: RecapFigures.Untis?,
    val pokyh: BackendClient.RecapPokyh?,
    val untisFailed: Boolean,
    val pages: List<Page>,
    val items: List<RecapStoryModel.SummaryItem>,
)

/** The story's box in dp, and the room the system bars take at its top and foot. */
private class Screen(val w: Float, val h: Float, val top: Float, val bottom: Float)

@Composable
private fun RecapStoryView(recap: BackendClient.Recap, store: RecapStore, appState: AppState) {
    val context = LocalContext.current
    val reduced = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    val lang by I18n.lang.collectAsStateWithLifecycle()
    val session by appState.session.collectAsStateWithLifecycle()
    val progress by store.progress.collectAsStateWithLifecycle()
    val fmt = remember(lang) { fmtFor(lang) }
    fun t(key: String, vars: Map<String, Any> = emptyMap()) = recapText(lang, key, vars)
    fun say(x: RecapStoryModel.Text?) = x?.let { t(it.key, it.vars) }.orEmpty()

    var loaded by remember { mutableStateOf<Loaded?>(null) }
    var loadedWithoutToken by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var totals by remember { mutableStateOf<BackendClient.PublicTotals?>(null) }
    // How many have each school type; null while they come, or if they cannot.
    var crowd by remember { mutableStateOf<Map<RecapStoryModel.StatusId, Double>?>(null) }
    // The guesses, kept for the account: an answer once given stays.
    val answers = remember { mutableStateMapOf<String, Int>().apply { putAll(recap.mark?.answers.orEmpty()) } }
    val hasOverview = remember { recap.finishedAt != null }
    var overview by remember { mutableStateOf(hasOverview) }
    // Otherwise the story goes on where it was left (on any device).
    var resumeAt by remember { mutableStateOf(if (hasOverview) null else recap.mark?.page) }
    var current by remember { mutableIntStateOf(0) }
    // The page left last: its content stays while it scrolls away.
    var prev by remember { mutableStateOf<Int?>(null) }
    var dir by remember { mutableIntStateOf(1) }
    // Counts the arrivals on a page: each one brings its content in anew.
    var arrival by remember { mutableIntStateOf(0) }
    var dealing by remember { mutableStateOf(false) }
    // The school types already dealt in this story: coming back, the card just turns in.
    val dealt = remember { mutableStateMapOf<String, Boolean>() }
    var nudge by remember { mutableIntStateOf(0) }
    var nudgedAt by remember { mutableLongStateOf(0L) }
    var touchStart by remember { mutableStateOf<Float?>(null) }
    var savedMark by remember { mutableStateOf(recap.mark) }
    var pendingMark by remember { mutableStateOf<BackendClient.RecapProgressMark?>(null) }
    var finished by remember { mutableStateOf(false) }
    val pictures = remember { mutableStateMapOf<String, ImageBitmap>() }
    var posterOpen by remember { mutableStateOf(false) }
    val clock = remember { TerrainClock() }
    val waves = remember { RecapTerrain.waves(recap.id) }
    var opened by remember { mutableStateOf(false) }
    var announce by remember { mutableStateOf("") }

    val firstName = session?.let { RecapStoryModel.firstName(it.personName, it.username, it.isParent, it.hasUntis, it.isRegister) }.orEmpty()
    // The student's picture for the type card, ready before the card turns (RecapCardFace.kt).
    val face = rememberCardFace(session, firstName)
    val needsUntis = session?.hasUntis == true && recap.sections.any { it != "pokyh" }
    val ready = loaded?.attempt == attempt
    val nothing = ready && loaded?.untis == null && loaded?.pokyh == null
    val untisFailed = ready && loaded?.untisFailed == true
    val pages: List<Page> = loaded?.takeIf { ready && !nothing }?.pages
        ?: RecapStoryModel.pages(listOf(RecapStoryModel.intro(recap.title, firstName, recap.periodFrom, recap.periodTo, fmt)))
    val items = loaded?.items.orEmpty()
    // A guess is answered before the story goes on: the pages after the first open one aren't
    // there yet. While the school type's cards are dealt, the pages after it wait too.
    val gate = pages.indexOfFirst { it.kind == Page.Kind.Guess && answers[it.id] == null }
    val upTo = if (gate >= 0) gate + 1 else pages.size
    val shownCount = if (dealing) min(upTo, current + 1) else upTo
    val page = pages[min(current, pages.lastIndex)]
    val openGuess = page.kind == Page.Kind.Guess && answers[page.id] == null
    val ownType = pages.firstOrNull { it.slide.layout == RecapStoryModel.Layout.Status }?.slide?.status?.id

    fun cardInfo(id: RecapStoryModel.StatusId, status: RecapStoryModel.Status): CardInfo {
        val figures = RecapStoryModel.ownFigures(status)
        return CardInfo(
            name = t(id.nameKey),
            text = t(id.whyKey, status.why.vars),
            why = figures.map { RecapStoryModel.StatusStat(t(it.label), it.value) },
            share = crowd?.let { "${RecapStoryModel.shareText(it[id] ?: 0.0) { n -> fmt.num(n) }} ${t("statusShare")}" },
            rating = id.rating.toString(),
        )
    }

    val pager = rememberPagerState(pageCount = { shownCount })

    // ── Moving through it ───────────────────────────────────────────────────

    fun scrollTo(i: Int) {
        if (i < 0 || i >= shownCount) return
        scope.launch { if (reduced) pager.scrollToPage(i) else pager.animateScrollToPage(i, animationSpec = tween(500)) }
    }

    fun go(step: Int) {
        if (overview) return
        if (step == 1 && openGuess) {
            val now = System.currentTimeMillis()
            if (now - nudgedAt > 700) {
                nudgedAt = now
                nudge++
            }
            return
        }
        if (step == 1 && (!ready || nothing || dealing)) return
        scrollTo(current + step)
    }

    // Straight to a page, without the scroll in between.
    fun jump(i: Int) {
        scope.launch { pager.scrollToPage(i.coerceIn(0, max(0, shownCount - 1))) }
    }

    fun flushMark() {
        val mark = pendingMark ?: return
        pendingMark = null
        savedMark = mark
        store.saveProgress(recap.id, mark)
    }

    fun close() {
        flushMark()
        store.close()
    }

    // The page in place as the scroll goes: the nearest one, as the website rounds scrollTop / height.
    val pagesNow by rememberUpdatedState(pages)
    val langNow by rememberUpdatedState(lang)
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.collect { i ->
            if (i == current) return@collect
            val all = pagesNow
            dir = if (i > current) 1 else -1
            prev = current
            current = i
            arrival++
            if (all.size > 1) announce = recapText(langNow, "slideOf", mapOf("n" to i + 1, "total" to all.size))
            if (i == all.lastIndex && all.size > 1 && !finished) {
                finished = true
                store.markView(recap.id, finished = true)
            }
        }
    }
    // How far the story is scrolled, for the bend round the finger.
    val density = LocalDensity.current.density
    LaunchedEffect(pager, density) {
        snapshotFlow { pager.currentPage + pager.currentPageOffsetFraction }.collect {
            clock.top = it.toDouble() * pager.layoutInfo.viewportSize.height / density
        }
    }

    // ── Loading ─────────────────────────────────────────────────────────────

    LaunchedEffect(Unit) { store.markView(recap.id, finished = false) }
    LaunchedEffect(Unit) { totals = store.totals() }
    LaunchedEffect(attempt) {
        val now = attempt
        val s = session
        loadedWithoutToken = s?.apiToken == null
        val pokyh = runCatching { store.detail(recap.id) }.getOrNull()?.pokyh
        var untis: RecapFigures.Untis? = null
        var failed = false
        if (s != null && needsUntis) {
            try {
                untis = store.loadUntis(recap).await()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            }
        }
        if (now != attempt) return@LaunchedEffect
        val input = RecapStoryModel.Input(recap.title, firstName, recap.periodFrom, recap.periodTo, recap.sections, untis, pokyh)
        loaded = Loaded(now, untis, pokyh, failed, RecapStoryModel.pages(RecapStoryModel.build(input, fmt)), RecapStoryModel.summaryItems(input, fmt))
    }
    // Once the figures are there: on to the page where the story was left.
    LaunchedEffect(ready, nothing) {
        if (!ready || nothing) return@LaunchedEffect
        val id = resumeAt ?: return@LaunchedEffect
        resumeAt = null
        val i = pages.indexOfFirst { it.id == id }
        if (i > 0) jump(i)
    }
    // Opened before the sign-in behind the app was through: once more with the token.
    val hasToken = session?.apiToken != null
    var hadToken by remember { mutableStateOf(hasToken) }
    LaunchedEffect(hasToken) {
        if (!hasToken || hadToken) {
            hadToken = hasToken
            return@LaunchedEffect
        }
        hadToken = true
        if (nothing || loadedWithoutToken) attempt++
        if (recap.openedAt == null) store.markView(recap.id, finished = false)
    }
    // How many had each school type in the week the recap's period ends (counted by week in the
    // background: RecapStore.checkSchoolType).
    LaunchedEffect(ownType) {
        val own = ownType ?: return@LaunchedEffect
        val counted = store.typeTotals(recap.periodTo) ?: return@LaunchedEffect
        crowd = RecapStoryModel.typeShares(counted, own).shares
    }

    // ── Keeping the place ───────────────────────────────────────────────────

    // Where the story is and the guesses made, kept a moment after the page settles: not on the
    // first page, so opening it never overwrites the place it was left at.
    val markKey = "$ready|$nothing|$current|${resumeAt.orEmpty()}|${answers.toSortedMap()}"
    LaunchedEffect(markKey) {
        if (!ready || nothing || current <= 0 || resumeAt != null || current >= pages.size) return@LaunchedEffect
        val mark = BackendClient.RecapProgressMark(pages[current].id, answers.toMap())
        if (mark == savedMark) {
            pendingMark = null
            return@LaunchedEffect
        }
        pendingMark = mark
        delay(1500)
        savedMark = mark
        pendingMark = null
        store.saveProgress(recap.id, mark)
    }
    DisposableEffect(Unit) { onDispose { flushMark() } }
    BackHandler { close() }
    HideSystemBars()

    // ── The overview's tiles ────────────────────────────────────────────────

    val tiles: List<OverviewTile> = if (!ready || nothing) emptyList() else pages.mapIndexedNotNull { index, x ->
        if (x.kind != Page.Kind.Show) return@mapIndexedNotNull null
        val heading = RecapMotion.TILE_HEADING[x.slide.id] ?: return@mapIndexedNotNull null
        val sl = x.slide
        val status = sl.status
        val value = when {
            sl.layout == RecapStoryModel.Layout.Status && status != null -> t(status.id.nameKey)
            sl.layout == RecapStoryModel.Layout.List && sl.list.isNotEmpty() -> sl.list.first().let { row -> row.labelKey?.let { "${row.display} ${t(it)}" } ?: row.label }
            else -> when (val v = sl.value) {
                is RecapStoryModel.Value.Words -> v.text
                is RecapStoryModel.Value.Count -> storyCount(v.n, v.decimals, v.prefix, v.suffix, fmt)
                null -> null
            }
        } ?: return@mapIndexedNotNull null
        OverviewTile(index, x.id, value, t(heading), sl.theme.colors.bg, if (sl.layout == RecapStoryModel.Layout.Status) status else null)
    }

    // The page as a picture: what it says, laid out for sharing.
    fun shot(x: Page, index: Int): PageShot.Shot {
        val slide = x.slide
        val c = slide.theme.colors
        val shot = PageShot.Shot(c.bgHex, c.softHex, c.chipHex, c.accentHex, recap.id, index, recap.title, RECAP_SITE)
        val status = slide.status
        if (slide.layout == RecapStoryModel.Layout.Status && status != null) {
            shot.lead = say(slide.lead)
            shot.big = t(status.id.nameKey)
            shot.line = say(status.why)
            shot.rows = status.stats.map { PageShot.Row(t(it.label), it.value) }
        } else if (slide.layout == RecapStoryModel.Layout.List && slide.list.isNotEmpty()) {
            shot.lead = say(slide.lead)
            shot.rows = slide.list.take(5).mapIndexed { i, r -> PageShot.Row("${r.rank ?: (i + 1)}. ${r.labelKey?.let { t(it) } ?: r.label}", r.display) }
        } else {
            shot.big = when (val v = slide.value) {
                is RecapStoryModel.Value.Words -> v.text
                is RecapStoryModel.Value.Count -> storyCount(v.n, v.decimals, v.prefix, v.suffix, fmt)
                null -> null
            }
            shot.line = (slide.unit ?: slide.lead)?.let { say(it) }
            shot.small = slide.sub?.let { say(it) }
            slide.meter?.let { m -> shot.meter = PageShot.Meter(m.value, m.limit, "${t("rateYou")} · ${percentOf(m.value, lang)}", t("rateLimit")) }
        }
        return shot
    }

    // The overview's tiles show their page, drawn small one after the other.
    LaunchedEffect(ready, nothing, tiles.size) {
        if (!hasOverview || !ready || nothing) return@LaunchedEffect
        for (tile in tiles) {
            if (tile.status != null || pictures[tile.id] != null) continue
            val s = shot(pages[tile.index], tile.index)
            pictures[tile.id] = withContext(Dispatchers.Default) { PageShot.image(s, 0.5f).asImageBitmap() }
        }
    }

    // ── Drawing ─────────────────────────────────────────────────────────────

    val colors = page.slide.theme.colors
    CompositionLocalProvider(LocalCardFace provides face) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(colors.bg)
            .followFinger { phase, point ->
                val at = point / density
                when (phase) {
                    FingerPhase.Down -> {
                        touchStart = at.y
                        clock.point(at)
                    }
                    FingerPhase.Move -> clock.point(at)
                    FingerPhase.Up -> {
                        clock.point(null)
                        // A swipe up past an open guess shakes its answers.
                        val start = touchStart
                        if (openGuess && start != null && at.y < start - 30) nudge++
                        touchStart = null
                    }
                }
            }
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(t("next")) { go(1); true },
                    CustomAccessibilityAction(t("back")) { go(-1); true },
                    CustomAccessibilityAction(t("close")) { close(); true },
                )
            },
    ) {
        val density = LocalDensity.current
        val insets = WindowInsets.safeDrawing
        val screen = Screen(
            maxWidth.value, maxHeight.value,
            with(density) { insets.getTop(this).toDp().value },
            with(density) { insets.getBottom(this).toDp().value },
        )

        VerticalPager(
            state = pager,
            modifier = Modifier.fillMaxSize().testTag("recapFeed"),
            userScrollEnabled = ready && !nothing && !overview,
            beyondViewportPageCount = 1,
            key = { it },
        ) { i ->
            val x = pages[i]
            val c = x.slide.theme.colors
            val active = i == current
            val near = abs(i - current) <= 1
            // Coming in (either way), a page shows only its ground; the page just left keeps its content as it goes.
            val leaving = i == prev && i == current - dir
            Box(
                Modifier
                    .fillMaxSize()
                    .background(c.bg)
                    .then(if (active) Modifier else Modifier.semantics { hideFromAccessibility() }),
            ) {
                if (near) {
                    TerrainBackdrop(waves, i, c.soft, clock, flowing = !reduced && (active || pager.isScrollInProgress))
                    StoryGrain()
                }
                if (active && x.kind == Page.Kind.Summary) {
                    SummaryScene(
                        x.slide, items, "${fmt.day(recap.periodFrom)} – ${fmt.day(recap.periodTo)}", c, screen, lang,
                        onReplay = { scrollTo(0) }, onDone = { close() }, onShare = { posterOpen = true },
                    )
                } else if (near && x.kind != Page.Kind.Summary && (active || leaving)) {
                    key(if (active) "${x.id}#$arrival" else "${x.id}#left") {
                        val run = active && !reduced
                        val status = if (x.slide.layout == RecapStoryModel.Layout.Status) x.slide.status else null
                        val dealKey = status?.let { "${recap.id}:${it.id.id}" }.orEmpty()
                        val extra = when {
                            x.slide.layout != RecapStoryModel.Layout.Intro -> emptyList()
                            nothing -> listOf(RecapStoryModel.Text("errorAll"))
                            untisFailed -> listOf(RecapStoryModel.Text("errorUntis"))
                            else -> emptyList()
                        }
                        StoryPage(
                            x, run, active, screen, lang, fmt, extra, totals, answers[x.id], if (active) nudge else 0,
                            cardMode = if (!run) CardRun.Still else if (dealt[dealKey] == true) CardRun.Reveal else CardRun.Deal,
                            infoOf = status?.let { st -> { id: RecapStoryModel.StatusId -> cardInfo(id, st) } },
                            onPick = { n -> if (answers[x.id] == null) answers[x.id] = n },
                            onDealing = { dealing = it },
                            onDealt = { dealt[dealKey] = true },
                        )
                    }
                }
                if (x.kind == Page.Kind.Intro) {
                    IntroStart(
                        c, screen, lang, ready, nothing, pages.size,
                        session?.let { progress[store.progressKey(recap, it)] },
                        onStart = { if (nothing) attempt++ else go(1) },
                    )
                }
            }
        }

        Chrome(
            colors, screen, pages.size, current, dots = pages.size > 1 && ready && !nothing && !overview, lang,
            back = hasOverview && !overview && ready && !nothing, onBack = { overview = true }, onClose = { close() },
        )

        // The page's bar at its foot: on a guess only once it is answered.
        val cueShown = ready && !nothing && !overview && current > 0 && page.kind != Page.Kind.Summary &&
            (page.kind != Page.Kind.Guess || answers[page.id] != null)
        if (cueShown) {
            key("${page.id}-${answers[page.id] ?: ""}") {
                val sharable = page.kind == Page.Kind.Show && page.slide.layout != RecapStoryModel.Layout.Thanks
                val shown = page
                val index = current
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = (14 + screen.bottom).dp)) {
                    CueBar(
                        durationOf(shown), colors, t("down"), onNext = { go(1) },
                        shareLabel = if (sharable) t("sharePage") else null,
                        onShare = if (!sharable) null else {
                            {
                                val s = shot(shown, index)
                                val text = t("shareText", mapOf("title" to recap.title, "url" to RECAP_SITE))
                                scope.launch { PageShot.share(context, s, "pokyh-${shown.slide.id}.png", text, recap.title) }
                            }
                        },
                    )
                }
            }
        }

        if (overview && ready && !nothing) {
            val poster = remember(items, firstName, lang) {
                posterPreview(recap.title, firstName, items.map { t(it.label) to it.value }).asImageBitmap()
            }
            RecapOverview(
                recap.title, poster, tiles, pictures, colors, screen, lang,
                infoOf = { id, status -> cardInfo(id, status) },
                onTile = { i -> overview = false; jump(i) },
                onCard = { overview = false; jump(pages.lastIndex) },
                onRestart = { overview = false; jump(1) },
            )
        }

        if (!opened && !reduced) PixelIris(onDone = { opened = true })

        // Read out where the story is, page by page.
        Box(Modifier.size(1.dp).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = announce })
    }
    }

    if (posterOpen) {
        RecapPosterDialog(
            title = recap.title,
            firstName = firstName.ifEmpty { null },
            items = items.map { Triple(it.id, it.label, it.value) },
            lang = lang,
            onDismiss = { posterOpen = false },
        )
    }
}

/** The story is full screen: the status bar is hidden while it is open, and comes back when it closes. */
@Composable
private fun HideSystemBars() {
    val view = LocalView.current
    DisposableEffect(view) {
        var ctx = view.context
        while (ctx is ContextWrapper && ctx !is Activity) ctx = ctx.baseContext
        val window = (ctx as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.hide(WindowInsetsCompat.Type.statusBars())
        onDispose { controller?.show(WindowInsetsCompat.Type.statusBars()) }
    }
}

// ── The first page's button ─────────────────────────────────────────────────

@Composable
private fun IntroStart(colors: StoryColors, screen: Screen, lang: Lang, ready: Boolean, nothing: Boolean, count: Int, progress: RecapStore.Progress?, onStart: () -> Unit) {
    val lit = progress?.let { if (it.total > 0) (it.done.toDouble() / it.total * 12).roundToInt() else 0 } ?: 0
    val label = when {
        nothing -> recapText(lang, "retry")
        ready -> recapText(lang, "start")
        progress != null && progress.total > 0 -> recapText(lang, "loading", mapOf("done" to progress.done, "total" to progress.total))
        else -> recapText(lang, "loadingShort")
    }
    val disabled = !ready && !nothing
    val density = LocalDensity.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Column(
        Modifier.fillMaxSize().padding(bottom = (22 + screen.bottom).dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .offset { IntOffset(0, if (pressed) 2.dp.roundToPx() else 0) }
                .size(min(380f, screen.w - 48).dp, 58.dp)
                .background(if (disabled) colors.chip else colors.accent, PixelCut(4.dp))
                .clickable(interactionSource = source, indication = null, enabled = !disabled, role = Role.Button, onClick = onStart)
                .testTag("recapStart")
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Text(label, style = heavy(17f, density, line = 1.2f), color = if (disabled) Color.White else colors.accentInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (disabled) {
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(12.dp).padding(start = 10.dp, end = 10.dp, bottom = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    repeat(12) { i -> Box(Modifier.weight(1f).fillMaxHeight().background(if (i < lit) colors.accent else colors.ground)) }
                }
            }
        }
        if (ready && !nothing && count > 1) ScrollHint(recapText(lang, "scrollHint"), colors)
    }
}

/** "Scroll up", bobbing under the start. */
@Composable
private fun ScrollHint(text: String, colors: StoryColors) {
    val reduced = rememberReducedMotion()
    val seconds by rememberSeconds(!reduced)
    val p = (seconds % 1.4) / 1.4
    val y = if (reduced) 0.0 else -5 * track(at(0.0, 0.0, Ease.EaseInOut), at(0.5, 1.0, Ease.EaseInOut), at(1.0, 0.0))(p)
    val density = LocalDensity.current
    Row(
        Modifier.offset(y = y.toFloat().dp).semantics { hideFromAccessibility() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(PokyhIcons.recapUp, null, tint = colors.soft, modifier = Modifier.size(15.dp))
        Text(text, style = heavy(13.5f, density, line = 1.2f), color = colors.soft)
    }
}

// ── Around the pages ────────────────────────────────────────────────────────

@Composable
private fun Chrome(colors: StoryColors, screen: Screen, count: Int, current: Int, dots: Boolean, lang: Lang, back: Boolean, onBack: () -> Unit, onClose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = (12 + screen.top).dp, start = 14.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (dots) {
            Row(
                Modifier.weight(1f).padding(start = 44.dp).semantics { hideFromAccessibility() },
                horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (i in 0 until count) {
                    val wide by animateDpAsState(if (i == current) 14.dp else 4.dp, spring(0.6f, 400f), label = "dot")
                    Box(Modifier.size(wide, 4.dp).clip(CircleShape).background(Color.White.copy(alpha = if (i < current) 0.7f else if (i == current) 1f else 0.28f)))
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }
        if (back) RoundButton(PokyhIcons.recapBack, recapText(lang, "overviewBack"), colors, onBack)
        RoundButton(PokyhIcons.recapClose, recapText(lang, "close"), colors, onClose)
    }
}

/** The round buttons at the top: back to the overview, close. */
@Composable
private fun RoundButton(icon: ImageVector, label: String, colors: StoryColors, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clickable(onClickLabel = label, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(40.dp).background(colors.chip, PixelCut(3.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
    }
}

// ── One page ────────────────────────────────────────────────────────────────

/** One page's content: in the middle, the mascot at its foot. */
@Composable
private fun StoryPage(
    page: Page, run: Boolean, active: Boolean, screen: Screen, lang: Lang, fmt: RecapStoryModel.Fmt,
    extra: List<RecapStoryModel.Text> = emptyList(), totals: BackendClient.PublicTotals? = null, picked: Int? = null, nudge: Int = 0,
    cardMode: CardRun = CardRun.Still, infoOf: ((RecapStoryModel.StatusId) -> CardInfo)? = null,
    onPick: (Int) -> Unit = {}, onDealing: (Boolean) -> Unit = {}, onDealt: () -> Unit = {},
) {
    val reduced = rememberReducedMotion()
    fun t(key: String, vars: Map<String, Any> = emptyMap()) = recapText(lang, key, vars)
    fun say(x: RecapStoryModel.Text?) = x?.let { t(it.key, it.vars) }.orEmpty()
    val slide = page.slide
    val colors = slide.theme.colors
    val enter = RecapMotion.enter(page.id, 0)
    val column = min(screen.w, 1100f) - 48
    val h = screen.h
    val isStatus = page.kind == Page.Kind.Show && slide.layout == RecapStoryModel.Layout.Status && slide.status != null
    val showsField = page.kind == Page.Kind.Show && !isStatus
    val buddyWidth = min(200f, max(92f, h * 0.17f)).dp

    Box(Modifier.fillMaxSize()) {
        val field = slide.mood.field
        if (showsField && active && !reduced && field != null) FieldParticles(field, slide.id, colors)
        Column(
            Modifier.fillMaxSize().padding(top = (64 + screen.top).dp, bottom = ((if (page.kind == Page.Kind.Intro) 120 else 88) + screen.bottom).dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.weight(1f).widthIn(max = 1100.dp).fillMaxWidth().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    when (page.kind) {
                        Page.Kind.Announce -> SayText(say(slide.announce), screen, colors, enter, run)
                        Page.Kind.Guess -> slide.guess?.let { guess ->
                            SayText(say(guess.question), screen, colors, enter, run)
                            GuessAnswers(guess.options.map { say(it) }, guess.answer, picked, nudge, colors, screen.w, screen.h, run, onPick)
                        }
                        Page.Kind.Intro -> {
                            val hello = say(slide.lead)
                            DisplayText(
                                hello, displaySize(hello, column, h * 0.15f, lines = 2), Color.White, lines = 2,
                                modifier = Modifier.widthIn(max = column.dp).heroEnter(enter, run),
                            )
                            (slide.value as? RecapStoryModel.Value.Words)?.let { StoryLine(it.text, screen, colors, Modifier.storyIn(2.0, run)) }
                            (slide.body + extra).forEachIndexed { i, b -> StorySmall(say(b), colors, Modifier.storyIn(i + 3.0, run)) }
                        }
                        Page.Kind.Summary -> Unit
                        Page.Kind.Show -> ShowPage(page, run, screen, lang, fmt, totals, column, enter, cardMode, infoOf, onDealing, onDealt)
                    }
                }
            }
            if (!isStatus) {
                val guess = slide.guess
                if (page.kind == Page.Kind.Guess && guess != null) {
                    val right = picked == guess.answer
                    key(picked) {
                        StoryBuddy(
                            if (picked == null) Mood.Curious else if (right) Mood.Party else Mood.Peek, page.id, colors, buddyWidth,
                            screen.w.dp, screen.h.dp, run, say = picked?.let { t(if (right) "guessRight" else "guessWrong") },
                        )
                    }
                } else if (page.kind != Page.Kind.Announce) {
                    StoryBuddy(slide.mood, slide.id, colors, buddyWidth, screen.w.dp, screen.h.dp, run)
                }
            }
        }
    }
}

@Composable
private fun ShowPage(
    page: Page, run: Boolean, screen: Screen, lang: Lang, fmt: RecapStoryModel.Fmt, totals: BackendClient.PublicTotals?, column: Float,
    enter: RecapMotion.Enter, cardMode: CardRun, infoOf: ((RecapStoryModel.StatusId) -> CardInfo)?, onDealing: (Boolean) -> Unit, onDealt: () -> Unit,
) {
    fun t(key: String, vars: Map<String, Any> = emptyMap()) = recapText(lang, key, vars)
    fun say(x: RecapStoryModel.Text?) = x?.let { t(it.key, it.vars) }.orEmpty()
    val slide = page.slide
    val colors = slide.theme.colors
    val h = screen.h
    val status = slide.status
    when {
        slide.layout == RecapStoryModel.Layout.Thanks -> ThanksPage(lang, fmt, totals, screen, colors, enter, run)
        slide.layout == RecapStoryModel.Layout.Status && status != null && infoOf != null ->
            TypePage(status, say(slide.lead), t("statusShuffle"), t(status.id.nameKey), infoOf, screen, colors, run, cardMode, onDealing, onDealt)
        slide.layout == RecapStoryModel.Layout.List && slide.list.isNotEmpty() -> {
            StoryLine(say(slide.lead), screen, colors, Modifier.storyIn(0.0, run))
            TopList(slide.list, colors, screen.w, screen.h, enter, run) { row -> row.labelKey?.let { t(it) } ?: row.label }
        }
        else -> {
            // A figure or a name, one line that says what it is, at most one more.
            when (val v = slide.value) {
                is RecapStoryModel.Value.Words -> DisplayText(
                    v.text, displaySize(v.text, column, min(h * 0.17f, screen.w * 0.22f), lines = 2), colors.accent, lines = 2,
                    modifier = Modifier.widthIn(max = column.dp).heroEnter(enter, run),
                )
                is RecapStoryModel.Value.Count -> {
                    val render = { x: Double -> storyCount(x, v.decimals, v.prefix, v.suffix, fmt) }
                    CountUp(
                        v.n, v.from, displaySize(render(v.n), column, min(h * 0.3f, screen.w * 0.46f)), colors.accent, run,
                        Modifier.widthIn(max = column.dp).heroEnter(enter, run), render,
                    )
                }
                null -> Unit
            }
            (slide.unit ?: slide.lead)?.let { StoryLine(say(it), screen, colors, Modifier.storyIn(6.0, run)) }
            slide.sub?.let { StorySmall(say(it), colors, Modifier.storyIn(9.0, run)) }
            slide.meter?.let { m ->
                StoryMeter(
                    m.value, m.limit, "${t("rateYou")} · ${percentOf(m.value, lang)}", t("rateLimit"), colors, min(15f, max(12f, h * 0.016f)), run,
                    Modifier.padding(top = min(60f, max(26f, h * 0.05f)).dp).width(min(560f, column).dp).storyIn(9.0, run),
                )
            }
        }
    }
}

/** The announcement and the guess's question: one sentence, word by word. */
@Composable
private fun SayText(text: String, screen: Screen, colors: StoryColors, enter: RecapMotion.Enter, run: Boolean) {
    val size = min(116f, max(32f, min(screen.w * 0.092f, screen.h * 0.09f)))
    MarkedText(text, size, colors, enter, run, Modifier.widthIn(max = (15 * size * 0.6f).dp))
}

/** What the figure is. */
@Composable
private fun StoryLine(text: String, screen: Screen, colors: StoryColors, modifier: Modifier = Modifier) {
    val size = min(34f, max(18f, screen.h * 0.031f))
    val density = LocalDensity.current
    Text(
        text,
        style = heavy(size, density, weight = FontWeight.Bold, line = 1.3f).copy(textAlign = TextAlign.Center),
        color = colors.soft,
        modifier = modifier.padding(top = min(34f, max(14f, screen.h * 0.026f)).dp).widthIn(max = (30 * size * 0.55f).dp),
    )
}

/** At most one small line more. */
@Composable
private fun StorySmall(text: String, colors: StoryColors, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    Text(
        text,
        style = heavy(15f, density, weight = FontWeight.SemiBold, line = 1.4f).copy(textAlign = TextAlign.Center),
        color = colors.soft,
        modifier = modifier.padding(top = 10.dp).widthIn(max = (34 * 15 * 0.55f).dp),
    )
}

/**
 * The school type: the student's card, with their own picture, rises and is turned over; everything
 * about it stands on the card. Turned over the first time, turning in when the page comes again.
 */
@Composable
private fun TypePage(
    status: RecapStoryModel.Status, lead: String, shuffle: String, name: String, infoOf: (RecapStoryModel.StatusId) -> CardInfo,
    screen: Screen, colors: StoryColors, run: Boolean, initialMode: CardRun, onDealing: (Boolean) -> Unit, onDealt: () -> Unit,
) {
    val mode = remember { initialMode }
    var landed by remember { mutableStateOf(initialMode != CardRun.Deal) }
    val h = screen.h
    val above = min(64f, max(24f, h * 0.05f))
    val below = min(130f, max(48f, h * 0.11f)) - above
    val line = min(34f, max(18f, h * 0.031f)) * 2.6f + min(34f, max(14f, h * 0.026f))
    val room = h - (64 + screen.top) - (88 + screen.bottom) - line - above - below
    val width = max(120f, minOf(352f, min(screen.w, 1100f) - 48, room * (RecapCardFrame.W / RecapCardFrame.H).toFloat()))
    DisposableEffect(Unit) {
        if (mode == CardRun.Deal) {
            onDealt()
            if (!landed) onDealing(true)
        }
        onDispose { onDealing(false) }
    }
    key(landed) {
        StoryLine(if (landed || mode != CardRun.Deal) lead else shuffle, screen, colors, Modifier.storyIn(0.0, run))
    }
    TypeCardView(
        infoOf(status.id), LocalCardFace.current, mode, name,
        Modifier.padding(top = above.dp, bottom = below.dp).width(width.dp),
        onLanded = {
            landed = true
            onDealing(false)
        },
    )
}

/** Thank you, and how many use POKYH. */
@Composable
private fun ThanksPage(lang: Lang, fmt: RecapStoryModel.Fmt, totals: BackendClient.PublicTotals?, screen: Screen, colors: StoryColors, enter: RecapMotion.Enter, run: Boolean) {
    val h = screen.h
    val column = min(screen.w, 1100f) - 48
    val title = recapText(lang, "thanksTitle")
    DisplayText(title, displaySize(title, column, h * 0.22f), colors.accent, Modifier.widthIn(max = column.dp).heroEnter(enter, run))
    StoryLine(recapText(lang, "thanksBody"), screen, colors, Modifier.storyIn(4.0, run))
    if (totals != null) {
        val each = min(320f, column * 0.42f)
        Row(
            Modifier.padding(top = min(56f, max(22f, h * 0.044f)).dp),
            horizontalArrangement = Arrangement.spacedBy(min(120f, max(28f, screen.w * 0.08f)).dp),
            verticalAlignment = Alignment.Top,
        ) {
            ThanksTotal(totals.users.toDouble(), if (totals.users >= 20) "+" else "", recapText(lang, "thanksUsers"), each, h, colors, fmt, run, Modifier.storyIn(7.0, run))
            ThanksTotal(totals.schools.toDouble(), "", recapText(lang, if (totals.schools == 1) "thanksSchool" else "thanksSchools"), each, h, colors, fmt, run, Modifier.storyIn(8.0, run))
        }
        StorySmall(recapText(lang, "thanksTogether"), colors, Modifier.storyIn(10.0, run))
    }
}

@Composable
private fun ThanksTotal(n: Double, suffix: String, label: String, each: Float, h: Float, colors: StoryColors, fmt: RecapStoryModel.Fmt, run: Boolean, modifier: Modifier) {
    val density = LocalDensity.current
    val render = { x: Double -> storyCount(x, 0, "", suffix, fmt) }
    Column(
        modifier.width(each.dp).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CountUp(n, 0.0, displaySize(render(n), each, h * 0.13f), colors.accent, run, render = render)
        Text(
            label,
            style = heavy(min(22f, max(14f, h * 0.02f)), density, weight = FontWeight.Bold, line = 1.25f).copy(textAlign = TextAlign.Center),
            color = colors.soft,
        )
    }
}

// ── The last page ───────────────────────────────────────────────────────────

/** The figures at a glance, and the card to make and share from them. */
@Composable
private fun SummaryScene(
    slide: RecapStoryModel.Slide, items: List<RecapStoryModel.SummaryItem>, period: String, colors: StoryColors, screen: Screen, lang: Lang,
    onReplay: () -> Unit, onDone: () -> Unit, onShare: () -> Unit,
) {
    val density = LocalDensity.current
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            StorySummary(
                slide, items, period, colors, lang,
                Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = (64 + screen.top).dp, bottom = 16.dp),
            )
        }
        Row(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = (22 + screen.bottom).dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val replay = recapText(lang, "replay")
            Box(
                Modifier.size(52.dp).background(colors.chip, PixelCut(4.dp)).clickable(onClickLabel = replay, role = Role.Button, onClick = onReplay)
                    .semantics { contentDescription = replay },
                contentAlignment = Alignment.Center,
            ) { Icon(PokyhIcons.refresh, null, tint = Color.White, modifier = Modifier.size(20.dp).graphicsLayer { scaleX = -1f }) }
            Box(
                Modifier.weight(1f).heightIn(min = 52.dp).background(colors.chip, PixelCut(4.dp)).clickable(role = Role.Button, onClick = onDone),
                contentAlignment = Alignment.Center,
            ) { Text(recapText(lang, "done"), style = heavy(16f, density, line = 1.2f), color = Color.White) }
            Row(
                Modifier.weight(1f).heightIn(min = 52.dp).background(colors.accent, PixelCut(4.dp))
                    .clickable(enabled = items.isNotEmpty(), role = Role.Button, onClick = onShare),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(PokyhIcons.share, null, tint = colors.accentInk, modifier = Modifier.size(18.dp))
                Text(recapText(lang, "share"), style = heavy(16f, density, line = 1.2f), color = colors.accentInk)
            }
        }
    }
}

@Composable
private fun StorySummary(slide: RecapStoryModel.Slide, items: List<RecapStoryModel.SummaryItem>, period: String, colors: StoryColors, lang: Lang, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            (slide.value as? RecapStoryModel.Value.Words)?.let {
                Text(it.text, style = heavy(34f, density, tracking = -0.02f, line = 1.18f), color = Color.White, modifier = Modifier.semantics { heading() })
            }
            Text(period, style = heavy(15f, density, weight = FontWeight.Normal, line = 1.3f), color = colors.soft)
        }
        items.firstOrNull()?.let { first ->
            Column(Modifier.fillMaxWidth().background(colors.chip, PixelCut(4.dp)).padding(horizontal = 16.dp, vertical = 12.dp).semantics(mergeDescendants = true) {}) {
                Text(recapText(lang, first.label), style = heavy(15f, density, weight = FontWeight.SemiBold, line = 1.3f), color = colors.soft)
                DisplayText(first.value, 52f, colors.accent, align = TextAlign.Start)
            }
        }
        items.drop(1).chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { item ->
                    Column(
                        Modifier.weight(1f).background(colors.chip, PixelCut(3.dp)).padding(horizontal = 12.dp, vertical = 10.dp).semantics(mergeDescendants = true) {},
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(recapText(lang, item.label), style = heavy(12f, density, weight = FontWeight.Normal, line = 1.3f), color = colors.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(item.value, style = heavy(19f, density, tracking = -0.01f, line = 1.26f), color = colors.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

// ── The overview ────────────────────────────────────────────────────────────

private class OverviewTile(
    /** The page's place in the story. */
    val index: Int,
    val id: String,
    val value: String,
    val heading: String,
    /** The page's color, while its picture is drawn. */
    val ground: Color,
    /** The school type's tile shows its card instead. */
    val status: RecapStoryModel.Status?,
)

/**
 * A recap opened again after it was watched to its end: its card above (a tap opens it on the last
 * page, to change and share), every figure as a tile below to jump straight to its page, and
 * "watch again" (the guesses keep their answers).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecapOverview(
    title: String, poster: ImageBitmap, tiles: List<OverviewTile>, pictures: Map<String, ImageBitmap>, colors: StoryColors, screen: Screen, lang: Lang,
    infoOf: (RecapStoryModel.StatusId, RecapStoryModel.Status) -> CardInfo, onTile: (Int) -> Unit, onCard: () -> Unit, onRestart: () -> Unit,
) {
    val reduced = rememberReducedMotion()
    val p by rememberProgress(0.0, 0.35, !reduced)
    val density = LocalDensity.current
    val cardHeight = min(screen.h * 0.48f, 460f)
    val side = min(80f, max(16f, screen.w * 0.05f))
    Column(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = Ease.Css(p).toFloat() }
            .background(colors.bg)
            .verticalScroll(rememberScrollState())
            .padding(top = (64 + screen.top).dp, start = side.dp, end = side.dp, bottom = (24 + screen.bottom).dp)
            .testTag("recapOverview")
            .semantics { contentDescription = recapText(lang, "overviewLabel", mapOf("title" to title)) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(min(64f, max(24f, screen.w * 0.04f)).dp),
    ) {
        Image(
            poster, contentDescription = recapText(lang, "overviewCard"), filterQuality = FilterQuality.None, contentScale = ContentScale.Fit,
            modifier = Modifier
                .height(cardHeight.dp)
                .aspectRatio(poster.width.toFloat() / poster.height)
                .clip(PixelCut(4.dp))
                .clickable(role = Role.Button, onClick = onCard),
        )
        Column(Modifier.widthIn(max = 860.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(title, style = heavy(min(30f, max(20f, screen.w * 0.024f)), density, line = 1.2f), color = Color.White, modifier = Modifier.semantics { heading() })
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = max(1, floor((maxWidth.value + 8) / 108).toInt())
                val tileWidth = ((maxWidth.value - 8 * (columns - 1)) / columns).dp
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = columns) {
                    tiles.forEach { tile -> TileView(tile, pictures[tile.id], tileWidth, colors, infoOf) { onTile(tile.index) } }
                }
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 50.dp).background(colors.accent, PixelCut(4.dp)).clickable(role = Role.Button, onClick = onRestart),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(PokyhIcons.refresh, null, tint = colors.accentInk, modifier = Modifier.size(18.dp).graphicsLayer { scaleX = -1f })
                Text(recapText(lang, "overviewRestart"), style = heavy(16f, density, line = 1.2f), color = colors.accentInk)
            }
        }
    }
}

@Composable
private fun TileView(tile: OverviewTile, picture: ImageBitmap?, width: Dp, colors: StoryColors, infoOf: (RecapStoryModel.StatusId, RecapStoryModel.Status) -> CardInfo, onClick: () -> Unit) {
    val density = LocalDensity.current
    Column(
        Modifier
            .width(width)
            .background(colors.chip, PixelCut(3.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 11.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 11f)
                .clip(PixelCut(3.dp))
                .background(tile.ground),
        ) {
            val status = tile.status
            if (status != null) {
                TypeCardView(infoOf(status.id, status), LocalCardFace.current, CardRun.Still, tile.value, Modifier.align(Alignment.Center).width(maxWidth * 0.46f))
            } else if (picture != null) {
                // The middle of the page: its figure, large.
                val w = maxWidth
                val h = w * (PageShot.H / PageShot.W)
                Image(
                    picture, null, contentScale = ContentScale.FillBounds,
                    modifier = Modifier
                        .wrapContentSize(Alignment.TopStart, unbounded = true)
                        .size(w, h)
                        .offset(y = -(h - maxHeight) * 0.48f),
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(tile.value, style = heavy(19f, density, line = 1.2f).copy(fontFeatureSettings = "tnum"), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp))
        Text(tile.heading, style = heavy(12.5f, density, weight = FontWeight.Bold, line = 1.25f), color = Color.White.copy(alpha = 0.7f), maxLines = 2, modifier = Modifier.padding(horizontal = 4.dp))
    }
}

// ── The debug gallery ───────────────────────────────────────────────────────

/** One page of the story on its own, for the debug preview gallery (no store, no backend). */
@Composable
internal fun RecapSlidePreview(page: RecapStoryModel.Slide, summary: List<RecapStoryModel.SummaryItem> = emptyList(), modifier: Modifier = Modifier) {
    val lang by I18n.lang.collectAsStateWithLifecycle()
    val fmt = remember(lang) { fmtFor(lang) }
    val colors = page.theme.colors
    val clock = remember { TerrainClock() }
    val waves = remember(page.id) { RecapTerrain.waves(page.id) }
    BoxWithConstraints(modifier.background(colors.bg)) {
        val screen = Screen(maxWidth.value, maxHeight.value, 0f, 0f)
        TerrainBackdrop(waves, 0, colors.soft, clock, flowing = false)
        StoryGrain()
        if (page.layout == RecapStoryModel.Layout.Summary) {
            SummaryScene(page, summary, "", colors, screen, lang, {}, {}, {})
        } else {
            val kind = if (page.layout == RecapStoryModel.Layout.Intro) Page.Kind.Intro else Page.Kind.Show
            StoryPage(Page(page.id, kind, page), run = false, active = true, screen = screen, lang = lang, fmt = fmt)
        }
    }
}
