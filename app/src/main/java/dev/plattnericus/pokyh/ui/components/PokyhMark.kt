package dev.plattnericus.pokyh.ui.components

import dev.plattnericus.pokyh.ui.season.hatOnLogo
import dev.plattnericus.pokyh.ui.season.SantaHat
import dev.plattnericus.pokyh.core.art.Season
import dev.plattnericus.pokyh.core.art.LocalSeason
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import dev.plattnericus.pokyh.R

/**
 * The real POKYH brand mark (the mascot on its indigo tile) — the maintainer's own
 * source PNG (`pokyh_logo.png`), not a hand-drawn vector recreation, so it's pixel-identical to
 * the canonical icon everywhere it's used. Self-contained — bakes in its own rounded-square
 * background — so it drops in anywhere at any size.
 */
@Composable
fun PokyhMark(size: Dp, modifier: Modifier = Modifier, shape: Shape = RectangleShape) {
    Box(modifier.size(size)) {
        Image(painterResource(id = R.drawable.pokyh_logo), contentDescription = null, modifier = Modifier.size(size).clip(shape))
        if (LocalSeason.current == Season.Christmas) SantaHat(Modifier.hatOnLogo())
    }
}
