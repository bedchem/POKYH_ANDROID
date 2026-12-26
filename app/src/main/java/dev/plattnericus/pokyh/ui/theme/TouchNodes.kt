package dev.plattnericus.pokyh.ui.theme

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// The touch feedback and the loading sweep, drawn without composing anything again: they sit on
// nearly every row and card, and a frame of theirs must cost a redraw, not a new layout.

/** Down is quick, back up takes its time: that is what makes a press feel like one. */
internal val PressDown = tween<Float>(90, easing = PokyhMotion.easeOut)
internal val PressUp = springOf(response = 0.34f, dampingFraction = 1f)

/** How far a pressed thing gives way, the same for a glyph and for a card. */
private const val GIVE_DP = 8f

/** The scale that takes [GIVE_DP] off the longer side: a share alone would move a card far and a glyph not at all. */
internal fun Density.pressedScale(width: Float, height: Float): Float {
    val longer = maxOf(width, height)
    return if (longer <= 0f) 1f else (1f - GIVE_DP.dp.toPx() / longer).coerceIn(0.88f, 0.985f)
}

/**
 * 0 to 1 while a finger is down on [source]. The shortest tap still goes all the way down before it
 * comes back up: let go at once, it used to turn round before anyone had seen it. A press that
 * becomes a scroll comes back at once.
 */
internal abstract class PressNode(private var source: InteractionSource) : Modifier.Node() {
    protected val amount = Animatable(0f)
    private var watching: Job? = null
    private var moving: Job? = null

    override fun onAttach() = watch()

    override fun onDetach() {
        watching = null
        moving = null
    }

    protected fun follow(next: InteractionSource) {
        if (next === source) return
        source = next
        watching?.cancel()
        moving?.cancel()
        if (isAttached) watch()
    }

    private fun watch() {
        watching = coroutineScope.launch {
            amount.snapTo(0f)
            val held = mutableListOf<PressInteraction.Press>()
            source.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        held += interaction
                        moving?.cancel()
                        moving = coroutineScope.launch { amount.animateTo(1f, PressDown) }
                    }
                    is PressInteraction.Release -> {
                        held -= interaction.press
                        if (held.isEmpty()) letGo(finish = true)
                    }
                    is PressInteraction.Cancel -> {
                        held -= interaction.press
                        if (held.isEmpty()) letGo(finish = false)
                    }
                }
            }
        }
    }

    private fun letGo(finish: Boolean) {
        val down = moving
        moving = coroutineScope.launch {
            if (finish) down?.join() else down?.cancel()
            amount.animateTo(0f, PressUp)
        }
    }
}

/** What a finger looks like on a surface. */
private fun CompositionLocalConsumerModifierNode.pressScrim(down: Float): Color = currentValueOf(LocalPokyhColors).pressScrim(down)

internal fun PokyhColors.pressScrim(down: Float): Color = textPrimary.copy(alpha = (if (isDark) 0.08f else 0.055f) * down)

/**
 * What everything tappable does that says nothing else about it: it gives way under the finger and
 * takes a soft tint, in place of Android's ripple. The theme hands it to every `clickable`.
 */
object PressIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = PressIndicationNode(interactionSource)
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 31
}

private class PressIndicationNode(source: InteractionSource) : PressNode(source), DrawModifierNode, CompositionLocalConsumerModifierNode {
    override fun ContentDrawScope.draw() {
        val down = amount.value
        if (down <= 0f) return drawContent()
        val content = this
        scale(1f + (pressedScale(size.width, size.height) - 1f) * down) { content.drawContent() }
        // What it stands on has cut it to its shape already; a bare word gets soft corners.
        drawRoundRect(pressScrim(down), cornerRadius = CornerRadius(minOf(10.dp.toPx(), size.height / 2)))
    }
}

internal data class PressHighlightElement(val source: InteractionSource, val shape: Shape?) : ModifierNodeElement<PressHighlightNode>() {
    override fun create() = PressHighlightNode(source, shape)
    override fun update(node: PressHighlightNode) = node.update(source, shape)
    override fun InspectorInfo.inspectableProperties() {
        name = "pressHighlight"
    }
}

internal class PressHighlightNode(source: InteractionSource, private var shape: Shape?) :
    PressNode(source), DrawModifierNode, CompositionLocalConsumerModifierNode {

    fun update(source: InteractionSource, shape: Shape?) {
        this.shape = shape
        follow(source)
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val down = amount.value
        if (down <= 0f) return
        val scrim = pressScrim(down)
        val s = shape
        if (s == null) drawRect(scrim) else drawOutline(s.createOutline(size, layoutDirection, this), scrim)
    }
}

internal data class PressScaleElement(val source: InteractionSource) : ModifierNodeElement<PressScaleNode>() {
    override fun create() = PressScaleNode(source)
    override fun update(node: PressScaleNode) = node.update(source)
    override fun InspectorInfo.inspectableProperties() {
        name = "pressable"
    }
}

internal class PressScaleNode(source: InteractionSource) : PressNode(source), LayoutModifierNode {
    fun update(source: InteractionSource) = follow(source)

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        val pressed = pressedScale(placeable.width.toFloat(), placeable.height.toFloat())
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                val scale = 1f + (pressed - 1f) * amount.value
                scaleX = scale
                scaleY = scale
            }
        }
    }
}

private const val SWEEP_MS = 1600L

internal data class ShimmerElement(val shape: Shape) : ModifierNodeElement<ShimmerNode>() {
    override fun create() = ShimmerNode(shape)
    override fun update(node: ShimmerNode) {
        node.shape = shape
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "shimmer"
    }
}

/** Every block reads the same clock, so one light passes over the whole page. */
internal class ShimmerNode(var shape: Shape) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
    private var phase = -1f
    private var outline: Outline? = null
    private var outlineOf: Pair<Size, Shape>? = null

    override fun onAttach() {
        coroutineScope.launch {
            // Animations off on this phone: the placeholders stand still.
            if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@launch
            while (true) {
                androidx.compose.animation.core.withInfiniteAnimationFrameMillis { now ->
                    phase = -1f + 2f * FastOutSlowInEasing.transform((now % SWEEP_MS) / SWEEP_MS.toFloat())
                    invalidateDraw()
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (size.width <= 0f || phase <= -1f) return
        val colors = currentValueOf(LocalPokyhColors)
        val band = colors.textPrimary.copy(alpha = if (colors.isDark) 0.07f else 0.055f)
        val key = size to shape
        if (outlineOf != key) {
            outline = shape.createOutline(size, layoutDirection, this)
            outlineOf = key
        }
        val width = size.width * 1.5f
        val x = phase * width
        drawOutline(
            outline ?: return,
            Brush.linearGradient(listOf(Color.Transparent, band, Color.Transparent), start = Offset(x, 0f), end = Offset(x + width, 0f)),
        )
    }
}
