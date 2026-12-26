package dev.plattnericus.pokyh.ui.mensa

import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.ScrollState
import dev.plattnericus.pokyh.core.notifications.SharedLink
import dev.plattnericus.pokyh.core.calm.rememberArrived
import dev.plattnericus.pokyh.ui.components.PokyhPullRefresh
import dev.plattnericus.pokyh.ui.theme.PokyhPage
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.data.model.Dish
import dev.plattnericus.pokyh.ui.components.CommentOrder
import dev.plattnericus.pokyh.ui.components.CommentSection
import dev.plattnericus.pokyh.ui.components.CommentSort
import dev.plattnericus.pokyh.ui.components.PixelState
import dev.plattnericus.pokyh.ui.components.PokyhTopBar
import dev.plattnericus.pokyh.ui.components.SkeletonBlock
import dev.plattnericus.pokyh.ui.components.TopBarNav
import dev.plattnericus.pokyh.ui.pixel.PixelSprite
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.ProvidePokyhColors
import dev.plattnericus.pokyh.ui.theme.SiteTones
import dev.plattnericus.pokyh.ui.theme.fadeIn
import dev.plattnericus.pokyh.ui.theme.sitePalette
import dev.plattnericus.pokyh.ui.theme.webText
import dev.plattnericus.pokyh.ui.theme.wideContent

/**
 * One dish on its own page, as the web's (components/mensa/DishView.tsx), measure for measure: the
 * app's top bar, the way back, the photo large and whole, what it is, how the school rated it and
 * the own rating, nutrition, allergens and the comments, each block under a fine line on the page.
 */
@Composable
fun DishDetailScreen(
    onBack: () -> Unit,
    onNavigate: (String) -> Unit,
    viewModel: DishDetailViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val dark = PokyhTheme.colors.isDark
    val dish = ui.dish
    val scroll = rememberScrollState()

    PokyhPage(
        modifier = Modifier.wideContent(),
        topBar = {
            PokyhTopBar(title = strings().mensa.dish, nav = TopBarNav.Back(onBack))
        },
    ) { innerPadding ->
        val refreshing by viewModel.pull.refreshing.collectAsStateWithLifecycle()
        ProvidePokyhColors(remember(dark) { sitePalette(dark) }) {
            PokyhPullRefresh(refreshing, viewModel.pull::down, Modifier.padding(innerPadding)) { Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .padding(horizontal = PokyhSpacing.screenH)
                    .padding(top = 4.dp, bottom = 96.dp),
            ) {
                when {
                    dish == null && ui.loading -> DishLayout(scroll, photo = { SkeletonPlate(it) }) { SkeletonWords() }
                    dish == null -> DishMissing(ui.error, onBack)
                    else -> DishLayout(
                        scroll,
                        // The photo large, square and whole.
                        photo = { DishPhoto(dish.imageUrl, it.fadeIn(), px = dev.plattnericus.pokyh.core.images.DishImages.TABLE, contentDescription = dish.name) },
                    ) { DishArticle(dish, ui, viewModel) }
                }
            } }
        }
    }
}

/**
 * Where the photo and the words stand (the web's `DishView`): above each other on phones, beside each
 * other where there is room. There the photo stays in view while the words scroll, down to their end.
 */
@Composable
private fun DishLayout(scroll: ScrollState, photo: @Composable (Modifier) -> Unit, words: @Composable () -> Unit) {
    val most = photoMost()
    if (!photoBeside()) {
        Column(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) { photo(Modifier.widthIn(max = most).fillMaxWidth()) }
            Spacer(Modifier.height(40.dp))
            words()
        }
        return
    }
    var room by remember { mutableIntStateOf(0) }
    var tall by remember { mutableIntStateOf(0) }
    Row(Modifier.fillMaxWidth().onSizeChanged { room = it.height }, horizontalArrangement = Arrangement.spacedBy(48.dp)) {
        Box(
            Modifier.weight(1f).onSizeChanged { tall = it.height }
                .graphicsLayer { translationY = scroll.value.coerceAtMost((room - tall).coerceAtLeast(0)).toFloat() },
            contentAlignment = Alignment.TopCenter,
        ) { photo(Modifier.widthIn(max = most).fillMaxWidth()) }
        Box(Modifier.weight(1.05f)) { words() }
    }
}

/** As tall as it is wide: the plate. */
@Composable
private fun SkeletonPlate(modifier: Modifier) {
    Box(modifier.aspectRatio(1f).clip(PokyhShapes.pill)) { SkeletonBlock(height = 900.dp, shape = PokyhShapes.pill) }
}

@Composable
private fun SkeletonWords() {
    Column {
        Spacer(Modifier.height(8.dp))
        SkeletonBlock(height = 20.dp, width = 160.dp, shape = PokyhShapes.pill)
        Spacer(Modifier.height(16.dp))
        SkeletonBlock(height = 48.dp, shape = PokyhShapes.md)
        Spacer(Modifier.height(16.dp))
        SkeletonBlock(height = 20.dp, width = 224.dp, shape = PokyhShapes.pill)
        Spacer(Modifier.height(40.dp))
        SkeletonBlock(height = 112.dp, shape = PokyhShapes.xl)
    }
}

@Composable
private fun DishMissing(error: String?, onBack: () -> Unit) {
    val t = strings().mensa
    val gone = error == null || error == t.dishNotFound
    Box(Modifier.fillMaxWidth().background(PokyhTheme.colors.card, PokyhShapes.xl)) {
        PixelState(
            title = if (gone) t.dishNotFound else t.loadError,
            sprite = if (gone) PixelSprite.Search else PixelSprite.Unplugged,
            action = { KeyButton(text = t.backToPlan, onClick = onBack, arrow = false) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DishArticle(dish: Dish, ui: DishDetailViewModel.UiState, viewModel: DishDetailViewModel) {
    val colors = PokyhTheme.colors
    val t = strings().mensa
    Column(Modifier.fillMaxWidth()) {
        val day = dishDayLabel(dish)
        if (day.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(day, style = webText(15f, weight = FontWeight.SemiBold), color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (dish.noSchool) NoSchoolChip()
            }
            Spacer(Modifier.height(8.dp))
        }
        Text(dish.name, style = webText(photoTitle(), 1.04f, FontWeight.ExtraBold, -0.045f), color = colors.textPrimary)
        if (dish.extras.isNotEmpty()) {
            Text(
                dish.extras.joinToString(", "),
                style = webText(17f, 1.45f),
                color = colors.textSecondary,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        DietTags(dish.tags, Modifier.padding(top = 20.dp))
        DishLine(Modifier.padding(top = 20.dp, bottom = 16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DishMetaLine(ui.ratings, ui.ratingsUnavailable)
            // As many as stand below, as soon as they are there.
            CommentCount(if (ui.commentsLoading || !ui.canInteract) dish.commentCount else ui.comments.size, size = 15f)
        }
        Spacer(Modifier.height(32.dp))

        // Under the first screen; at once if a shared comment has to be found in it.
        val shared by SharedLink.comment.collectAsStateWithLifecycle()
        if (!rememberArrived(now = shared != null)) return@Column
        DishBlock(t.rating) {
            if (ui.ratingsUnavailable) {
                Text(t.ratingNotSaved, style = webText(15f), color = colors.textSecondary)
            } else {
                DishRatingBlock(ratings = ui.ratings, onRate = if (ui.canInteract) viewModel::rate else null)
            }
        }

        if (dish.calories != null || dish.protein != null || dish.carbs != null || dish.fat != null) {
            DishBlock(t.nutrition, note = t.per100) { DishNutrition(dish) }
        }

        if (dish.allergens.isNotEmpty()) {
            DishBlock(t.allergens) { AllergenChips(dish.allergens) }
        }

        var order by rememberSaveable { mutableStateOf(CommentOrder.Likes) }
        val blocked by viewModel.blockedPeople.collectAsStateWithLifecycle(emptySet())
        // From the start where there will be something to sort: the thread keeps its place once it is read.
        val said = if (ui.commentsLoading && ui.comments.isEmpty()) dish.commentCount ?: 0 else ui.comments.size
        DishBlock(strings().common.comments, action = if (said < 2) null else { { CommentSort(order, { order = it }, Modifier.offset(x = 10.dp)) } }) {
            CommentSection(
                title = null,
                comments = ui.comments,
                currentUserId = viewModel.currentUserId,
                ratings = ui.ratings.ratings,
                onAdd = viewModel::addComment,
                onDelete = viewModel::deleteComment,
                onEdit = viewModel::editComment,
                onLike = viewModel::likeComment,
                onDislike = viewModel::dislikeComment,
                onReact = viewModel::reactToComment,
                order = order,
                onReport = viewModel::reportComment,
                blocked = blocked,
                onBlock = viewModel::blockPerson,
                isAdmin = ui.isAdmin,
                loading = ui.commentsLoading,
                expected = dish.commentCount,
                unread = ui.commentsUnread,
                canWrite = ui.canComment,
                reportWhere = dev.plattnericus.pokyh.data.network.Config.Site.dish(dish.id),
                shareText = dish.name,
                shareUrl = dev.plattnericus.pokyh.data.network.Config.Site.dish(dish.id),
                tones = SiteTones.all(colors.isDark),
            )
        }
    }
}

/** A block of the page (the web's `Block`): a fine line, 28dp, the title with its note, 16dp, what it holds, 28dp. */
@Composable
private fun DishBlock(title: String, note: String? = null, action: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    val colors = PokyhTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.separator))
        Row(Modifier.fillMaxWidth().padding(top = 28.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = webText(19f, weight = FontWeight.ExtraBold, tracking = -0.02f), color = colors.textPrimary, modifier = Modifier.alignByBaseline())
                if (note != null) {
                    Text(note, style = webText(14f, weight = FontWeight.SemiBold), color = colors.textTertiary, modifier = Modifier.alignByBaseline())
                }
            }
            if (action != null) action()
        }
        Box(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 28.dp)) { content() }
    }
}
