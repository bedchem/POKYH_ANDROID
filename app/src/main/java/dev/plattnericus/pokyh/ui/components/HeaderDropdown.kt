package dev.plattnericus.pokyh.ui.components

import dev.plattnericus.pokyh.ui.theme.windowSize
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider
import dev.plattnericus.pokyh.ui.theme.PokyhElevation
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.floatingSurface
import kotlin.math.max

/** Space between the screen's edges and a dropdown that would reach them. */
private val EdgeMargin = 12.dp

/** Space between the button and the panel below it. */
private val AnchorGap = 10.dp

/**
 * A panel that drops down from a header button, as the web's account menu and bell do
 * (components/app/AppShell.tsx `AccountMenu`, Bell.tsx): right-aligned under the button, never
 * past the screen's edges. It grows a little out of the button and covers what is under it at once: while it
 * was half see-through, the page's words stood between its own.
 * Closes on a tap elsewhere and on back. Place it next to the button, in the same parent.
 *
 * [width] null (the bell): on a phone from edge to edge, wherever the button stands; from the web's 640
 * on [maxWidth] wide under it.
 */
@Composable
fun HeaderDropdown(
    expanded: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = 272.dp,
    maxWidth: Dp = 392.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val visible = remember { MutableTransitionState(false) }
    visible.targetState = expanded
    if (!visible.currentState && !visible.targetState) return

    val density = LocalDensity.current
    val window = windowSize()
    val room = window.width - EdgeMargin * 2
    val panelW = if (width == null && window.width < 640.dp) room else minOf(width ?: room, room, maxWidth)
    val position = remember(density) {
        with(density) { DropdownPosition(AnchorGap.roundToPx(), EdgeMargin.roundToPx()) }
    }

    val transition = rememberTransition(visible, label = "dropdown")
    val size = transition.animateFloat({ tween(if (targetState) 200 else 120, easing = LinearOutSlowInEasing) }, label = "dropdownSize") { if (it) 1f else 0.94f }
    val seen = transition.animateFloat({ tween(if (targetState) 70 else 120, easing = LinearEasing) }, label = "dropdownSeen") { if (it) 1f else 0f }

    Beside(position, onDismiss = onDismiss) {
        Column(
            modifier = modifier
                .graphicsLayer {
                    alpha = seen.value
                    scaleX = size.value
                    scaleY = size.value
                    transformOrigin = TransformOrigin(position.from, 0f)
                }
                .width(panelW)
                .heightIn(max = window.height * 0.72f)
                .floatingSurface(shape = DropdownShape, color = PokyhTheme.colors.card, elevation = PokyhElevation.level4)
                .padding(6.dp),
            content = content,
        )
    }
}

private val DropdownShape = PokyhShapes.lg

/** Below the anchor, its right edge on the anchor's, kept inside the window. */
private class DropdownPosition(private val gap: Int, private val margin: Int) : PopupPositionProvider {
    /** How far along its upper edge the button stands (0 to 1): where it grows from. */
    var from by mutableFloatStateOf(1f)
        private set

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = max(margin, windowSize.width - margin - popupContentSize.width)
        val x = (anchorBounds.right - popupContentSize.width).coerceIn(margin, maxX)
        if (popupContentSize.width > 0) from = ((anchorBounds.center.x - x).toFloat() / popupContentSize.width).coerceIn(0f, 1f)
        return IntOffset(x, anchorBounds.bottom + gap)
    }
}
