package dev.plattnericus.pokyh.ui.recap

import dev.plattnericus.pokyh.core.i18n.recapText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.ui.components.PokyhPrimaryButton
import dev.plattnericus.pokyh.ui.components.PokyhTextButton
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhElevation
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.floatingSurface

/**
 * A recap nobody has seen yet, said once: watch it now, or later from the profile, where it stays
 * ([RecapRow]). Closed any other way counts as later.
 */
@Composable
fun RecapInvite(viewModel: RecapViewModel = hiltViewModel()) {
    val store = viewModel.store
    val state by store.state.collectAsStateWithLifecycle()
    val recap = state.recaps?.firstOrNull { it.id == state.invite } ?: return
    val lang by I18n.lang.collectAsStateWithLifecycle()
    val colors = PokyhTheme.colors
    // Seen now: it does not come again, however the app is left.
    LaunchedEffect(recap.id) { store.announced() }
    Dialog(onDismissRequest = store::later, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .padding(horizontal = PokyhSpacing.xl)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .floatingSurface(shape = PokyhShapes.xxl, color = colors.surface, elevation = PokyhElevation.level4)
                .padding(PokyhSpacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(172.dp)
                    .clip(PokyhShapes.xl)
                    .background(PokyhDecorative.periwinkle(colors.isDark).fill),
                contentAlignment = Alignment.BottomCenter,
            ) { RecapWave(Modifier.padding(bottom = PokyhSpacing.md), 148.dp) }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = PokyhSpacing.sm).padding(top = PokyhSpacing.xl, bottom = PokyhSpacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(PokyhSpacing.xs),
            ) {
                Text(recapText(lang, "bannerNew"), style = PokyhType.title1, color = colors.textPrimary, textAlign = TextAlign.Center)
                Text(recap.titleIn(lang.code), style = PokyhType.callout, color = colors.textSecondary, textAlign = TextAlign.Center)
            }
            PokyhPrimaryButton(text = recapText(lang, "inviteNow"), onClick = { store.open(recap.id) }, modifier = Modifier.fillMaxWidth())
            PokyhTextButton(text = recapText(lang, "inviteLater"), onClick = store::later, color = colors.textSecondary)
            Text(
                recapText(lang, "inviteWhere"),
                style = PokyhType.footnote,
                color = colors.textTertiary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = PokyhSpacing.sm),
            )
        }
    }
}
