package dev.plattnericus.pokyh.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.plattnericus.pokyh.core.art.ArtStyle
import dev.plattnericus.pokyh.core.art.LocalArtStyle

/** A drawing in the style chosen ([LocalArtStyle]); when the style changes, the old one fades into the new one. */
@Composable
fun ArtSwitch(modifier: Modifier = Modifier, pixel: @Composable () -> Unit, clean: @Composable () -> Unit) {
    Crossfade(LocalArtStyle.current, modifier, animationSpec = tween(250), label = "art style") {
        when (it) {
            ArtStyle.Pixel -> pixel()
            ArtStyle.Clean -> clean()
        }
    }
}
