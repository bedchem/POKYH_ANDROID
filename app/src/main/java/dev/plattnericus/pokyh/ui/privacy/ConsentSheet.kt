@file:OptIn(ExperimentalMaterial3Api::class)

package dev.plattnericus.pokyh.ui.privacy

import dev.plattnericus.pokyh.ui.components.SheetHandle
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.consent.ConsentPurpose
import dev.plattnericus.pokyh.core.consent.ConsentQuestion
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.data.network.Config
import dev.plattnericus.pokyh.state.AppState
import dev.plattnericus.pokyh.state.PrivacyNoticePrompt
import dev.plattnericus.pokyh.ui.components.WebButton
import dev.plattnericus.pokyh.ui.components.WebButtonVariant
import dev.plattnericus.pokyh.ui.components.WebSwitch
import dev.plattnericus.pokyh.ui.recap.RecapViewModel
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import kotlinx.coroutines.launch

/**
 * The one question, on the home screen once the sign-in is over: notifications while the app is
 * closed and the personal statistics, each with a switch of its own and none on beforehand. No and
 * yes are the same size, the same colour and equally close. It stands for the privacy notice as well
 * (AppState.answerConsents), so nobody taps through two of them. The sheet can't be swiped away by
 * accident: it stays until one of them is tapped. Only when the answer could not be saved it closes
 * without one, and asks again after the next sign-in.
 */
@Composable
fun ConsentHost(appState: AppState, question: ConsentQuestion, recaps: RecapViewModel = hiltViewModel()) {
    val session by appState.session.collectAsStateWithLifecycle()
    val recap by recaps.store.state.collectAsStateWithLifecycle()
    // Another account's question, or a recap being watched: not now.
    if (session?.username != question.username || recap.open != null) return
    val scope = rememberCoroutineScope()
    var saving by remember(question) { mutableStateOf(false) }
    var failed by remember(question) { mutableStateOf(false) }
    // It stands for the notice, so it says when that changed.
    val notice by appState.privacyNotice.collectAsStateWithLifecycle()

    fun answer(agreed: Set<ConsentPurpose>) {
        if (saving) return
        saving = true
        failed = false
        scope.launch {
            failed = !appState.answerConsents(question, agreed)
            saving = false
        }
    }

    ConsentSheet(
        purposes = question.purposes,
        policyChanged = notice?.kind == PrivacyNoticePrompt.Kind.Updated,
        failed = failed,
        saving = saving,
        onAnswer = ::answer,
        onDismiss = { appState.closeConsents(question) },
    )
}

/** What [ConsentHost] shows. [policyChanged]: the yes or no confirms the new privacy notice too, so it says that it changed. */
@Composable
internal fun ConsentSheet(
    purposes: List<ConsentPurpose>, policyChanged: Boolean, failed: Boolean, saving: Boolean,
    onAnswer: (Set<ConsentPurpose>) -> Unit, onDismiss: () -> Unit,
) {
    val t = strings().consent
    var chosen by remember(purposes) { mutableStateOf(emptySet<ConsentPurpose>()) }
    val several = purposes.size > 1
    QuestionSheet(
        title = t.title,
        failed = if (failed) t.failed else null,
        saving = saving,
        mustAnswer = !failed,
        no = if (!several) t.decline else if (chosen.isEmpty()) t.declineAll else t.save,
        yes = if (several) t.acceptAll else t.accept,
        onNo = { onAnswer(chosen) },
        onYes = { onAnswer(purposes.toSet()) },
        onDismiss = onDismiss,
        note = strings().system.privacyChanged.takeIf { policyChanged },
    ) {
        purposes.forEach { purpose ->
            Purpose(
                title = if (purpose == ConsentPurpose.Statistics) t.statsTitle else t.bgTitle,
                text = if (purpose == ConsentPurpose.Statistics) t.stats else t.bg,
                points = if (purpose == ConsentPurpose.Background) t.points else emptyList(),
                checked = (purpose in chosen).takeIf { several },
                enabled = !saving,
                onCheckedChange = { on -> chosen = if (on) chosen + purpose else chosen - purpose },
            )
        }
    }
}

/** The same question from the settings, for the checks alone. Of several accounts each is picked. */
@Composable
fun BackgroundQuestionSheet(accounts: List<Pair<String, String>>, onAgree: (Set<String>) -> Unit, onDismiss: () -> Unit) {
    val t = strings().consent
    val single = accounts.singleOrNull()?.first
    var chosen by remember(accounts) { mutableStateOf(setOfNotNull(single)) }
    QuestionSheet(
        title = t.bgTitle,
        failed = null,
        saving = false,
        no = t.decline,
        yes = t.accept,
        yesEnabled = chosen.isNotEmpty(),
        onNo = onDismiss,
        onYes = { onAgree(chosen) },
        onDismiss = onDismiss,
    ) {
        if (single == null) {
            Card {
                Text(t.accounts, style = PokyhType.footnote, color = PokyhTheme.colors.textSecondary)
                accounts.forEach { (username, title) ->
                    Choice(title, username in chosen) { on -> chosen = if (on) chosen + username else chosen - username }
                }
            }
        }
        Purpose(title = null, text = t.bg, points = t.points, checked = null, enabled = true, onCheckedChange = {})
        if (single == null) Text(t.others, style = PokyhType.footnote, color = PokyhTheme.colors.textSecondary)
    }
}

@Composable
private fun QuestionSheet(
    title: String,
    failed: String?,
    saving: Boolean,
    no: String,
    yes: String,
    onNo: () -> Unit,
    onYes: () -> Unit,
    onDismiss: () -> Unit,
    yesEnabled: Boolean = true,
    /** Only an answer closes it: no swipe, no tap beside it, no back. */
    mustAnswer: Boolean = false,
    /** Above the link to the privacy policy. */
    note: String? = null,
    content: @Composable () -> Unit,
) {
    val t = strings().consent
    val colors = PokyhTheme.colors
    val links = LocalUriHandler.current
    val held by rememberUpdatedState(mustAnswer)
    ModalBottomSheet(
        onDismissRequest = { if (!mustAnswer) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { !held || it != SheetValue.Hidden }),
        sheetGesturesEnabled = !mustAnswer,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !mustAnswer),
        dragHandle = if (mustAnswer) ({ Spacer(Modifier.height(PokyhSpacing.xxl)) }) else ({ SheetHandle() }),
        containerColor = colors.bg,
        shape = PokyhShapes.topXxl,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = PokyhSpacing.screenH).padding(bottom = 16.dp)) {
            // The answers stay in view however long the text is.
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(PokyhSpacing.md),
            ) {
                Text(title, style = PokyhType.title2, color = colors.textPrimary, modifier = Modifier.semantics { heading() })
                content()
                Column {
                    Text(t.lead, style = PokyhType.footnote, color = colors.textSecondary)
                    if (note != null) Text(note, style = PokyhType.callout, color = colors.textPrimary, modifier = Modifier.padding(top = PokyhSpacing.md))
                    Text(
                        t.policy,
                        style = PokyhType.footnote,
                        color = colors.accentText,
                        modifier = Modifier.clickable { links.openUri(Config.Site.privacy) }.padding(vertical = 6.dp),
                    )
                }
            }
            if (failed != null) {
                Text(failed, style = PokyhType.footnote, color = colors.dangerText, modifier = Modifier.padding(bottom = PokyhSpacing.sm))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm)) {
                WebButton(no, onClick = onNo, modifier = Modifier.weight(1f), variant = WebButtonVariant.Ink, enabled = !saving)
                WebButton(yes, onClick = onYes, modifier = Modifier.weight(1f), variant = WebButtonVariant.Ink, enabled = !saving && yesEnabled)
            }
        }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(PokyhTheme.colors.card, PokyhShapes.xl).padding(PokyhSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(PokyhSpacing.sm),
    ) { content() }
}

/** One purpose: what for, what happens, and its switch while there is more than one ([checked] null: none). */
@Composable
private fun Purpose(
    title: String?, text: String, points: List<String>, checked: Boolean?, enabled: Boolean, onCheckedChange: (Boolean) -> Unit,
) {
    val colors = PokyhTheme.colors
    var opened by remember { mutableStateOf(false) }
    Card {
        when {
            title != null && checked != null -> Choice(title, checked, enabled, onCheckedChange)
            title != null -> Text(title, style = PokyhType.headline, color = colors.textPrimary)
        }
        Text(text, style = PokyhType.footnote, color = colors.textSecondary)
        if (points.isNotEmpty() && !opened) {
            Text(
                strings().consent.more,
                style = PokyhType.footnote,
                color = colors.accentText,
                modifier = Modifier.clickable(role = Role.Button) { opened = true }.padding(vertical = 6.dp),
            )
        }
        if (opened) points.forEach { point ->
            Row(horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm)) {
                Text("•", style = PokyhType.footnote, color = colors.accentText)
                Text(point, style = PokyhType.footnote, color = colors.textSecondary)
            }
        }
    }
}

@Composable
private fun Choice(title: String, checked: Boolean, enabled: Boolean = true, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.md), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = PokyhType.headline, color = PokyhTheme.colors.textPrimary, modifier = Modifier.weight(1f))
        WebSwitch(checked = checked, onCheckedChange = onCheckedChange, modifier = Modifier.semantics { contentDescription = title }, enabled = enabled)
    }
}
