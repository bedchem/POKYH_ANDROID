package dev.plattnericus.pokyh.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.state.Feedback
import dev.plattnericus.pokyh.ui.navigation.BottomNavHeight
import dev.plattnericus.pokyh.ui.pixel.rememberReducedMotion
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhMotion
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.WidthClass
import dev.plattnericus.pokyh.ui.theme.floatingSurface
import dev.plattnericus.pokyh.ui.theme.rememberHaptics
import dev.plattnericus.pokyh.ui.theme.widthClass
import kotlinx.coroutines.delay

/**
 * Where [Feedback]'s note stands: over the pages and the sheets, clear of the tab bar, right above a
 * keyboard. Touches go through to what is under it.
 */
@Composable
fun FeedbackHost(modifier: Modifier = Modifier) {
    val note by Feedback.note.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    LaunchedEffect(note) {
        val now = note ?: return@LaunchedEffect
        when (now.kind) {
            Feedback.Kind.Done -> haptics.done()
            Feedback.Kind.Failed -> haptics.refused()
            Feedback.Kind.Info -> Unit
        }
        delay(now.staysMs)
        Feedback.leave(now)
    }
    val still = rememberReducedMotion()
    AnimatedContent(
        targetState = note,
        modifier = modifier,
        transitionSpec = {
            val comes = fadeIn(tween(PokyhMotion.durationStandard))
            val enters = if (still) comes else comes + slideInVertically(tween(PokyhMotion.durationStandard, easing = PokyhMotion.easeOut)) { it / 3 }
            enters togetherWith fadeOut(tween(PokyhMotion.durationFast)) using null
        },
        contentAlignment = Alignment.BottomCenter,
        contentKey = { it?.id },
        label = "feedback",
    ) { shown ->
        if (shown == null) {
            Spacer(Modifier.fillMaxWidth())
            return@AnimatedContent
        }
        val bar = if (widthClass() == WidthClass.Compact) BottomNavHeight else 0.dp
        Box(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.add(WindowInsets(bottom = bar)).union(WindowInsets.ime))
                .padding(horizontal = PokyhSpacing.screenH, vertical = PokyhSpacing.md),
            contentAlignment = Alignment.BottomCenter,
        ) { FeedbackNote(shown) }
    }
}

@Composable
internal fun FeedbackNote(note: Feedback.Note) {
    val colors = PokyhTheme.colors
    val (icon, tint) = when (note.kind) {
        Feedback.Kind.Done -> PokyhIcons.ok to Brand.success
        Feedback.Kind.Failed -> PokyhIcons.warningBadge to Brand.danger
        Feedback.Kind.Info -> PokyhIcons.infoBadge to colors.accentText
    }
    Row(
        Modifier
            .widthIn(max = 480.dp)
            .floatingSurface(shape = PokyhShapes.xl, color = colors.menu)
            .padding(horizontal = PokyhSpacing.lg, vertical = PokyhSpacing.md)
            // Read out when it comes, as one.
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.iconText),
        verticalAlignment = if (note.detail == null) Alignment.CenterVertically else Alignment.Top,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(note.text, style = PokyhType.callout.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary)
            note.detail?.let { Text(it, style = PokyhType.footnote, color = colors.textSecondary) }
        }
    }
}
