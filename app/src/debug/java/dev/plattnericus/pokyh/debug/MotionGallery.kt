package dev.plattnericus.pokyh.debug

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.ui.components.PixelIcon
import dev.plattnericus.pokyh.ui.pixel.PixelIconName
import dev.plattnericus.pokyh.core.art.LocalSeason
import dev.plattnericus.pokyh.core.art.Season
import dev.plattnericus.pokyh.ui.season.Snowfall
import dev.plattnericus.pokyh.ui.stage.Opening
import dev.plattnericus.pokyh.ui.stage.StageOpening
import dev.plattnericus.pokyh.ui.stage.rememberStage
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.fadeIn
import kotlinx.coroutines.delay

/**
 * The app opening after it was unlocked, over a full page and in the snow, again and again: to see how smoothly a
 * phone does it. `--es motion opening`, and after a few rounds
 * `adb shell dumpsys gfxinfo dev.plattnericus.project.debug`. `--es motion page`: the page and the snow alone.
 */
@Composable
internal fun MotionGallery(what: String) {
    CompositionLocalProvider(LocalSeason provides Season.Christmas) {
        val stage = rememberStage()
        var round by remember { mutableIntStateOf(0) }
        var opening by remember { mutableStateOf(what == "opening") }
        LaunchedEffect(round) {
            if (what != "opening") return@LaunchedEffect
            stage.begin()
            delay(300)
            opening = true
        }
        Box(Modifier.fillMaxSize().background(PokyhTheme.colors.bg)) {
            Snowfall()
            Column(Modifier.fillMaxSize().statusBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PixelIconName.entries.take(12).forEachIndexed { i, icon ->
                    Row(
                        Modifier.fadeIn(i * 30).fillMaxWidth().background(PokyhTheme.colors.card, PokyhShapes.lg).padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PixelIcon(icon, Modifier.size(32.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Mathematik $i", style = PokyhType.headline, color = PokyhTheme.colors.textPrimary)
                            Text("Heute, 08:50 bis 09:40 im Raum 2.14", style = PokyhType.footnote, color = PokyhTheme.colors.textSecondary)
                        }
                        Text("in $i Tagen", style = PokyhType.caption, color = PokyhTheme.colors.textSecondary, modifier = Modifier.background(PokyhTheme.colors.nested, PokyhShapes.pill).padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                }
            }
            if (opening) StageOpening(stage, Opening.Unlocked, name = null, onStanding = {}, onDone = { opening = false; round++ })
        }
    }
}
