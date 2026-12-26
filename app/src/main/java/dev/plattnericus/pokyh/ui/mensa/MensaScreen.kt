@file:OptIn(ExperimentalMaterial3Api::class)

package dev.plattnericus.pokyh.ui.mensa

import kotlin.math.min
import dev.plattnericus.pokyh.ui.theme.WidthClass
import dev.plattnericus.pokyh.ui.theme.widthClass
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.widthIn
import dev.plattnericus.pokyh.ui.components.PokyhFittedText
import dev.plattnericus.pokyh.ui.components.PixelSpriteArt
import dev.plattnericus.pokyh.ui.pixel.holidaySprite
import dev.plattnericus.pokyh.ui.theme.cardSurface
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhPage
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import dev.plattnericus.pokyh.ui.components.PokyhTabHeader
import dev.plattnericus.pokyh.ui.components.headerScroll
import dev.plattnericus.pokyh.ui.theme.pressable
import dev.plattnericus.pokyh.ui.components.LoadingFade
import dev.plattnericus.pokyh.ui.components.PokyhPullRefresh
import dev.plattnericus.pokyh.ui.theme.pressHighlight
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.images.DishImages
import dev.plattnericus.pokyh.data.model.Dish
import dev.plattnericus.pokyh.data.model.DishRatingsData
import dev.plattnericus.pokyh.ui.components.EmptyStateView
import dev.plattnericus.pokyh.ui.components.ErrorStateView
import dev.plattnericus.pokyh.ui.components.MiniStarsSlot
import dev.plattnericus.pokyh.ui.components.SkeletonBlock
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.fadeIn
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.core.util.Fmt
import dev.plattnericus.pokyh.core.util.todayLocalDate
import dev.plattnericus.pokyh.ui.components.PokyhCard
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhType.monospacedDigits
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.width
import dev.plattnericus.pokyh.ui.theme.wideContent
import kotlinx.datetime.number

/**
 * Mensa — dishes grouped by day. The one screen in the app built out of image cards rather than
 * list rows, because the photo is most of what you're choosing by; each dish is genuinely its
 * own object, so here a card per dish is right where a grouped list would be wrong.
 */
@Composable
fun MensaScreen(
    onDishClick: (String) -> Unit,
    onNavigate: (String) -> Unit,
    viewModel: MensaViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()

    // Coming back to this tab re-checks that there is something to show. The tab shell keeps
    // this screen's ViewModel alive across switches, so without it an empty state that happened
    // once stayed empty until the app restarted — which is how "Mensa is sometimes blank after
    // leaving Home" looked from the outside. Cheap: with days on screen this returns at once,
    // and the TTL cache absorbs the rest.
    LaunchedEffect(Unit) { viewModel.onAppear() }

    val listState = rememberLazyListState()
    PokyhPage(
        modifier = Modifier.wideContent(),
        topBar = {
            PokyhTabHeader(title = strings().nav.mensa, onNavigate = onNavigate, scrolled = headerScroll(listState))
        },
    ) { innerPadding ->
        PokyhPullRefresh(refreshing, viewModel::pull, Modifier.padding(innerPadding)) {
            LoadingFade(ui.loading && ui.groups.isEmpty()) { MensaLoading() }
            when {
                ui.loading && ui.groups.isEmpty() -> Unit

                ui.error != null && ui.groups.isEmpty() ->
                    ErrorStateView(message = ui.error!!, onRetry = viewModel::refresh)

                ui.groups.isEmpty() && viewModel.mensaAvailable.collectAsStateWithLifecycle().value == false ->
                    MensaRequestPage(onOpenChat = { onNavigate(PokyhDestinations.MENSA_CHAT) })

                ui.groups.isEmpty() -> EmptyStateView(
                    sprite = dev.plattnericus.pokyh.ui.pixel.PixelSprite.Empty,
                    title = strings().mensa.emptyTitle,
                    // In a break, which one and until when, as the web says it above the plan.
                    subtitle = MensaSchedule.breakOn(ui.breaks)
                        ?.let { strings().mensa.breakNow(MensaSchedule.breakName(it), MensaSchedule.breakDate(it.end)) }
                        ?: strings().mensa.emptySubtitle,
                )

                else -> MensaPlan(
                    groups = ui.groups,
                    breaks = ui.breaks,
                    ratings = ui.ratings,
                    ratingsLoading = ui.ratingsLoading,
                    ratingsUnavailable = ui.ratingsUnavailable,
                    onDishClick = onDishClick,
                    listState = listState,
                )
            }
        }
    }
}

// ── Der Plan, wie im Web ────────────────────────────────────────────────────

/** The dish served large: the first with a photo, else the first (the web's `leadDish`). */
private fun leadDish(dishes: List<Dish>): Dish? = dishes.firstOrNull { !it.imageUrl.isNullOrBlank() } ?: dishes.firstOrNull()

/** Monday of the date's week as a count of weeks, to group the days by week. */
private fun weekIndex(d: kotlinx.datetime.LocalDate): Long =
    (d.toEpochDays().toLong() - d.dayOfWeek.ordinal) / 7

/**
 * The web's Mensa: the next dish served as pixel art between fork and knife, what it is and how
 * the school rated it; then the whole plan by week, each dish with its small photo, the day's others
 * among them. Every dish opens its own page.
 */
@Composable
private fun MensaPlan(
    groups: List<MensaSchedule.DayGroup>,
    breaks: List<dev.plattnericus.pokyh.data.model.MenuBreak>,
    ratings: Map<String, DishRatingsData>,
    ratingsLoading: Boolean,
    ratingsUnavailable: Boolean,
    onDishClick: (String) -> Unit,
    listState: LazyListState,
) {
    val t = strings().mensa
    val colors = PokyhTheme.colors
    // Served large is the next dish of a school day; the plan below has them all.
    val next = groups.firstOrNull { !it.noSchool } ?: groups.first()
    val served = leadDish(next.dishes) ?: return
    val today = todayLocalDate()
    val thisWeek = weekIndex(today)
    val weeks = groups.groupBy { weekIndex(it.date) }.toList()
    val c = strings().common
    // A phone's card is narrow: the short date keeps the day-off pill beside it (the web's sm breakpoint).
    val window = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    // As many cards beside each other as fit at 320dp each, at most three.
    val across = planColumns(window, rail = widthClass() != WidthClass.Compact)
    val shortDates = window < 640 || across > 1
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = PokyhSpacing.screenH, end = PokyhSpacing.screenH, bottom = 96.dp),
    ) {
        item(key = "intro") { MensaIntro(Modifier.fadeIn()) }
        // The break the menu is in, above it all: which one and until when (the web's `breakNow`).
        MensaSchedule.breakOn(breaks, today)?.let { b ->
            item(key = "breakNow") { BreakCard(b, Modifier.padding(bottom = 32.dp).fadeIn()) }
        }
        item(key = "served") {
            // The next dish, served (MensaClient.tsx): the photo, then 32dp to the text column, beside it where there is room.
            ServedLayout(
                Modifier.fadeIn(),
                photo = {
                    Box(it.clip(PokyhShapes.lg).clickable { onDishClick(served.id) }) {
                        DishPhoto(served.imageUrl, Modifier.fillMaxWidth(), px = DishImages.TABLE, contentDescription = served.name)
                    }
                },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(MensaSchedule.label(next.date), style = PokyhType.callout.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (next.noSchool) NoSchoolChip()
                    }
                    // What comes with it belongs to the name.
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            served.name,
                            style = PokyhType.display.copy(fontSize = photoTitle().sp, lineHeight = (photoTitle() * 1.04f).sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.045).em),
                            color = colors.textPrimary,
                        )
                        if (served.extras.isNotEmpty()) {
                            Text(served.extras.joinToString(", "), style = PokyhType.body.copy(fontSize = 17.sp, lineHeight = 24.sp), color = colors.textSecondary)
                        }
                    }
                    DietTags(served.tags)
                    DishLine(Modifier.padding(vertical = 4.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        RatingLine(ratings[served.id], loading = ratingsLoading, unknown = ratingsUnavailable)
                        CommentCount(served.commentCount)
                    }
                    KeyButton(text = t.rateAndComment, onClick = { onDishClick(served.id) }, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
        item(key = "allDays") {
            Text(
                t.allDays,
                style = PokyhType.largeTitle.copy(fontSize = 30.sp, lineHeight = 31.sp, letterSpacing = (-0.045).em),
                color = colors.textPrimary,
                modifier = Modifier.padding(top = 48.dp),
            )
        }
        weeks.forEachIndexed { i, (w, days) ->
            // The breaks the plan waits out before this week (the web's `breaksBetween`).
            val after = if (i == 0) today else weeks[i - 1].second.last().date
            MensaSchedule.breaksBetween(breaks, after, days.first().date).forEach { b ->
                item(key = "break-${b.start}") {
                    Text(
                        t.breakRange(MensaSchedule.breakName(b), MensaSchedule.breakDate(b.start), MensaSchedule.breakDate(b.end)),
                        style = PokyhType.callout.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                        color = colors.textSecondary,
                        modifier = Modifier.padding(top = 40.dp),
                    )
                }
            }
            item(key = "week-$w") {
                val first = days.first().date
                val title = when (w) {
                    thisWeek -> t.thisWeek
                    thisWeek + 1 -> t.nextWeek
                    else -> t.fromDate(c.dayMonth(first.day, first.month.number))
                }
                Text(title, style = PokyhType.callout.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), color = colors.textTertiary, modifier = Modifier.padding(top = if (i == 0) 12.dp else 40.dp, bottom = 16.dp))
            }
            days.flatMap { day -> day.dishes.map { day.date to it } }.chunked(across).forEach { row ->
                item(key = row.joinToString("+") { (date, dish) -> "$date:${dish.id}" }) {
                    val plan: @Composable (kotlinx.datetime.LocalDate, Dish, Modifier) -> Unit = { date, dish, m ->
                        PlanRow(
                            dish = dish,
                            dayLabel = MensaSchedule.label(date, short = shortDates),
                            rating = ratings[dish.id],
                            ratingsLoading = ratingsLoading,
                            ratingsUnavailable = ratingsUnavailable,
                            onClick = { onDishClick(dish.id) },
                            nameLines = if (across > 1) 2 else 1,
                            modifier = m,
                        )
                    }
                    val place = Modifier.padding(bottom = 12.dp).fadeIn()
                    if (across == 1) {
                        row.forEach { (date, dish) -> plan(date, dish, place) }
                    } else {
                        Row(place.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { (date, dish) -> plan(date, dish, Modifier.weight(1f).fillMaxHeight()) }
                            repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

/** How many cards of the plan stand beside each other in a window [window] wide, the side bar taken off. */
internal fun planColumns(window: Int, rail: Boolean): Int {
    val room = min(window - if (rail) RAIL else 0, 1240) - 40
    return ((room + 12) / (320 + 12)).coerceIn(1, 3)
}

/** The side bar's width in dp, rounded up. */
private const val RAIL = 100

/** Where the next dish's photo and its words stand: above each other on phones, beside each other where there is room. */
@Composable
private fun ServedLayout(modifier: Modifier = Modifier, photo: @Composable (Modifier) -> Unit, words: @Composable () -> Unit) {
    // Beside its words it takes at most half the window's height, so the plan below is in sight.
    val half = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.48f).dp
    val large = Modifier.widthIn(max = if (photoBeside()) minOf(photoMost(), half) else photoMost()).fillMaxWidth()
    if (photoBeside()) {
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(48.dp)) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { photo(large) }
            Box(Modifier.weight(1f)) { words() }
        }
    } else {
        Column(modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { photo(large) }
            Spacer(Modifier.height(32.dp))
            words()
        }
    }
}

/** One dish of the plan: its small plate, the day, the name, the rating. */
@Composable
private fun PlanRow(
    dish: Dish,
    dayLabel: String,
    rating: DishRatingsData?,
    ratingsLoading: Boolean,
    ratingsUnavailable: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Beside another card a long name takes a second line. */
    nameLines: Int = 1,
) {
    val colors = PokyhTheme.colors
    val shape = PokyhShapes.xl
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    // The web's plan row: a `.card` (surface, 24dp corners), 16dp in, the plate 84dp, 16dp to the
    // day, the name at 17 bold with what comes with it, and under a line the rating and comments.
    Row(
        modifier = modifier
            .fillMaxWidth()
            .pressable(interaction)
            .clip(shape)
            .background(colors.card)
            .pressHighlight(interaction, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        DishPhoto(dish.imageUrl, Modifier.width(84.dp))
        Column(Modifier.weight(1f)) {
            // The pill stays beside the day, never below it.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    dayLabel.replaceFirstChar { it.uppercase() },
                    style = PokyhType.footnote.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (dish.noSchool) NoSchoolChip()
            }
            Spacer(Modifier.height(4.dp))
            Text(
                dish.name,
                style = PokyhType.headline.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.015).em),
                color = colors.textPrimary,
                maxLines = nameLines,
                overflow = TextOverflow.Ellipsis,
            )
            if (dish.extras.isNotEmpty()) {
                Text(
                    dish.extras.joinToString(", "),
                    style = PokyhType.footnote.copy(fontSize = 14.sp),
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            DishLine(Modifier.padding(vertical = 10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RatingLine(rating, loading = ratingsLoading, unknown = ratingsUnavailable)
                CommentCount(dish.commentCount)
            }
        }
    }
}

/** What the page is for, under its title in the header. */
/** The break as one sees it from afar: its name, until when, and the season's picture. */
@Composable
private fun BreakCard(b: dev.plattnericus.pokyh.data.model.MenuBreak, modifier: Modifier = Modifier) {
    val tone = PokyhDecorative.periwinkle(PokyhTheme.colors.isDark)
    val month = b.start.drop(5).take(2).toIntOrNull()?.takeIf { it in 1..12 } ?: todayLocalDate().month.number
    Row(
        modifier.fillMaxWidth().cardSurface(shape = PokyhShapes.xxl, color = tone.fill).padding(PokyhSpacing.card),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.lg),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PokyhSpacing.xs)) {
            PokyhFittedText(MensaSchedule.breakName(b), style = PokyhType.title1, color = tone.ink, maxLines = 2)
            Text(strings().mensa.breakUntil(MensaSchedule.breakDate(b.end)), style = PokyhType.headline, color = tone.ink.copy(alpha = 0.82f))
        }
        PixelSpriteArt(holidaySprite(month), width = 116.dp)
    }
}

@Composable
private fun MensaIntro(modifier: Modifier = Modifier) {
    Text(
        strings().mensa.pageLead,
        style = PokyhType.body.copy(fontSize = 17.sp, lineHeight = 26.sp),
        color = PokyhTheme.colors.textSecondary,
        modifier = modifier.padding(top = 4.dp, bottom = 28.dp),
    )
}

/**
 * The web's plain "key" button, large (globals.css `.key.key-lg` on the site): ink on paper in the
 * light theme, indigo in the dark one; 17sp at 650, an arrow after the text.
 */
@Composable
internal fun KeyButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, arrow: Boolean = true) {
    val dark = PokyhTheme.colors.isDark
    val bg = if (dark) Color(0xFF4D45AD) else Color(0xFF1C1A17)
    val fg = if (dark) Color.White else Color(0xFFF5F2ED)
    val shape = PokyhShapes.pill
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 56.dp)
            .pressable(interaction)
            .clip(shape)
            .background(bg)
            .pressHighlight(interaction, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 30.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(text, style = PokyhType.headline.copy(fontSize = 17.sp, fontWeight = FontWeight(650), letterSpacing = (-0.01).em), color = fg)
        if (arrow) Text("→", style = PokyhType.headline.copy(fontSize = 17.sp, fontWeight = FontWeight(650)), color = fg)
    }
}

/** The stars, and the average with how many voted — or that nobody has (the web's `RatingLine`). */
@Composable
private fun RatingLine(rating: DishRatingsData?, loading: Boolean, unknown: Boolean) {
    val t = strings().mensa
    val colors = PokyhTheme.colors
    val count = rating?.count ?: 0
    // The web's `RatingLine` on phones: the 15dp stars and the average, how many voted under them.
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // While they load or cannot be known, the slot says so; else the stars themselves.
            if (rating == null && (loading || unknown)) {
                MiniStarsSlot(loading = loading, average = 0.0, count = 0, unknown = unknown)
            } else {
                AverageStars(rating?.average ?: 0.0)
            }
            if (count > 0) Text(Fmt.fixed(rating!!.average, 1), style = PokyhType.footnote.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold).monospacedDigits(), color = colors.textPrimary)
        }
        if (count > 0) {
            Text(if (count == 1) t.ratingOne else t.ratingMany(count), style = PokyhType.footnote.copy(fontSize = 14.sp).monospacedDigits(), color = colors.textSecondary)
        } else if (!loading && !unknown) {
            Text(t.noRatingYet, style = PokyhType.footnote.copy(fontSize = 14.sp), color = colors.textSecondary)
        }
    }
}

/** While the menu loads: the place of the next dish's photo, the rows holding their place. */
@Composable
private fun MensaLoading() {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = PokyhSpacing.screenH),
        verticalArrangement = Arrangement.spacedBy(PokyhSpacing.md),
    ) {
        MensaIntro(Modifier.padding(bottom = 0.dp))
        // The photos' places stay empty, so nothing jumps when they arrive.
        ServedLayout(photo = { Spacer(it.aspectRatio(1f)) }) {
            Column(verticalArrangement = Arrangement.spacedBy(PokyhSpacing.md)) {
                SkeletonBlock(height = 16.dp, width = 96.dp)
                SkeletonBlock(height = 34.dp, width = 280.dp)
                SkeletonBlock(height = 20.dp, width = 176.dp)
            }
        }
        Spacer(Modifier.height(PokyhSpacing.xl))
        repeat(3) { i ->
            PokyhCard(padding = PokyhSpacing.md) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.lg)) {
                    Spacer(Modifier.size(84.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(PokyhSpacing.sm)) {
                        SkeletonBlock(height = 12.dp, width = 96.dp)
                        SkeletonBlock(height = 18.dp, width = 200.dp)
                    }
                }
            }
        }
    }
}

// ── Gericht-Karte (Liste, schreibgeschützte Sterne) ─────────────────────────

// ── Bild (geteilt mit DishDetailScreen) ─────────────────────────────────────

