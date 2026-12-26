package dev.plattnericus.pokyh.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhElevation
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupPositionProvider

/**
 * A menu under what was tapped, as Material's `DropdownMenu` and with its items, but in the app's own
 * window ([Beside]): nothing has to be made first, so it opens in the frame after the tap.
 */
@Composable
fun PokyhMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = MenuDefaults.shape,
    containerColor: Color = PokyhTheme.colors.menu,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shown = remember { MutableTransitionState(false) }
    shown.targetState = expanded
    if (!shown.currentState && !shown.targetState) return
    val transition = rememberTransition(shown, label = "menu")
    val size = transition.animateFloat({ tween(if (targetState) 170 else 110, easing = FastOutSlowInEasing) }, label = "menuSize") { if (it) 1f else 0.9f }
    val seen = transition.animateFloat({ tween(if (targetState) 90 else 110, easing = LinearEasing) }, label = "menuSeen") { if (it) 1f else 0f }
    val density = LocalDensity.current
    val place = remember(density) { with(density) { MenuPlace(48.dp.roundToPx()) } }

    Beside(place, onDismiss = onDismissRequest) {
        Surface(
            modifier = Modifier.graphicsLayer {
                alpha = seen.value
                scaleX = size.value
                scaleY = size.value
                transformOrigin = place.corner
                compositingStrategy = if (seen.value < 1f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                clip = false
            },
            shape = shape,
            color = containerColor,
            // As the panels under the header: a shadow tells it from what it lies on, never a line around it.
            shadowElevation = PokyhElevation.level4,
        ) {
            Column(modifier.padding(vertical = 8.dp).width(IntrinsicSize.Max).verticalScroll(rememberScrollState()), content = content)
        }
    }
}

/**
 * Three dots at the end of a row and what can be done with it behind them ([CommentMenuItem]s), as beside a
 * comment. Level with the row's first line ([down] lower where that has room above it): the button's own margin
 * reaches into the row's padding.
 */
@Composable
internal fun RowMenu(down: Dp = 0.dp, content: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    val colors = PokyhTheme.colors
    var open by remember { mutableStateOf(false) }
    Box(Modifier.offset(x = 8.dp, y = down - 3.dp).height(30.dp).wrapContentHeight(unbounded = true)) {
        PokyhIconButton(
            icon = PokyhIcons.commentMore,
            contentDescription = strings().common.commentActions,
            onClick = { open = true },
            tint = if (open) colors.textPrimary else colors.textTertiary,
            containerColor = colors.cardAlt.takeIf { open },
            size = 40.dp,
            iconSize = 22.dp,
        )
        PokyhMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = PokyhShapes.md,
            containerColor = colors.menu,
            modifier = Modifier.widthIn(min = 180.dp),
        ) { content { open = false } }
    }
}

/**
 * Under the anchor and flush with its start; flush with its end or over it where there is no room, and
 * [margin] free at the top and the bottom of the window: as Material places its menus.
 */
internal class MenuPlace(private val margin: Int) : PopupPositionProvider {
    /** The corner it opens from: the one at the anchor. */
    var corner by mutableStateOf(TransformOrigin(0f, 0f))
        private set

    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val fromLeft = anchorBounds.left
        val fromRight = anchorBounds.right - popupContentSize.width
        val lastX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val wishes = if (layoutDirection == LayoutDirection.Ltr) listOf(fromLeft, fromRight) else listOf(fromRight, fromLeft)
        val x = wishes.firstOrNull { it in 0..lastX } ?: if (anchorBounds.center.x < windowSize.width / 2) 0 else lastX

        val under = anchorBounds.bottom
        val over = anchorBounds.top - popupContentSize.height
        val lastY = windowSize.height - margin - popupContentSize.height
        val y = when {
            under in margin..lastY -> under
            over in margin..lastY -> over
            anchorBounds.center.y < windowSize.height / 2 -> margin
            else -> lastY.coerceAtLeast(0)
        }
        val across = if (popupContentSize.width == 0) 0f else ((anchorBounds.center.x - x).toFloat() / popupContentSize.width).coerceIn(0f, 1f)
        corner = TransformOrigin(if (x == fromLeft) 0f else if (x == fromRight) 1f else across, if (y < anchorBounds.center.y) 1f else 0f)
        return IntOffset(x, y)
    }
}
