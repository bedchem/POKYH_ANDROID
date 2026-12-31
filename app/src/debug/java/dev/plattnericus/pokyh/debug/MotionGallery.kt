package dev.plattnericus.pokyh.debug

import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.height
import dev.plattnericus.pokyh.core.calm.FirstPage
import dev.plattnericus.pokyh.core.calm.HoldOpening
import dev.plattnericus.pokyh.core.calm.LocalFirstPage
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.ui.components.PokyhPrimaryButton
import dev.plattnericus.pokyh.ui.navigation.AppTab
import dev.plattnericus.pokyh.ui.navigation.PokyhBottomNav
import dev.plattnericus.pokyh.ui.navigation.PokyhNavItem
import dev.plattnericus.pokyh.ui.stage.Seat
import dev.plattnericus.pokyh.ui.stage.StageScaffold
import dev.plattnericus.pokyh.ui.stage.WorkWords
import dev.plattnericus.pokyh.ui.stage.stageWorks
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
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
 * `--es motion unlock`: from the lock screen on, see [UnlockGallery].
 */
@Composable
internal fun MotionGallery(what: String, busy: Int = 500, page: Int = 0, accounts: Int = 1) {
    if (what == "unlock") return UnlockGallery(busy, page, accounts)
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
            SamplePage()
            if (opening) StageOpening(stage, Opening.Unlocked, name = null, onStanding = {}, onDone = { opening = false; round++ })
        }
    }
}

@Composable
private fun SamplePage() {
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
}

/**
 * The lock screen's stage and sheet, unlocked again and again over a page with the bar at its bottom.
 * `--ei busy 500`: how long signing in takes, in milliseconds (with a stored copy the app opens after 500);
 * `--ei page 0`: how long the first page takes after that; `--ei accounts 1`: how tall the sheet is.
 */
@Composable
private fun UnlockGallery(busy: Int, page: Int, accounts: Int) {
    val stage = rememberStage()
    var locked by remember { mutableStateOf(true) }
    var signsIn by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf(false) }
    var round by remember { mutableIntStateOf(0) }
    val first = remember(round) { FirstPage() }
    var whole by remember(round) { mutableStateOf(false) }
    LaunchedEffect(round) {
        if (round > 0) delay(900)
        locked = true
        stage.wake()
        stage.begin()
        stage.sit(Seat.Edge)
        delay(1_600)
        signsIn = true
        delay(busy.toLong())
        signsIn = false
        locked = false
        opening = true
        first.isThere()
        delay(page.toLong())
        whole = true
    }
    Box(Modifier.fillMaxSize().background(PokyhTheme.colors.bg)) {
        if (locked) {
            val works = stageWorks(stage, signsIn, failed = false)
            StageScaffold(
                stage, full = false, away = works, picture = true,
                behind = {
                    AnimatedVisibility(works, enter = fadeIn(tween(220, delayMillis = 260)), exit = fadeOut(tween(90))) {
                        Box(Modifier.fillMaxSize()) { WorkWords(stage, strings().errors.connecting, register = false) }
                    }
                },
            ) {
                Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(strings().login.lockWelcome, style = PokyhType.title1, color = PokyhTheme.colors.textPrimary, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
                    repeat(accounts) { Box(Modifier.fillMaxWidth().height(72.dp).background(PokyhTheme.colors.nested, PokyhShapes.lg)) }
                    PokyhPrimaryButton(strings().login.lockTitle, onClick = {}, loading = signsIn, modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp))
                }
            }
        } else {
            CompositionLocalProvider(LocalFirstPage provides first) { HoldOpening { whole } }
            SamplePage()
            PokyhBottomNav(
                AppTab.entries.map { PokyhNavItem(it, PokyhIcons.tabHome, it.name) },
                AppTab.entries.first(), onSelect = {}, modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
        if (opening) StageOpening(stage, Opening.Unlocked, name = null, onStanding = {}, onDone = { opening = false; round++ }, page = first)
    }
}
