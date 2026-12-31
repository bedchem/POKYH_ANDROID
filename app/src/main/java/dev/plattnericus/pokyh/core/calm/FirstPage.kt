package dev.plattnericus.pokyh.core.calm

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * The page the app opens to, for the scene that opens it (ui/stage/StageOpening.kt): it waits until the
 * page is [whole], so nothing comes up on a page that is already seen.
 */
@Stable
class FirstPage {
    /** The page is built, whatever on it still waits. */
    var there by mutableStateOf(false)
        private set
    private val asked = mutableStateListOf<() -> Boolean>()

    /** The page is built, and nothing on it waits for anything any more ([HoldOpening]). */
    val whole: Boolean get() = there && asked.all { it() }

    /** A page is there, and what holds the opening on it has said so. */
    fun isThere() { there = true }

    internal fun ask(whole: () -> Boolean) { asked += whole }
    internal fun forget(whole: () -> Boolean) { asked -= whole }
}

val LocalFirstPage = staticCompositionLocalOf<FirstPage?> { null }

/** The app opens with this only once [whole] says that it is all there. Asked outside of composing, like [HoldCalm]. */
@Composable
fun HoldOpening(whole: () -> Boolean) {
    val page = LocalFirstPage.current ?: return
    val now by rememberUpdatedState(whole)
    DisposableEffect(page) {
        val ask = { now() }
        page.ask(ask)
        onDispose { page.forget(ask) }
    }
}
