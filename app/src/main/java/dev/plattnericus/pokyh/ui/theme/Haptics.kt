package dev.plattnericus.pokyh.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * The short ticks under the finger. Each says one thing and says it everywhere: something went on
 * or off, one of several was picked, something is done, something was refused. Plain taps, rows and pages stay silent —
 * a phone that buzzes at everything says nothing. Whoever turned touch feedback off in Android
 * feels none of them.
 */
class PokyhHaptics(private val feedback: HapticFeedback) {
    fun toggled(on: Boolean) = feedback.performHapticFeedback(if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
    fun picked() = feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
    fun done() = feedback.performHapticFeedback(HapticFeedbackType.Confirm)
    fun refused() = feedback.performHapticFeedback(HapticFeedbackType.Reject)
}

@Composable
fun rememberHaptics(): PokyhHaptics {
    val feedback = LocalHapticFeedback.current
    return remember(feedback) { PokyhHaptics(feedback) }
}
