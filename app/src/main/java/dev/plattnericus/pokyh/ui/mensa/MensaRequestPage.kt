package dev.plattnericus.pokyh.ui.mensa

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.i18n.MensaRequestStrings
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.core.mensa.MensaRequestRules
import dev.plattnericus.pokyh.core.mensa.MensaRequests
import dev.plattnericus.pokyh.data.model.MensaChatSummary
import dev.plattnericus.pokyh.data.model.MensaRequest
import dev.plattnericus.pokyh.data.model.MensaRequestState
import dev.plattnericus.pokyh.data.network.Config
import dev.plattnericus.pokyh.ui.components.EmptyStateView
import dev.plattnericus.pokyh.ui.components.PixelSpriteArt
import dev.plattnericus.pokyh.ui.components.PokyhCard
import dev.plattnericus.pokyh.ui.components.PokyhDestructiveButton
import dev.plattnericus.pokyh.ui.components.PokyhLabel
import dev.plattnericus.pokyh.ui.components.PokyhPrimaryButton
import dev.plattnericus.pokyh.ui.components.PokyhSecondaryButton
import dev.plattnericus.pokyh.ui.components.PokyhTextField
import dev.plattnericus.pokyh.ui.pixel.PixelSprite
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * The Mensa tab of a school without a menu: where its canteen's menu can be found, sent to the
 * team, and what came of it. Without a POKYH account, or before anything is known, the plain
 * notice stands instead. As iOS' `MensaRequestPage`.
 */
@Composable
fun MensaRequestPage(onOpenChat: () -> Unit, viewModel: MensaRequestViewModel = hiltViewModel()) {
    val ui by viewModel.requestUi.collectAsStateWithLifecycle()
    val form by viewModel.form.collectAsStateWithLifecycle()
    val state = ui.state?.takeUnless { it.hasMenu }
    if (state == null) {
        EmptyStateView(sprite = PixelSprite.Empty, title = strings().mensa.noMensaTitle, subtitle = strings().mensa.noMensaText)
        return
    }
    val request = state.request
    val showsForm = request == null || form.editing
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = PokyhSpacing.screenH).padding(top = 16.dp, bottom = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Intro(state, showsForm)
            PokyhCard {
                if (request == null || form.editing) RequestForm(form, changing = request != null, viewModel) else Sent(request, form, viewModel)
            }
            // Only once something was sent, and only while it exists.
            if (!showsForm) ChatRow(state.chat ?: MensaChatSummary(), onOpenChat)
        }
    }
}

@Composable
private fun Intro(state: MensaRequestState, showsForm: Boolean) {
    val t = strings().mensaRequest
    val colors = PokyhTheme.colors
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PixelSpriteArt(PixelSprite.Empty, width = 132.dp)
        Text(
            if (showsForm) t.reqTitle else t.reqSentTitle,
            style = PokyhType.title2.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary, textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(if (showsForm) t.reqLead else t.reqSentText, style = PokyhType.callout, color = colors.textSecondary, textAlign = TextAlign.Center)
        state.school?.name?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = PokyhType.footnote.copy(fontWeight = FontWeight.SemiBold), color = colors.textTertiary, textAlign = TextAlign.Center)
        }
        if (showsForm && state.others > 0) {
            Text(
                t.reqOthers(state.others), style = PokyhType.footnote.copy(fontWeight = FontWeight.SemiBold), color = colors.accentText, textAlign = TextAlign.Center,
                modifier = Modifier.background(colors.accentTint, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

// ── The form ────────────────────────────────────────────────────────────────

@Composable
private fun RequestForm(form: MensaRequestViewModel.Form, changing: Boolean, viewModel: MensaRequestViewModel) {
    val t = strings().mensaRequest
    val colors = PokyhTheme.colors
    val f = form.fields
    val badLink = form.problem == MensaRequests.SendProblem.BadLink
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PokyhTextField(
                value = f.link, onValueChange = { viewModel.type(f.copy(link = it)) }, label = t.reqLink, placeholder = "https://",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                error = t.reqBadLink.takeIf { badLink },
            )
            if (!badLink) Text(t.reqLinkHint, style = PokyhType.footnote, color = colors.textTertiary)
        }
        PokyhTextField(value = f.canteen, onValueChange = { viewModel.type(f.copy(canteen = it)) }, label = t.reqCanteen, placeholder = t.reqCanteenPlaceholder)
        PokyhTextField(value = f.place, onValueChange = { viewModel.type(f.copy(place = it)) }, label = t.reqPlace, placeholder = t.reqPlacePlaceholder)
        PokyhTextField(value = f.note, onValueChange = { viewModel.type(f.copy(note = it)) }, label = t.reqNote, placeholder = t.reqNotePlaceholder, singleLine = false, minLines = 3)
        if (!badLink) Problem(form.problem)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PokyhPrimaryButton(
                text = if (changing) t.reqUpdate else t.reqSend, onClick = viewModel::submit,
                icon = PokyhIcons.sendMessage, loading = form.busy, modifier = Modifier.fillMaxWidth(),
            )
            if (form.editing) PokyhSecondaryButton(text = t.reqCancel, onClick = viewModel::stopEditing, enabled = !form.busy, modifier = Modifier.fillMaxWidth())
        }
        // What happens with the details, said where they are given (Art. 13 GDPR).
        Text(
            buildAnnotatedString {
                append(t.reqPrivacy + " ")
                withLink(LinkAnnotation.Url(Config.Site.privacy, TextLinkStyles(SpanStyle(color = colors.accentText)))) { append(t.reqPrivacyLink) }
            },
            style = PokyhType.footnote, color = colors.textTertiary,
        )
    }
}

@Composable
private fun Problem(problem: MensaRequests.SendProblem?) {
    val t = strings().mensaRequest
    val text = when (problem) {
        null -> return
        MensaRequests.SendProblem.BadLink -> t.reqBadLink
        MensaRequests.SendProblem.Empty -> t.reqEmpty
        MensaRequests.SendProblem.HasMenu -> t.reqHasMenu
        MensaRequests.SendProblem.Failed -> t.reqFailed
    }
    Row(
        Modifier.fillMaxWidth().background(Brand.danger.copy(alpha = 0.11f), RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(PokyhIcons.warningBadge, contentDescription = null, tint = PokyhTheme.colors.dangerText, modifier = Modifier.size(18.dp))
        Text(text, style = PokyhType.callout.copy(fontWeight = FontWeight.Medium), color = PokyhTheme.colors.dangerText)
    }
}

// ── What was sent ───────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Sent(request: MensaRequest, form: MensaRequestViewModel.Form, viewModel: MensaRequestViewModel) {
    val s = strings()
    val t = s.mensaRequest
    val colors = PokyhTheme.colors
    var asking by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            RequestStatusChip(request.status)
            day(request.updatedAt.ifEmpty { request.createdAt }, s.lang.locale)?.let { Text(t.reqSentOn(it), style = PokyhType.footnote, color = colors.textTertiary) }
        }
        if (request.answer.isNotBlank()) {
            Column(Modifier.fillMaxWidth().background(colors.accentTint, RoundedCornerShape(16.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(t.reqAnswer, style = PokyhType.footnote.copy(fontWeight = FontWeight.Bold), color = colors.accentText)
                Text(request.answer, style = PokyhType.callout, color = colors.accentText)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PokyhLabel(t.reqYou)
            if (request.link.isNotEmpty()) LinkDetail(request.link)
            if (request.canteen.isNotEmpty()) Detail(PokyhIcons.mensa, t.reqCanteen, request.canteen)
            if (request.place.isNotEmpty()) Detail(PokyhIcons.room, t.reqPlace, request.place)
            if (request.note.isNotEmpty()) Detail(PokyhIcons.document, t.reqNote, request.note)
        }
        Problem(form.problem)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PokyhSecondaryButton(text = t.reqEdit, onClick = { viewModel.edit(request) }, icon = PokyhIcons.edit, compact = true, enabled = !form.busy)
            PokyhDestructiveButton(text = t.reqWithdraw, onClick = { asking = true }, compact = true, loading = form.busy)
        }
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(t.reqWithdrawConfirm) },
            confirmButton = {
                TextButton(onClick = {
                    asking = false
                    viewModel.withdraw()
                }) { Text(t.reqWithdraw, color = colors.dangerText) }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text(t.reqCancel) } },
            containerColor = colors.card,
        )
    }
}

@Composable
private fun Detail(icon: ImageVector, label: String, text: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = label, tint = PokyhTheme.colors.textTertiary, modifier = Modifier.size(20.dp))
        Text(text, style = PokyhType.callout, color = PokyhTheme.colors.textPrimary, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun LinkDetail(link: String) {
    val opener = LocalUriHandler.current
    val colors = PokyhTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) {
            // As it came back from the server, but still only a web page is opened.
            MensaRequestRules.cleanLink(link)?.takeIf { it.isNotEmpty() }?.let { runCatching { opener.openUri(it) } }
        },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(PokyhIcons.openOut, contentDescription = strings().mensaRequest.reqLink, tint = colors.textTertiary, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(hostOf(link), style = PokyhType.callout.copy(fontWeight = FontWeight.SemiBold), color = colors.accentText)
            Text(link, style = PokyhType.footnote, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        }
    }
}

private fun hostOf(link: String): String =
    runCatching { java.net.URI(link).host }.getOrNull()?.removePrefix("www.")?.takeIf { it.isNotEmpty() } ?: link

/** "13. Dezember 2026" from the server's time. */
private fun day(iso: String, locale: Locale): String? = runCatching {
    Instant.parse(iso).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))
}.getOrNull()

@Composable
fun RequestStatusChip(status: String) {
    val t = strings().mensaRequest
    val (text, icon, ink) = when (status) {
        MensaRequest.DONE -> Triple(t.reqStatusDone, PokyhIcons.ok, Brand.success)
        MensaRequest.DISMISSED -> Triple(t.reqStatusDismissed, PokyhIcons.moderationBan, PokyhTheme.colors.textSecondary)
        else -> Triple(t.reqStatusOpen, PokyhIcons.clock, PokyhDecorative.butter(PokyhTheme.colors.isDark).ink)
    }
    Row(
        Modifier.background(ink.copy(alpha = 0.12f), CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(16.dp))
        Text(text, style = PokyhType.footnote.copy(fontWeight = FontWeight.SemiBold), color = ink)
    }
}

/** Under what was sent: opens the chat, with what is new. */
@Composable
private fun ChatRow(summary: MensaChatSummary, onOpen: () -> Unit) {
    val t: MensaRequestStrings = strings().mensaRequest
    val colors = PokyhTheme.colors
    PokyhCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(46.dp).background(colors.accentTint, RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
                Icon(PokyhIcons.comment, contentDescription = null, tint = colors.accentText, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(t.chatOpen, style = PokyhType.callout.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary)
                Text(
                    when {
                        summary.unread > 0 -> t.chatNew(summary.unread)
                        summary.messages > 0 -> t.chatLead
                        else -> t.chatPreviewNone
                    },
                    style = PokyhType.footnote, color = if (summary.unread > 0) colors.accentText else colors.textTertiary,
                )
            }
            if (summary.unread > 0) UnreadBadge(summary.unread.toString())
            Icon(PokyhIcons.chevronRight, contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun UnreadBadge(text: String) {
    Text(
        text, style = PokyhType.footnote.copy(fontWeight = FontWeight.Bold), color = Brand.onAccent, textAlign = TextAlign.Center,
        modifier = Modifier.background(Brand.accent, CircleShape).defaultMinSize(minWidth = 24.dp).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

// ── Home ────────────────────────────────────────────────────────────────────

/** Home's card while the school has no canteen in the app: it leads to the Mensa tab's form. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MissingMensaCard(onOpen: () -> Unit, modifier: Modifier = Modifier, viewModel: MensaRequestViewModel = hiltViewModel()) {
    val ui by viewModel.requestUi.collectAsStateWithLifecycle()
    val t = strings().mensaRequest
    val tone = PokyhDecorative.butter(PokyhTheme.colors.isDark)
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(tone.fill).clickable(role = Role.Button, onClick = onOpen).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(48.dp).background(tone.ink.copy(alpha = 0.12f), RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                Icon(PokyhIcons.mensa, contentDescription = null, tint = tone.ink, modifier = Modifier.size(24.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(t.missingTitle, style = PokyhType.title3.copy(fontWeight = FontWeight.ExtraBold), color = tone.ink)
                Text(t.missingText, style = PokyhType.callout.copy(fontWeight = FontWeight.Medium), color = tone.ink.copy(alpha = 0.85f))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(
                t.missingAction, style = PokyhType.callout.copy(fontWeight = FontWeight.SemiBold), color = PokyhTheme.colors.bg,
                modifier = Modifier.background(PokyhTheme.colors.textPrimary, RoundedCornerShape(14.dp)).padding(horizontal = 20.dp, vertical = 12.dp),
            )
            ui.state?.request?.let { RequestStatusChip(it.status) }
            ui.state?.chat?.unread?.takeIf { it > 0 }?.let { UnreadBadge(t.chatNew(it)) }
        }
    }
}
