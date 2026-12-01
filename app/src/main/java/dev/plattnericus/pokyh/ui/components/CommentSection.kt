package dev.plattnericus.pokyh.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.senderColor
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.i18n.strings
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.notifications.SharedLink
import kotlinx.coroutines.delay
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch

/**
 * UI-only comment shape — deliberately decoupled from any backend DTO (reminder comments and
 * dish comments use different network models but render identically). Callers map their
 * `ApiComment` list to this before passing it in.
 */
data class CommentUiItem(
    val id: String,
    val authorId: String,
    val authorName: String,
    val body: String,
    /** The comment it answers, if any. */
    val parentId: String? = null,
    /** How many gave it a heart (never who), and whether this account did; null from an older backend. */
    val likes: Int? = null,
    val liked: Boolean = false,
    val createdAtEpochMs: Long,
    val editedAtEpochMs: Long? = null,
    /** The stars its author gave the dish, as the backend matched them (dish comments only). */
    val stars: Int? = null,
)

/** Id prefix for a comment that exists only locally until the server confirms it. */
const val PENDING_COMMENT_PREFIX = "pending-"

/** The comment with this account's heart given or taken back. */
fun CommentUiItem.withHeart(value: Boolean): CommentUiItem =
    if (value == liked) this else copy(liked = value, likes = ((likes ?: 0) + if (value) 1 else -1).coerceAtLeast(0))

/** How posting a comment went: taken, not taken, or refused for what it says. */
enum class CommentOutcome {
    Ok,
    Failed,
    Blocked,

    /** An older backend does not know it (404). */
    Unsupported,
    ;

    companion object {
        fun of(result: Result<*>): CommentOutcome = when {
            result.isSuccess -> Ok
            // The backend refuses hate speech and serious insults with 422.
            (result.exceptionOrNull() as? dev.plattnericus.pokyh.data.model.AppError)?.httpCode == 422 -> Blocked
            (result.exceptionOrNull() as? dev.plattnericus.pokyh.data.model.AppError)?.httpCode == 404 -> Unsupported
            else -> Failed
        }
    }
}

/** A comment in its thread: [answer] when it stands under the one it belongs to ([root]), [to] whom it answers; [answers] under a [root]. */
private data class PlacedComment(val comment: CommentUiItem, val answer: Boolean, val to: String?, val root: String, val answers: Int = 0)

/** The comments with each one's answers under it, in the order they were written (the web's `threads`). */
private fun threads(comments: List<CommentUiItem>): List<PlacedComment> {
    val byId = comments.associateBy { it.id }
    fun rootOf(c: CommentUiItem): CommentUiItem {
        var at = c
        for (i in comments.indices) at = at.parentId?.let { byId[it] } ?: break
        return at
    }
    val grouped = comments.groupBy { rootOf(it).id }
    return comments.filter { rootOf(it).id == it.id }.flatMap { root ->
        val answers = grouped[root.id].orEmpty().filter { it.id != root.id }
        listOf(PlacedComment(root, answer = root.parentId != null, to = null, root = root.id, answers = answers.size)) +
            answers.map { PlacedComment(it, answer = true, to = it.parentId?.let { id -> byId[id]?.authorName }, root = root.id) }
    }
}

/**
 * The comment thread, shared by reminder detail and dish detail.
 *
 * Comments are a grouped [PokyhListCard], not one card per comment — a thread is one object, and
 * per-comment cards made a five-comment thread look like five unrelated things. The composer
 * sits under it as the section's own input.
 *
 * [currentUserId] decides which rows show a delete button; [isAdmin] additionally allows
 * deleting others' comments, shown in [Brand.warning] so it's visibly a moderation action rather
 * than "delete my own".
 */
@Composable
fun CommentSection(
    title: String,
    comments: List<CommentUiItem>,
    currentUserId: String,
    modifier: Modifier = Modifier,
    isAdmin: Boolean = false,
    /** Posts a comment (an answer to [parentId]) and says how it went: the draft is only cleared once it worked. */
    onAdd: (body: String, parentId: String?, done: (CommentOutcome) -> Unit) -> Unit = { _, _, done -> done(CommentOutcome.Failed) },
    onDelete: (CommentUiItem) -> Unit = {},
    /** Saves an edit of the account's own comment; without it, no edit button. */
    onEdit: ((CommentUiItem, String, (CommentOutcome) -> Unit) -> Unit)? = null,
    /** Gives a comment a heart or takes it back (anonymous: others only see the number). */
    onLike: ((CommentUiItem, Boolean) -> Unit)? = null,
    /** Reports a comment to the moderators; false when the backend does not take it (then by mail). */
    onReport: (suspend (comment: CommentUiItem, category: String, reason: String) -> CommentOutcome)? = null,
    /** Stars per account (stableUid → 1–5), shown beside the author's name — under a dish. */
    ratings: Map<String, Double> = emptyMap(),
    /** The thread is still loading: a spinner, not "no comments". */
    loading: Boolean = false,
    /** Commenting needs the POKYH server; without it the thread is read-only. */
    canWrite: Boolean = true,
    /** Where the thread is, for a report ("Wo: …"). */
    reportWhere: String = "https://pokyh.com",
    /** The thread's address on the website, for sharing a comment; without it nothing can be shared. */
    shareUrl: String? = null,
    /** What the thread is about (the dish, the reminder), sent along with the link. */
    shareText: String? = null,
) {
    val c = strings().common
    var draft by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf<CommentOutcome?>(null) }
    var replyTo by remember { mutableStateOf<CommentUiItem?>(null) }
    var reporting by remember { mutableStateOf<CommentUiItem?>(null) }
    var reported by remember { mutableStateOf(emptySet<String>()) }
    // The comments whose answers are shown.
    var unfolded by remember { mutableStateOf(emptySet<String>()) }
    val placedComments = remember(comments) { threads(comments) }
    // A shared link: its thread unfolded, the comment in view and marked for a moment.
    var marked by remember { mutableStateOf<String?>(null) }
    val shared by SharedLink.comment.collectAsStateWithLifecycle()
    LaunchedEffect(shared, placedComments) {
        val found = placedComments.firstOrNull { it.comment.id == shared } ?: return@LaunchedEffect
        unfolded = unfolded + found.root
        marked = found.comment.id
        SharedLink.consumed(found.comment.id)
    }
    LaunchedEffect(marked) {
        if (marked != null) {
            delay(3000)
            marked = null
        }
    }
    var editingId by remember { mutableStateOf<String?>(null) }
    val colors = PokyhTheme.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val composer = remember { androidx.compose.ui.focus.FocusRequester() }

    PokyhSection(
        modifier = modifier,
        title = title,
        trailing = if (comments.isEmpty()) null else {
            { PokyhLabel("${comments.size}") }
        },
        contentSpacing = PokyhSpacing.md,
    ) {
        when {
            loading && comments.isEmpty() -> Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
                androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = colors.textTertiary)
            }
            comments.isEmpty() -> Text(
                text = if (canWrite && currentUserId.isNotEmpty()) "${c.noComments} ${c.noCommentsHint}" else c.noComments,
                style = PokyhType.footnote,
                color = colors.textTertiary,
            )
            // Answers show once their thread is unfolded.
            else -> PokyhListCard(items = placedComments.filter { it.comment.id == it.root || it.root in unfolded }) { placed ->
                val comment = placed.comment
                val mine = comment.authorId == currentUserId && currentUserId.isNotEmpty()
                CommentRow(
                    comment = comment,
                    marked = marked == comment.id,
                    answer = placed.answer,
                    answerTo = placed.to,
                    answers = placed.answers,
                    unfolded = placed.root in unfolded,
                    onToggleAnswers = { unfolded = if (placed.root in unfolded) unfolded - placed.root else unfolded + placed.root },
                    reported = comment.id in reported,
                    onLike = onLike?.takeIf { comment.likes != null && currentUserId.isNotEmpty() }?.let { like -> { value: Boolean -> like(comment, value) } },
                    onShare = shareUrl?.let { base -> { shareLink(context, if (shareText.isNullOrBlank()) c.shareText else c.shareAbout(shareText), android.net.Uri.parse(base).buildUpon().appendQueryParameter("comment", comment.id).build().toString()) } },
                    canReply = canWrite && currentUserId.isNotEmpty(),
                    onReply = { replyTo = comment; failed = null; scope.launch { delay(100); runCatching { composer.requestFocus() } } },
                    // The live vote under the same account first; else what the backend matched.
                    stars = ratings[comment.authorId]?.toInt() ?: comment.stars,
                    mine = mine,
                    canDelete = mine || isAdmin,
                    isModeration = !mine && isAdmin,
                    editing = editingId == comment.id,
                    canEdit = mine && onEdit != null && canWrite,
                    canReport = !mine && currentUserId.isNotEmpty() && comment.id !in reported,
                    onStartEdit = { editingId = comment.id },
                    onCancelEdit = { editingId = null },
                    onSaveEdit = { body, done ->
                        onEdit?.invoke(comment, body) { outcome ->
                            if (outcome == CommentOutcome.Ok) editingId = null
                            done(outcome)
                        }
                    },
                    onReport = { if (onReport != null) reporting = comment else scope.launch { reportByMail(context, comment, reportWhere) } },
                    onDelete = { onDelete(comment) },
                )
            }
        }

        reporting?.let { comment ->
            ReportDialog(
                onDismiss = { reporting = null },
                onSend = { category, reason ->
                    val outcome = onReport?.invoke(comment, category, reason) ?: CommentOutcome.Unsupported
                    when (outcome) {
                        CommentOutcome.Ok -> reported = reported + comment.id
                        CommentOutcome.Unsupported -> reportByMail(context, comment, reportWhere)
                        else -> Unit
                    }
                    outcome == CommentOutcome.Ok || outcome == CommentOutcome.Unsupported
                },
            )
        }

        if (canWrite) {
            Column(verticalArrangement = Arrangement.spacedBy(PokyhSpacing.xs)) {
                replyTo?.let { to ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(c.replyTo(to.authorName), style = PokyhType.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        PokyhTextButton(text = c.cancel, onClick = { replyTo = null })
                    }
                }
                PokyhComposerField(
                    value = draft,
                    // The backend takes up to 2000 characters, as on the web.
                    onValueChange = { draft = it.take(COMMENT_MAX); failed = null },
                    onSubmit = {
                        val text = draft.trim()
                        if (text.isNotEmpty() && !sending) {
                            sending = true
                            failed = null
                            val to = replyTo
                            // One's own answer is seen right away.
                            to?.let { t -> placedComments.firstOrNull { it.comment.id == t.id }?.let { unfolded = unfolded + it.root } }
                            draft = ""
                            replyTo = null
                            onAdd(text, to?.id) { outcome ->
                                sending = false
                                if (outcome != CommentOutcome.Ok) {
                                    failed = outcome
                                    // Back into the field, unless something new stands there.
                                    if (draft.isEmpty()) draft = text
                                    if (replyTo == null) replyTo = to
                                }
                            }
                        }
                    },
                    submitIcon = PokyhIcons.send,
                    submitDescription = c.send,
                    placeholder = c.writeComment,
                    focusRequester = composer,
                )
                if (failed != null || sending || draft.length > COMMENT_MAX - 200) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        when {
                            failed != null -> Text(if (failed == CommentOutcome.Blocked) c.commentBlocked else c.commentFailed, style = PokyhType.caption, color = Brand.danger, modifier = Modifier.weight(1f))
                            sending -> Text(c.sending, style = PokyhType.caption, color = colors.textTertiary, modifier = Modifier.weight(1f))
                            else -> Box(Modifier.weight(1f))
                        }
                        if (draft.length > COMMENT_MAX - 200) {
                            Text("${draft.length}/$COMMENT_MAX", style = PokyhType.caption, color = if (draft.length >= COMMENT_MAX) Brand.danger else colors.textTertiary)
                        }
                    }
                }
            }
        }
    }
}

private const val COMMENT_MAX = 2000

/** What a report can say is wrong with a comment: the backend's reasons, in this order. */
private val REPORT_REASONS = listOf("insult", "hate", "sexual", "personal", "spam", "other")

/** Asks what is wrong with the comment and reports it to the moderators, as on the web. */
@Composable
private fun ReportDialog(onDismiss: () -> Unit, onSend: suspend (category: String, reason: String) -> Boolean) {
    val c = strings().common
    val colors = PokyhTheme.colors
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var category by remember { mutableStateOf<String?>(null) }
    var reason by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var sendFailed by remember { mutableStateOf(false) }
    val chosenTone = dev.plattnericus.pokyh.ui.theme.PokyhDecorative.periwinkle(colors.isDark)
    androidx.compose.ui.window.Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(dev.plattnericus.pokyh.ui.theme.PokyhShapes.xl)
                .background(colors.card)
                .verticalScroll(rememberScrollState())
                .padding(PokyhSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(PokyhSpacing.sm),
        ) {
            Text(c.reportComment, style = PokyhType.headline, color = colors.textPrimary)
            Text(c.reportText, style = PokyhType.footnote, color = colors.textSecondary)
            Text(c.reportWhat, style = PokyhType.footnote, color = colors.textSecondary, modifier = Modifier.padding(top = PokyhSpacing.xs))
            REPORT_REASONS.forEachIndexed { i, r ->
                val selected = category == r
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(dev.plattnericus.pokyh.ui.theme.PokyhShapes.lg)
                        .background(if (selected) chosenTone.fill else colors.nested)
                        .selectable(selected = selected, enabled = !busy, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = { category = r })
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm),
                ) {
                    androidx.compose.material3.RadioButton(
                        selected = selected,
                        onClick = null,
                        enabled = !busy,
                        colors = androidx.compose.material3.RadioButtonDefaults.colors(selectedColor = chosenTone.ink, unselectedColor = colors.textTertiary),
                    )
                    Text(
                        c.reportReasons[i],
                        style = PokyhType.callout.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                        color = if (selected) chosenTone.ink else colors.textPrimary,
                    )
                }
            }
            PokyhTextField(
                value = reason,
                onValueChange = { reason = it.take(500) },
                placeholder = c.reportReason,
                singleLine = false,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
            if (sendFailed) Text(c.commentFailed, style = PokyhType.caption, color = Brand.danger)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = PokyhSpacing.xs),
                horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm),
            ) {
                PokyhSecondaryButton(text = c.cancel, onClick = onDismiss, enabled = !busy, compact = true, modifier = Modifier.weight(1f))
                PokyhDestructiveButton(
                    text = c.reportSend,
                    icon = PokyhIcons.report,
                    compact = true,
                    loading = busy,
                    enabled = category != null,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        category?.let { chosen ->
                            busy = true
                            sendFailed = false
                            scope.launch {
                                if (onSend(chosen, reason.trim())) {
                                    onDismiss()
                                } else {
                                    sendFailed = true
                                    busy = false
                                }
                            }
                        }
                    },
                )
            }
        }
    }
}

/**
 * A report where the backend takes none (an older one, no connection): the mail program opens with
 * the notice prepared, to POKYH's contact point; without the address, the imprint instead.
 */
private suspend fun reportByMail(context: android.content.Context, comment: CommentUiItem, where: String) {
    val t = I18n.s.common
    val address = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            val text = java.net.URL("https://pokyh.com/api/legal/contact").readText()
            org.json.JSONObject(text).optString("email").takeIf { Regex("^[^\\s@]+@[^\\s@]+$").matches(it) }
        }.getOrNull()
    }
    val date = java.time.format.DateTimeFormatter.ofLocalizedDateTime(java.time.format.FormatStyle.SHORT)
        .withLocale(I18n.lang.value.locale)
        .format(java.time.Instant.ofEpochMilli(comment.createdAtEpochMs).atZone(java.time.ZoneId.systemDefault()))
    val body = t.reportBody(where, comment.authorName, date, comment.id, if (comment.body.length > 400) comment.body.take(400) + "…" else comment.body)
    val intent = if (address != null) {
        android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:")).apply {
            putExtra(android.content.Intent.EXTRA_EMAIL, arrayOf(address))
            putExtra(android.content.Intent.EXTRA_SUBJECT, t.reportSubject)
            putExtra(android.content.Intent.EXTRA_TEXT, body)
        }
    } else {
        android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://pokyh.com/legal/impressum"))
    }
    runCatching { context.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

@Composable
private fun CommentRow(
    comment: CommentUiItem,
    marked: Boolean,
    answer: Boolean,
    answerTo: String?,
    answers: Int,
    unfolded: Boolean,
    onToggleAnswers: () -> Unit,
    reported: Boolean,
    onLike: ((Boolean) -> Unit)?,
    onShare: (() -> Unit)?,
    canReply: Boolean,
    onReply: () -> Unit,
    stars: Int?,
    mine: Boolean,
    canDelete: Boolean,
    isModeration: Boolean,
    editing: Boolean,
    canEdit: Boolean,
    canReport: Boolean,
    onStartEdit: () -> Unit,
    onCancelEdit: () -> Unit,
    onSaveEdit: (String, (CommentOutcome) -> Unit) -> Unit,
    onReport: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = PokyhTheme.colors
    val c = strings().common
    val intoView = remember { BringIntoViewRequester() }
    // On its way to the server.
    val pending = comment.id.startsWith(PENDING_COMMENT_PREFIX)
    LaunchedEffect(marked) {
        if (marked) {
            // Once the unfolded thread has its place.
            delay(150)
            intoView.bringIntoView()
        }
    }
    Row(
        // An answer stands indented under the comment it belongs to.
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(intoView)
            .alpha(if (pending) 0.6f else 1f)
            .background(if (marked) colors.nested else androidx.compose.ui.graphics.Color.Transparent)
            .padding(start = if (answer) 28.dp else 0.dp)
            .padding(PokyhSpacing.card),
        horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.iconText),
        verticalAlignment = Alignment.Top,
    ) {
        InitialAvatar(
            name = comment.authorName,
            size = 34.dp,
            color = senderColor(comment.authorId),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PokyhSpacing.xs)) {
            if (answer) {
                Text(
                    if (answerTo != null) c.replyTo(answerTo) else c.replyToGone,
                    style = PokyhType.caption2,
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm),
            ) {
                Text(
                    text = comment.authorName,
                    style = PokyhType.caption,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (mine) {
                    val tone = dev.plattnericus.pokyh.ui.theme.PokyhDecorative.periwinkle(colors.isDark)
                    Text(
                        c.you,
                        style = PokyhType.caption2,
                        color = tone.ink,
                        modifier = Modifier.background(tone.fill, dev.plattnericus.pokyh.ui.theme.PokyhShapes.pill).padding(horizontal = 8.dp, vertical = 1.dp),
                    )
                }
                if (stars != null && stars > 0) CommentStars(stars)
                Text(
                    text = (if (pending) c.sending else timeAgo(comment.createdAtEpochMs)) +
                        (if (comment.editedAtEpochMs != null) " · " + c.edited else ""),
                    style = PokyhType.caption2,
                    color = colors.textTertiary,
                )
            }
            if (editing) {
                var body by remember(comment.id) { mutableStateOf(comment.body) }
                var busy by remember { mutableStateOf(false) }
                var refused by remember { mutableStateOf<CommentOutcome?>(null) }
                PokyhTextField(
                    value = body,
                    onValueChange = { body = it.take(COMMENT_MAX); refused = null },
                    singleLine = false,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (refused != null) Text(if (refused == CommentOutcome.Blocked) c.commentBlocked else c.commentFailed, style = PokyhType.caption, color = Brand.danger)
                Row(horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm)) {
                    PokyhTextButton(text = c.cancel, onClick = onCancelEdit)
                    PokyhTextButton(
                        text = c.save,
                        onClick = {
                            val text = body.trim()
                            if (text.isNotEmpty() && !busy) {
                                busy = true
                                refused = null
                                onSaveEdit(text) { outcome ->
                                    busy = false
                                    refused = outcome.takeIf { it != CommentOutcome.Ok }
                                }
                            }
                        },
                    )
                }
            } else {
                Text(comment.body, style = PokyhType.callout, color = colors.textPrimary)
                if (answers > 0) {
                    PokyhTextButton(
                        text = if (answers == 1) c.answersOne else c.answersMany(answers),
                        onClick = onToggleAnswers,
                        icon = if (unfolded) PokyhIcons.collapseMenu else PokyhIcons.expandMenu,
                    )
                }
                val likes = comment.likes ?: 0
                if (onLike != null && !pending) {
                    // Only the heart and the number, as on the web.
                    val tint = if (comment.liked) androidx.compose.ui.graphics.Color(0xFFE5484D) else colors.textTertiary
                    Row(
                        modifier = Modifier
                            .clip(dev.plattnericus.pokyh.ui.theme.PokyhShapes.pill)
                            .clickable(onClickLabel = c.heart) { onLike(!comment.liked) }
                            .padding(horizontal = 6.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        androidx.compose.material3.Icon(
                            imageVector = if (comment.liked) PokyhIcons.heartFilled else PokyhIcons.heart,
                            contentDescription = c.heart,
                            tint = tint,
                            modifier = Modifier.size(18.dp),
                        )
                        if (likes > 0) Text("$likes", style = PokyhType.footnote.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = tint)
                    }
                }
                if (reported) Text(c.reported, style = PokyhType.caption, color = colors.textSecondary)
            }
        }
        // Everything that can be done with it, behind three dots.
        if (!editing && !pending && (canReply || onShare != null || canEdit || canReport || canDelete)) Box {
            var open by remember { mutableStateOf(false) }
            PokyhIconButton(icon = PokyhIcons.more, contentDescription = c.commentActions, onClick = { open = true }, tint = colors.textTertiary, size = 36.dp, iconSize = 18.dp)
            androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = colors.card) {
                if (canReply) CommentMenuItem(c.reply, PokyhIcons.reply, colors.textPrimary) { open = false; onReply() }
                if (onShare != null) CommentMenuItem(c.shareComment, PokyhIcons.share, colors.textPrimary) { open = false; onShare() }
                if (canEdit) CommentMenuItem(c.editComment, PokyhIcons.edit, colors.textPrimary) { open = false; onStartEdit() }
                if (canReport) CommentMenuItem(c.reportSend, PokyhIcons.report, colors.textPrimary) { open = false; onReport() }
                if (canDelete) CommentMenuItem(c.delete, PokyhIcons.delete, if (isModeration) Brand.warning else colors.dangerText) { open = false; onDelete() }
            }
        }
    }
}

@Composable
private fun CommentMenuItem(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    androidx.compose.material3.DropdownMenuItem(
        text = { Text(text, style = PokyhType.callout, color = color) },
        leadingIcon = { androidx.compose.material3.Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp)) },
        onClick = onClick,
    )
}

/** The stars an author gave the dish, beside their name (the web's comment `Stars`). */
@Composable
private fun CommentStars(value: Int) {
    val colors = PokyhTheme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(1.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = I18n.s.common.ratedStars(value) },
    ) {
        for (s in 1..5) {
            androidx.compose.material3.Icon(
                imageVector = if (s <= value) PokyhIcons.starFilled else PokyhIcons.starEmpty,
                contentDescription = null,
                tint = if (s <= value) Brand.star else colors.textTertiary.copy(alpha = 0.4f),
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

/** "Gerade eben" / "vor N Min." / "vor N Std." / "vor N Tagen" (port of the web's `timeAgo()`). */
private fun timeAgo(epochMs: Long): String {
    val now = Clock.System.now().toEpochMilliseconds()
    val diff = (now - epochMs).milliseconds
    val c = I18n.s.common
    return when {
        diff.inWholeMinutes < 1 -> c.justNow
        diff.inWholeMinutes < 60 -> c.minutesAgo(diff.inWholeMinutes)
        diff.inWholeHours < 24 -> c.hoursAgo(diff.inWholeHours)
        else -> c.daysAgo(diff.inWholeDays)
    }
}
