package dev.plattnericus.pokyh.ui.components

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import dev.plattnericus.pokyh.ui.theme.pressable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.animation.core.spring
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.plattnericus.pokyh.ui.clean.CleanArt
import dev.plattnericus.pokyh.ui.clean.cleanIcon
import dev.plattnericus.pokyh.ui.pixel.PixelArt
import dev.plattnericus.pokyh.ui.pixel.PixelIconName
import dev.plattnericus.pokyh.ui.pixel.iconScene
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.DecorativeTone
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.pressHighlight
import dev.plattnericus.pokyh.ui.theme.rememberHaptics

// The settings and the profile: rows on a card like everywhere else in the app, a group's name
// above it. A row's control is below its text on phones and beside it from 640dp on. The buttons,
// the switch and the segmented control are the web's recipes, not Material's.

/** The web's `sm:` breakpoint: title and control side by side from here on. */
@Composable
private fun wide(): Boolean = LocalConfiguration.current.screenWidthDp >= 640

/** The type of these pages, in the web's sizes. */
object SettingsType {
    /** A group's name: 22px, extra bold. */
    val groupTitle: TextStyle = PokyhType.body.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.035).em)
    val rowTitle: TextStyle = PokyhType.body.copy(fontSize = 16.5.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.015).em)
    val rowHint: TextStyle = PokyhType.body.copy(fontSize = 14.sp, lineHeight = 20.sp)
    val rowValue: TextStyle = PokyhType.body.copy(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
}

/** A group: its name, then its rows on a card. */
@Composable
fun SettingsGroup(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        PokyhSectionHeader(title)
        Spacer(Modifier.height(PokyhSpacing.headerContent))
        SettingsCard(content = content)
    }
}

/** The card the rows stand on. */
@Composable
fun SettingsCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    PokyhCard(modifier, padding = 0.dp) { Column(Modifier.fillMaxWidth().padding(vertical = PokyhSpacing.sm), content = content) }
}

/** The title of the setting a control belongs to. */
private val LocalSettingName = compositionLocalOf<String?> { null }

/** A row's own room: the card's inset at the sides, and enough above and below to stand apart without a line. */
private val RowPadding = PaddingValues(horizontal = PokyhSpacing.card, vertical = 14.dp)

/**
 * A setting: its title (red for signing out), a hint under it, and its control — below the text
 * on phones, beside it on wide screens; [inline] keeps it beside the title on phones too: a switch,
 * or with [value] a text (an ID), which then takes all the room the title leaves. [alert] is a line in red under the hint (a save that failed).
 */
@Composable
fun SettingsItem(
    title: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    danger: Boolean = false,
    inline: Boolean = false,
    value: Boolean = false,
    alert: String? = null,
    control: (@Composable () -> Unit)? = null,
) {
    val colors = PokyhTheme.colors
    val text: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            Text(title, style = SettingsType.rowTitle, color = if (danger) colors.dangerText else colors.textPrimary)
            if (hint != null) {
                Spacer(Modifier.height(4.dp))
                Text(hint, style = SettingsType.rowHint, color = colors.textSecondary)
            }
            if (alert != null) {
                Spacer(Modifier.height(4.dp))
                Text(alert, style = SettingsType.rowHint.copy(fontWeight = FontWeight.SemiBold), color = colors.dangerText)
            }
        }
    }
    Column(modifier.fillMaxWidth()) {
        if (control == null) {
            text(Modifier.fillMaxWidth().padding(RowPadding))
        } else if (inline || wide()) {
            Row(
                Modifier.fillMaxWidth().padding(RowPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (inline && !wide()) 16.dp else 32.dp),
            ) {
                // A switch keeps its size and the text wraps beside it: measured first, a hint longer
                // than a line used to take the whole row and leave the switch no width at all.
                text(if (value) Modifier else Modifier.weight(1f))
                Box(if (value) Modifier.weight(1f, fill = false).fillMaxWidth().wrapEnd() else Modifier) { CompositionLocalProvider(LocalSettingName provides title, content = control) }
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(RowPadding), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                text(Modifier.fillMaxWidth())
                CompositionLocalProvider(LocalSettingName provides title, content = control)
            }
        }
    }
}

/** Puts a narrower child at the end of the space it has (an inline value, right-aligned). */
private fun Modifier.wrapEnd(): Modifier = this.then(Modifier.layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minWidth = 0))
    val w = if (constraints.hasBoundedWidth) constraints.maxWidth else p.width
    layout(w, p.height) { p.place(w - p.width, 0) }
})

/** What a pressed row fills: rounded, inside the card's edge. */
@Composable
private fun Modifier.rowPress(source: MutableInteractionSource, onClick: () -> Unit): Modifier = this
    .padding(horizontal = PokyhSpacing.sm)
    .clip(PokyhShapes.lg)
    .pressHighlight(source, PokyhShapes.lg)
    .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
    .padding(horizontal = PokyhSpacing.md, vertical = 14.dp)

/**
 * A row that leads somewhere: its title and hint, a caret (or an arrow out, for a page outside
 * the app). Pressed, a soft fill comes up behind it.
 */
@Composable
fun SettingsLinkItem(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    external: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = PokyhTheme.colors
    val source = remember { MutableInteractionSource() }
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.rowPress(source, onClick),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.lg),
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = SettingsType.rowTitle, color = colors.textPrimary)
                if (hint != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(hint, style = SettingsType.rowHint, color = colors.textSecondary)
                }
            }
            if (trailing != null) trailing()
            Icon(
                if (external) PokyhIcons.openTile else PokyhIcons.sectionOpen,
                contentDescription = null,
                tint = colors.textTertiary,
                modifier = Modifier.size(if (external) 18.dp else 13.dp),
            )
        }
    }
}

/** A row that unfolds what is behind it in place; its caret turns. */
@Composable
fun SettingsFoldItem(title: String, open: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = PokyhTheme.colors
    val source = remember { MutableInteractionSource() }
    val turn = animateFloatAsState(if (open) 90f else 0f, tween(200), label = "foldCaret")
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().rowPress(source, onToggle), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = SettingsType.rowTitle, color = colors.textPrimary, modifier = Modifier.weight(1f))
            Icon(PokyhIcons.sectionOpen, contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(13.dp).graphicsLayer { rotationZ = turn.value })
        }
        AnimatedVisibility(open, enter = expandVertically(tween(220)) + fadeIn(tween(220)), exit = shrinkVertically(tween(180)) + fadeOut(tween(120))) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}

/**
 * A place to go to: its icon, its name, and under it what is there or how it is set right now; with
 * [count] how much is waiting. Schule and the settings are made of these.
 */
@Composable
fun PlaceRow(icon: ImageVector, title: String, info: String?, modifier: Modifier = Modifier, count: Int = 0, onClick: () -> Unit) {
    val colors = PokyhTheme.colors
    val source = remember { MutableInteractionSource() }
    Row(
        modifier
            .fillMaxWidth()
            .clip(PokyhShapes.lg)
            .pressHighlight(source, PokyhShapes.lg)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .padding(PokyhSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.lg),
    ) {
        Icon(icon, contentDescription = null, tint = colors.textPrimary, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PokyhSpacing.xxs)) {
            Text(title, style = PokyhType.headline.copy(fontWeight = FontWeight.Bold), color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (info != null) Text(info, style = PokyhType.footnote, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (count > 0) {
            val tone = PokyhDecorative.periwinkle(colors.isDark)
            Text(
                if (count > 99) "99+" else count.toString(),
                style = PokyhType.footnote.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                color = tone.ink,
                modifier = Modifier.background(tone.fill, PokyhShapes.pill).padding(horizontal = 9.dp, vertical = 2.dp),
            )
        }
        Icon(PokyhIcons.sectionOpen, contentDescription = null, tint = colors.textTertiary, modifier = Modifier.size(13.dp))
    }
}

/** A small icon in the art style chosen (the web's `PixelIcon`, 48px; the pixel one at three times its size). */
@Composable
fun PixelIcon(name: PixelIconName, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    ArtSwitch(
        modifier.size(size),
        pixel = { PixelArt(scene = iconScene(name), modifier = Modifier.size(size), animate = false) },
        clean = { CleanArt(cleanIcon(name), Modifier.size(size)) },
    )
}

/** A state in a pill of one of the four tones: "Fehlt", "Empfohlen", "An". */
@Composable
fun StatusPill(text: String, tone: DecorativeTone, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(
        modifier.height(28.dp).clip(CircleShape).background(tone.fill).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = tone.ink, modifier = Modifier.size(14.dp))
        Text(text, style = PokyhType.body.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold), color = tone.ink, maxLines = 1)
    }
}

/** "Eingeschaltet", "Gelöscht": a done state where the button was, in sage with a tick (14px type). */
@Composable
fun DonePill(text: String, modifier: Modifier = Modifier) {
    val tone = PokyhDecorative.sage(PokyhTheme.colors.isDark)
    Row(
        modifier.clip(CircleShape).background(tone.fill).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(PokyhIcons.check, contentDescription = null, tint = tone.ink, modifier = Modifier.size(15.dp))
        Text(text, style = PokyhType.body.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold), color = tone.ink, maxLines = 1)
    }
}

/**
 * One of the rows at the top of Konto & Sicherheit: what the account has (its e-mail address,
 * password, two-factor sign-in, devices), its pixel icon on the left, the actions under the text
 * on phones and beside it on wide screens. A row where something wants doing ([highlight]: no
 * e-mail address, two-factor sign-in off) keeps the web's accent outline.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SecurityRow(
    icon: PixelIconName,
    title: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    hint: String? = null,
    highlight: Boolean = false,
    status: (@Composable () -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = PokyhTheme.colors
    val shape = PokyhShapes.lg
    Column(modifier.fillMaxWidth()) {
        Row(
            if (highlight) {
                Modifier.fillMaxWidth().padding(horizontal = PokyhSpacing.sm, vertical = 6.dp).border(2.dp, Brand.accent, shape).padding(horizontal = PokyhSpacing.md, vertical = 14.dp)
            } else {
                Modifier.fillMaxWidth().padding(RowPadding)
            },
            horizontalArrangement = Arrangement.spacedBy(if (wide()) 20.dp else 16.dp),
        ) {
            PixelIcon(icon)
            val body: @Composable (Modifier) -> Unit = { m ->
                Column(m) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(title, style = SettingsType.rowTitle, color = colors.textPrimary)
                        if (status != null) status()
                    }
                    if (value != null) {
                        Spacer(Modifier.height(2.dp))
                        Text(value, style = SettingsType.rowValue, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (hint != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(hint, style = SettingsType.rowHint, color = colors.textSecondary)
                    }
                }
            }
            val buttons: @Composable () -> Unit = {
                if (actions != null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        actions()
                    }
                }
            }
            if (wide()) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    body(Modifier.weight(1f))
                    buttons()
                }
            } else {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    body(Modifier.fillMaxWidth())
                    if (actions != null) buttons()
                }
            }
        }
    }
}

/** The web's button recipes (components/ui/Button.tsx). */
enum class WebButtonVariant { Primary, Tone, Quiet, Danger }

/**
 * A button within a page: flat and round like every other one. [small] is the web's `sm` (36dp high), else `md` (44dp).
 */
@Composable
fun WebButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: WebButtonVariant = WebButtonVariant.Primary,
    icon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    loading: Boolean = false,
    enabled: Boolean = true,
    small: Boolean = false,
) {
    val colors = PokyhTheme.colors
    val dark = colors.isDark
    val (container, content) = when (variant) {
        WebButtonVariant.Primary -> Brand.accent to Brand.onAccent
        WebButtonVariant.Tone -> PokyhDecorative.periwinkle(dark).let { it.fill to it.ink }
        WebButtonVariant.Quiet -> colors.cardAlt to colors.textPrimary
        WebButtonVariant.Danger -> Brand.danger.copy(alpha = 0.13f) to colors.dangerText
    }
    val source = remember { MutableInteractionSource() }
    val shape = PokyhShapes.pill
    Row(
        modifier
            // Higher where the words need a second line (a small phone, large text).
            .heightIn(min = if (small) 36.dp else 44.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .pressable(source)
            .clip(shape)
            .background(container)
            .pressHighlight(source, shape)
            .clickable(interactionSource = source, indication = null, enabled = enabled && !loading, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (small) 14.dp else 20.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        if (loading) {
            BrandSpinner(color = content, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(17.dp))
        }
        Text(
            text,
            style = PokyhType.body.copy(fontSize = if (small) 14.sp else 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.01).em),
            color = content,
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (trailingIcon != null) Icon(trailingIcon, contentDescription = null, tint = content, modifier = Modifier.size(17.dp))
    }
}

/**
 * The two answers to a question that takes something away, as wide as the dialog and as on the web:
 * leaving it on the left, doing it on the right. Under each other where the words don't fit beside
 * each other (a small phone, large text).
 */
@Composable
fun AnswerRow(
    cancel: String,
    onCancel: () -> Unit,
    confirm: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    loading: Boolean = false,
    enabled: Boolean = true,
) {
    Layout(
        content = {
            WebButton(cancel, onClick = onCancel, variant = WebButtonVariant.Quiet, enabled = !loading)
            WebButton(confirm, onClick = onConfirm, variant = WebButtonVariant.Danger, icon = icon, loading = loading, enabled = enabled)
        },
        modifier = modifier.fillMaxWidth(),
    ) { (leave, act), constraints ->
        val gap = 8.dp.roundToPx()
        val width = constraints.maxWidth
        val half = (width - gap) / 2
        val leaveNeeds = leave.maxIntrinsicWidth(Constraints.Infinity)
        val actNeeds = act.maxIntrinsicWidth(Constraints.Infinity)
        if (leaveNeeds + gap + actNeeds > width) {
            val top = leave.measure(Constraints.fixedWidth(width))
            val bottom = act.measure(Constraints.fixedWidth(width))
            layout(width, top.height + gap + bottom.height) {
                top.place(0, 0)
                bottom.place(0, top.height + gap)
            }
        } else {
            // Halves, unless one of them needs more than that.
            val leaveWidth = if (leaveNeeds > half) leaveNeeds else minOf(half, width - gap - actNeeds)
            val left = leave.measure(Constraints.fixedWidth(leaveWidth))
            val right = act.measure(Constraints.fixedWidth(width - gap - leaveWidth))
            layout(width, maxOf(left.height, right.height)) {
                left.placeRelative(0, 0)
                right.placeRelative(leaveWidth + gap, 0)
            }
        }
    }
}

/** The switch: 50 × 30, the accent when on. Held, its knob stretches towards the other side; let go, it slides there. */
@Composable
fun WebSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** What it switches, for who can't see the row: its setting's title by itself. */
    name: String? = LocalSettingName.current,
) {
    val colors = PokyhTheme.colors
    val haptics = rememberHaptics()
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val track by animateColorAsState(if (checked) Brand.accent else colors.textPrimary.copy(alpha = 0.18f), tween(200), label = "switchTrack")
    val at by animateFloatAsState(if (checked) 1f else 0f, spring(dampingRatio = 0.85f, stiffness = 700f), label = "switchKnob")
    val held by animateFloatAsState(if (pressed) 1f else 0f, spring(dampingRatio = 1f, stiffness = 900f), label = "switchHeld")
    Box(
        modifier
            .size(width = 50.dp, height = 30.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(CircleShape)
            .drawBehind { drawRect(track) }
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, interactionSource = source, indication = null) { haptics.toggled(it); onCheckedChange(it) }
            .semantics { if (name != null) contentDescription = name }
            .drawBehind {
                val inset = 3.dp.toPx()
                val height = size.height - 2 * inset
                val width = height + 6.dp.toPx() * held
                val x = inset + (size.width - 2 * inset - width) * at
                val corner = CornerRadius(height / 2)
                drawRoundRect(Color.Black.copy(alpha = 0.10f), Offset(x, inset + 1.dp.toPx()), Size(width, height), corner)
                drawRoundRect(Color.White, Offset(x, inset), Size(width, height), corner)
            },
    )
}

/** One of a few choices, small enough for a setting. */
@Composable
fun <T> WebSegmented(value: T, options: List<Pair<T, String>>, onChange: (T) -> Unit, modifier: Modifier = Modifier) =
    PokyhSegmentedControl(
        options = options.map { it.first },
        selected = value,
        onSelect = onChange,
        label = { option -> options.first { it.first == option }.second },
        modifier = modifier,
    )
