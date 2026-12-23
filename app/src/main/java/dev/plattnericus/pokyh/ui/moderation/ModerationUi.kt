package dev.plattnericus.pokyh.ui.moderation

import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.i18n.ModerationStrings
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.data.model.ApiMeasure
import dev.plattnericus.pokyh.data.network.Config
import dev.plattnericus.pokyh.state.ModerationState
import dev.plattnericus.pokyh.ui.components.PokyhPrimaryButton
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.webText
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.delay

// The account's side of moderation, as on the website (pokyh-frontend components/moderation/):
// a popup per measure that it confirms once (on every device), a banner while a mute or ban
// runs, the comment field that stays shut, a refused write explained, and the history.

/** How long a notice stays on screen before it can be confirmed. */
private const val MIN_VIEW_MS = 2000L

/** Colours of a measure: a warning amber, a mute the accent, a ban red. */
internal data class MeasureLook(val icon: ImageVector, val ink: Color, val wash: Color)

@Composable
internal fun lookOf(kind: String): MeasureLook {
    val colors = PokyhTheme.colors
    return when (kind) {
        "ban" -> MeasureLook(PokyhIcons.moderationBan, colors.dangerText, Brand.danger.copy(alpha = 0.14f))
        "mute" -> MeasureLook(PokyhIcons.moderationMute, colors.accentText, Brand.accent.copy(alpha = 0.14f))
        else -> MeasureLook(PokyhIcons.moderationWarn, if (colors.isDark) Color(0xFFFBBF24) else Color(0xFFA15C07), Brand.warning.copy(alpha = 0.18f))
    }
}

internal fun epochOf(iso: String?): Long? = iso?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

internal fun dateOf(iso: String): String {
    val ms = epochOf(iso) ?: return iso
    return DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withLocale(I18n.lang.value.locale)
        .format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))
}

internal fun ModerationStrings.untilText(measure: ApiMeasure): String =
    measure.until?.let { until(dateOf(it)) } ?: untilLifted

internal fun ModerationStrings.leftOf(measure: ApiMeasure, now: Long): String {
    val end = epochOf(measure.until) ?: return left(null)
    return left(((end - now).coerceAtLeast(0) + 59_999) / 60_000)
}

/** The clock of the server, moving on every [everyMs] while composed. */
@Composable
internal fun rememberServerNow(everyMs: Long = 15_000): Long {
    var now by remember { mutableLongStateOf(ModerationState.nowOnServer()) }
    LaunchedEffect(everyMs) {
        while (true) {
            delay(everyMs)
            now = ModerationState.nowOnServer()
        }
    }
    return now
}

/**
 * Over every screen while signed in: the notices one after the other, and a refused write
 * explained. Follows the standing while the app is in the foreground.
 */
@Composable
fun ModerationHost(viewModel: ModerationViewModel = hiltViewModel()) {
    val standing by viewModel.standing.collectAsStateWithLifecycle()
    val refusal by viewModel.refusal.collectAsStateWithLifecycle()
    var confirmed by remember { mutableIntStateOf(0) }

    LifecycleStartEffect(Unit) {
        viewModel.start()
        onStopOrDispose { viewModel.stop() }
    }

    val notice = standing?.notices?.firstOrNull()
    if (notice == null && confirmed != 0) confirmed = 0
    when {
        notice != null -> NoticeDialog(
            measure = notice,
            step = confirmed + 1,
            total = confirmed + (standing?.notices?.size ?: 1),
            onConfirm = {
                confirmed += 1
                viewModel.dismissRefusal()
                viewModel.confirm(notice.id)
            },
        )
        refusal != null -> RefusalDialog(refusal!!, onClose = viewModel::dismissRefusal)
    }
}

@Composable
private fun NoticeDialog(measure: ApiMeasure, step: Int, total: Int, onConfirm: () -> Unit) {
    val m = strings().moderation
    val lang by I18n.lang.collectAsStateWithLifecycle()
    val colors = PokyhTheme.colors
    val look = lookOf(measure.kind)
    val uriHandler = LocalUriHandler.current
    val now = rememberServerNow()
    var seconds by remember(measure.id) { mutableIntStateOf(((MIN_VIEW_MS + 999) / 1000).toInt()) }
    val pop = remember(measure.id) { Animatable(0.6f) }
    LaunchedEffect(measure.id) {
        pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    LaunchedEffect(measure.id) {
        while (seconds > 0) {
            delay(1000)
            seconds -= 1
        }
    }
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.86f).dp

    Dialog(
        // Only "Verstanden" closes it: a moderator's notice is read, not swiped away.
        onDismissRequest = {},
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false, dismissOnClickOutside = false),
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = PokyhSpacing.xl)
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .background(colors.card, RoundedCornerShape(28.dp)),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 22.dp, end = 22.dp, top = 26.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(72.dp).scale(pop.value).background(look.wash, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(look.icon, contentDescription = null, tint = look.ink, modifier = Modifier.size(36.dp))
                }
                Spacer(Modifier.size(14.dp))
                Text(m.label.uppercase(lang.locale), style = webText(12.5f, weight = FontWeight.Bold, tracking = 0.08f), color = colors.textTertiary)
                Text(
                    m.title(measure.kind),
                    style = webText(23f, line = 1.2f, weight = FontWeight.ExtraBold, tracking = -0.03f),
                    color = colors.textPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Assertive },
                )
                Text(
                    if (measure.kind == "warn") m.byModerator else m.untilText(measure) + (if (measure.until != null) " · ${m.leftOf(measure, now)}" else ""),
                    style = webText(14f),
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 6.dp),
                )
                ReasonCard(measure, m, look, Modifier.padding(top = 18.dp))
                measure.comment?.let { c ->
                    Row(
                        Modifier.padding(top = 10.dp).fillMaxWidth().border(1.dp, colors.line, RoundedCornerShape(18.dp)).padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(PokyhIcons.moderationQuote, contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(16.dp).padding(top = 2.dp))
                        Column(Modifier.weight(1f)) {
                            Text(m.commentLabel + if (c.context.isNotBlank()) " · ${c.context}" else "", style = webText(12.5f, weight = FontWeight.SemiBold), color = colors.textTertiary)
                            Text(c.body, style = webText(14.5f, line = 1.45f).copy(fontStyle = FontStyle.Italic), color = colors.textSecondary, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
                Column(Modifier.padding(top = 14.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Bullet(m.effect(measure.kind), look.ink)
                    Bullet(if (measure.kind == "warn") m.warnNext else m.stillAllowed, colors.textTertiary)
                }
                Text(
                    m.rules + " ↗",
                    style = webText(13.5f, weight = FontWeight.SemiBold),
                    color = colors.accentText,
                    modifier = Modifier
                        .padding(top = 14.dp)
                        .clickable { runCatching { uriHandler.openUri(Config.Site.terms) } }
                        .padding(6.dp),
                )
            }
            Box(Modifier.fillMaxWidth().height1().background(colors.line))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (total > 1) Text(m.step(step, total), style = webText(13f, weight = FontWeight.SemiBold, tabular = true), color = colors.textTertiary)
                Spacer(Modifier.weight(1f))
                PokyhPrimaryButton(
                    text = if (seconds > 0) m.understoodIn(seconds) else m.understood,
                    onClick = onConfirm,
                    enabled = seconds <= 0,
                    icon = PokyhIcons.check,
                    modifier = Modifier.width(170.dp),
                )
            }
        }
    }
}

private fun Modifier.height1(): Modifier = this.then(Modifier.heightIn(min = 1.dp, max = 1.dp))

@Composable
private fun Bullet(text: String, dot: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.padding(top = 8.dp).size(6.dp).background(dot, CircleShape))
        Text(text, style = webText(14f, line = 1.5f), color = PokyhTheme.colors.textSecondary)
    }
}

@Composable
private fun ReasonCard(measure: ApiMeasure, m: ModerationStrings, look: MeasureLook, modifier: Modifier = Modifier) {
    val lang by I18n.lang.collectAsStateWithLifecycle()
    Column(modifier.fillMaxWidth().background(PokyhTheme.colors.cardAlt, RoundedCornerShape(20.dp)).padding(16.dp)) {
        Text(m.category(measure.category).uppercase(lang.locale), style = webText(12f, weight = FontWeight.Bold, tracking = 0.06f), color = look.ink)
        Text(measure.reason, style = webText(15.5f, line = 1.5f), color = PokyhTheme.colors.textPrimary, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun RefusalDialog(refusal: ModerationState.Refusal, onClose: () -> Unit) {
    val m = strings().moderation
    val colors = PokyhTheme.colors
    val look = lookOf(if (refusal.banned) "ban" else "mute")
    val now = rememberServerNow()
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(horizontal = PokyhSpacing.xl).widthIn(max = 560.dp).fillMaxWidth().background(colors.card, RoundedCornerShape(28.dp)).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(22.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).background(look.wash, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(look.icon, contentDescription = null, tint = look.ink, modifier = Modifier.size(24.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(if (refusal.banned) m.refusedBanned else m.refusedMuted, style = webText(17f, line = 1.3f, weight = FontWeight.ExtraBold), color = colors.textPrimary)
                    refusal.measure?.let { Text(m.untilText(it) + (if (it.until != null) " · ${m.leftOf(it, now)}" else ""), style = webText(13.5f), color = colors.textSecondary, modifier = Modifier.padding(top = 2.dp)) }
                }
            }
            refusal.measure?.let { ReasonCard(it, m, look, Modifier.padding(top = 16.dp)) }
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.End) {
                PokyhPrimaryButton(text = m.ok, onClick = onClose, modifier = Modifier.width(120.dp))
            }
        }
    }
}

/** While a mute or ban runs: a slim bar with what runs and for how long; a tap shows the reason. */
@Composable
fun ModerationBanner(modifier: Modifier = Modifier) {
    val standing by ModerationState.standing.collectAsStateWithLifecycle()
    val now = rememberServerNow()
    val measure = ModerationState.restriction(standing, now) ?: return
    val m = strings().moderation
    val look = lookOf(measure.kind)
    var open by remember { mutableStateOf(false) }
    Row(
        modifier
            .fillMaxWidth()
            .background(look.wash, RoundedCornerShape(18.dp))
            .clickable { open = true }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(look.icon, contentDescription = null, tint = look.ink, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(if (measure.kind == "ban") m.bannedBanner else m.mutedBanner, style = webText(15f, line = 1.25f, weight = FontWeight.Bold), color = look.ink)
            Text("${m.leftOf(measure, now)} · ${m.category(measure.category)}", style = webText(13f, weight = FontWeight.SemiBold), color = look.ink.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(PokyhIcons.chevronRight, contentDescription = null, tint = look.ink, modifier = Modifier.size(16.dp))
    }
    if (open) {
        RefusalLikeDetails(measure, onClose = { open = false })
    }
}

@Composable
private fun RefusalLikeDetails(measure: ApiMeasure, onClose: () -> Unit) {
    val m = strings().moderation
    val colors = PokyhTheme.colors
    val look = lookOf(measure.kind)
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.padding(horizontal = PokyhSpacing.xl).widthIn(max = 560.dp).fillMaxWidth().background(colors.card, RoundedCornerShape(28.dp)).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(22.dp)) {
            Text(m.title(measure.kind), style = webText(20f, line = 1.25f, weight = FontWeight.ExtraBold), color = colors.textPrimary)
            Text(m.untilText(measure), style = webText(14f), color = colors.textSecondary, modifier = Modifier.padding(top = 4.dp))
            ReasonCard(measure, m, look, Modifier.padding(top = 16.dp))
            Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Bullet(m.effect(measure.kind), look.ink)
                Bullet(m.stillAllowed, colors.textTertiary)
            }
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.End) {
                PokyhPrimaryButton(text = m.ok, onClick = onClose, modifier = Modifier.width(120.dp))
            }
        }
    }
}

/** Instead of the comment field while a mute or ban runs. */
@Composable
fun CommentComposerLocked(measure: ApiMeasure, modifier: Modifier = Modifier) {
    val m = strings().moderation
    val look = lookOf(measure.kind)
    val now = rememberServerNow()
    Row(
        modifier.fillMaxWidth().background(look.wash, RoundedCornerShape(22.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(look.icon, contentDescription = null, tint = look.ink, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(if (measure.kind == "ban") m.composerBanned else m.composerMuted, style = webText(14.5f, line = 1.35f, weight = FontWeight.SemiBold), color = look.ink)
            Text(m.leftOf(measure, now), style = webText(13f, weight = FontWeight.SemiBold), color = look.ink.copy(alpha = 0.8f))
        }
    }
}

/** The settings: what moderators decided in the last 180 days. */
@Composable
fun ModerationHistory(modifier: Modifier = Modifier) {
    val standing by ModerationState.standing.collectAsStateWithLifecycle()
    val s = standing ?: return
    val m = strings().moderation
    val colors = PokyhTheme.colors
    val now = rememberServerNow()
    var all by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(m.historyTitle, style = webText(16.5f, weight = FontWeight.Bold, tracking = -0.015f), color = colors.textPrimary)
        Text(if (s.history.isEmpty()) m.historyEmpty else m.historyHint, style = webText(14f, line = 1.5f), color = colors.textSecondary)
        val shown = if (all) s.history else s.history.take(3)
        shown.forEach { item ->
            val look = lookOf(item.kind)
            val state = when {
                item.active -> "${m.running} · ${m.leftOf(item, now)}"
                item.liftedAt != null -> m.lifted
                item.kind == "warn" -> if (item.seen) m.confirmed else ""
                else -> m.ended
            }
            Row(
                Modifier.fillMaxWidth().background(colors.cardAlt, RoundedCornerShape(16.dp)).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(36.dp).background(look.wash, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(look.icon, contentDescription = null, tint = look.ink, modifier = Modifier.size(18.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text("${m.kindLabel(item.kind)} · ${m.category(item.category)}", style = webText(14.5f, line = 1.3f, weight = FontWeight.Bold), color = colors.textPrimary)
                    Text(dateOf(item.createdAt) + if (state.isNotEmpty()) " · $state" else "", style = webText(12.5f), color = colors.textTertiary)
                    Text(item.reason, style = webText(13.5f, line = 1.45f), color = colors.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
        if (s.history.size > 3) {
            Text(
                if (all) "–" else "+ ${s.history.size - 3}",
                style = webText(13.5f, weight = FontWeight.Bold),
                color = colors.accentText,
                modifier = Modifier.clickable { all = !all }.padding(vertical = 6.dp),
            )
        }
    }
}
