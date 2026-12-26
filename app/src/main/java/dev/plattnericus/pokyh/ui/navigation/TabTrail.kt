package dev.plattnericus.pokyh.ui.navigation

import androidx.compose.ui.graphics.CompositingStrategy
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The tabs one came through, oldest first. */
internal object Trail {
    /** Nobody goes back further than this one by one. */
    private const val LONGEST = 24

    fun left(trail: List<AppTab>, tab: AppTab): List<AppTab> = (trail + tab).takeLast(LONGEST)

    /** The tab to go back to from [now], and what is left of the trail then. Tabs [allowed] no longer has are passed over. */
    fun back(trail: List<AppTab>, now: AppTab, allowed: (AppTab) -> Boolean): Pair<AppTab, List<AppTab>>? {
        val at = trail.indexOfLast { it != now && allowed(it) }
        return if (at < 0) null else trail[at] to trail.take(at)
    }
}

/**
 * The way back over the tabs. Every tab keeps the pages opened in it; what the navigation library
 * alone doesn't know is which tab was open before, so from a tab's first page it could only go back
 * to the start page. A tap on the bar shows a tab's first page; going back shows a tab as it was left.
 */
@Stable
class TabTrail(private val nav: NavHostController, from: List<AppTab> = emptyList()) {
    internal var trail by mutableStateOf(from)
        private set

    /** The page the way back led to: it comes in as pages do when going back. */
    internal var returnedTo: String? = null
        private set

    fun open(tab: AppTab, from: AppTab) {
        trail = Trail.left(trail, from)
        returnedTo = null
        show(tab)
        toRoot(tab)
    }

    /** Back to the tab before [now]; null when there is none. */
    fun back(now: AppTab, allowed: (AppTab) -> Boolean): AppTab? {
        val (tab, rest) = Trail.back(trail, now, allowed) ?: return null
        trail = rest
        show(tab)
        returnedTo = nav.currentBackStackEntry?.id
        return tab
    }

    fun leads(now: AppTab, allowed: (AppTab) -> Boolean): Boolean = Trail.back(trail, now, allowed) != null

    /** The tab's own first page, what was opened in it goes. */
    fun toRoot(tab: AppTab) {
        if (nav.currentDestination?.route != tab.route) nav.popBackStack(tab.route, inclusive = false)
    }

    private fun show(tab: AppTab) = nav.navigate(tab.route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    companion object {
        fun saver(nav: NavHostController) = Saver<TabTrail, ArrayList<String>>(
            save = { t -> ArrayList(t.trail.map { it.name }) },
            restore = { names -> TabTrail(nav, names.mapNotNull { n -> AppTab.entries.firstOrNull { it.name == n } }) },
        )
    }
}

@Composable
fun rememberTabTrail(nav: NavHostController): TabTrail = rememberSaveable(saver = TabTrail.saver(nav)) { TabTrail(nav) }

/** How far a page gives way under the finger, of its width, and how much of it fades. */
private const val GIVE = 0.07f
private const val FADE = 0.45f

/**
 * The back gesture, the same on every page: a tab's first page, the profile, a page of the
 * settings. The page gives way under the finger; let go early it comes back, and done it leaves
 * as it does with the arrow in its header.
 */
@Composable
internal fun Modifier.giveBack(nav: NavHostController, entry: NavBackStackEntry, leads: Boolean, onBack: () -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val pulled = remember { Animatable(0f) }
    var way by remember { mutableStateOf(1f) }
    val current by nav.currentBackStackEntryAsState()
    PredictiveBackHandler(enabled = leads && current?.id == entry.id) { events ->
        try {
            events.collect {
                way = if (it.swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                scope.launch { pulled.snapTo(it.progress) }
            }
            onBack()
        } catch (e: CancellationException) {
            scope.launch { pulled.animateTo(0f, tween(220)) }
            throw e
        }
    }
    return graphicsLayer {
        val p = pulled.value
        translationX = way * p * GIVE * size.width
        // Each part by itself: a page as large as the screen painted into a picture first is what weak graphics choke on.
        compositingStrategy = CompositingStrategy.ModulateAlpha
        alpha = 1f - p * FADE
    }
}
