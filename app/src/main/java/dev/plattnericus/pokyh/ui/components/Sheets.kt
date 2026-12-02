package dev.plattnericus.pokyh.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Keeps a ModalBottomSheet below the status bar; every sheet of the app takes it as its `modifier`.
 *
 * Material's sheet otherwise pads its content by whatever part of the status bar it currently
 * reaches under. That padding is part of the height its resting place is worked out from, so a
 * nearly full sheet flung upwards changed its height with its position and its position with its
 * height, and bounced up and down without end. With the inset taken outside the sheet, its height
 * no longer depends on where it is.
 */
@Composable
fun Modifier.sheetBelowStatusBar(): Modifier =
    windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
