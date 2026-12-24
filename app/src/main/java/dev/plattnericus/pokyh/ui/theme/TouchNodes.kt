package dev.plattnericus.pokyh.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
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

/** 0 to 1 while a finger is down on [source]. */
internal abstract class PressNode(private var source: InteractionSource, private val spec: AnimationSpec<Float>) : Modifier.Node() {
    protected val amount = Animatable(0f)
    private var watching: Job? = null

    override fun onAttach() = watch()

    override fun onDetach() {
        watching = null
    }

    protected fun follow(next: InteractionSource) {
        if (next === source) return
        source = next
        watching?.cancel()
        if (isAttached) watch()
    }

    private fun watch() {
        watching = coroutineScope.launch {
            amount.snapTo(0f)
            val held = mutableListOf<PressInteraction.Press>()
            source.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> held += interaction
                    is PressInteraction.Release -> held -= interaction.press
                    is PressInteraction.Cancel -> held -= interaction.press
                    else -> return@collect
                }
                val target = if (held.isEmpty()) 0f else 1f
                launch { amount.animateTo(target, spec) }
            }
        }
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
    PressNode(source, tween(PokyhMotion.durationFast)), DrawModifierNode, CompositionLocalConsumerModifierNode {

    fun update(source: InteractionSource, shape: Shape?) {
        this.shape = shape
        follow(source)
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val down = amount.value
        if (down <= 0f) return
        val colors = currentValueOf(LocalPokyhColors)
        val scrim = colors.textPrimary.copy(alpha = (if (colors.isDark) 0.07f else 0.045f) * down)
        val s = shape
        if (s == null) drawRect(scrim) else drawOutline(s.createOutline(size, layoutDirection, this), scrim)
    }
}

internal data class PressScaleElement(val source: InteractionSource, val to: Float, val spec: AnimationSpec<Float>) : ModifierNodeElement<PressScaleNode>() {
    override fun create() = PressScaleNode(source, to, spec)
    override fun update(node: PressScaleNode) = node.update(source, to)
    override fun InspectorInfo.inspectableProperties() {
        name = "pressable"
    }
}

internal class PressScaleNode(source: InteractionSource, private var to: Float, spec: AnimationSpec<Float>) : PressNode(source, spec), LayoutModifierNode {
    fun update(source: InteractionSource, to: Float) {
        this.to = to
        follow(source)
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                val scale = 1f + (to - 1f) * amount.value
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
