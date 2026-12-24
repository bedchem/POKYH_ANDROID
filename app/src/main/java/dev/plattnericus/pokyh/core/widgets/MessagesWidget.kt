package dev.plattnericus.pokyh.core.widgets

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.ui.components.initialsOf
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.senderColor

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
        when (room()) {
            Room.Strip -> Tile(tone, route, data.owner, padding = 0.dp) {
                val first = data.recent.first()
                Row(GlanceModifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Face(first.sender, 42.dp)
                    Across(11.dp)
                    val count = data.unread.takeIf { it > 1 && size.width > 200.dp }
                    val words = size.width - 28.dp - 53.dp - (if (count != null) 46.dp else 0.dp)
                    Column(GlanceModifier.width(words)) {
                        Say(first.sender, 15f, tone.ink, if (first.read) 600 else 800, words)
                        Say(first.subject, 12.5f, tone.soft, 600, words)
                    }
                    if (count != null) {
                        Across(8.dp)
                        Pill(count.toString(), tone, fill = tone.ink, ink = tone.fill, width = 38.dp)
                    }
                }
            }
            Room.Small -> Tile(tone, route, data.owner) {
                val width = size.width - PAD * 2
                Column(GlanceModifier.fillMaxSize()) {
                    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Faces(data.recent.filter { !it.read || data.unread == 0 }, 34.dp, tone)
                        Spacer(GlanceModifier.defaultWeight())
                        Write(tone, data.owner)
                    }
                    Spacer(GlanceModifier.defaultWeight())
                    if (data.unread > 0) {
                        Say(data.unread.toString(), 42f, tone.ink, 800, width)
                        Say(t.unreadWord(data.unread), 13.5f, tone.soft, 700, width)
                    } else {
                        SayFitting(t.allRead, listOf(22f, 19f, 17f), tone.ink, 800, width, lines = 2)
                    }
                }
            }
            else -> Tile(tone, route, data.owner, padding = 8.dp) {
                val width = size.width - 16.dp
                Column(GlanceModifier.fillMaxSize()) {
                    Box(GlanceModifier.padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 8.dp)) {
                        val title = if (data.unread > 0) t.unread(data.unread) else t.messages
                        Head(title, tone, width - 12.dp, endWidth = 36.dp) { Write(tone, data.owner) }
                    }
                    Panel(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                        LazyColumn(GlanceModifier.fillMaxSize()) {
                            items(data.recent, itemId = { it.id.toLong() }) { message ->
                                Row(
                                    GlanceModifier.fillMaxWidth().padding(vertical = 5.dp).opens(PokyhDestinations.messageDetail(message.id, reply = true), data.owner),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Face(message.sender, 34.dp)
                                    Across(10.dp)
                                    val words = width - 20.dp - 44.dp - 16.dp
                                    Column(GlanceModifier.width(words)) {
                                        Say(message.sender, 14f, tone.ink, if (message.read) 600 else 800, words)
                                        Say(message.subject, 12f, tone.soft, 500, words)
                                    }
                                    if (!message.read) {
                                        Spacer(GlanceModifier.defaultWeight())
                                        Box(GlanceModifier.size(8.dp).filled(tone.ink, 4.dp)) {}
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

class MessagesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MessagesWidget()
}

@Composable
private fun Write(tone: Tone, owner: String) =
    Round(PokyhIcons.edit, tone, 36.dp, GlanceModifier.opens(PokyhDestinations.messagesCompose(), owner), says = I18n.s.widget.write, fill = tone.ink, ink = tone.fill)

/** Somebody's initials in their own colour, as in the inbox. */
@Composable
internal fun Face(name: String, size: Dp, modifier: GlanceModifier = GlanceModifier) {
    val color = senderColor(name)
    Box(modifier.size(size).filled(Hue(lerp(color, Color.White, 0.72f), lerp(color, Color.Black, 0.35f)), size / 2), contentAlignment = Alignment.Center) {
        Say(initialsOf(name), size.value * 0.36f, Hue(lerp(color, Color.Black, 0.35f), lerp(color, Color.White, 0.72f)), 800, size, silent = true)
    }
}

/** Up to three people, one behind the other. */
@Composable
private fun Faces(messages: List<MessageSnapshot>, size: Dp, tone: Tone) {
    val people = messages.map { it.sender }.distinct().take(3)
    val step = size * 0.66f
    Box(GlanceModifier.width(step * (people.size - 1).coerceAtLeast(0) + size + 4.dp)) {
        people.forEachIndexed { i, name ->
            // A rim in the tile's colour sets each apart from the one behind.
            Box(GlanceModifier.padding(start = step * i)) { Box(GlanceModifier.size(size + 4.dp).filled(tone.fill, size / 2 + 2.dp), contentAlignment = Alignment.Center) { Face(name, size) } }
        }
    }
}
