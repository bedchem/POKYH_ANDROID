package dev.plattnericus.pokyh.ui.settings

import dev.plattnericus.pokyh.ui.theme.PokyhRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import androidx.compose.foundation.interaction.MutableInteractionSource
import dev.plattnericus.pokyh.ui.theme.pressable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.plattnericus.pokyh.core.art.ArtStyle
import dev.plattnericus.pokyh.core.art.artOrder
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.ui.clean.CleanArt
import dev.plattnericus.pokyh.ui.clean.Drawing
import dev.plattnericus.pokyh.ui.clean.rememberCleanMascot
import dev.plattnericus.pokyh.ui.pixel.Mascot
import dev.plattnericus.pokyh.ui.pixel.MascotLook
import dev.plattnericus.pokyh.ui.pixel.PixelArt
import dev.plattnericus.pokyh.ui.pixel.PixelScene
import dev.plattnericus.pokyh.ui.pixel.mascotLayers
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType

/**
 * The style of the drawings, as the website's settings choose it: the mascot waving in each of the
 * two, POKYH's default one first and named so, the chosen one ringed in the accent with a tick.
 */
@Composable
internal fun ArtChooser(shown: ArtStyle, default: ArtStyle, onSelect: (ArtStyle) -> Unit, modifier: Modifier = Modifier) {
    val t = strings().settings
    val colors = PokyhTheme.colors
    Row(modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        artOrder(default).forEach { style ->
            val active = shown == style
            val ring = animateColorAsState(if (active) Brand.accent else Color.Transparent, tween(300), label = "ring")
            val source = remember { MutableInteractionSource() }
            Column(
                Modifier
                    .weight(1f)
                    .pressable(source)
                    .clickable(interactionSource = source, indication = null, role = Role.RadioButton) { if (!active) onSelect(style) }
                    .semantics { selected = active },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.fillMaxWidth().drawBehind {
                    val line = 2.5.dp.toPx()
                    drawRoundRect(ring.value, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), CornerRadius(PokyhRadius.lg.toPx() - line / 2), Stroke(line))
                }.padding(4.dp)) {
                    ArtPreview(style, Modifier.fillMaxWidth().aspectRatio(16f / 11f).clip(PokyhShapes.md))
                }
                Column(Modifier.padding(horizontal = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (active) Icon(PokyhIcons.check, contentDescription = null, tint = Brand.accent, modifier = Modifier.size(15.dp))
                        Text(
                            if (style == ArtStyle.Pixel) t.artPixel else t.artClean,
                            style = PokyhType.body.copy(fontSize = 14.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
                            color = if (active) colors.textPrimary else colors.textSecondary,
                            maxLines = 1,
                        )
                    }
                    if (style == default) Text(t.artDefault, style = PokyhType.body.copy(fontSize = 12.5.sp, lineHeight = 17.sp), color = colors.textTertiary)
                }
            }
        }
    }
}

private val LOOK = MascotLook(Mascot.Pose(Mascot.Eyes.Open, 0 to 0, Mascot.Mouth.Grin, Mascot.Arms.Wave), wave = true)

/** The mascot waving, always in the [style] it stands for. */
@Composable
private fun ArtPreview(style: ArtStyle, modifier: Modifier) {
    Box(modifier.background(PokyhDecorative.periwinkle(PokyhTheme.colors.isDark).fill)) {
        when (style) {
            ArtStyle.Pixel -> {
                val scene = remember { PixelScene(64, 44, mascotLayers(LOOK, "preview"), x0 = -12, y0 = -4) }
                PixelArt(scene, Modifier.fillMaxSize(), keepAspect = false)
            }
            ArtStyle.Clean -> {
                val figure = rememberCleanMascot(LOOK, "preview")
                CleanArt(remember(figure) { Drawing(64f, 44f, figure, x0 = -12f, y0 = -4f) }, Modifier.fillMaxSize(), keepAspect = false)
            }
        }
    }
}
