package dev.plattnericus.pokyh.ui.components

import androidx.compose.ui.graphics.graphicsLayer
import dev.plattnericus.pokyh.ui.theme.pressable
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.em
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType

/** How [PokyhTopBar] presents its leading (left) slot. */
sealed interface TopBarNav {
    data object None : TopBarNav
    data class Back(val onClick: () -> Unit) : TopBarNav
    data class Close(val onClick: () -> Unit, val label: String = dev.plattnericus.pokyh.core.i18n.I18n.s.common.cancel) : TopBarNav
}

/**
 * The header of a page opened from another one: the way back, what the page is, and its own
 * actions, all in one row of the same height as a tab's ([PokyhTabHeader]). The title says where
 * you are without taking the screen for it; an [eyebrow] under it carries the detail (a school
 * year, a count). Without a title only the controls stand there, and the page has its own heading.
 *
 * With a [menu] the title is a button with
 * a small arrow, as on a tab: the school year, the few ways to read the page.
 */
@Composable
fun PokyhTopBar(
    title: String?,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    nav: TopBarNav = TopBarNav.None,
    menu: (@Composable HeaderMenuScope.() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = PokyhTheme.colors
    val titleSource = remember { MutableInteractionSource() }
    var menuOpen by remember { mutableStateOf(false) }
    val caret by animateFloatAsState(if (menuOpen) 180f else 0f, tween(200), label = "titleCaret")
    val short = dev.plattnericus.pokyh.ui.theme.isShortWindow()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.bg)
            .padding(
                start = if (nav is TopBarNav.Back) PokyhSpacing.screenH - HeaderGlyphInset else PokyhSpacing.screenH,
                end = if (actions != null) PokyhSpacing.screenH - HeaderGlyphInset else PokyhSpacing.screenH,
            )
            .height(if (short) HeaderHeightShort else HeaderHeight),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.xs),
    ) {
        when (nav) {
            is TopBarNav.None -> Unit
            is TopBarNav.Back -> HeaderIcon(PokyhIcons.backBold, dev.plattnericus.pokyh.core.i18n.strings().common.back, onClick = nav.onClick)
            is TopBarNav.Close -> PokyhTextButton(
                text = nav.label,
                onClick = nav.onClick,
                color = colors.textSecondary,
                modifier = Modifier.offset(x = -PokyhSpacing.md),
            )
        }
        Column(
            Modifier.weight(1f).then(
                if (menu == null) Modifier
                else Modifier.pressable(titleSource).clickable(interactionSource = titleSource, indication = null, role = Role.DropdownList) { menuOpen = true },
            ),
        ) {
            if (title != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = title,
                    style = PokyhType.title2.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold, letterSpacing = (-0.025).em),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).semantics { heading() },
                )
                if (menu != null) Icon(PokyhIcons.recapDown, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(14.dp).graphicsLayer { rotationZ = caret })
            }
            if (eyebrow != null && !short) {
                Text(eyebrow, style = PokyhType.footnote, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (menu != null) HeaderMenu(menuOpen, onDismiss = { menuOpen = false }, content = menu)
        }
        if (actions != null) Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** The account's picture in a header. */
val TabRootAvatarSize = 40.dp

/**
 * The unread count on a header's glyph: an accent pill with a ring of the page background,
 * so it stays legible where it overlaps the glyph.
 *
 * Counts above 9 collapse to "9+" — the exact number stops being actionable past that, and a
 * three-digit badge would be wider than the button it sits on.
 */
@Composable
fun UnreadBadge(count: Int, modifier: Modifier = Modifier, ring: androidx.compose.ui.graphics.Color = PokyhTheme.colors.bg) {
    if (count <= 0) return
    Box(
        modifier = modifier
            .background(ring, PokyhShapes.pill)
            .padding(2.dp)
            .background(Brand.accent, PokyhShapes.pill)
            .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (count > 9) "9+" else count.toString(),
            style = PokyhType.badgeChip,
            color = Brand.onAccent,
        )
    }
}
