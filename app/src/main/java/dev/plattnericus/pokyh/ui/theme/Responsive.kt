package dev.plattnericus.pokyh.ui.theme

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Scaffold
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

/**
 * Width adaptation. Material's own 600dp breakpoint (the threshold
 * `WindowWidthSizeClass.Medium` uses) is the gate: compact phones are always below it, large
 * tablets/foldables/desktop windows above — without threading an Activity or WindowSizeClass
 * down through every leaf composable.
 *
 * The layout itself doesn't change across the breakpoint; only the *measure* does. Every screen
 * is a single column at [PokyhSpacing.screenH], and on a wide window that column is capped and
 * centered rather than stretched, because a 1000dp-wide list row is unreadable regardless of how
 * nicely it's styled.
 */
private const val RegularWidthBreakpointDp = 600

/** From here (tablets in landscape, large foldables, wide phones on their side) a page has room for everything in one row. */
private const val ExpandedWidthBreakpointDp = 840

/** How much room the window gives: phones, small tablets and phones on their side, wide windows. */
enum class WidthClass { Compact, Medium, Expanded }

@Composable
fun widthClass(): WidthClass {
    val w = LocalConfiguration.current.screenWidthDp
    val h = LocalConfiguration.current.screenHeightDp
    return when {
        // A phone on its side has little height: the tabs go beside the content there, not under it.
        w >= ExpandedWidthBreakpointDp || (w > h && isShortWindow()) -> WidthClass.Expanded
        w >= RegularWidthBreakpointDp -> WidthClass.Medium
        else -> WidthClass.Compact
    }
}

/** Below this height a window is short: phones on their side, small split screens. */
private const val ShortHeightDp = 480

@Composable
fun isShortWindow(): Boolean = LocalConfiguration.current.screenHeightDp < ShortHeightDp

/**
 * The window in the dp things are laid out in. The configuration counts in the system's, and on a narrow
 * phone or with large letters the app's are smaller ([ProvideResponsiveDensity]): what is measured by the
 * screen takes this, or it ends up too small there.
 */
@Composable
fun windowSize(): DpSize {
    val window = LocalConfiguration.current
    val scale = window.densityDpi / 160f / LocalDensity.current.density
    return DpSize((window.screenWidthDp * scale).dp, (window.screenHeightDp * scale).dp)
}

@Composable
private fun isRegularWidthClass(): Boolean =
    LocalConfiguration.current.screenWidthDp >= RegularWidthBreakpointDp

/**
 * Caps content to a readable measure and centers it, but only above the breakpoint — a no-op on
 * phones, where the screen is already narrower than the cap. Applied once at the screen root,
 * never per card.
 */
@Composable
fun Modifier.readableContent(): Modifier = if (isRegularWidthClass()) {
    this.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 760.dp)
} else {
    this
}

/**
 * The wide measure, for screens laid out in columns where there is room — Home, the timetable,
 * the Mensa, Noten, Schule (the web's "wide" page): capped at 1240dp and centered, a no-op on phones.
 */
@Composable
fun Modifier.wideContent(): Modifier = if (isRegularWidthClass()) {
    this.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 1240.dp)
} else {
    this
}

/**
 * A page of the app: its header, what is under it and what stays at the bottom. It paints no ground of
 * its own. The window has the app's (MainActivity), and every full-screen layer above it would only be
 * the same colour once more, which slow phones pay for in every frame.
 */
@Composable
fun PokyhPage(
    modifier: Modifier = Modifier.readableContent(),
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) = Scaffold(
    modifier = modifier,
    topBar = topBar,
    bottomBar = bottomBar,
    floatingActionButton = floatingActionButton,
    containerColor = Color.Transparent,
    contentColor = PokyhTheme.colors.textPrimary,
    content = content,
)

/**
 * The narrowest layout width the screens are designed for. Every tile, row and chip is laid out
 * to fit at this width with the default font size.
 */
private const val DesignMinWidthDp = 380f

/** Above this system font scale text stops getting bigger inside the app — see [ProvideResponsiveDensity]. */
private const val MaxFontScale = 1.3f

/** The furthest the app shrinks. Past this touch targets and text get too small, and the
 * component-level fixes (fitted text, rows that stack their trailing label) take over. */
private const val MinScale = 0.85f

/** Tiny windows (a flip phone's cover, a narrow split screen) go a little further, or nothing fits beside anything. */
private const val TinyWidthDp = 320f
private const val TinyMinScale = 0.72f

/**
 * Makes the whole app fit narrow phones, large "Display size" settings and big system fonts.
 *
 * **Why the app scales instead of every screen re-flowing.** On a phone whose effective width is
 * below [DesignMinWidthDp] — a small phone, or a normal one with display size turned up — every
 * two-up tile, every row with a label on the right and every stat card loses the room its German
 * compounds need, and Android's line breaker then cuts them mid-word ("Abwesenheit / en",
 * "Erscheinungsbil / d"). Shrinking dp for that phone makes the app lay out exactly as it does on
 * the design width, just physically a little smaller, which is what the system's own display
 * size slider does anyway.
 *
 * Both factors count, because both eat the same room: the width that matters for text is the
 * screen width *divided by* the font scale. The font scale is also capped at [MaxFontScale] —
 * past that, labels in fixed-width places cannot fit whatever the layout does.
 */
@Composable
fun ProvideResponsiveDensity(content: @Composable () -> Unit) {
    val base = LocalDensity.current
    val widthDp = LocalConfiguration.current.screenWidthDp.toFloat()
    val fontScale = base.fontScale.coerceAtMost(MaxFontScale)
    // Only ever shrinks: a wide phone at default font size keeps its dp exactly as is.
    val textAwareWidth = widthDp / fontScale.coerceAtLeast(1f)
    val scale = if (widthDp <= 0f) 1f else (textAwareWidth / DesignMinWidthDp).coerceIn(if (widthDp < TinyWidthDp) TinyMinScale else MinScale, 1f)
    val density = Density(base.density * scale, fontScale)
    CompositionLocalProvider(
        LocalDensity provides density,
        content = content,
    )
}
