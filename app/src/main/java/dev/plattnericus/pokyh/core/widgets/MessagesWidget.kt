package dev.plattnericus.pokyh.core.widgets

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.senderColor
import kotlinx.coroutines.flow.first

/** How many messages wait and from whom, each a tap away, and one to write a new one. */
class MessagesWidget : PokyhWidget<MessagesSnapshot>() {
    override suspend fun read(bridge: WidgetDataBridge) = bridge.readMessages()
    override fun ownerOf(data: MessagesSnapshot) = data.owner

    @Composable
    override fun Content(data: MessagesSnapshot, now: Long) {
        val size = LocalSize.current
        val t = I18n.s.widget
        val tone = Tones.blush
        val route = PokyhDestinations.MESSAGES
        if (data.generatedAtEpochMs == 0L) return NeverOpened(tone, route)
        if (data.recent.isEmpty()) return Quiet(t.noMessages, tone, route, data.owner, Poses.calm)
        val note = if (data.unread > 0) t.unread(data.unread) else t.allRead
        val write = Press(t.write, PokyhDestinations.messagesCompose(), data.owner)
        when (room()) {
            Room.Strip -> Surface(tone, route, data.owner) {
                val first = data.recent.first()
                val face = minOf(40.dp, size.height - 14.dp)
                val more = data.unread.takeIf { it > 1 && size.width > 200.dp }?.toString()
                val pill = more?.let { pillWidth(it) + 8.dp } ?: 0.dp
                Strip(size, start = face + 11.dp + pill) { words ->
                    Face(first.sender, face)
                    Across(11.dp)
                    Two(first.subject, first.sender, tone.ink, tone.soft, words, size.height - 6.dp, size = 15f, weight = if (first.read) 600 else 800)
                    if (more != null) {
                        Across(8.dp)
                        Pill(more, tone.button, tone.ink, pill)
                    }
                }
            }
            Room.Small -> Surface(tone, route, data.owner) {
                AppTile(t.messages, note, tone, size, PokyhIcons.edit, write) { room ->
                    Faces(data.recent.filter { !it.read || data.unread == 0 }, minOf(34.dp, room.height), room.width, tone)
                }
            }
            else -> Surface(Tones.card, route, data.owner) {
                Column(GlanceModifier.fillMaxSize()) {
                    Head(t.messages, note, size.width) { Round(PokyhIcons.edit, Tones.periwinkle.fill, Tones.periwinkle.ink, write) }
                    Rows(data.recent, { it.id.toLong() }, size.height - headHigh(true) - EDGE, 48.dp, 60.dp) { message, each -> Line(message, size.width, each, data.owner) }
                }
            }
        }
    }
}

class MessagesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MessagesWidget()
}

/** A row of the inbox: who with the dot of an unread one, what it is about, and the sender. */
@Composable
private fun Line(message: MessageSnapshot, width: Dp, height: Dp, owner: String) {
    val face = 36.dp
    val words = width - PAD * 2 - face - 12.dp
    Row(
        GlanceModifier.fillMaxSize().padding(horizontal = PAD).opens(PokyhDestinations.messageDetail(message.id, reply = true), owner),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(GlanceModifier.size(face), contentAlignment = Alignment.TopEnd) {
            Face(message.sender, face)
            if (!message.read) Box(GlanceModifier.size(9.dp).filled(Tones.accent, 4.5.dp)) {}
        }
        Across(12.dp)
        Two(message.subject, message.sender, Tones.card.ink, Tones.card.soft, words, height, weight = if (message.read) 500 else 700)
    }
}

/** Somebody's letter on their own colour, as in the inbox. */
@Composable
internal fun Face(name: String, size: Dp) {
    Box(GlanceModifier.size(size).filled(same(senderColor(name)), size / 2), contentAlignment = Alignment.Center) {
        Say(name.trim().take(1).uppercase().ifEmpty { "?" }, size.value * 0.40f, same(Color.White), 700, size, silent = true)
    }
}

/** Who wrote, as many as fit beside each other: a little of each under the next, never its letter. */
@Composable
private fun Faces(messages: List<MessageSnapshot>, size: Dp, width: Dp, tone: Tone) {
    val rim = 2.dp
    val whole = size + rim * 2
    val step = size * 0.74f
    val people = messages.map { it.sender }.distinct().take(((width - whole) / step).toInt().coerceIn(0, 2) + 1)
    Box(GlanceModifier.width(step * (people.size - 1) + whole).height(whole)) {
        people.forEachIndexed { i, name ->
            // A rim in the tile's colour sets each apart from the one under it.
            Box(GlanceModifier.padding(start = step * i)) { Box(GlanceModifier.size(whole).filled(tone.fill, whole / 2), contentAlignment = Alignment.Center) { Face(name, size) } }
        }
    }
}
