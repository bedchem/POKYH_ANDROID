package dev.plattnericus.pokyh.debug

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import dev.plattnericus.pokyh.ui.stage.rememberStage
import dev.plattnericus.pokyh.ui.stage.StageScaffold
import dev.plattnericus.pokyh.ui.stage.Seat
import dev.plattnericus.pokyh.ui.clean.Moods as M
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.plattnericus.pokyh.core.art.ArtStyle
import dev.plattnericus.pokyh.ui.clean.CleanArt
import dev.plattnericus.pokyh.ui.clean.Drawing
import dev.plattnericus.pokyh.ui.clean.Worn
import dev.plattnericus.pokyh.ui.clean.rememberCleanMascot
import dev.plattnericus.pokyh.ui.pixel.Mascot
import dev.plattnericus.pokyh.ui.pixel.MascotLook
import dev.plattnericus.pokyh.ui.pixel.MascotMotion
import dev.plattnericus.pokyh.ui.components.PixelIcon
import dev.plattnericus.pokyh.ui.pixel.PixelIconName
import dev.plattnericus.pokyh.ui.components.PixelSpriteArt
import dev.plattnericus.pokyh.ui.pixel.PixelSprite
import dev.plattnericus.pokyh.ui.settings.ArtChooser
import dev.plattnericus.pokyh.ui.theme.PokyhTheme

/**
 * Every drawing of the app in one art style, to compare it with the website's `/de/dev-art`:
 * `--es art scenes|mascot|figure` (or a part of the [RecapGallery]) with `--es style pixel|clean` (and `--ez dark true`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ArtGallery(part: String, style: ArtStyle, onStyle: (ArtStyle) -> Unit) {
    Column(
        Modifier.fillMaxSize().background(PokyhTheme.colors.bg).verticalScroll(rememberScrollState()).statusBarsPadding().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        when (part) {
            "scenes" -> {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PixelIconName.entries.forEach { PixelIcon(it) }
                }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PixelSprite.entries.forEach { sprite ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            PixelSpriteArt(sprite, width = 116.dp)
                            Text(sprite.name, fontSize = 10.sp, color = PokyhTheme.colors.textTertiary)
                        }
                    }
                }
                ArtChooser(shown = style, default = ArtStyle.Clean, onSelect = onStyle)
            }
            "mascot" -> Moods()
            "figure" -> Figures()
            else -> RecapGallery(part)
        }
    }
}

/** The clean mascot in every motion and with everything it can wear; a tap plays it again. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Figures() {
    val happy = Mascot.Pose(Mascot.Eyes.Happy, 0 to 0, Mascot.Mouth.Grin, Mascot.Arms.Cheer)
    val open = Mascot.Pose(Mascot.Eyes.Open, 0 to 0, Mascot.Mouth.Smile, Mascot.Arms.Down)
    val figures = MascotMotion.entries.map { Triple(it.name, MascotLook(happy, motion = it), null) } +
        Worn.entries.map { Triple(it.name, MascotLook(open, blink = true), it) }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        figures.forEach { (name, look, wear) ->
            var n by remember { mutableIntStateOf(0) }
            Column(Modifier.width(116.dp).clickable { n++ }, horizontalAlignment = Alignment.CenterHorizontally) {
                val figure = rememberCleanMascot(look, "$name$n", beside = false, wear = wear)
                CleanArt(remember(figure) { Drawing(Mascot.W + 12f, Mascot.H + 18f, figure, x0 = -6f, y0 = -18f) }, Modifier.width(110.dp), clip = false)
                Text(name, fontSize = 10.sp, color = PokyhTheme.colors.textTertiary)
            }
        }
    }
}

/** Every mood of the mascot on the stage, tapped through one after the other. */
@Composable
private fun Moods() {
    val stage = rememberStage()
    val all = remember {
        listOf(
            "calm" to M.calm, "wave" to M.wave, "flip" to M.flip, "thumbsUp" to M.thumbsUp, 
            "search" to M.search, "scan" to M.scan, "found" to M.found, "nothingFound" to M.nothingFound, "coverEyes" to M.coverEyes, "peek" to M.peek,
            "startled" to M.startled, "ohNo" to M.ohNo, "angry" to M.angry, "lookLeft" to M.lookLeft, "lookRight" to M.lookRight, "reading" to M.reading, "working" to M.working,
        )
    }
    var n by remember { mutableIntStateOf(0) }
    LaunchedEffect(n) {
        stage.sit(Seat.Edge)
        stage.begin()
        stage.feel(all[n % all.size].second, again = true)
    }
    Box(Modifier.fillMaxWidth().height(620.dp)) {
        StageScaffold(stage, full = false, away = false, picture = true) {
            Text(all[n % all.size].first, fontSize = 22.sp, color = PokyhTheme.colors.textPrimary, modifier = Modifier.fillMaxWidth().clickable { n++ }.padding(40.dp))
        }
    }
}
