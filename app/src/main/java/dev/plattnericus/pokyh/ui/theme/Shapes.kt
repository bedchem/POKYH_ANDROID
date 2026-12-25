package dev.plattnericus.pokyh.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * The radius scale: six steps, each for a *kind of thing*, as round to the eye as on iOS. (Its corners
 * start their curve earlier than a circle does, so the same number looks tighter here; these are the
 * circles that match them.) The bigger the thing, the rounder it is, so what lies in a card is always
 * a step tighter than the card.
 *
 * Reach for a token, never for a `.dp` of your own: a second scale beside this one is what once made
 * every page look rounded by chance. They are plain round corners, the ones the system can clip and
 * shade cheaply on a slow phone, and the rings drawn around fields and tiles run exactly along them.
 */
object PokyhRadius {
    /** Lessons in the week, small marks, thumbnails in a line of text. */
    val xs = 10.dp

    /** Grades and other small tiles, day columns. */
    val sm = 14.dp

    /** Icon tiles and what is set into a card. */
    val md = 18.dp

    /** Fields, rows standing alone, chips as tall as a field, menus. */
    val lg = 22.dp

    /** Cards, dialogs, grouped lists. The app's most common corner. */
    val xl = 28.dp

    /** Coloured tiles, pictures, popups, the bar. */
    val xxl = 34.dp

    /** What comes up from the bottom edge. */
    val sheet = 38.dp
}

object PokyhShapes {
    val xs: Shape = RoundedCornerShape(PokyhRadius.xs)
    val sm: Shape = RoundedCornerShape(PokyhRadius.sm)
    val md: Shape = RoundedCornerShape(PokyhRadius.md)
    val lg: Shape = RoundedCornerShape(PokyhRadius.lg)
    val xl: Shape = RoundedCornerShape(PokyhRadius.xl)
    val xxl: Shape = RoundedCornerShape(PokyhRadius.xxl)

    /** Buttons, chips, segmented tracks, badges. */
    val pill: Shape = RoundedCornerShape(50)

    /** The bar at the bottom, round at the top only. */
    val bar: Shape = RoundedCornerShape(topStart = PokyhRadius.xxl, topEnd = PokyhRadius.xxl)

    /** Sheets: round at the top only. */
    val sheet: Shape = RoundedCornerShape(topStart = PokyhRadius.sheet, topEnd = PokyhRadius.sheet)

    /** A sheet beside the stage, on a wide screen. */
    val side: Shape = RoundedCornerShape(topStart = PokyhRadius.sheet, bottomStart = PokyhRadius.sheet)
}

/**
 * What Material draws by itself — menus (extraSmall, 4dp by default), date pickers, dialogs — in
 * the app's soft corners, so none of it looks like it came from another app.
 */
internal val PokyhMaterialShapes = androidx.compose.material3.Shapes(
    extraSmall = RoundedCornerShape(PokyhRadius.lg),
    small = RoundedCornerShape(PokyhRadius.md),
    medium = RoundedCornerShape(PokyhRadius.lg),
    large = RoundedCornerShape(PokyhRadius.xl),
    extraLarge = RoundedCornerShape(PokyhRadius.xxl),
)
