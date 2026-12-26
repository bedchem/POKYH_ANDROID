package dev.plattnericus.pokyh.debug

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.plattnericus.pokyh.core.recap.RecapStoryModel
import dev.plattnericus.pokyh.core.recap.RecapStoryModel.Mood
import dev.plattnericus.pokyh.ui.recap.CardFace
import dev.plattnericus.pokyh.ui.recap.CardInfo
import dev.plattnericus.pokyh.ui.recap.CardRun
import dev.plattnericus.pokyh.ui.recap.CleanIris
import dev.plattnericus.pokyh.ui.recap.PixelIris
import dev.plattnericus.pokyh.ui.recap.PixelText
import dev.plattnericus.pokyh.ui.recap.PosterPicture
import dev.plattnericus.pokyh.ui.recap.RecapSlidePreview
import dev.plattnericus.pokyh.ui.recap.StoryBuddy
import dev.plattnericus.pokyh.ui.recap.TypeCardView
import dev.plattnericus.pokyh.ui.recap.colors
import dev.plattnericus.pokyh.ui.recap.firstPoster
import dev.plattnericus.pokyh.ui.recap.isClean
import dev.plattnericus.pokyh.ui.recap.storyCorners

/** The recap's drawings: `--es art buddies|poster|card|pages` (see [ArtGallery]). */
@Composable
internal fun RecapGallery(part: String) = when (part) {
    "buddies" -> Buddies()
    "poster" -> Posters()
    "card" -> Cards()
    else -> Pages()
}

/** The mascot in every mood, with what flies about it; a tap plays it again. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Buddies() {
    val colors = RecapStoryModel.Theme.Night.colors
    val screen = androidx.compose.ui.platform.LocalConfiguration.current
    val width = (screen.screenHeightDp * 0.17f).coerceIn(92f, 200f).dp
    // The guess's answer at its real size: the bubble stays inside the screen.
    listOf(Mood.Party to "Volltreffer! Du kennst dich.", Mood.Party to "Spot on! You know yourself.", Mood.Peek to "Knapp daneben!", Mood.Peek to "Quasi!").forEach { (mood, words) ->
        Box(Modifier.fillMaxWidth().background(colors.bg).padding(top = 60.dp), contentAlignment = Alignment.BottomCenter) {
            StoryBuddy(mood, "say$words", colors, width, screen.screenWidthDp.dp, screen.screenHeightDp.dp, run = true, say = words)
        }
    }
    FlowRow(Modifier.fillMaxWidth().background(colors.bg).padding(vertical = 40.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(34.dp)) {
        Mood.entries.forEach { mood ->
            var n by remember { mutableIntStateOf(0) }
            Column(Modifier.width(110.dp).clickable { n++ }, horizontalAlignment = Alignment.CenterHorizontally) {
                key(n) { StoryBuddy(mood, "gallery$n", colors, 100.dp, 360.dp, 800.dp, run = true, say = if (mood == Mood.Peek) "Fast!" else null) }
                Text(mood.name, fontSize = 10.sp, color = Color.White)
            }
        }
    }
}

private val FIGURES = listOf("Unterrichtsstunden" to "1.024", "Fehlquote" to "4,2 %", "Lieblingsfach" to "Mathematik", "Notenschnitt" to "7,85", "Schultage" to "143")

@Composable
private fun Posters() {
    PosterPicture(firstPoster("Dein Schuljahr 2025/26", "Emma", FIGURES), "poster", Modifier.fillMaxWidth().clip(storyCorners(4.dp, round = 22.dp)))
}

@Composable
private fun Cards() {
    val info = CardInfo(
        "Naturtalent", "Gute Noten, und das ganz ohne Stress.",
        listOf(RecapStoryModel.StatusStat("Schnitt", "8,4"), RecapStoryModel.StatusStat("Fehlquote", "2,1 %"), RecapStoryModel.StatusStat("Bestes Fach", "Mathematik")),
        "7 % aller", "93",
    )
    val face = CardFace("Emma", null, true)
    Column(Modifier.fillMaxWidth().background(RecapStoryModel.Theme.Night.colors.bg).padding(24.dp), verticalArrangement = Arrangement.spacedBy(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TypeCardView(info, face, CardRun.Still, "card", Modifier.width(320.dp))
        TypeCardView(info, face, CardRun.Deal, "card", Modifier.width(220.dp))
        PixelText("93 % Größe Ä ß g", 4f, Color.White)
        // The way in, again with every tap.
        var n by remember { mutableIntStateOf(0) }
        Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Color.DarkGray).clickable { n++ }) {
            key(n) { if (isClean()) CleanIris(onDone = {}) else PixelIris(onDone = {}) }
        }
    }
}

@Composable
private fun Pages() {
    fun page(id: String, theme: RecapStoryModel.Theme, mood: Mood) = RecapStoryModel.Slide(
        id, theme, mood, RecapStoryModel.Layout.Number, RecapStoryModel.Place.Bottom,
        value = RecapStoryModel.Value.Count(3.4, decimals = 1, suffix = " %"),
        unit = RecapStoryModel.Text("rateUnit"),
        meter = RecapStoryModel.Meter(3.4, 25.0),
    )
    listOf(
        page("rate", RecapStoryModel.Theme.Mint, Mood.Legend),
        page("late", RecapStoryModel.Theme.Alarm, Mood.Alarm),
        page("rain", RecapStoryModel.Theme.Ocean, Mood.Worried),
        page("night", RecapStoryModel.Theme.Night, Mood.Night),
    ).forEach { RecapSlidePreview(it, modifier = Modifier.fillMaxWidth().height(720.dp)) }
}
