package dev.plattnericus.pokyh.ui.components

import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.currentCompositeKeyHashCode
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.round
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import dev.plattnericus.pokyh.core.i18n.strings

/**
 * What opens over the pages: sheets, menus, panels. Android gives each of them a window of its own, and
 * making one costs several frames, just when the thing should begin to move. Here they stand in the
 * app's own window, over everything in it. What asks from inside a dialog, which has a window of its
 * own, still gets one ([aboveHere] is null there).
 */
@Stable
internal class Above(val view: View) {
    val layers = mutableStateListOf<Layer>()
    val covered by derivedStateOf { layers.any { it.covers } }

    class Layer(val id: Long, val covers: Boolean, locals: CompositionLocalContext, val content: @Composable () -> Unit) {
        /** The theme, the language, the page's view models: as where it was asked for. */
        var locals by mutableStateOf(locals)
    }
}

private val LocalAbove = staticCompositionLocalOf<Above?> { null }

/** Around the whole app, once: [content], and over it what is [Above]. */
@Composable
fun AboveHost(content: @Composable () -> Unit) {
    val view = LocalView.current
    val above = remember(view) { Above(view) }
    CompositionLocalProvider(LocalAbove provides above) {
        Box(Modifier.fillMaxSize()) {
            // The keyboard belongs to the sheet that is open: without this the page behind it was laid
            // out anew with every step the keyboard takes.
            Box(
                Modifier.fillMaxSize().then(if (above.covered) Modifier.consumeWindowInsets(WindowInsets.ime) else Modifier),
                propagateMinConstraints = true,
            ) { content() }
            for (layer in above.layers) key(layer.id) { CompositionLocalProvider(layer.locals) { layer.content() } }
            FeedbackHost(Modifier.align(Alignment.BottomCenter))
        }
    }
}

/** The place over the pages, or null where the window is another one. */
@Composable
internal fun aboveHere(): Above? = LocalAbove.current?.takeIf { it.view === LocalView.current }

/** [content] over everything, as long as this is there. [covers]: nothing else can be used meanwhile. */
@Composable
internal fun Above.Show(covers: Boolean, content: @Composable () -> Unit) {
    val now by rememberUpdatedState(content)
    val locals = currentCompositionLocalContext
    val id = currentCompositeKeyHashCode
    val layer = remember(this) { Above.Layer(id, covers, locals) { now() } }
    SideEffect { layer.locals = locals }
    DisposableEffect(layer) {
        layers += layer
        onDispose { layers -= layer }
    }
}

/** Takes every touch beside what is open, and closes it; with [closes] false it only takes them, and says nothing. */
@Composable
internal fun TapAway(onDismiss: () -> Unit, modifier: Modifier = Modifier, closes: Boolean = true) {
    val leave by rememberUpdatedState(onDismiss)
    val close = strings().common.close
    Box(
        modifier.fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    leave()
                }
            }
            .then(
                if (!closes) Modifier else Modifier.semantics {
                    contentDescription = close
                    onClick { leave(); true }
                },
            ),
    )
}

/**
 * [content] beside what this stands in, where [position] says: what a `Popup` does, in the app's own
 * window. With [onDismiss] a tap elsewhere and back close it and reach nothing else; without it the
 * page stays usable.
 */
@Composable
internal fun Beside(position: PopupPositionProvider, onDismiss: (() -> Unit)?, content: @Composable () -> Unit) {
    val above = aboveHere()
    if (above == null) {
        Popup(position, onDismiss, PopupProperties(focusable = onDismiss != null), content)
        return
    }
    var anchor by remember { mutableStateOf<IntRect?>(null) }
    Layout(
        modifier = Modifier.onGloballyPositioned { here ->
            here.parentLayoutCoordinates?.let { anchor = IntRect(it.positionInWindow().round(), it.size) }
        },
    ) { _, _ -> layout(0, 0) {} }
    above.Show(covers = false) {
        if (onDismiss != null) {
            BackHandler(onBack = onDismiss)
            TapAway(onDismiss)
        }
        val direction = LocalLayoutDirection.current
        Layout(content = { Box(Modifier.pointerInput(Unit) {}) { content() } }) { parts, room ->
            val part = parts.single().measure(room.copy(minWidth = 0, minHeight = 0))
            layout(room.maxWidth, room.maxHeight) {
                anchor?.let { part.place(position.calculatePosition(it, IntSize(room.maxWidth, room.maxHeight), direction, IntSize(part.width, part.height))) }
            }
        }
    }
}
