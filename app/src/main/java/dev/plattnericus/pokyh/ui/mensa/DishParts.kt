package dev.plattnericus.pokyh.ui.mensa

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.core.util.Fmt
import dev.plattnericus.pokyh.data.model.Dish
import dev.plattnericus.pokyh.data.model.DishRatingsData
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.SiteTones
import dev.plattnericus.pokyh.ui.theme.webText

// The dish page's blocks as on the web (components/mensa/DishView.tsx and parts.tsx).

/** Vegan, then vegetarian: the only tags shown (web `prioritizedTags`). */
internal fun prioritizedTags(tags: List<String>): List<String> = tags
    .filter { "vegan" in it.lowercase() || "vegetar" in it.lowercase() }
    .sortedBy { if ("vegan" in it.lowercase()) 0 else 1 }

/** A diet tag in sage. */
@Composable
internal fun DietTag(tag: String) {
    val dark = PokyhTheme.colors.isDark
    val t = tag.lowercase()
    val tone = when {
        "vegan" in t || "vegetar" in t -> SiteTones.sage(dark)
        else -> null
    }
    Text(
        tag,
        style = webText(13f, weight = FontWeight.SemiBold),
        color = tone?.ink ?: PokyhTheme.colors.textSecondary,
        modifier = Modifier
            .clip(PokyhShapes.pill)
            .background(tone?.fill ?: PokyhTheme.colors.cardAlt)
            .padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DietTags(tags: List<String>, modifier: Modifier = Modifier, limit: Int = Int.MAX_VALUE) {
    val shown = prioritizedTags(tags).take(limit)
    if (shown.isEmpty()) return
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        shown.forEach { DietTag(it) }
    }
}

/** "Heute", "Morgen" or "Mittwoch, 29. Oktober": the day the dish is served. */
internal fun dishDayLabel(dish: Dish): String {
    val date = runCatching { java.time.LocalDate.parse(dish.date.take(10)) }.getOrNull() ?: return ""
    val days = java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), date)
    val t = I18n.s.mensa
    return when (days) {
        0L -> t.today
        1L -> t.tomorrow
        else -> java.time.format.DateTimeFormatter.ofPattern(I18n.s.mensa.dayPattern, I18n.lang.value.locale).format(date)
            .replaceFirstChar { it.titlecase(I18n.lang.value.locale) }
    }
}

/** Under the name: ★ 4,2 (12). */
@Composable
internal fun DishMetaLine(ratings: DishRatingsData, unknown: Boolean) {
    val colors = PokyhTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(PokyhIcons.starFilled, contentDescription = null, tint = Brand.star, modifier = Modifier.size(16.dp))
        Text(
            if (ratings.count > 0 && !unknown) Fmt.fixed(ratings.average, 1) else "–",
            style = webText(15f, weight = FontWeight.SemiBold, tabular = true),
            color = colors.textPrimary,
        )
        Text("(${if (unknown) "–" else ratings.count})", style = webText(15f, tabular = true), color = colors.textSecondary)
    }
}

/**
 * The rating as on the web: the average large with its stars and count, the 5→1 bars beside it,
 * and under them "Deine Bewertung" with the five stars to tap and the word for the chosen one.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DishRatingBlock(ratings: DishRatingsData, onRate: ((Int) -> Unit)?, modifier: Modifier = Modifier) {
    val colors = PokyhTheme.colors
    val t = strings().mensa
    val values = ratings.ratings.values
    val count = values.size
    val bins = listOf(5, 4, 3, 2, 1).map { s -> values.count { Math.round(it).toInt() == s } }
    val maxBin = maxOf(1, bins.maxOrNull() ?: 0)
    val labels = t.rateLabels
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.widthIn(min = 88.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (count > 0) Fmt.fixed(ratings.average, 1) else "–",
                    style = webText(46f, 1f, FontWeight.ExtraBold, -0.05f, tabular = true),
                    color = colors.textPrimary,
                )
                AverageStars(if (count > 0) ratings.average else 0.0, Modifier.padding(top = 8.dp), size = 13.dp)
                Text(
                    when (count) {
                        0 -> t.noRatingYet
                        1 -> t.ratingOne
                        else -> t.ratingMany(count)
                    },
                    style = webText(12f),
                    color = colors.textTertiary,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                bins.forEachIndexed { i, n ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${5 - i}", style = webText(12f, tabular = true), color = colors.textTertiary, modifier = Modifier.width(12.dp))
                        Box(Modifier.weight(1f).height(6.dp).clip(PokyhShapes.pill).background(colors.cardAlt)) {
                            val share by animateFloatAsState(n / maxBin.toFloat(), tween(700, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)), label = "ratingBar")
                            Box(Modifier.fillMaxHeight().fillMaxWidth(share.coerceIn(0f, 1f)).clip(PokyhShapes.pill).background(Brand.star))
                        }
                        Text("$n", style = webText(12f, tabular = true), color = colors.textTertiary, textAlign = TextAlign.End, modifier = Modifier.width(22.dp))
                    }
                }
            }
        }
        val mine = ratings.myRating ?: 0
        FlowRow(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.cardAlt).padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.padding(end = 12.dp)) {
                Text(t.yourRating, style = webText(14f, weight = FontWeight.SemiBold), color = colors.textPrimary)
                Text(
                    if (onRate == null) t.offlineRating else labels.getOrNull(mine - 1) ?: " ",
                    style = webText(13f),
                    color = colors.textSecondary,
                    modifier = Modifier.heightIn(min = 20.dp),
                )
            }
            if (onRate != null) Row {
                for (s in 1..5) {
                    val on = s <= mine
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(PokyhShapes.pill)
                            .clickable { onRate(s) }
                            .semantics { contentDescription = "$s/5 · ${labels.getOrNull(s - 1).orEmpty()}" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(if (on) PokyhIcons.starFilled else PokyhIcons.starEmpty, contentDescription = null, tint = if (on) Brand.star else colors.textTertiary, modifier = Modifier.size(28.dp))
                    }
                }
            }
        }
    }
}

/** kcal and the macros as tiles, two to a row, each with its colour, and the macros' shares as one bar. */
@Composable
internal fun DishNutrition(dish: Dish, modifier: Modifier = Modifier) {
    val t = strings().mensa
    val dark = PokyhTheme.colors.isDark
    val macros = listOfNotNull(
        dish.protein?.let { Triple(t.protein, it, SiteTones.blush(dark).ink) },
        dish.carbs?.let { Triple(t.carbsLong, it, SiteTones.butter(dark).ink) },
        dish.fat?.let { Triple(t.fat, it, SiteTones.periwinkle(dark).ink) },
    )
    val tiles = listOfNotNull(dish.calories?.let { Triple<String, String, Color?>(Fmt.num(it), "kcal", null) }) +
        macros.map { (label, value, tone) -> Triple<String, String, Color?>("${Fmt.num(value)} g", label, tone) }
    val total = macros.sumOf { it.second }
    Column(modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tiles.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { (value, label, tone) -> NutrientTile(value, label, tone, Modifier.weight(1f)) }
                    if (pair.size == 1) Box(Modifier.weight(1f))
                }
            }
        }
        if (total > 0) {
            Row(Modifier.padding(top = 12.dp).fillMaxWidth().height(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                macros.forEach { (_, value, tone) ->
                    Box(Modifier.weight((value / total).toFloat().coerceAtLeast(0.01f)).fillMaxHeight().clip(PokyhShapes.pill).background(tone))
                }
            }
        }
    }
}

@Composable
private fun NutrientTile(value: String, label: String, dot: Color?, modifier: Modifier = Modifier) {
    val colors = PokyhTheme.colors
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(colors.cardAlt).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(value, style = webText(18f, weight = FontWeight.ExtraBold, tracking = -0.02f, tabular = true), color = colors.textPrimary, maxLines = 1)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (dot != null) Box(Modifier.size(8.dp).clip(PokyhShapes.pill).background(dot))
            Text(label, style = webText(12f), color = colors.textSecondary, maxLines = 1)
        }
    }
}

/** A fine line between a dish and what others think of it (the web's `DishLine`). */
@Composable
internal fun DishLine(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(PokyhTheme.colors.line))
}

/** Five stars, the last one filled as far as the average goes (the web's `Stars`). */
@Composable
internal fun AverageStars(value: Double, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 15.dp) {
    val empty = PokyhTheme.colors.textPrimary.copy(alpha = 0.15f)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(5) { i ->
            val fill = (value - i).coerceIn(0.0, 1.0).toFloat()
            Box(Modifier.size(size)) {
                Icon(PokyhIcons.starFilled, contentDescription = null, tint = empty, modifier = Modifier.size(size))
                Icon(
                    PokyhIcons.starFilled,
                    contentDescription = null,
                    tint = Brand.star,
                    modifier = Modifier.size(size).drawWithContent {
                        clipRect(right = this.size.width * fill) { this@drawWithContent.drawContent() }
                    },
                )
            }
        }
    }
}

/** How many comments a dish has, under its stars; nothing while that is unknown (the web's `CommentCount`). */
@Composable
internal fun CommentCount(count: Int?, modifier: Modifier = Modifier, size: Float = 14f) {
    if (count == null) return
    val colors = PokyhTheme.colors
    val t = strings().mensa
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(PokyhIcons.commentCount, contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(15.dp))
        Text(if (count == 0) t.commentNone else if (count == 1) t.commentOne else t.commentMany(count), style = webText(size, tabular = true), color = colors.textSecondary, maxLines = 1)
    }
}

/** Beside a dish's day: the own school has no lessons then (the web's `NoSchool`). */
@Composable
internal fun NoSchoolChip(modifier: Modifier = Modifier) {
    Text(
        strings().mensa.noSchool,
        style = webText(12f, weight = FontWeight.SemiBold),
        color = PokyhTheme.colors.dangerText,
        maxLines = 1,
        modifier = modifier.clip(PokyhShapes.pill).background(Brand.danger.copy(alpha = 0.15f)).padding(horizontal = 10.dp, vertical = 2.dp),
    )
}

/** The allergens as outlined chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AllergenChips(allergens: List<String>, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        allergens.forEach {
            Text(
                it,
                style = webText(13f, weight = FontWeight.SemiBold),
                color = PokyhTheme.colors.textPrimary,
                // The border is part of the web's box, so 1dp more each way.
                modifier = Modifier.border(1.dp, PokyhTheme.colors.line, CircleShape).padding(horizontal = 13.dp, vertical = 5.dp),
            )
        }
    }
}
