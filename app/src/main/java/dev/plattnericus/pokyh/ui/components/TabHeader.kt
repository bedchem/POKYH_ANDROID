package dev.plattnericus.pokyh.ui.components

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.isShortWindow
import dev.plattnericus.pokyh.ui.theme.pressHighlight
import dev.plattnericus.pokyh.ui.theme.rememberHaptics
import kotlinx.coroutines.flow.MutableSharedFlow

/** How tall a header's row is; the same on every page, so nothing jumps between them. */
val HeaderHeight = 64.dp
val HeaderHeightShort = 50.dp

/** Scrolled this far, the title has shrunk to its small size. */
private val CollapseWay = 56.dp

/** The small title, as a share of the large one. */
private const val SMALL = 0.72f

/** The open tab tapped once more on its first page: the page goes back to its top. */
object TabReselect {
    val taps = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
}

/** 0 at the top of the page, 1 once its header is small. Read while drawing, so scrolling recomposes nothing. */
@Composable
fun headerScroll(state: LazyListState): () -> Float {
    val way = with(LocalDensity.current) { CollapseWay.toPx() }
    LaunchedEffect(state) { TabReselect.taps.collect { state.animateScrollToItem(0) } }
    return remember(state, way) {
        { if (state.firstVisibleItemIndex > 0) 1f else (state.firstVisibleItemScrollOffset / way).coerceIn(0f, 1f) }
    }
}

@Composable
fun headerScroll(state: ScrollState): () -> Float {
    val way = with(LocalDensity.current) { CollapseWay.toPx() }
    LaunchedEffect(state) { TabReselect.taps.collect { state.animateScrollTo(0) } }
    return remember(state, way) { { (state.value / way).coerceIn(0f, 1f) } }
}

/**
 * The header of a tab's first page, as on iOS: where you are, and on the right what is the same
 * everywhere, the search, the messages and the bell and your picture (the way to the profile) beside
 * them. One row: scrolling makes the title small ([scrolled]), and the content is cut
 * off clean at its lower edge.
 *
 * What the page can be set to (the school year, the week) is not up here: it stands in the open
 * right under it, see [PageControls].
 */
@Composable
fun PokyhTabHeader(
    title: String,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    scrolled: () -> Float = { 0f },
    /** The page has a heading of its own: the title stays small from the start. */
    quiet: Boolean = false,
) {
    val colors = PokyhTheme.colors
    val short = isShortWindow()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.bg)
            // The picture lines up with the page, not the target round it: it is 40 of 44.
            .padding(start = PokyhSpacing.screenH, end = PokyhSpacing.screenH - 2.dp)
            .height(if (short) HeaderHeightShort else HeaderHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            Row(
                Modifier.graphicsLayer {
                    val scale = 1f + (SMALL - 1f) * if (quiet) 1f else scrolled()
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    scaleX = scale
                    scaleY = scale
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PokyhFittedText(
                    title,
                    style = PokyhType.largeTitle.copy(
                        fontSize = if (short) 20.sp else 28.sp,
                        lineHeight = if (short) 24.sp else 32.sp,
                        letterSpacing = (-0.035).em,
                    ),
                    color = colors.textPrimary,
                    maxLines = 1,
                    minScale = 0.7f,
                    modifier = Modifier.weight(1f, fill = false).semantics { heading() },
                )
            }
        }
        Spacer(Modifier.width(PokyhSpacing.sm))
        TabActions(onNavigate)
        Spacer(Modifier.width(PokyhSpacing.xs))
        dev.plattnericus.pokyh.ui.profile.ProfileButton(onNavigate)
    }
}

/** What a header's title opens under it: a few choices, the one in force marked. */
class HeaderMenuScope internal constructor(private val close: () -> Unit) {
    @Composable
    fun Choice(label: String, selected: Boolean = false, icon: ImageVector? = null, onClick: () -> Unit) {
        val colors = PokyhTheme.colors
        val tone = PokyhDecorative.periwinkle(colors.isDark)
        val haptics = rememberHaptics()
        val ink = if (selected) tone.ink else colors.textPrimary
        DropdownMenuItem(
            text = { Text(label, style = PokyhType.callout.copy(fontWeight = FontWeight.SemiBold), color = ink) },
            leadingIcon = if (icon == null) null else ({ Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(19.dp)) }),
            trailingIcon = if (selected) ({ Icon(PokyhIcons.recapCheck, contentDescription = null, tint = tone.ink, modifier = Modifier.size(15.dp)) }) else null,
            modifier = Modifier.clip(PokyhShapes.sm).background(if (selected) tone.fill else Color.Transparent),
            onClick = {
                close()
                if (!selected) {
                    haptics.picked()
                    onClick()
                }
            },
        )
    }
}

@Composable
fun HeaderMenu(expanded: Boolean, onDismiss: () -> Unit, content: @Composable HeaderMenuScope.() -> Unit) {
    val scope = remember(onDismiss) { HeaderMenuScope(onDismiss) }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = PokyhShapes.lg,
        containerColor = PokyhTheme.colors.menu,
        modifier = Modifier.padding(horizontal = 6.dp),
    ) { scope.content() }
}

/** What every tab's header carries: the search, the messages and the bell. */
@Composable
private fun TabActions(onNavigate: (String) -> Unit) {
    val t = strings()
    HeaderIcon(PokyhIcons.topSearch, t.search.title) { onNavigate(PokyhDestinations.SEARCH) }
    // WebUntis keeps the messages: an account without it has no envelope, as on the web.
    val session by hiltViewModel<dev.plattnericus.pokyh.ui.profile.ProfileViewModel>().session.collectAsStateWithLifecycle()
    if (session?.hasUntis != false) {
        val unread = dev.plattnericus.pokyh.ui.profile.rememberUnreadMessageCount()
        HeaderIcon(PokyhIcons.topMessages, if (unread > 0) t.nav.messagesUnread(unread) else t.nav.messages, count = unread) { onNavigate(PokyhDestinations.MESSAGES) }
    }
    dev.plattnericus.pokyh.ui.bell.NotificationBell(onNavigate = onNavigate)
}

/** The size of a control in a header: easy to hit, and close enough to its neighbours to read as one group. */
val HeaderControlSize = 44.dp

/** How far a glyph stands inside its target: a header takes it off its margin, so glyphs line up with the page. */
val HeaderGlyphInset = 11.dp

/** A plain glyph in a header. */
@Composable
fun HeaderIcon(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    count: Int = 0,
    tint: Color = PokyhTheme.colors.textPrimary,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(modifier) {
        PokyhIconButton(icon = icon, contentDescription = label, onClick = onClick, tint = tint, size = HeaderControlSize, iconSize = 22.dp, enabled = enabled)
        if (count > 0) UnreadBadge(count, Modifier.align(Alignment.TopEnd).offset(x = (-1).dp, y = 1.dp))
    }
}

/**
 * What a page can be set to, in one line right under its header: what is its own, and the school year
 * at the right end. The same place on every page that has a year, and always in the open.
 */
@Composable
fun PageControls(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm, Alignment.End),
        content = content,
    )
}

/** The school year shown, and the others there are. [short] writes "26/27" where the room is needed for more. */
@Composable
fun YearMenu(year: Int, years: List<Int>, onPick: (Int) -> Unit, modifier: Modifier = Modifier, short: Boolean = false) {
    val c = strings().common
    // A year that isn't in the list (still loading, or older than what is kept) stands in it all the same.
    val all = if (year in years) years else (years + year).sortedDescending()
    QuietMenu(
        value = year,
        options = all.map { it to c.schoolYear(it) },
        onChange = onPick,
        modifier = modifier,
        label = if (short) "%02d/%02d".format(year % 100, (year + 1) % 100) else null,
        icon = PokyhIcons.calendarDay.takeUnless { short },
    )
}

/**
 * A small choice in a line of the page (a list's order, the school year): the choice made and an
 * arrow, the others in a menu under it.
 */
@Composable
fun <T> QuietMenu(
    value: T,
    options: List<Pair<T, String>>,
    onChange: (T) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    /** What the button says, if not the choice's own name. */
    label: String? = null,
) {
    val colors = PokyhTheme.colors
    var open by remember { mutableStateOf(false) }
    val caret by animateFloatAsState(if (open) 180f else 0f, tween(200), label = "menuCaret")
    val source = remember { MutableInteractionSource() }
    Box(modifier) {
        Row(
            Modifier
                .height(40.dp)
                .clip(PokyhShapes.pill)
                .background(colors.card)
                .pressHighlight(source, PokyhShapes.pill)
                .clickable(interactionSource = source, indication = null, role = Role.DropdownList) { open = !open }
                .padding(start = 14.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) Icon(icon, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(15.dp))
            Text(label ?: options.firstOrNull { it.first == value }?.second.orEmpty(), style = PokyhType.footnote.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary, maxLines = 1)
            Icon(PokyhIcons.recapDown, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(11.dp).rotate(caret))
        }
        HeaderMenu(open, onDismiss = { open = false }) {
            options.forEach { (option, label) -> Choice(label, selected = option == value) { onChange(option) } }
        }
    }
}
