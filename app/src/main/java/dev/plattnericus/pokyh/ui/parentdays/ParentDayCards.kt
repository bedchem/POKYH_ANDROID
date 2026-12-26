package dev.plattnericus.pokyh.ui.parentdays

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.graphics.Color
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.core.parentdays.ParentDaysStore.Coming
import dev.plattnericus.pokyh.data.model.ParentDay
import dev.plattnericus.pokyh.data.model.ParentDayState
import dev.plattnericus.pokyh.ui.components.PokyhCard
import dev.plattnericus.pokyh.ui.components.PokyhPrimaryButton
import dev.plattnericus.pokyh.ui.components.PokyhSecondaryButton
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhMotion
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.PokyhType.medium
import dev.plattnericus.pokyh.ui.theme.PokyhType.semibold
import dev.plattnericus.pokyh.ui.theme.cardSurface
import dev.plattnericus.pokyh.ui.theme.pressHighlight
import dev.plattnericus.pokyh.ui.theme.pressable

// The parent-teacher days: the notice on Home and the cards of their own page, as on the website
// (components/parent-days/ParentDays.tsx). Registering itself happens in WebUntis; from its start on a
// day has the button that leads there.

private fun openUntis(context: Context, day: ParentDay) {
    if (!day.url.startsWith("https://")) return
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(day.url))) }
}

@Composable
private fun UntisButton(coming: Coming, modifier: Modifier = Modifier) {
    val label = ParentDayTexts.action(coming.day, coming.state, strings()) ?: return
    val context = LocalContext.current
    val open = { openUntis(context, coming.day) }
    if (coming.state == ParentDayState.Open) PokyhPrimaryButton(label, open, modifier, icon = PokyhIcons.openOut)
    else PokyhSecondaryButton(label, open, modifier, icon = PokyhIcons.openOut)
}

/**
 * Under the quick cards, [gap] below them: a flat card for the one day that is coming up, or to all of
 * them. Nothing at all without one. The very first time it arrives after the page is there it opens the
 * room it needs; from then on it is stored and stands there from the start.
 */
@Composable
internal fun ParentDaysNotice(days: List<Coming>, gap: Dp, onOpen: () -> Unit) {
    val began = remember { SystemClock.uptimeMillis() }
    // What was there last stays readable while it closes.
    val last = remember { arrayOf(days) }
    if (days.isNotEmpty()) last[0] = days
    AnimatedVisibility(
        visible = days.isNotEmpty(),
        enter = if (SystemClock.uptimeMillis() - began < ARRIVES_WITH_PAGE_MS) EnterTransition.None
        else expandVertically(tween(320, easing = PokyhMotion.easeOut)) + fadeIn(tween(PokyhMotion.durationStandard)),
        exit = shrinkVertically(tween(PokyhMotion.durationStandard)) + fadeOut(tween(PokyhMotion.durationFast)),
    ) {
        Column {
            Spacer(Modifier.height(gap))
            NoticeCard(last[0], onOpen)
        }
    }
}

private const val ARRIVES_WITH_PAGE_MS = 500L

@Composable
private fun NoticeCard(days: List<Coming>, onOpen: () -> Unit) {
    val s = strings()
    val colors = PokyhTheme.colors
    val tone = PokyhDecorative.periwinkle(colors.isDark)
    val one = days.singleOrNull()
    val text = remember(days, s) { ParentDayTexts.notice(days, ParentDay.now().take(10), s) }
    val date = remember(days, s) { one?.let { ParentDayTexts.cardDate(it.day, s) } }
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(interaction)
            .cardSurface(PokyhShapes.xl)
            .pressHighlight(interaction, PokyhShapes.xl)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onOpen)
            .heightIn(min = 72.dp)
            .padding(PokyhSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.md),
    ) {
        Box(Modifier.size(48.dp).background(tone.fill, PokyhShapes.md), contentAlignment = Alignment.Center) {
            Icon(PokyhIcons.tileParentDays, contentDescription = null, tint = tone.ink, modifier = Modifier.size(24.dp))
        }
        // The whole name, and one small line: when it is and what is next.
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PokyhSpacing.xs)) {
            Text(text.label, style = PokyhType.callout.semibold().copy(lineHeight = 20.sp), color = colors.textPrimary)
            DateLine(date, text.value, registered = one?.state == ParentDayState.Registered, Modifier.fillMaxWidth())
        }
        Icon(PokyhIcons.sectionOpen, contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(16.dp))
    }
}

/** "25.–26. Jän · Anmelden ab 16. Jän", or one below the other without the dot where that is too long. */
@Composable
private fun DateLine(date: String?, detail: String, registered: Boolean, modifier: Modifier) {
    val colors = PokyhTheme.colors
    val color = if (registered) PokyhDecorative.sage(colors.isDark).ink else colors.textSecondary
    val style = if (registered) PokyhType.footnote.semibold() else PokyhType.footnote
    if (date == null) {
        Text(detail, modifier, style = style, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
        return
    }
    Layout(
        content = {
            Text(date, style = PokyhType.footnote.semibold(), color = colors.textPrimary)
            Text("·", Modifier.clearAndSetSemantics {}, style = PokyhType.footnote, color = colors.textTertiary)
            Text(detail, style = style, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        modifier = modifier,
    ) { (dateText, dotText, detailText), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val gap = PokyhSpacing.xs.roundToPx()
        val first = dateText.measure(loose)
        val dot = dotText.measure(loose)
        val beside = first.width + dot.width + 2 * gap
        val oneLine = detail.isNotEmpty() && beside + detailText.maxIntrinsicWidth(Constraints.Infinity) <= constraints.maxWidth
        val second = detailText.measure(if (oneLine) loose.copy(maxWidth = constraints.maxWidth - beside) else loose)
        val height = if (oneLine) maxOf(first.height, second.height) else first.height + if (detail.isEmpty()) 0 else second.height
        layout(constraints.maxWidth, height) {
            first.placeRelative(0, 0)
            if (oneLine) dot.placeRelative(first.width + gap, 0)
            if (detail.isNotEmpty()) second.placeRelative(if (oneLine) beside else 0, if (oneLine) 0 else first.height)
        }
    }
}

/** One day on the page of all of them: when it is, how far the registration is, and the way to it. */
@Composable
internal fun ParentDayCard(coming: Coming, wide: Boolean, modifier: Modifier = Modifier) {
    val s = strings()
    val colors = PokyhTheme.colors
    val (day, state) = coming
    val open = state == ParentDayState.Open
    PokyhCard(modifier, padding = if (wide) PokyhSpacing.xxl else PokyhSpacing.xl) {
        Text(day.title, style = PokyhType.title2, color = colors.textPrimary, modifier = Modifier.semantics { heading() })
        // What it is in small above what it says; the end of an open registration stands out.
        val lines = remember(coming, s) { ParentDayTexts.lines(day, state, s) }
        lines.forEach { line ->
            val isWhen = line.label == s.parentDays.whenLabel
            val mine = state == ParentDayState.Registered && line.value == s.parentDays.registered
            Fact(if (isWhen) PokyhIcons.timetable else if (mine) PokyhIcons.edit else PokyhIcons.clock, line, accent = open && !isWhen, tint = if (mine) PokyhDecorative.sage(colors.isDark).ink else null)
        }
        if (state == ParentDayState.Before) {
            Spacer(Modifier.height(PokyhSpacing.lg))
            Text(s.parentDays.beforeHint, style = PokyhType.footnote, color = colors.textSecondary)
        }
        if (day.leadsToUntis(state)) {
            Spacer(Modifier.height(PokyhSpacing.xl))
            UntisButton(coming, if (wide) Modifier else Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Fact(icon: ImageVector, line: ParentDayTexts.Line, accent: Boolean, tint: Color?) {
    val colors = PokyhTheme.colors
    Spacer(Modifier.height(PokyhSpacing.lg))
    Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.md)) {
        Icon(icon, contentDescription = null, tint = tint ?: if (accent) colors.accentText else colors.textTertiary, modifier = Modifier.padding(top = 1.dp).size(20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PokyhSpacing.xxs)) {
            Text(line.label, style = PokyhType.footnote.medium(), color = colors.textSecondary)
            Text(line.value, style = PokyhType.callout.semibold(), color = tint ?: if (accent) colors.accentText else colors.textPrimary)
        }
    }
}
