package dev.plattnericus.pokyh.ui.profile

import androidx.compose.runtime.rememberUpdatedState
import dev.plattnericus.pokyh.ui.theme.pressable
import dev.plattnericus.pokyh.ui.components.HeaderControlSize
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.ui.theme.LocalThemeReveal
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.pressHighlight
import dev.plattnericus.pokyh.ui.theme.rememberTapSpot
import dev.plattnericus.pokyh.ui.theme.tapSpot

/** The account's picture in a tab's header. It opens the profile; the settings are the gear there. */
@Composable
fun ProfileButton(onNavigate: (String) -> Unit) {
    val label = strings().nav.profile
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(HeaderControlSize)
            .pressable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClickLabel = label, role = Role.Button) { onNavigate(PokyhDestinations.PROFILE) },
        contentAlignment = Alignment.Center,
    ) {
        CurrentUserAvatar()
    }
}

/**
 * Light and dark as on the website: the sun and the moon turn into each other, and the new
 * colours grow over the page as a circle from the finger. The size of the header's other buttons.
 */
@Composable
fun ThemeButton(onChange: (dark: Boolean) -> Unit) {
    val colors = PokyhTheme.colors
    val dark = colors.isDark
    val label = strings().nav.actionTheme
    val reveal = LocalThemeReveal.current
    val spot = rememberTapSpot()
    // Asked when its turn comes: tapped twice in a row, the second one leads back.
    val now by rememberUpdatedState(dark)
    val interaction = remember { MutableInteractionSource() }
    val night by animateFloatAsState(if (dark) 1f else 0f, tween(500, easing = LinearOutSlowInEasing), label = "themeIcon")
    Box(
        Modifier
            .size(HeaderControlSize)
            .clip(PokyhShapes.pill)
            .tapSpot(spot)
            .pressable(interaction)
            .pressHighlight(interaction, PokyhShapes.pill)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button) {
                if (reveal == null) onChange(!now) else reveal.play(spot.inWindow, { now }) { onChange(!now) }
            }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        // Where it leads: the moon by day, the sun by night.
        Icon(PokyhIcons.themeLight, null, Modifier.size(22.dp).graphicsLayer { alpha = night; rotationZ = -90f * (1f - night) }, tint = colors.textPrimary)
        Icon(PokyhIcons.themeDark, null, Modifier.size(22.dp).graphicsLayer { alpha = 1f - night; rotationZ = 90f * night }, tint = colors.textPrimary)
    }
}
