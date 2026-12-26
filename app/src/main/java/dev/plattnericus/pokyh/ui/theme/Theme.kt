package dev.plattnericus.pokyh.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color

/** `ThemeMode` (Theme.swift / ProfileView) — persisted in DataStore, not derived from anything else. */
enum class PokyhThemeMode { System, Light, Dark }

/** Resolves [PokyhThemeMode] against the system setting, mirroring `AppState.colorScheme`. */
@Composable
fun PokyhThemeMode.resolveIsDark(): Boolean = when (this) {
    PokyhThemeMode.System -> isSystemInDarkTheme()
    PokyhThemeMode.Light -> false
    PokyhThemeMode.Dark -> true
}

/**
 * Root theme wrapper.
 *
 * Dynamic Color (Material You) is deliberately OFF — the POKYH palette is brand identity shared
 * with iOS/Web, not something a wallpaper should override.
 *
 * App code reads [PokyhTheme.colors] / [Brand] / [PokyhType] directly and never
 * `MaterialTheme.colorScheme`. The full M3 [androidx.compose.material3.ColorScheme] is populated
 * here anyway, because the stock M3 components the app *does* use (TextField, Switch,
 * DropdownMenu, ModalBottomSheet, DatePicker, AlertDialog) read those roles internally — leaving
 * any of them at the baseline would show up as generic Material purple inside an otherwise
 * POKYH-colored screen. Neutral-axis roles come straight from [PokyhColors]; the container and
 * inverse roles are a hand-picked complementary set built from [Brand.accent]/[Brand.accentSoft].
 *
 * Light and dark change all at once; tapped, the new one comes as a circle ([ThemeReveal]).
 */
@Composable
fun PokyhAppTheme(themeMode: PokyhThemeMode, content: @Composable () -> Unit) {
    val isDark = themeMode.resolveIsDark()
    val target = if (isDark) DarkPokyhColors else LightPokyhColors
    val inverse = if (isDark) LightPokyhColors else DarkPokyhColors
    // Not faded: every page would be composed anew for a dozen frames.
    val pokyhColors = target

    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = Brand.accent,
            onPrimary = Brand.onAccent,
            primaryContainer = target.accentTint,
            onPrimaryContainer = Color(0xFFD8D5FA),
            secondary = Brand.accentSoft,
            onSecondary = Brand.onAccent,
            secondaryContainer = Color(0xFF332A52),
            onSecondaryContainer = Color(0xFFE6DCFF),
            tertiary = Brand.accentSoft,
            onTertiary = Brand.onAccent,
            tertiaryContainer = target.accentTint,
            onTertiaryContainer = Color(0xFFD8D5FA),
            background = target.bg,
            onBackground = target.textPrimary,
            surface = target.surface,
            onSurface = target.textPrimary,
            surfaceVariant = target.cardAlt,
            onSurfaceVariant = target.textSecondary,
            // Its own colour: Material lays this over whatever is raised, and sheets turned blue.
            surfaceTint = target.surface,
            surfaceBright = target.cardAlt,
            surfaceDim = target.bg,
            surfaceContainerLowest = target.bg,
            surfaceContainerLow = target.surface,
            surfaceContainer = target.menu,
            // Dialogs and date pickers: [PokyhColors.cardAlt] is for small controls, over a whole window it looks blue.
            surfaceContainerHigh = target.surface,
            surfaceContainerHighest = target.cardAlt,
            error = Brand.danger,
            onError = Color.White,
            errorContainer = Color(0xFF551A17),
            onErrorContainer = Color(0xFFFBD6D3),
            outline = target.border,
            outlineVariant = target.separator,
            inversePrimary = Brand.accent,
            inverseSurface = inverse.surface,
            inverseOnSurface = inverse.textPrimary,
            scrim = Color.Black,
        )
    } else {
        lightColorScheme(
            primary = Brand.accent,
            onPrimary = Brand.onAccent,
            primaryContainer = target.accentTint,
            onPrimaryContainer = Color(0xFF2A2570),
            secondary = Brand.accentSoft,
            onSecondary = Brand.onAccent,
            secondaryContainer = Color(0xFFEDE6FF),
            onSecondaryContainer = Color(0xFF3A2D5C),
            tertiary = Brand.accentSoft,
            onTertiary = Brand.onAccent,
            tertiaryContainer = target.accentTint,
            onTertiaryContainer = Color(0xFF2A2570),
            background = target.bg,
            onBackground = target.textPrimary,
            surface = target.surface,
            onSurface = target.textPrimary,
            surfaceVariant = target.card,
            onSurfaceVariant = target.textSecondary,
            surfaceTint = target.surface,
            surfaceBright = target.surface,
            surfaceDim = target.card,
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = target.surface,
            surfaceContainer = target.menu,
            surfaceContainerHigh = target.surface,
            surfaceContainerHighest = target.card,
            error = Brand.danger,
            onError = Color.White,
            errorContainer = Color(0xFFFBE2E1),
            onErrorContainer = Color(0xFF7A1712),
            outline = target.border,
            outlineVariant = target.separator,
            inversePrimary = Color(0xFFC4C2FF),
            inverseSurface = inverse.surface,
            inverseOnSurface = inverse.textPrimary,
            scrim = Color.Black,
        )
    }

    ProvidePokyhColors(pokyhColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PokyhMaterialTypography,
            shapes = PokyhMaterialShapes,
        ) {
            // Every tap answers the same way (TouchNodes.kt); Material's own parts keep a ripple that is hardly there.
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.foundation.LocalIndication provides PressIndication,
                androidx.compose.material3.LocalRippleConfiguration provides androidx.compose.material3.RippleConfiguration(
                    color = pokyhColors.textPrimary,
                    rippleAlpha = androidx.compose.material.ripple.RippleAlpha(draggedAlpha = 0.06f, focusedAlpha = 0.06f, hoveredAlpha = 0.04f, pressedAlpha = 0.07f),
                ),
            ) { ProvideResponsiveDensity(content) }
        }
    }
}

