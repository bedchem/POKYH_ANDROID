@file:OptIn(ExperimentalMaterial3Api::class)

package dev.plattnericus.pokyh.ui.messages

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import dev.plattnericus.pokyh.ui.theme.PokyhPage
import dev.plattnericus.pokyh.ui.components.HeaderIcon
import dev.plattnericus.pokyh.ui.components.LoadingFade
import dev.plattnericus.pokyh.ui.components.PokyhPullRefresh
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.data.model.MessageFolder
import dev.plattnericus.pokyh.data.model.MessagePreview
import dev.plattnericus.pokyh.ui.components.EmptyStateView
import dev.plattnericus.pokyh.ui.components.ErrorStateView
import dev.plattnericus.pokyh.ui.components.InitialAvatar
import dev.plattnericus.pokyh.ui.components.ListSkeleton
import dev.plattnericus.pokyh.ui.components.pokyhListCard
import dev.plattnericus.pokyh.ui.components.PokyhSegmentedControl
import dev.plattnericus.pokyh.ui.components.PokyhTextButton
import dev.plattnericus.pokyh.ui.components.PokyhTopBar
import dev.plattnericus.pokyh.ui.components.TopBarNav
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.PokyhType.semibold
import dev.plattnericus.pokyh.ui.theme.fadeIn
import dev.plattnericus.pokyh.ui.theme.pressHighlight
import kotlin.time.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.atTime
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.i18n.strings
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.setValue

/** Nachrichten — the WebUntis inbox, one grouped list per folder. */
@Composable
fun MessagesScreen(
    viewModel: MessagesViewModel = hiltViewModel(),
    /** The message and whether it can be answered (only what came into the inbox). */
    onMessageClick: (Int, Boolean) -> Unit,
    onNavigateBack: () -> Unit = {},
    /** Opened from Home's "Nachricht schreiben": the compose sheet straight away. */
    openCompose: Boolean = false,
) {
    val ui by viewModel.list.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(Unit) {
        viewModel.onShown()
        if (openCompose) viewModel.openCompose()
    }
    val composeState by viewModel.compose.collectAsStateWithLifecycle()
    val isLoading = ui.loadingFolders.contains(ui.folder)
    var confirmDelete by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = ui.selecting) { viewModel.clearSelection() }

    PokyhPage(
        topBar = {
            PokyhTopBar(
                title = if (ui.selecting) strings().messages.selectedCount(ui.selected.size) else strings().nav.messages,
                nav = if (ui.selecting) TopBarNav.Back(viewModel::clearSelection) else TopBarNav.Back(onNavigateBack),
                actions = if (ui.selecting) {
                    {
                        PokyhTextButton(text = strings().messages.selectAll, onClick = viewModel::selectAll)
                        HeaderIcon(PokyhIcons.delete, strings().messages.delete, tint = Brand.danger) { confirmDelete = true }
                    }
                } else {
                    {
                        // Only the inbox has a read state, and only while something in it is unread.
                        if (ui.folder == MessageFolder.Inbox && ui.unreadIds.isNotEmpty()) {
                            HeaderIcon(PokyhIcons.markAllRead, strings().messages.markAllRead, enabled = !ui.markingAll, onClick = viewModel::markAllRead)
                        }
                        if (viewModel.canWrite) HeaderIcon(PokyhIcons.compose, strings().messages.compose, onClick = viewModel::openCompose)
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            if (viewModel.folders.size > 1) {
                val texts = strings().messages
                PokyhSegmentedControl(
                    options = viewModel.folders,
                    selected = ui.folder,
                    onSelect = viewModel::selectFolder,
                    label = {
                        when (it) {
                            MessageFolder.Inbox -> texts.folderInbox
                            MessageFolder.Sent -> texts.folderSent
                            MessageFolder.Drafts -> texts.folderDrafts
                        }
                    },
                    modifier = Modifier
                        .padding(horizontal = PokyhSpacing.screenH)
                        .padding(bottom = PokyhSpacing.md),
                )
            }
            if (ui.folder != MessageFolder.Drafts) {
                dev.plattnericus.pokyh.ui.components.PokyhTextField(
                    value = ui.query,
                    onValueChange = viewModel::setQuery,
                    placeholder = strings().messages.search,
                    leadingIcon = PokyhIcons.search,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = PokyhSpacing.screenH)
                        .padding(bottom = PokyhSpacing.md),
                )
            }
            PokyhPullRefresh(refreshing, viewModel::refresh, enabled = !ui.selecting) {
                LoadingFade(ui.firstLoad) { ListSkeleton() }
                when {
                    ui.firstLoad -> Unit
                    ui.error != null && ui.messages.isEmpty() ->
                        ErrorStateView(message = ui.error!!, onRetry = viewModel::retry)
                    ui.messages.isEmpty() && ui.query.isNotBlank() -> EmptyStateView(
                        sprite = dev.plattnericus.pokyh.ui.pixel.PixelSprite.Search,
                        title = if (ui.searching) strings().common.loading else strings().messages.noMatches,
                    )
                    ui.messages.isEmpty() -> EmptyStateView(
                        sprite = dev.plattnericus.pokyh.ui.pixel.PixelSprite.Mail,
                        title = strings().messages.emptyTitle,
                        subtitle = strings().messages.emptyFolder,
                    )
                    else -> LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = PokyhSpacing.screenH,
                            end = PokyhSpacing.screenH,
                            bottom = PokyhSpacing.xxxl,
                        ),
                    ) {
                        // The messages stay; what went wrong (deleting, reloading) is said above them.
                        ui.error?.let { message ->
                            item(key = "error") { Text(message, style = PokyhType.footnote, color = PokyhTheme.colors.dangerText, modifier = Modifier.padding(bottom = PokyhSpacing.md)) }
                        }
                        // A list knows its rows by their number, which must not come twice.
                        val groups = ui.messages.distinctBy { it.id }.groupBy { MessageFormat.group(it.sentDate) }.toSortedMap()
                        groups.forEach { (group, list) ->
                            item(key = "g$group") {
                                dev.plattnericus.pokyh.ui.components.PokyhLabel(
                                    when (group) {
                                        0 -> I18n.s.messages.groupToday
                                        1 -> I18n.s.messages.groupWeek
                                        else -> I18n.s.messages.groupOlder
                                    },
                                    Modifier.padding(top = if (group == groups.firstKey()) 0.dp else PokyhSpacing.lg, bottom = PokyhSpacing.sm),
                                )
                            }
                            pokyhListCard(list, key = { it.id }) { msg ->
                                MessageRow(
                                    msg = msg,
                                    selected = msg.id in ui.selected,
                                    onLongClick = { viewModel.toggleSelected(msg.id) },
                                    onClick = {
                                        when {
                                            ui.selecting -> viewModel.toggleSelected(msg.id)
                                            // A draft opens in the form again, to go on with it.
                                            ui.folder == MessageFolder.Drafts -> viewModel.openDraft(msg.id)
                                            else -> {
                                                viewModel.markRead(msg)
                                                onMessageClick(msg.id, ui.folder == MessageFolder.Inbox)
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
                // The list is there already: only a reload that takes its time is worth a sign.
                val reading = isLoading && !ui.firstLoad && !refreshing
                var slow by remember { mutableStateOf(false) }
                LaunchedEffect(reading) {
                    slow = false
                    if (reading) {
                        kotlinx.coroutines.delay(1_200)
                        slow = true
                    }
                }
                if (slow) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(end = PokyhSpacing.screenH + PokyhSpacing.xs)
                            .size(18.dp),
                        color = Brand.accent,
                        strokeWidth = 2.dp,
                    )
                }
            }
        }
    }

    if (confirmDelete) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDelete = false },
            shape = dev.plattnericus.pokyh.ui.theme.PokyhShapes.xxl,
            containerColor = PokyhTheme.colors.surface,
            title = { Text(strings().messages.deleteConfirm(ui.selected.size), style = PokyhType.title3, color = PokyhTheme.colors.textPrimary) },
            confirmButton = {
                PokyhTextButton(text = strings().messages.delete, color = PokyhTheme.colors.dangerText, onClick = { confirmDelete = false; viewModel.deleteSelected() })
            },
            dismissButton = {
                PokyhTextButton(text = strings().common.cancel, color = PokyhTheme.colors.textSecondary, onClick = { confirmDelete = false })
            },
        )
    }

    if (composeState.open) {
        ComposeMessageSheet(
            state = composeState,
            viewModel = viewModel,
            onDismiss = viewModel::closeCompose,
        )
    }
}

/**
 * An inbox row. Unread is carried by the subject's weight plus an accent dot on the avatar —
 * not by a tinted row background, which would put a second surface color inside the card for
 * every unread message.
 */
@Composable
private fun MessageRow(msg: MessagePreview, onClick: () -> Unit, selected: Boolean = false, onLongClick: (() -> Unit)? = null) {
    val colors = PokyhTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .then(if (selected) Modifier.background(colors.accentTint) else Modifier)
            .pressHighlight(interactionSource, shape = null)
            .combinedClickable(interactionSource = interactionSource, indication = null, onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = PokyhSpacing.card, vertical = PokyhSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.iconText),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            if (selected) {
                Box(Modifier.size(42.dp).background(Brand.accent, PokyhShapes.pill), contentAlignment = Alignment.Center) {
                    Icon(PokyhIcons.check, contentDescription = null, tint = Brand.onAccent, modifier = Modifier.size(20.dp))
                }
            } else InitialAvatar(name = msg.senderName, size = 42.dp)
            if (!msg.isRead) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 2.dp, y = (-2).dp)
                        .size(12.dp)
                        .background(colors.card, PokyhShapes.pill)
                        .padding(2.dp)
                        .background(Brand.accent, PokyhShapes.pill),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(PokyhSpacing.xxs),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = msg.subject,
                    style = if (msg.isRead) PokyhType.body else PokyhType.body.semibold(),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.size(PokyhSpacing.sm))
                Text(
                    text = MessageFormat.dateLabel(msg.sentDate),
                    style = PokyhType.caption2,
                    color = colors.textTertiary,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.xs),
            ) {
                val preview = msg.senderName +
                    (if (msg.contentPreview.isEmpty()) "" else " · ${msg.contentPreview}")
                Text(
                    text = preview,
                    style = PokyhType.footnote,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (msg.needsConfirmation) {
                    val tone = dev.plattnericus.pokyh.ui.theme.PokyhDecorative.butter(colors.isDark)
                    Text(strings().messages.needsConfirm, style = PokyhType.caption2.semibold(), color = tone.ink, modifier = Modifier.background(tone.fill, PokyhShapes.pill).padding(horizontal = 8.dp, vertical = 1.dp))
                }
                val total = msg.readTotal ?: 0
                if (total > 0) {
                    Text(strings().messages.readCount(msg.readConfirmed ?: 0, total), style = PokyhType.caption2.semibold(), color = colors.textSecondary, modifier = Modifier.background(colors.nested, PokyhShapes.pill).padding(horizontal = 8.dp, vertical = 1.dp))
                }
                if (msg.hasAttachments) {
                    Icon(
                        imageVector = PokyhIcons.attachment,
                        contentDescription = strings().messages.attachment,
                        tint = colors.textTertiary,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}

/** `MessageFormat`, ported with kotlinx.datetime instead of Foundation `Calendar`/`DateFormatter`. */
object MessageFormat {
    private val Break = Regex("<\\s*br\\s*/?\\s*>", RegexOption.IGNORE_CASE)
    private val Paragraph = Regex("</\\s*p\\s*>", RegexOption.IGNORE_CASE)
    private val BlockEnd = Regex("</\\s*(div|li|h\\d|tr)\\s*>", RegexOption.IGNORE_CASE)
    private val Tag = Regex("<[a-zA-Z/!][^>]*>")
    private val BlankLines = Regex("\n{3,}")
    private val Offset = Regex("(Z|[+-]\\d{2}:?\\d{2})$")

    fun dateLabel(dateStr: String): String {
        val dt = parse(dateStr) ?: return ""
        val zone = TimeZone.currentSystemDefault()
        val now = Clock.System.now().toLocalDateTime(zone)
        val today = now.date
        if (dt.date == today) return "%02d:%02d".format(dt.hour, dt.minute)
        val yesterday = today.minus(DatePeriod(days = 1))
        if (dt.date == yesterday) return I18n.s.common.yesterday
        val days = today.toEpochDays() - dt.date.toEpochDays()
        if (days in 1..6) return I18n.s.common.weekdaysShort[dt.date.dayOfWeek.ordinal]
        return "%02d.%02d.".format(dt.date.day, dt.date.month.number)
    }

    /** Today (0), this week (1) or older (2), for the list's sections. */
    fun group(dateStr: String): Int {
        val dt = parse(dateStr) ?: return 2
        val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
        if (dt.date == today) return 0
        val monday = today.minus(DatePeriod(days = today.dayOfWeek.ordinal))
        return if (dt.date >= monday) 1 else 2
    }

    fun fullDate(dateStr: String): String {
        val dt = parse(dateStr) ?: return dateStr
        val c = I18n.s.common
        return I18n.s.messages.at(c.dateLong(dt.date.day, dt.date.month.number, dt.date.year), "%02d:%02d".format(dt.hour, dt.minute))
    }

    /** A message's text without its HTML (the backend's `htmlToText`): lines and paragraphs stay apart. */
    fun plainText(raw: String): String {
        if ('<' !in raw && '&' !in raw) return raw.trim()
        return raw
            .replace(Break, "\n")
            .replace(Paragraph, "\n\n")
            .replace(BlockEnd, "\n")
            .replace(Tag, "")
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&quot;", "\"")
            // Last, or "&amp;lt;" would become a bracket.
            .replace("&amp;", "&")
            .replace(BlankLines, "\n\n")
            .trim()
    }

    /** Accepts ISO-8601 (with or without a trailing `Z`/offset, which is stripped — display only
     * needs local wall-clock fields, same as the calendar-day comparisons above) plus a few
     * common backend timestamp shapes. No `Instant`/timezone conversion needed for that. */
    private fun parse(raw: String): LocalDateTime? {
        val normalized = Offset.replace(raw.trim(), "").replace(' ', 'T')
        runCatching { return LocalDateTime.parse(normalized) }
        runCatching { return LocalDate.parse(normalized).atTime(0, 0) }
        return null
    }
}
