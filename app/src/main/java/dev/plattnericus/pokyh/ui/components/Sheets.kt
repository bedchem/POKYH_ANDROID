package dev.plattnericus.pokyh.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.BottomSheet
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import dev.plattnericus.pokyh.core.calm.HoldCalm
import kotlinx.coroutines.launch

import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * A sheet from below: Material's, but in the app's own window ([Above]), so that nothing has to be made
 * before it can move. It always opens in full: with a step in between, back only took it halfway down.
 *
 * [leaves] false: only an answer in it closes it, no swipe, no tap beside it, no back.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PokyhSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    leaves: Boolean = true,
    containerColor: Color = PokyhTheme.colors.surface,
    dragHandle: @Composable () -> Unit = { SheetHandle() },
    content: @Composable ColumnScope.() -> Unit,
) {
    val above = aboveHere()
    if (above == null) {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            modifier = Modifier.sheetBelowStatusBar(),
            sheetState = sheetState,
            sheetGesturesEnabled = leaves,
            properties = ModalBottomSheetProperties(shouldDismissOnBackPress = leaves),
            shape = PokyhShapes.sheet,
            containerColor = containerColor,
            dragHandle = dragHandle,
            content = content,
        )
        return
    }
    above.Show(covers = true) {
        val leave by rememberUpdatedState(onDismissRequest)
        val focus = LocalFocusManager.current
        val scope = rememberCoroutineScope()
        // Two things slide at once otherwise: what the page still waits for comes when the sheet stands.
        HoldCalm { sheetState.currentValue != sheetState.targetValue }
        LaunchedEffect(sheetState) {
            focus.clearFocus()
            sheetState.show()
        }
        val shade = animateFloatAsState(if (sheetState.targetValue == SheetValue.Hidden) 0f else 1f, tween(220), label = "shade")
        val dark = BottomSheetDefaults.ScrimColor
        Box(Modifier.fillMaxSize().semantics { isTraversalGroup = true }) {
            TapAway(
                onDismiss = {
                    if (leaves) scope.launch { sheetState.hide() }.invokeOnCompletion { if (!sheetState.isVisible) leave() }
                },
                modifier = Modifier.drawBehind { drawRect(dark, alpha = shade.value) },
            )
            BottomSheet(
                modifier = Modifier.sheetBelowStatusBar().align(Alignment.TopCenter),
                state = sheetState,
                onDismissRequest = { leave() },
                gesturesEnabled = leaves,
                backHandlerEnabled = leaves,
                dragHandle = dragHandle,
                contentWindowInsets = { BottomSheetDefaults.modalWindowInsets },
                shape = PokyhShapes.sheet,
                containerColor = containerColor,
                content = content,
            )
        }
    }
}

/**
 * Keeps the sheet below the status bar.
 *
 * Material's sheet otherwise pads its content by whatever part of the status bar it currently
 * reaches under. That padding is part of the height its resting place is worked out from, so a
 * nearly full sheet flung upwards changed its height with its position and its position with its
 * height, and bounced up and down without end. With the inset taken outside the sheet, its height
 * no longer depends on where it is.
 */
@Composable
private fun Modifier.sheetBelowStatusBar(): Modifier =
    windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))

/** The grab bar on top of every sheet, as on the website's phone sheet. */
@Composable
fun SheetHandle() {
    Box(
        Modifier
            .padding(top = 10.dp, bottom = 6.dp)
            .size(width = 40.dp, height = 5.dp)
            .background(PokyhTheme.colors.textTertiary.copy(alpha = 0.45f), PokyhShapes.pill),
    )
}
