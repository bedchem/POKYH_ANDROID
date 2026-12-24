package dev.plattnericus.pokyh.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.core.notifications.SharedLink
import dev.plattnericus.pokyh.data.model.ApiReaction
import dev.plattnericus.pokyh.ui.pixel.PixelSprite
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.DecorativeTone
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.webText
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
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
    /** The same for the broken heart, given instead of a heart. */
    val dislikes: Int? = null,
    val disliked: Boolean = false,
    /** Which emoji it was given how often, the most given first, and this account's; null from an older backend. */
    val reactions: List<ApiReaction>? = null,
    val reaction: String? = null,
    val createdAtEpochMs: Long,
    val editedAtEpochMs: Long? = null,
    /** The stars its author gave the dish, as the backend matched them (dish comments only). */
    val stars: Int? = null,
)

/** Id prefix for a comment that exists only locally until the server confirms it. */
const val PENDING_COMMENT_PREFIX = "pending-"

/** The comment with this account's heart given or taken back. */
fun CommentUiItem.withHeart(value: Boolean): CommentUiItem =
    if (value == liked) this else copy(liked = value, likes = ((likes ?: 0) + if (value) 1 else -1).coerceAtLeast(0)).let { if (value) it.withBrokenHeart(false) else it }

/** The same with a broken heart; giving one takes a heart back, and the other way round. */
fun CommentUiItem.withBrokenHeart(value: Boolean): CommentUiItem =
    if (value == disliked) this else copy(disliked = value, dislikes = ((dislikes ?: 0) + if (value) 1 else -1).coerceAtLeast(0)).let { if (value) it.withHeart(false) else it }

/** The comment with this account's emoji, or without one. */
fun CommentUiItem.withEmoji(emoji: String?): CommentUiItem = copy(reactions = reactions.orEmpty().withReaction(reaction, emoji), reaction = emoji)

/** The hearts and reactions of [other], everything else as it is. */
fun CommentUiItem.withMarksOf(other: CommentUiItem): CommentUiItem =
    copy(likes = other.likes, liked = other.liked, dislikes = other.dislikes, disliked = other.disliked, reactions = other.reactions, reaction = other.reaction)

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

/**
 * The comments sorted (a tie: as they were written), each one's answers under it in the order they
 * were written (the web's `threads`). [likes] is how many hearts each counts with.
 */
private fun threads(comments: List<CommentUiItem>, order: CommentOrder, likes: Map<String, Int>): List<PlacedComment> {
    val byId = comments.associateBy { it.id }
    fun rootOf(c: CommentUiItem): CommentUiItem {
        var at = c
        for (i in comments.indices) at = at.parentId?.let { byId[it] } ?: break
        return at
    }
    val grouped = comments.groupBy { rootOf(it).id }
    val roots = comments.filter { rootOf(it).id == it.id }
    val sorted = when (order) {
        CommentOrder.Likes -> roots.sortedByDescending { likes[it.id] ?: 0 }
        CommentOrder.Newest -> roots.asReversed()
        CommentOrder.Oldest -> roots
    }
    return sorted.flatMap { root ->
        val answers = grouped[root.id].orEmpty().filter { it.id != root.id }
        listOf(PlacedComment(root, answer = root.parentId != null, to = null, root = root.id, answers = answers.size)) +
            answers.map { PlacedComment(it, answer = true, to = it.parentId?.let { id -> byId[id]?.authorName }, root = root.id) }
    }
}

/**
 * The comment thread, shared by reminder detail and dish detail.
 *
 * As the web's (components/ui/CommentSection.tsx): the comments stand on the page, a fine line
 * between them, each with its author's initials in their tone; the composer under them.
 *
 * [currentUserId] decides which rows show a delete button; [isAdmin] additionally allows
 * deleting others' comments, shown in [Brand.warning] so it's visibly a moderation action rather
 * than "delete my own".
 */
@Composable
fun CommentSection(
    /** The section's title; without it the thread stands under a title of the page's own. */
    title: String?,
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
    /** The same with a broken heart, given instead of a heart. */
    onDislike: ((CommentUiItem, Boolean) -> Unit)? = null,
    /** Reacts to a comment with one emoji, or takes it back (anonymous as the heart). */
    onReact: ((CommentUiItem, String?) -> Unit)? = null,
    /** Reports a comment to the moderators; false when the backend does not take it (then by mail). */
    onReport: (suspend (comment: CommentUiItem, category: String, reason: String) -> CommentOutcome)? = null,
    /** Stars per account (stableUid → 1–5), shown beside the author's name — under a dish. */
    ratings: Map<String, Double> = emptyMap(),
    /** The thread is still loading: a spinner, not "no comments". */
    loading: Boolean = false,
    /** Commenting needs the POKYH server; without it the thread is read-only. */
    canWrite: Boolean = true,
    /** Where the thread is, for a report ("Wo: …"). */
    reportWhere: String = dev.plattnericus.pokyh.data.network.Config.Site.url,
    /** The thread's address on the website, for sharing a comment; without it nothing can be shared. */
    shareUrl: String? = null,
    /** What the thread is about (the dish, the reminder), sent along with the link. */
    shareText: String? = null,
    /** The authors' tones, in the web's order. */
    tones: List<DecorativeTone> = PokyhDecorative.all(PokyhTheme.colors.isDark),
    /** How the comments are sorted; with a [title] the section has the control for it itself. */
    order: CommentOrder? = null,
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
    var ownOrder by rememberSaveable { mutableStateOf(CommentOrder.Likes) }
    val sorting = order ?: ownOrder
    // The hearts the comments are sorted by: taken when the list or the sorting changes, so giving
    // one does not move a comment away under the finger.
    val ids = remember(comments) { comments.map { it.id } }
    val counted = remember(ids, sorting) { comments.associate { it.id to (it.likes ?: 0) } }
    val placedComments = remember(comments, sorting, counted) { threads(comments, sorting, counted) }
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
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (title != null) {
            PokyhSectionHeader(title = title, trailing = if (comments.size < 2) null else { { CommentSort(sorting, { ownOrder = it }) } })
        }
        when {
            loading && comments.isEmpty() -> Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
                androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = colors.textTertiary)
            }
            comments.isEmpty() -> PixelState(
                title = c.noComments,
                sprite = PixelSprite.Chat,
                note = c.noCommentsHint.takeIf { canWrite && currentUserId.isNotEmpty() },
                compact = true,
            )
            // Answers show once their thread is unfolded.
            else -> Column(Modifier.fillMaxWidth()) {
                placedComments.filter { it.comment.id == it.root || it.root in unfolded }.forEachIndexed { at, placed ->
                    androidx.compose.runtime.key(placed.comment.id) {
                        val comment = placed.comment
                        val mine = comment.authorId == currentUserId && currentUserId.isNotEmpty()
                        CommentRow(
                            comment = comment,
                            first = at == 0,
                            tones = tones,
                            marked = marked == comment.id,
                            answer = placed.answer,
                            answerTo = placed.to,
                            answers = placed.answers,
                            unfolded = placed.root in unfolded,
                            onToggleAnswers = { unfolded = if (placed.root in unfolded) unfolded - placed.root else unfolded + placed.root },
                            reported = comment.id in reported,
                            onLike = onLike?.takeIf { comment.likes != null && currentUserId.isNotEmpty() }?.let { like -> { value: Boolean -> like(comment, value) } },
                            onDislike = onDislike?.takeIf { comment.dislikes != null && currentUserId.isNotEmpty() }?.let { dislike -> { value: Boolean -> dislike(comment, value) } },
                            onReact = onReact?.takeIf { comment.reactions != null && currentUserId.isNotEmpty() }?.let { react -> { emoji: String? -> react(comment, emoji) } },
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

        // A mute or ban in force shuts the field (ui/moderation; the banner says why).
        val standing by dev.plattnericus.pokyh.state.ModerationState.standing.collectAsStateWithLifecycle()
        val restriction = if (canWrite) dev.plattnericus.pokyh.state.ModerationState.restriction(standing) else null
        if (restriction != null) {
            dev.plattnericus.pokyh.ui.moderation.CommentComposerLocked(restriction)
        } else if (canWrite) {
            Column(verticalArrangement = Arrangement.spacedBy(PokyhSpacing.xs)) {
                replyTo?.let { to ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(c.replyTo(to.authorName), style = webText(13f, weight = FontWeight.SemiBold), color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        PokyhIconButton(icon = PokyhIcons.commentCancel, contentDescription = c.cancel, onClick = { replyTo = null }, tint = colors.textTertiary, size = 28.dp, iconSize = 13.dp)
                    }
                }
                CommentComposer(
                    value = draft,
                    // The backend takes up to 2000 characters, as on the web.
                    onValueChange = { draft = it.take(COMMENT_MAX); failed = null },
                    sending = sending,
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
                            // The keyboard goes, so the comment just written shows.
                            focusManager.clearFocus()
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
                    focusRequester = composer,
                )
                if (failed != null) {
                    Text(
                        if (failed == CommentOutcome.Blocked) c.commentBlocked else c.commentFailed,
                        style = webText(13f, weight = FontWeight.SemiBold),
                        color = colors.dangerText,
                        modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp),
                    )
                }
                if (draft.length > COMMENT_MAX * 0.9) {
                    Text(
                        "${draft.length} / $COMMENT_MAX",
                        style = webText(12f, tabular = true),
                        color = colors.textTertiary,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    )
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
            val text = java.net.URL(dev.plattnericus.pokyh.data.network.Config.Site.legalContact).readText()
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
        android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(dev.plattnericus.pokyh.data.network.Config.Site.imprint))
    }
    runCatching { context.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** A 2dp ring around the field, outside it, as the web's `box-shadow: 0 0 0 2px`. */
private fun Modifier.fieldRing(color: Color?, radius: androidx.compose.ui.unit.Dp): Modifier = drawBehind {
    if (color == null) return@drawBehind
    val r = 2.dp.toPx()
    drawRoundRect(color, Offset(-r, -r), Size(size.width + 2 * r, size.height + 2 * r), CornerRadius(radius.toPx() + r))
}

/** The field new comments are written in: it grows with its text; the round button sends. */
@Composable
private fun CommentComposer(
    value: String,
    onValueChange: (String) -> Unit,
    sending: Boolean,
    onSubmit: () -> Unit,
    focusRequester: FocusRequester,
) {
    val colors = PokyhTheme.colors
    val c = strings().common
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val canSend = value.isNotBlank() && !sending
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .fieldRing(Brand.accent.takeIf { focused }, 22.dp)
            .background(if (focused) colors.card else colors.cardAlt, shape)
            .padding(start = 16.dp, top = 6.dp, end = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = webText(15.5f).copy(color = colors.textPrimary),
            cursorBrush = SolidColor(Brand.accent),
            interactionSource = interaction,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { if (canSend) onSubmit() }),
            decorationBox = { field ->
                Box(Modifier.heightIn(min = 40.dp).padding(vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(c.writeComment, style = webText(15.5f), color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
            },
            modifier = Modifier.weight(1f).heightIn(max = 168.dp).focusRequester(focusRequester),
        )
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (canSend) Brand.accent else Color.Transparent)
                .clickable(enabled = canSend, onClick = onSubmit),
            contentAlignment = Alignment.Center,
        ) {
            if (sending) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.textTertiary)
            } else {
                Icon(PokyhIcons.commentSend, contentDescription = c.send, tint = if (canSend) Brand.onAccent else colors.textTertiary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** The web's `initialsOf`: the first letters of the first two words, or the first two of the only one. */
internal fun initialsOf(name: String): String {
    val words = name.replace(Regex("[._-]+"), " ").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when (words.size) {
        0 -> "?"
        1 -> words[0].take(2).uppercase()
        else -> "${words[0][0]}${words[1][0]}".uppercase()
    }
}

/** The same person always gets the same tone, the web's `toneOf` (the JVM's string hash is the same one). */
private fun toneOf(name: String, tones: List<DecorativeTone>): DecorativeTone =
    tones[(kotlin.math.abs(name.hashCode().toLong()) % tones.size).toInt()]

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommentRow(
    comment: CommentUiItem,
    first: Boolean,
    tones: List<DecorativeTone>,
    marked: Boolean,
    answer: Boolean,
    answerTo: String?,
    answers: Int,
    unfolded: Boolean,
    onToggleAnswers: () -> Unit,
    reported: Boolean,
    onLike: ((Boolean) -> Unit)?,
    onDislike: ((Boolean) -> Unit)?,
    onReact: ((String?) -> Unit)?,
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
    val haptics = dev.plattnericus.pokyh.ui.theme.rememberHaptics()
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
    val tone = remember(comment.authorName, tones) { toneOf(comment.authorName, tones) }
    Row(
        // An answer stands indented under the comment it belongs to, without a line above it.
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(intoView)
            .alpha(if (pending) 0.6f else 1f)
            .padding(start = if (answer) 32.dp else 0.dp)
            .drawBehind {
                if (marked) {
                    val r = 10.dp.toPx()
                    drawRoundRect(colors.cardAlt, Offset(-r, -r), Size(size.width + 2 * r, size.height + 2 * r), CornerRadius(28.dp.toPx()))
                } else if (!first && !answer) {
                    drawRect(colors.line, size = Size(size.width, 1.dp.toPx()))
                }
            }
            .padding(top = if (first) 4.dp else 14.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(36.dp).background(tone.fill, CircleShape), contentAlignment = Alignment.Center) {
            Text(initialsOf(comment.authorName), style = webText(12.5f, weight = FontWeight.Bold), color = tone.ink, maxLines = 1)
        }
        Column(modifier = Modifier.weight(1f)) {
            if (answer) {
                Text(
                    if (answerTo != null) c.replyTo(answerTo) else c.replyToGone,
                    style = webText(12.5f, weight = FontWeight.SemiBold),
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(
                    modifier = Modifier.weight(1f).heightIn(min = 36.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(comment.authorName, style = webText(14.5f, weight = FontWeight.Bold), color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (mine) {
                        Text(
                            c.you,
                            style = webText(11.5f, weight = FontWeight.Bold),
                            color = tones[0].ink,
                            modifier = Modifier.background(tones[0].fill, CircleShape).padding(horizontal = 8.dp, vertical = 1.dp),
                        )
                    }
                    if (stars != null && stars > 0) CommentStars(stars)
                    Text(
                        text = (if (pending) c.sending else timeAgo(comment.createdAtEpochMs)) +
                            (if (comment.editedAtEpochMs != null) " · " + c.edited else ""),
                        style = webText(12.5f),
                        color = colors.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // Everything that can be done with it, behind three dots.
                if (!editing && !pending && (canReply || onShare != null || canEdit || canReport || canDelete)) Box {
                    var open by remember { mutableStateOf(false) }
                    PokyhIconButton(
                        icon = PokyhIcons.commentMore,
                        contentDescription = c.commentActions,
                        onClick = { open = true },
                        tint = if (open) colors.textPrimary else colors.textTertiary,
                        containerColor = colors.cardAlt.takeIf { open },
                        size = 36.dp,
                        iconSize = 22.dp,
                    )
                    val danger = if (isModeration) {
                        if (colors.isDark) Color(0xFFFB923C) else Color(0xFFC2410C)
                    } else {
                        colors.dangerText
                    }
                    androidx.compose.material3.DropdownMenu(
                        expanded = open,
                        onDismissRequest = { open = false },
                        shape = RoundedCornerShape(16.dp),
                        containerColor = colors.card,
                        modifier = Modifier.widthIn(min = 180.dp),
                    ) {
                        if (canReply) CommentMenuItem(c.reply, PokyhIcons.commentReply, colors.textPrimary) { open = false; onReply() }
                        if (onShare != null) CommentMenuItem(c.shareComment, PokyhIcons.commentShare, colors.textPrimary) { open = false; onShare() }
                        if (canEdit) CommentMenuItem(c.editComment, PokyhIcons.commentEdit, colors.textPrimary) { open = false; onStartEdit() }
                        if (canReport) CommentMenuItem(c.reportSend, PokyhIcons.commentReport, colors.textPrimary) { open = false; onReport() }
                        if (canDelete) CommentMenuItem(c.delete, PokyhIcons.commentDelete, danger) { open = false; onDelete() }
                    }
                }
            }
            if (editing) {
                CommentEditor(comment, onCancelEdit, onSaveEdit)
            } else {
                Text(comment.body, style = webText(15f, 1.55f), color = colors.textPrimary)
                // The heart, the broken heart and the emojis, then the answers, as on the web.
                if (!pending && (onLike != null || onDislike != null || onReact != null)) {
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.offset(x = (-8).dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (onLike != null) {
                            CommentMark(
                                icon = if (comment.liked) PokyhIcons.heartFilled else PokyhIcons.commentHeart,
                                label = c.heart,
                                count = comment.likes ?: 0,
                                tint = if (comment.liked) Color(0xFFE5484D) else colors.textTertiary,
                                onClick = { haptics.toggled(!comment.liked); onLike(!comment.liked) },
                            )
                        }
                        if (onDislike != null) {
                            CommentMark(
                                icon = if (comment.disliked) PokyhIcons.commentBrokenFilled else PokyhIcons.commentBroken,
                                label = c.brokenHeart,
                                count = comment.dislikes ?: 0,
                                tint = if (comment.disliked) colors.accentText else colors.textTertiary,
                                onClick = { onDislike(!comment.disliked) },
                            )
                        }
                        if (onReact != null) EmojiReact(comment.reactions.orEmpty(), comment.reaction, tones[0], onReact)
                    }
                }
                if (answers > 0) {
                    val turn by animateFloatAsState(if (unfolded) 180f else 0f, label = "answersCaret")
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .offset(x = (-8).dp)
                            .height(32.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onToggleAnswers)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(PokyhIcons.commentAnswers, contentDescription = null, tint = colors.accentText, modifier = Modifier.size(14.dp).rotate(turn))
                        Text(if (answers == 1) c.answersOne else c.answersMany(answers), style = webText(13.5f, weight = FontWeight.Bold), color = colors.accentText)
                    }
                }
                if (reported) Text(c.reported, style = webText(13f, weight = FontWeight.SemiBold), color = colors.textSecondary, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

/** An own comment while it is changed: the field in the accent ring, "Abbrechen" and "Speichern" in it. */
@Composable
private fun CommentEditor(comment: CommentUiItem, onCancel: () -> Unit, onSave: (String, (CommentOutcome) -> Unit) -> Unit) {
    val colors = PokyhTheme.colors
    val c = strings().common
    var body by remember(comment.id) { mutableStateOf(comment.body) }
    var busy by remember { mutableStateOf(false) }
    var refused by remember { mutableStateOf<CommentOutcome?>(null) }
    val canSave = body.isNotBlank() && !busy
    Column(
        Modifier
            .padding(top = 6.dp)
            .fillMaxWidth()
            .fieldRing(Brand.accent, 16.dp)
            .background(colors.cardAlt, RoundedCornerShape(16.dp))
            .padding(6.dp),
    ) {
        BasicTextField(
            value = body,
            onValueChange = { body = it.take(COMMENT_MAX); refused = null },
            enabled = !busy,
            textStyle = webText(15f).copy(color = colors.textPrimary),
            cursorBrush = SolidColor(Brand.accent),
            modifier = Modifier.fillMaxWidth().heightIn(max = 168.dp).padding(horizontal = 10.dp, vertical = 6.dp),
        )
        if (refused != null) {
            Text(
                if (refused == CommentOutcome.Blocked) c.commentBlocked else c.commentFailed,
                style = webText(13f, weight = FontWeight.SemiBold),
                color = colors.dangerText,
                modifier = Modifier.padding(horizontal = 10.dp),
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
            EditorButton(c.cancel, PokyhIcons.commentCancel, Color.Transparent, colors.textSecondary, enabled = true, onClick = onCancel)
            EditorButton(c.save, PokyhIcons.commentSave, Brand.accent, Brand.onAccent, enabled = canSave) {
                busy = true
                refused = null
                onSave(body.trim()) { outcome ->
                    busy = false
                    refused = outcome.takeIf { it != CommentOutcome.Ok }
                }
            }
        }
    }
}

@Composable
private fun EditorButton(text: String, icon: ImageVector, fill: Color, ink: Color, enabled: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.45f)
            .height(32.dp)
            .clip(CircleShape)
            .background(fill)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(13.dp))
        Text(text, style = webText(13f, weight = FontWeight.SemiBold), color = ink)
    }
}

@Composable
private fun CommentMenuItem(text: String, icon: ImageVector, color: Color, onClick: () -> Unit) {
    androidx.compose.material3.DropdownMenuItem(
        text = { Text(text, style = webText(14.5f, weight = FontWeight.SemiBold), color = color) },
        leadingIcon = { Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(17.dp)) },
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
            Icon(
                imageVector = if (s <= value) PokyhIcons.starFilled else PokyhIcons.commentStarEmpty,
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
