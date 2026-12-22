@file:OptIn(ExperimentalFoundationApi::class)

package dev.plattnericus.pokyh.ui.mensa

import android.content.ClipData
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.plattnericus.pokyh.core.chat.ChatBlock
import dev.plattnericus.pokyh.core.chat.ChatInline
import dev.plattnericus.pokyh.core.chat.ChatMarkdown
import dev.plattnericus.pokyh.core.i18n.Strings
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.core.mensa.ChatFailure
import dev.plattnericus.pokyh.core.mensa.ChatMessage
import dev.plattnericus.pokyh.core.mensa.MensaRequestRules
import dev.plattnericus.pokyh.ui.components.BrandSpinner
import dev.plattnericus.pokyh.ui.components.PokyhCard
import dev.plattnericus.pokyh.ui.components.PokyhIconButton
import dev.plattnericus.pokyh.ui.components.PokyhSecondaryButton
import dev.plattnericus.pokyh.ui.components.PokyhTextField
import dev.plattnericus.pokyh.ui.components.PokyhTopBar
import dev.plattnericus.pokyh.ui.components.TopBarNav
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.wideContent
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

/**
 * The chat with the team about the account's Mensa request, like a messenger: own messages right,
 * the team's left, a line for each day, ticks (sent, read), the field at the bottom. As iOS'
 * `MensaChatScreen`.
 */
@Composable
fun MensaChatScreen(onNavigateBack: () -> Unit, viewModel: MensaChatViewModel = hiltViewModel()) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val composer by viewModel.composer.collectAsStateWithLifecycle()
    val s = strings()
    val t = s.mensaRequest
    val colors = PokyhTheme.colors

    // The live stream, and what counts as read, only while the page is really looked at.
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.follow() } }

    val rows = remember(ui.messages, s) { chatRows(ui.messages, s) }
    val list = rememberLazyListState()
    LaunchedEffect(ui.messages.lastOrNull()?.id, ui.teamTyping, composer.editFailure) {
        // The list is laid out from the bottom: its first item is the newest.
        list.animateScrollToItem(0)
    }

    Scaffold(
        modifier = Modifier.wideContent(),
        containerColor = colors.bg,
        topBar = { PokyhTopBar(title = t.chatTeam, eyebrow = if (ui.teamTyping) t.chatTyping else t.chatOpen, nav = TopBarNav.Back(onNavigateBack)) },
        bottomBar = { ComposerBar(composer, enabled = !ui.keyPending, viewModel) },
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            ui.failure?.takeIf { ui.messages.isNotEmpty() }?.let { FailedBanner(it, viewModel::reload) }
            LazyColumn(
                state = list,
                reverseLayout = true,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = PokyhSpacing.screenH, vertical = 12.dp),
            ) {
                if (ui.teamTyping) item("typing") { TypingDots("${t.chatTeam} ${t.chatTyping}") }
                items(rows.asReversed(), key = { it.id }) { row ->
                    when (row) {
                        is ChatRowItem.Day -> DayLine(row.label)
                        is ChatRowItem.Message -> Bubble(row, waiting = ui.keyPending, editing = composer.editing?.id == row.message.id, viewModel)
                    }
                }
                item("state") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
                        when {
                            ui.failure != null && ui.messages.isEmpty() -> FailedCard(ui.failure!!, viewModel::reload)
                            ui.keyPending -> Note(t.chatKeyPending)
                            ui.loaded && ui.messages.isEmpty() -> Note(t.chatEmpty)
                            !ui.loaded -> BrandSpinner(color = Brand.accent, modifier = Modifier.size(28.dp))
                        }
                    }
                }
                item("encrypted") {
                    Row(
                        Modifier.fillMaxWidth().background(colors.cardAlt, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(PokyhIcons.locked, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                        Text(t.chatEncrypted, style = PokyhType.footnote, color = colors.textSecondary)
                    }
                }
            }
        }
    }
}

// ── Rows ────────────────────────────────────────────────────────────────────

internal sealed interface ChatRowItem {
    val id: String

    data class Day(val label: String) : ChatRowItem {
        override val id get() = "day-$label"
    }

    /** [first] and [last] of a group from the same side within a few minutes. */
    data class Message(val message: ChatMessage, val first: Boolean, val last: Boolean) : ChatRowItem {
        override val id get() = message.id
    }
}

private val TOGETHER: Duration = Duration.ofMinutes(5)

internal fun chatRows(messages: List<ChatMessage>, s: Strings, zone: ZoneId = ZoneId.systemDefault(), today: LocalDate = LocalDate.now(zone)): List<ChatRowItem> {
    val out = mutableListOf<ChatRowItem>()
    fun day(m: ChatMessage) = m.at.atZone(zone).toLocalDate()
    fun together(a: ChatMessage?, b: ChatMessage?) =
        a != null && b != null && a.mine == b.mine && day(a) == day(b) && Duration.between(a.at, b.at) < TOGETHER
    messages.forEachIndexed { i, m ->
        val before = messages.getOrNull(i - 1)
        if (before == null || day(before) != day(m)) out += ChatRowItem.Day(dayLabel(day(m), today, s))
        out += ChatRowItem.Message(m, first = !together(before, m), last = !together(m, messages.getOrNull(i + 1)))
    }
    return out
}

private fun dayLabel(day: LocalDate, today: LocalDate, s: Strings): String = when (day) {
    today -> s.mensaRequest.chatToday
    today.minusDays(1) -> s.mensaRequest.chatYesterday
    else -> "${s.common.weekdays[day.dayOfWeek.ordinal]}, ${s.common.dayMonth(day.dayOfMonth, day.monthValue)}" + if (day.year == today.year) "" else " ${day.year}"
}

@Composable
private fun DayLine(label: String) {
    Box(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp), contentAlignment = Alignment.Center) {
        Text(
            label, style = PokyhType.footnote.copy(fontWeight = FontWeight.SemiBold), color = PokyhTheme.colors.textSecondary,
            modifier = Modifier.background(PokyhTheme.colors.cardAlt, CircleShape).padding(horizontal = 12.dp, vertical = 5.dp).semantics { heading() },
        )
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = PokyhType.callout, color = PokyhTheme.colors.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 320.dp))
}

// ── A message ───────────────────────────────────────────────────────────────

@Composable
private fun Bubble(row: ChatRowItem.Message, waiting: Boolean, editing: Boolean, viewModel: MensaChatViewModel) {
    val s = strings()
    val t = s.mensaRequest
    val colors = PokyhTheme.colors
    val m = row.message
    val big = 20.dp
    val joined = 7.dp
    // Only the last of a group has the corner pointing to its side.
    val shape = if (m.mine) {
        RoundedCornerShape(topStart = big, topEnd = if (row.first) big else joined, bottomEnd = if (row.last) 5.dp else joined, bottomStart = big)
    } else {
        RoundedCornerShape(topStart = if (row.first) big else joined, topEnd = big, bottomEnd = big, bottomStart = if (row.last) 5.dp else joined)
    }
    val ink = if (m.mine) Brand.onAccent else colors.textPrimary
    var menu by remember { mutableStateOf(false) }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val changeable = m.mine && m.text != null && (m.state == ChatMessage.State.Sent || m.state == ChatMessage.State.Seen)

    Column(
        Modifier.fillMaxWidth().padding(top = if (row.first) 10.dp else 3.dp, start = if (m.mine) 52.dp else 0.dp, end = if (m.mine) 0.dp else 52.dp),
        horizontalAlignment = if (m.mine) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box {
            Column(
                Modifier
                    .clip(shape)
                    .background(if (m.mine) Brand.accent else colors.card)
                    .then(if (editing) Modifier.border(2.dp, colors.textPrimary.copy(alpha = 0.35f), shape) else Modifier)
                    .combinedClickable(enabled = m.text != null, onClick = {}, onLongClick = { menu = true }, onLongClickLabel = s.common.more)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .width(IntrinsicSize.Max),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (m.text != null) {
                    ChatMarkdownText(m.text, ink = ink, link = if (m.mine) Brand.onAccent else colors.accentText, code = if (m.mine) Color.White.copy(alpha = 0.2f) else colors.cardAlt)
                } else {
                    Text(if (waiting) t.chatWaiting else t.chatUnreadable, style = PokyhType.body.copy(fontStyle = FontStyle.Italic), color = ink.copy(alpha = 0.8f))
                }
                Meta(m, s, if (m.mine) Brand.onAccent.copy(alpha = 0.8f) else colors.textTertiary)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = colors.card) {
                if (changeable) {
                    DropdownMenuItem(text = { Text(t.chatEdit) }, onClick = {
                        menu = false
                        viewModel.edit(m)
                    })
                }
                DropdownMenuItem(text = { Text(s.profile.copy) }, onClick = {
                    menu = false
                    scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(t.chatTeam, m.text.orEmpty()))) }
                })
            }
        }
        if (m.state == ChatMessage.State.Failed) {
            Text(
                "${t.chatNotSent}: ${(m.failure ?: ChatFailure.Generic).text(t)}",
                style = PokyhType.footnote.copy(fontWeight = FontWeight.SemiBold), color = colors.dangerText, textAlign = TextAlign.End,
            )
            PokyhSecondaryButton(text = t.chatRetry, onClick = { viewModel.retry(m) }, icon = PokyhIcons.refresh, compact = true)
        }
    }
}

@Composable
private fun Meta(m: ChatMessage, s: Strings, ink: Color) {
    val t = s.mensaRequest
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
        val time = m.at.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))
        Text(if (m.edited) "${t.chatEdited} $time" else time, style = PokyhType.footnote.copy(fontSize = 11.sp), color = ink, maxLines = 1)
        if (m.mine) {
            val (icon, label) = when (m.state) {
                ChatMessage.State.Sending -> PokyhIcons.clock to t.chatSending
                ChatMessage.State.Sent -> PokyhIcons.check to t.chatSent
                ChatMessage.State.Seen -> PokyhIcons.markAllRead to t.chatSeen
                ChatMessage.State.Failed -> PokyhIcons.warningBadge to t.chatNotSent
            }
            Icon(icon, contentDescription = label, tint = ink, modifier = Modifier.size(14.dp))
        }
    }
}

/** A message's text with its Markdown ([ChatMarkdown], the same rules as the website). */
@Composable
private fun ChatMarkdownText(text: String, ink: Color, link: Color, code: Color) {
    val blocks = remember(text) { ChatMarkdown.blocks(text) }
    @Composable
    fun line(lines: List<List<ChatInline>>, modifier: Modifier = Modifier) = Text(annotated(lines, link, code), style = PokyhType.body, color = ink, modifier = modifier)

    @Composable
    fun item(mark: String, content: List<ChatInline>) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(mark, style = PokyhType.body, color = ink)
        line(listOf(content))
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (block in blocks) {
            when (block) {
                is ChatBlock.Para -> line(block.lines)
                is ChatBlock.Bullets -> Column(verticalArrangement = Arrangement.spacedBy(3.dp)) { block.items.forEach { item("•", it) } }
                is ChatBlock.Numbers -> Column(verticalArrangement = Arrangement.spacedBy(3.dp)) { block.items.forEachIndexed { n, it -> item("${block.start + n}.", it) } }
                is ChatBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.width(3.dp).fillMaxHeight().background(ink.copy(alpha = 0.45f), CircleShape))
                    line(block.lines, Modifier.alpha(0.85f))
                }
                is ChatBlock.Code -> Text(
                    block.text, style = PokyhType.callout.copy(fontFamily = FontFamily.Monospace), color = ink,
                    modifier = Modifier.background(code, RoundedCornerShape(8.dp)).padding(horizontal = 9.dp, vertical = 7.dp),
                )
            }
        }
    }
}

private fun annotated(lines: List<List<ChatInline>>, link: Color, code: Color): AnnotatedString = buildAnnotatedString {
    fun add(xs: List<ChatInline>) {
        for (x in xs) when (x) {
            is ChatInline.Text -> append(x.text)
            is ChatInline.Code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = code)) { append(x.text) }
            is ChatInline.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { add(x.content) }
            is ChatInline.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { add(x.content) }
            is ChatInline.Strike -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { add(x.content) }
            is ChatInline.Link -> withLink(LinkAnnotation.Url(x.href, TextLinkStyles(SpanStyle(color = link, textDecoration = TextDecoration.Underline)))) { add(x.content) }
        }
    }
    lines.forEachIndexed { i, line ->
        if (i > 0) append("\n")
        add(line)
    }
}

/** Three dots, as messengers show someone writing. */
@Composable
private fun TypingDots(label: String) {
    val dot by rememberInfiniteTransition(label = "typing").animateFloat(0f, 3f, infiniteRepeatable(tween(1050, easing = LinearEasing)), label = "typingDot")
    Row(
        Modifier.padding(top = 14.dp).background(PokyhTheme.colors.card, RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)).padding(horizontal = 14.dp, vertical = 13.dp)
            .semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(3) { i -> Box(Modifier.size(7.dp).alpha(if (dot.toInt() == i) 1f else 0.4f).background(PokyhTheme.colors.textTertiary, CircleShape)) }
    }
}

// ── What didn't work ────────────────────────────────────────────────────────

/** Loading failed while older messages show: said over them. */
@Composable
private fun FailedBanner(why: ChatFailure, onRetry: () -> Unit) {
    val s = strings()
    val colors = PokyhTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = PokyhSpacing.screenH, vertical = 6.dp).background(colors.card, RoundedCornerShape(14.dp)).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(iconOf(why), contentDescription = null, tint = colors.dangerText, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(s.mensaRequest.chatLoadFailed, style = PokyhType.footnote.copy(fontWeight = FontWeight.SemiBold), color = colors.textPrimary)
            Text(why.text(s.mensaRequest), style = PokyhType.footnote, color = colors.textSecondary)
        }
        PokyhIconButton(icon = PokyhIcons.refresh, contentDescription = s.common.retry, onClick = onRetry, tint = colors.accentText)
    }
}

@Composable
private fun FailedCard(why: ChatFailure, onRetry: () -> Unit) {
    val s = strings()
    PokyhCard(Modifier.widthIn(max = 340.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(iconOf(why), contentDescription = null, tint = PokyhTheme.colors.dangerText, modifier = Modifier.size(28.dp))
            Text(s.mensaRequest.chatLoadFailed, style = PokyhType.callout.copy(fontWeight = FontWeight.SemiBold), color = PokyhTheme.colors.textPrimary, textAlign = TextAlign.Center)
            Text(why.text(s.mensaRequest), style = PokyhType.callout, color = PokyhTheme.colors.textSecondary, textAlign = TextAlign.Center)
            PokyhSecondaryButton(text = s.common.retry, onClick = onRetry, icon = PokyhIcons.refresh, compact = true)
        }
    }
}

private fun iconOf(why: ChatFailure) = if (why == ChatFailure.Offline) PokyhIcons.offline else PokyhIcons.warningSign

// ── The field ───────────────────────────────────────────────────────────────

@Composable
private fun ComposerBar(composer: MensaChatViewModel.Composer, enabled: Boolean, viewModel: MensaChatViewModel) {
    val t = strings().mensaRequest
    val colors = PokyhTheme.colors
    val ready = enabled && MensaRequestRules.message(composer.draft) != null
    Column(
        Modifier.fillMaxWidth().background(colors.bg).imePadding().navigationBarsPadding().padding(horizontal = PokyhSpacing.screenH, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        composer.editFailure?.let {
            Text("${t.chatEditFailed} ${it.text(t)}", style = PokyhType.footnote.copy(fontWeight = FontWeight.SemiBold), color = colors.dangerText)
        }
        composer.editing?.let { editing ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(PokyhIcons.edit, contentDescription = null, tint = colors.accentText, modifier = Modifier.size(16.dp))
                Text(t.chatEditing, style = PokyhType.footnote.copy(fontWeight = FontWeight.SemiBold), color = colors.accentText)
                Text(ChatMarkdown.plainText(editing.text.orEmpty()), style = PokyhType.footnote, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                PokyhIconButton(icon = PokyhIcons.close, contentDescription = t.reqCancel, onClick = viewModel::stopEditing, tint = colors.textTertiary, size = ComposerSmall)
            }
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PokyhTextField(value = composer.draft, onValueChange = viewModel::type, placeholder = t.chatPlaceholder, singleLine = false, enabled = enabled, modifier = Modifier.weight(1f))
            PokyhIconButton(
                icon = if (composer.editing == null) PokyhIcons.sendMessage else PokyhIcons.check,
                contentDescription = if (composer.editing == null) t.chatSend else t.chatSave,
                onClick = viewModel::submit, enabled = ready, tint = Brand.onAccent,
                containerColor = Brand.accent.copy(alpha = if (ready) 1f else 0.35f), size = 48.dp, iconSize = 22.dp,
            )
        }
    }
}

private val ComposerSmall: Dp = 28.dp
