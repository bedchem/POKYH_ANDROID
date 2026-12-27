package dev.plattnericus.pokyh.ui.components

import dev.plattnericus.pokyh.ui.theme.legible
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhType

/** How much of its own colour a marker is filled with: it always agrees with the icon or text it goes with. */
private const val ChipFillAlpha = 0.13f

/**
 * A rounded glyph tile: the leading slot of a row, or the icon of a stat card. The fill is the
 * icon's own color at a fixed alpha, which is what keeps a column of tiles reading as one
 * family even when each one is a different semantic color.
 *
 * The radius scales with the tile so the corner character stays constant — [PokyhShapes.sm] at
 * 40dp, [PokyhShapes.md] at 48dp and up.
 */
@Composable
fun IconTile(
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    shape: Shape? = null,
    iconSize: Dp = size * 0.48f,
) {
    Box(
        modifier = modifier
            .size(size)
            .background(color.copy(alpha = 0.13f), shape ?: if (size <= 40.dp) PokyhShapes.sm else PokyhShapes.md),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(iconSize))
    }
}

/**
 * A status line: a colored glyph plus its label, at caption size. The one pattern for
 * "entschuldigt / offen", "verbunden / Fehler" and similar — so that state never shows up as a
 * bare colored dot in one place and an icon+text pair in another.
 */
@Composable
fun StatusLabel(
    text: String,
    color: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    val ink = color.legible
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.xs),
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(13.dp))
        Text(text, style = PokyhType.caption, color = ink, maxLines = 1, softWrap = false)
    }
}
