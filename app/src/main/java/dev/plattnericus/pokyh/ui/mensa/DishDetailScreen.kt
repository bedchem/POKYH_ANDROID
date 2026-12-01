@file:OptIn(ExperimentalMaterial3Api::class)

package dev.plattnericus.pokyh.ui.mensa

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.data.model.Dish
import dev.plattnericus.pokyh.ui.components.CommentSection
import dev.plattnericus.pokyh.ui.components.MiniBadge
import dev.plattnericus.pokyh.ui.components.ErrorStateView
import dev.plattnericus.pokyh.ui.components.MediaDetailSkeleton
import dev.plattnericus.pokyh.ui.components.PokyhCard
import dev.plattnericus.pokyh.ui.components.PokyhLabel
import dev.plattnericus.pokyh.ui.components.PokyhSection
import dev.plattnericus.pokyh.ui.components.PokyhStat
import dev.plattnericus.pokyh.ui.components.PokyhTopBar
import dev.plattnericus.pokyh.ui.components.StarRating
import dev.plattnericus.pokyh.ui.components.TagChip
import dev.plattnericus.pokyh.ui.components.TopBarNav
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.PokyhType.medium
import dev.plattnericus.pokyh.ui.theme.appBackground
import dev.plattnericus.pokyh.ui.theme.fadeIn
import dev.plattnericus.pokyh.ui.theme.subjectColor
import dev.plattnericus.pokyh.core.i18n.strings
import androidx.compose.ui.unit.sp
import dev.plattnericus.pokyh.core.util.Fmt

/** One dish: image, rating, nutrients, allergens, comments. */
@Composable
fun DishDetailScreen(
    onBack: () -> Unit,
    viewModel: DishDetailViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val colors = PokyhTheme.colors
    val dish = ui.dish

    Scaffold(
        modifier = Modifier.appBackground(),
        containerColor = colors.bg,
        topBar = {
            PokyhTopBar(
                // As on the web: only the way back above the photo; the name stands large under it.
                title = strings().mensa.backToPlan,
                nav = TopBarNav.Back(onBack),
            )
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            when {
                dish == null && ui.loading -> MediaDetailSkeleton()
                dish == null -> ErrorStateView(message = ui.error ?: strings().mensa.dishNotFound)
                else -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = PokyhSpacing.screenH)
                        .padding(bottom = PokyhSpacing.xxxl),
                    verticalArrangement = Arrangement.spacedBy(PokyhSpacing.section),
                ) {
                    // The photo large, square and whole; without one the dish on its pixel plate, as on the web.
                    DishPhoto(dish, Modifier.fadeIn())

                    // The day it's served, the name, the stars and kcal, what comes with it and the diet tags.
                    Column(
                        modifier = Modifier.fadeIn(delayMillis = 40),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val day = dishDayLabel(dish)
                        if (day.isNotEmpty()) {
                            androidx.compose.foundation.layout.Row(
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(day, style = PokyhType.callout.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = colors.textTertiary)
                                if (dish.noSchool) NoSchoolChip()
                            }
                        }
                        // What comes with it belongs to the name.
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                dish.name,
                                style = PokyhType.display.copy(fontSize = 34.sp, lineHeight = 36.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold),
                                color = colors.textPrimary,
                            )
                            if (dish.extras.isNotEmpty()) {
                                Text(dish.extras.joinToString(", "), style = PokyhType.body, color = colors.textSecondary)
                            }
                        }
                        DietTags(dish.tags, Modifier.padding(top = 4.dp))
                        val price = dish.price
                        if (price != null && price > 0) {
                            TagChip(text = Fmt.fixed(price, 2) + " €", color = colors.textSecondary)
                        }
                        DishLine(Modifier.padding(vertical = 6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            DishMetaLine(dish, ui.ratings, ui.ratingsUnavailable)
                            // As many as stand below, as soon as they are there.
                            CommentCount(if (ui.commentsLoading || !ui.canInteract) dish.commentCount else ui.comments.size)
                        }
                    }

                    PokyhSection(title = strings().mensa.rating, modifier = Modifier.fadeIn(delayMillis = 80)) {
                        PokyhCard {
                            if (ui.ratingsUnavailable) {
                                Text(
                                    text = strings().mensa.ratingNotSaved,
                                    style = PokyhType.callout,
                                    color = colors.textSecondary,
                                )
                            } else {
                                DishRatingBlock(
                                    ratings = ui.ratings,
                                    onRate = if (ui.canInteract) viewModel::rate else null,
                                )
                            }
                        }
                    }

                    NutrientsSection(dish, modifier = Modifier.fadeIn(delayMillis = 120))

                    if (dish.allergens.isNotEmpty()) {
                        PokyhSection(title = strings().mensa.allergens) {
                            AllergenChips(dish.allergens)
                        }
                    }

                    CommentSection(
                        title = strings().common.comments,
                        comments = ui.comments,
                        currentUserId = viewModel.currentUserId,
                        ratings = ui.ratings.ratings,
                        onAdd = viewModel::addComment,
                        onDelete = viewModel::deleteComment,
                        onEdit = viewModel::editComment,
                        onLike = viewModel::likeComment,
                        onReport = { comment, category, reason -> viewModel.reportComment(comment, category, reason) },
                        isAdmin = ui.isAdmin,
                        loading = ui.commentsLoading,
                        canWrite = ui.canInteract,
                        reportWhere = "https://pokyh.com/canteen/" + dish.id,
                        shareText = dish.name,
                        shareUrl = "https://www.pokyh.com/" + dev.plattnericus.pokyh.core.i18n.I18n.lang.value.code + "/canteen/dish/" + android.net.Uri.encode(dish.id) + "/",
                        modifier = Modifier.fadeIn(delayMillis = 160),
                    )
                }
            }
        }
    }
}

/**
 * kcal/Protein/KH/Fett as equal-width [PokyhStat]s in one card — only shown when at least one
 * nutrient value is present.
 *
 * **Two qualifiers are part of the content, not decoration**, and both are stated where the
 * numbers are rather than buried in a footer:
 *
 *  - *Geschätzt.* These values are not measured per portion by the kitchen; they are estimates
 *    attached to the dish. Anyone counting macros has to know that before they use them.
 *  - *Pro 100 g.* Without a reference quantity a nutrient number means nothing at all — "480
 *    kcal" of what? A plate, a ladle, a gram? The unit is what makes the figure a figure.
 *
 * The reference is the section's subtitle (it qualifies every number equally) and the estimate
 * is a chip in the header, where it reads as a property of the whole block.
 */
@Composable
private fun NutrientsSection(dish: Dish, modifier: Modifier = Modifier) {
    val colors = PokyhTheme.colors
    val items = buildList {
        dish.calories?.let { add(it.toInt().toString() to "kcal") }
        val t = dev.plattnericus.pokyh.core.i18n.I18n.s.mensa
        dish.protein?.let { add("${it.toInt()} g" to t.protein) }
        dish.carbs?.let { add("${it.toInt()} g" to t.carbsShort) }
        dish.fat?.let { add("${it.toInt()} g" to t.fat) }
    }
    if (items.isEmpty()) return

    PokyhSection(title = strings().mensa.nutrition, modifier = modifier) {
        PokyhCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm),
            ) {
                Text(
                    text = strings().mensa.per100,
                    style = PokyhType.caption.medium(),
                    color = colors.textSecondary,
                    modifier = Modifier.weight(1f),
                )
                MiniBadge(strings().mensa.estimated, Brand.warning, icon = PokyhIcons.info)
            }
            Spacer(Modifier.size(PokyhSpacing.lg))
            // The figures as the web's tiles, with the macros' shares as one bar.
            DishNutrition(dish)
            Spacer(Modifier.size(PokyhSpacing.md))
            Text(
                text = strings().mensa.estimatedNote,
                style = PokyhType.caption2,
                color = colors.textTertiary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
