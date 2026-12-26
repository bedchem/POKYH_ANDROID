package dev.plattnericus.pokyh.ui.components

import dev.plattnericus.pokyh.ui.theme.InkIcon
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.height
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.ui.theme.PokyhMotion
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.pressHighlight

/**
 * A two-state inline toggle: a recessed pill whose fill and label go accent-tinted when on.
 *
 * For a setting that flips between two equally-valid readings rather than picking from a list —
 * Abwesenheiten's "Gerundet"/"Exakt" being the case that prompted it. That was a bare
 * icon-plus-label with no surface, so it read as a status line rather than something you could
 * tap to change.
 */
@Composable
fun PokyhToggleChip(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val colors = PokyhTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val fill = animateColorAsState(
        targetValue = if (checked) colors.accentTint else colors.card,
        animationSpec = tween(PokyhMotion.durationFast),
        label = "toggleChipFill",
    )
    val content = animateColorAsState(
        targetValue = if (checked) colors.accentText else colors.textSecondary,
        animationSpec = tween(PokyhMotion.durationFast),
        label = "toggleChipContent",
    )

    Row(
        modifier = modifier
            .clip(PokyhShapes.pill)
            .drawBehind { drawRect(fill.value) }
            .pressHighlight(interactionSource, PokyhShapes.pill)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Switch,
                onClick = onToggle,
            )
            .height(40.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            InkIcon(icon, contentDescription = null, size = 15.dp) { content.value }
        }
        BasicText(label, style = PokyhType.footnote.copy(fontWeight = FontWeight.SemiBold), color = { content.value }, maxLines = 1)
    }
}

