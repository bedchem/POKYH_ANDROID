package dev.plattnericus.pokyh.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.data.model.ApiReaction
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.DecorativeTone
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.webText

// What stands with a comment thread besides the comments: how it is sorted, the hearts and the
// emoji reactions (the web's CommentSort.tsx and EmojiReact.tsx).

/** How a thread is sorted; answers always stand as they were written. */
enum class CommentOrder { Likes, Newest, Oldest }

@Composable
private fun CommentOrder.label(): String = when (this) {
    CommentOrder.Likes -> strings().common.sortLikes
    CommentOrder.Newest -> strings().common.sortNewest
    CommentOrder.Oldest -> strings().common.sortOldest
}

/** Beside a thread's title: how it is sorted, and the menu to change that. */
@Composable
fun CommentSort(order: CommentOrder, onChange: (CommentOrder) -> Unit, modifier: Modifier = Modifier) {
    val colors = PokyhTheme.colors
    val title = strings().common.sortComments
    var open by remember { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "sortCaret")
    val ink = if (open) colors.textPrimary else colors.textSecondary
    Box(modifier) {
        Row(
            modifier = Modifier
                .height(36.dp)
                .clip(CircleShape)
                .background(if (open) colors.cardAlt else Color.Transparent)
                .clickable(onClickLabel = title) { open = true }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(PokyhIcons.commentSort, contentDescription = title, tint = ink, modifier = Modifier.size(17.dp))
            Text(order.label(), style = webText(14f, weight = FontWeight.SemiBold), color = ink, maxLines = 1)
            Icon(PokyhIcons.commentAnswers, contentDescription = null, tint = ink, modifier = Modifier.size(13.dp).rotate(turn))
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = RoundedCornerShape(16.dp),
            containerColor = colors.card,
            modifier = Modifier.widthIn(min = 190.dp),
        ) {
            CommentOrder.entries.forEach { value ->
                DropdownMenuItem(
                    text = { Text(value.label(), style = webText(14.5f, weight = FontWeight.SemiBold), color = colors.textPrimary) },
                    trailingIcon = if (value != order) null else {
                        { Icon(PokyhIcons.commentSave, contentDescription = null, tint = colors.accentText, modifier = Modifier.size(16.dp)) }
                    },
                    onClick = {
                        open = false
                        onChange(value)
                    },
                )
            }
        }
    }
}

/** A heart or a broken one under a comment: only the glyph and the number. */
@Composable
internal fun CommentMark(icon: ImageVector, label: String, count: Int, tint: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .height(32.dp)
            .clip(CircleShape)
            .clickable(onClickLabel = label, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(17.dp))
        if (count > 0) Text("$count", style = webText(13.5f, weight = FontWeight.SemiBold, tabular = true), color = tint)
    }
}

/** The reactions after the account changed its own from [from] to [to], sorted as the backend does. */
internal fun List<ApiReaction>.withReaction(from: String?, to: String?): List<ApiReaction> {
    if (from == to) return this
    val next = map { r -> r.copy(count = r.count - (if (r.emoji == from) 1 else 0) + (if (r.emoji == to) 1 else 0)) }
    val all = if (to == null || next.any { it.emoji == to }) next else next + ApiReaction(to, 1)
    return all.filter { it.count > 0 }.sortedByDescending { it.count }
}

/** As many different emojis stand under the comment itself. */
private const val SHOWN = 3

private val QUICK = listOf("👍", "❤️", "😂", "😮", "😢", "🔥")
private val MORE = listOf(
    "😀", "😁", "😅", "🤣", "😊", "😇", "🙂", "😉", "😍", "🥰", "😘", "😋", "😛", "🤪", "😎", "🤩", "🥳", "😏", "😒", "😞",
    "😔", "😟", "🙁", "😣", "😫", "🥺", "😭", "😤", "😡", "🤬", "🤯", "😳", "🥵", "🥶", "😱", "😨", "🤔", "🫣", "🤭", "🫡",
    "🤫", "🫠", "😶", "😐", "😬", "🙄", "😯", "🥱", "😴", "🤤", "🤢", "🤮", "🤧", "😷", "🤒", "🤡", "💀", "👻", "👽", "🤖",
    "💩", "👎", "👌", "✌️", "🤞", "🤟", "🤙", "👏", "🙌", "🫶", "🙏", "💪", "👀", "🧠", "🧡", "💛", "💚", "💙", "💜", "🖤",
    "🤍", "💔", "💯", "✨", "⭐", "🎉", "🎂", "🏆", "⚽", "🎮", "🍕", "🍔", "🍟", "🌮", "🍝", "🥗", "🍜", "🍰", "🍫", "☕",
    "🥤", "📚", "✏️", "⏰", "💤", "✅", "❌", "❓", "❗", "🚀",
)

/** The first emoji in what was typed, whole (skin tones, flags and joined ones too); the backend checks it again. */
private fun firstEmoji(text: String): String? {
    val it = android.icu.text.BreakIterator.getCharacterInstance()
    it.setText(text)
    var start = it.first()
    var end = it.next()
    while (end != android.icu.text.BreakIterator.DONE) {
        val part = text.substring(start, end)
        val flag = part.codePointCount(0, part.length) == 2 && part.codePoints().allMatch { cp -> cp in 0x1F1E6..0x1F1FF }
        val symbol = Character.getType(part.codePointAt(0)) == Character.OTHER_SYMBOL.toInt() && part.codePointAt(0) !in 0x1F1E6..0x1F1FF
        if (flag || symbol || part.contains('⃣')) return part
        start = end
        end = it.next()
    }
    return null
}

/**
 * The emoji reactions under a comment: the most given ones and how many there are; a tap shows all
 * of them with their numbers and, under these, a row of six to choose from, behind the plus a whole
 * sheet and a field for one from the own keyboard. One each, anonymous as the hearts; choosing it
 * again takes it back.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EmojiReact(reactions: List<ApiReaction>, value: String?, own: DecorativeTone, onChange: (String?) -> Unit) {
    val colors = PokyhTheme.colors
    val c = strings().common
    var open by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    val total = reactions.sumOf { it.count }
    val pick = { emoji: String ->
        open = false
        onChange(emoji.takeIf { it != value })
    }
    Box {
        val fill = when {
            value != null -> own.fill
            total > 0 || open -> colors.cardAlt
            else -> Color.Transparent
        }
        Row(
            modifier = Modifier
                .height(32.dp)
                .clip(CircleShape)
                .background(fill)
                .clickable(onClickLabel = c.react) {
                    more = false
                    open = true
                }
                .semantics(mergeDescendants = true) { contentDescription = c.react }
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (total > 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    reactions.take(SHOWN).forEach { Text(it.emoji, fontSize = 15.sp, maxLines = 1) }
                }
                Text("$total", style = webText(13.5f, weight = FontWeight.SemiBold, tabular = true), color = if (value != null) own.ink else colors.textPrimary)
            } else {
                Icon(PokyhIcons.commentReact, contentDescription = null, tint = if (open) colors.textPrimary else colors.textTertiary, modifier = Modifier.size(17.dp))
            }
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = RoundedCornerShape(20.dp),
            containerColor = colors.card,
        ) {
            Column(Modifier.width(268.dp).padding(horizontal = 8.dp)) {
                if (total > 0) {
                    FlowRow(
                        modifier = Modifier.heightIn(max = 126.dp).verticalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        reactions.forEach { r ->
                            val mine = r.emoji == value
                            Row(
                                modifier = Modifier
                                    .height(36.dp)
                                    .clip(CircleShape)
                                    .background(if (mine) own.fill else colors.cardAlt)
                                    .clickable { pick(r.emoji) }
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(r.emoji, fontSize = 17.sp, maxLines = 1)
                                Text("${r.count}", style = webText(13.5f, weight = FontWeight.Bold, tabular = true), color = if (mine) own.ink else colors.textPrimary)
                            }
                        }
                    }
                    Box(Modifier.padding(vertical = 8.dp).fillMaxWidth().height(1.dp).background(colors.line))
                }
                Row {
                    QUICK.forEach { EmojiOption(it, it == value) { pick(it) } }
                    val turn by animateFloatAsState(if (more) 45f else 0f, label = "moreEmojis")
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (more) colors.cardAlt else Color.Transparent)
                            .clickable(onClickLabel = c.reactMore) { more = !more },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(PokyhIcons.commentMoreEmojis, contentDescription = c.reactMore, tint = if (more) colors.textPrimary else colors.textTertiary, modifier = Modifier.size(18.dp).rotate(turn))
                    }
                }
                if (more) {
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(14.dp)).background(colors.cardAlt).padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(c.reactOwn, style = webText(14f), color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        BasicTextField(
                            value = "",
                            onValueChange = { typed -> firstEmoji(typed)?.let(pick) },
                            singleLine = true,
                            textStyle = webText(16f).copy(color = colors.textPrimary),
                            cursorBrush = SolidColor(Brand.accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Column(Modifier.heightIn(max = 216.dp).verticalScroll(rememberScrollState())) {
                        MORE.chunked(7).forEach { row ->
                            Row { row.forEach { EmojiOption(it, it == value) { pick(it) } } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmojiOption(emoji: String, chosen: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(if (chosen) PokyhTheme.colors.cardAlt else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(emoji, fontSize = 20.sp, maxLines = 1)
    }
}
