package dev.plattnericus.pokyh.ui.components

import dev.plattnericus.pokyh.ui.theme.fadeIn
import dev.plattnericus.pokyh.ui.theme.PokyhRadius
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.unit.coerceIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.ui.theme.DecorativeTone
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.theme.PokyhSpacing
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.cardSurface
import dev.plattnericus.pokyh.ui.theme.pressHighlight
import dev.plattnericus.pokyh.ui.theme.pressable

/**
 * The container language. Everything on a screen is one of these five things, and that is the
 * whole vocabulary:
 *
 *  - [PokyhSection]      a titled band of the page. Content sits directly on the canvas.
 *  - [PokyhCard]         a card: one group of related content on a [cardSurface].
 *  - [PokyhListCard]     a card holding a homogeneous list, rows hairline-separated.
 *  - [PokyhTileRow]      a single row standing on the canvas as its own small surface — for
 *                        rows that are independently actionable or swipeable, where a grouped
 *                        list can't work.
 *  - [PokyhFeatureTile]  a color-blocked category tile.
 *
 * The one judgement call a screen has to make is section-vs-card, and the rule is: a card means
 * "these things belong together". A flat list of same-shaped rows is a [PokyhListCard], not
 * twenty cards — which is what made the old screens read as noise.
 */

// ── Sections ────────────────────────────────────────────────────────────────

/**
 * A band of the page: optional title row, then content on the canvas. Owns the gap between its
 * header and its content ([PokyhSpacing.headerContent]) so every section on every screen has
 * the same rhythm; the *gap between sections* belongs to the screen ([PokyhSpacing.section]).
 */
@Composable
fun PokyhSection(
    modifier: Modifier = Modifier,
    title: String? = null,
    trailing: @Composable (() -> Unit)? = null,
    /** Where the section leads: [openLabel] ("Alle") stands at the end of its title. */
    onOpen: (() -> Unit)? = null,
    openLabel: String? = null,
    contentSpacing: Dp = PokyhSpacing.rowGap,
    /** Beside another section: the titles stand on one line and [content] fills the height the taller one takes. */
    paired: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (title != null) {
            PokyhSectionHeader(title = title, trailing = trailing, onOpen = onOpen, openLabel = openLabel, modifier = if (paired) Modifier.height(40.dp) else Modifier, oneLine = paired)
            Spacer(Modifier.size(PokyhSpacing.headerContent))
        }
        Column(if (paired) Modifier.weight(1f) else Modifier, verticalArrangement = Arrangement.spacedBy(contentSpacing)) { content() }
    }
}

/** Section title on the canvas, with an optional trailing control (a sort menu, a "Alle" link). */
@Composable
fun PokyhSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
    onOpen: (() -> Unit)? = null,
    openLabel: String? = null,
    /** Rather a little smaller than on two lines. */
    oneLine: Boolean = false,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (oneLine) {
            PokyhFittedText(title, PokyhType.title2, Modifier.weight(1f), maxLines = 1, minScale = 0.75f)
        } else {
            Text(
                text = title,
                style = PokyhType.title2,
                color = PokyhTheme.colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
        }
        if (onOpen != null) PokyhTextButton(text = openLabel ?: dev.plattnericus.pokyh.core.i18n.strings().home.all, onClick = onOpen)
        if (trailing != null) trailing()
    }
}

/**
 * The small line over a group of rows, or the label of a block inside a card. Deliberately quiet —
 * it's a signpost, not a heading, and it lets the thing under it be the loud one.
 */
@Composable
fun PokyhLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: androidx.compose.ui.graphics.Color = PokyhTheme.colors.textTertiary,
) {
    Text(
        text = text,
        style = PokyhType.footnote.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
        color = color,
        modifier = modifier,
    )
}

// ── Cards ───────────────────────────────────────────────────────────────────

/**
 * A card. One radius ([PokyhShapes.xl]), one padding ([PokyhSpacing.card]), one elevation — pass
 * [onClick] and it also gets the standard press highlight. Override [padding] only when the
 * content genuinely bleeds to the edge (an image header), and in that case pad the text block
 * inside instead.
 */
@Composable
fun PokyhCard(
    modifier: Modifier = Modifier,
    shape: Shape = PokyhShapes.xl,
    padding: Dp = PokyhSpacing.card,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.pressable(interactionSource) else Modifier)
            .cardSurface(shape)
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(shape)
                        .pressHighlight(interactionSource, shape)
                        .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(padding),
        content = content,
    )
}

// ── Grouped lists ───────────────────────────────────────────────────────────

/**
 * One card holding a homogeneous list. Rows get a hairline between them and none at the ends —
 * the card edge already closes the group, so a trailing divider is just a stray line.
 *
 * This is the default for any list of same-shaped rows. It reads as a single object, keeps the
 * screen's shadow count at one per group instead of one per row, and gives rows a shared left
 * edge to align to.
 */
@Composable
fun <T> PokyhListCard(
    items: List<T>,
    modifier: Modifier = Modifier,
    shape: Shape = PokyhShapes.xl,
    itemContent: @Composable (T) -> Unit,
) {
    if (items.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth().cardSurface(shape).clip(shape).padding(vertical = PokyhSpacing.sm)) {
        items.forEach { itemContent(it) }
    }
}

/**
 * [PokyhListCard] for a lazy list that can grow long: the same card, but every row is an item of its
 * own, so only the ones in sight are built when the page opens, not all the way down.
 */
fun <T> LazyListScope.pokyhListCard(items: List<T>, key: (T) -> Any, itemContent: @Composable (T) -> Unit) {
    // Two rows with one key would end the app, whatever a server sent.
    val seen = HashSet<Any>()
    val keys = items.mapIndexed { i, item -> key(item).let { if (seen.add(it)) it else "$it#$i" } }
    itemsIndexed(items, key = { i, _ -> keys[i] }, contentType = { _, _ -> "row" }) { i, item ->
        val top = if (i == 0) PokyhRadius.xl else 0.dp
        val bottom = if (i == items.lastIndex) PokyhRadius.xl else 0.dp
        Box(
            Modifier
                .fadeIn()
                .fillMaxWidth()
                .clip(RoundedCornerShape(top, top, bottom, bottom))
                .background(PokyhTheme.colors.card)
                .padding(top = if (i == 0) PokyhSpacing.sm else 0.dp, bottom = if (i == items.lastIndex) PokyhSpacing.sm else 0.dp),
        ) { itemContent(item) }
    }
}

/** Hairline between rows inside a card. Inset so it starts where the text does. */
@Composable
fun PokyhRowSeparator(modifier: Modifier = Modifier, startInset: Dp = PokyhSpacing.card) {
    HorizontalDivider(
        modifier = modifier.padding(start = startInset),
        thickness = 1.dp,
        color = PokyhTheme.colors.separator,
    )
}

/**
 * The standard row: optional leading slot, title + optional subtitle, optional trailing slot,
 * and a chevron when it navigates. Sized for a comfortable 56dp+ tap target with
 * [PokyhSpacing.card] horizontal padding, so rows line up with the padding of a [PokyhCard]
 * above or below them.
 */
@Composable
fun PokyhRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    titleColor: androidx.compose.ui.graphics.Color = PokyhTheme.colors.textPrimary,
    /** Struck through for something excluded from a calculation (a grade taken out of the
     * calculator) or done (a completed task) — the one decoration a row applies to its title. */
    titleDecoration: androidx.compose.ui.text.style.TextDecoration? = null,
    leading: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    showChevron: Boolean = onClick != null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .pressHighlight(interactionSource, shape = null)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            enabled = enabled,
                            onClick = onClick,
                        )
                } else {
                    Modifier
                },
            )
            .heightIn(min = 56.dp)
            .padding(horizontal = PokyhSpacing.card, vertical = PokyhSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.iconText),
    ) {
        if (leading != null) leading()
        TitleWithTrailing(
            modifier = Modifier.weight(1f),
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(PokyhSpacing.xxs)) {
                    Text(
                        text = title,
                        style = PokyhType.body,
                        color = titleColor,
                        textDecoration = titleDecoration,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = PokyhType.footnote,
                            color = PokyhTheme.colors.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
            trailing = trailing,
        )
        if (showChevron) {
            Icon(
                imageVector = PokyhIcons.chevronRight,
                contentDescription = null,
                tint = PokyhTheme.colors.textTertiary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * A row's text and its trailing value, side by side when they fit and stacked when they don't.
 *
 * In a plain [Row] the trailing slot is measured first and the title gets whatever is left — on a
 * narrow phone or with a large font that left "Erscheinungsbild" next to "System" too little room
 * for its one word, and the line breaker split it ("Erscheinungsbil / d"). "Fits" here is the
 * title's longest word, not its whole length: a long title may still wrap between words beside
 * its value, but once a single word would have to break, the value moves under the title instead.
 */
@Composable
private fun TitleWithTrailing(
    title: @Composable () -> Unit,
    trailing: @Composable (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Layout(
        contents = listOf(title, trailing ?: {}),
        modifier = modifier,
    ) { (titleMeasurables, trailingMeasurables), constraints ->
        val titleMeasurable = titleMeasurables.first()
        val trailingMeasurable = trailingMeasurables.firstOrNull()
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else null
        val loose = Constraints(maxWidth = width ?: Constraints.Infinity)

        if (trailingMeasurable == null) {
            val t = titleMeasurable.measure(loose)
            val w = width ?: t.width
            return@Layout layout(w, maxOf(t.height, constraints.minHeight)) {
                t.placeRelative(0, (maxOf(t.height, constraints.minHeight) - t.height) / 2)
            }
        }

        val gap = PokyhSpacing.iconText.roundToPx()
        val trailingWidth = trailingMeasurable.maxIntrinsicWidth(Constraints.Infinity)
        val titleMinWidth = titleMeasurable.minIntrinsicWidth(Constraints.Infinity)
        val sideBySide = width == null || titleMinWidth + gap + trailingWidth <= width

        if (sideBySide) {
            val tr = trailingMeasurable.measure(loose)
            val titleMax = width?.let { (it - tr.width - gap).coerceAtLeast(0) } ?: Constraints.Infinity
            val t = titleMeasurable.measure(Constraints(maxWidth = titleMax))
            val w = width ?: (t.width + gap + tr.width)
            val h = maxOf(t.height, tr.height, constraints.minHeight)
            layout(w, h) {
                t.placeRelative(0, (h - t.height) / 2)
                tr.placeRelative(w - tr.width, (h - tr.height) / 2)
            }
        } else {
            val t = titleMeasurable.measure(loose)
            val tr = trailingMeasurable.measure(loose)
            val spacing = PokyhSpacing.xs.roundToPx()
            val h = maxOf(t.height + spacing + tr.height, constraints.minHeight)
            layout(width, h) {
                t.placeRelative(0, 0)
                tr.placeRelative(0, t.height + spacing)
            }
        }
    }
}

/**
 * A row that stands on the canvas as its own surface, at one radius step below a card
 * ([PokyhRadius.lg] vs [PokyhRadius.xl]) so the nesting reads correctly if it ever sits next to
 * one. For rows that can't live in a [PokyhListCard]: swipe-to-delete items, and rows whose
 * order changes independently.
 */
@Composable
fun PokyhTileRow(
    modifier: Modifier = Modifier,
    shape: Shape = PokyhShapes.lg,
    padding: Dp = PokyhSpacing.row,
    verticalAlignment: Alignment.Vertical = Alignment.CenterVertically,
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.pressable(interactionSource) else Modifier)
            .cardSurface(shape)
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(shape)
                        .pressHighlight(interactionSource, shape)
                        .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .padding(padding),
        verticalAlignment = verticalAlignment,
        horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.iconText),
        content = content,
    )
}

// ── Feature tiles ───────────────────────────────────────────────────────────

/**
 * A color-blocked category tile — the one place the app uses a [DecorativeTone] fill instead of
 * a neutral card. Title (and optional subtitle) at the top, then a row holding the big
 * low-opacity glyph and the "open" arrow at the bottom.
 *
 * The glyph is drawn at 20% of the tone's ink ([glyphAlpha]), which is the level where it reads as texture
 * rather than as a second piece of content competing with the title.
 *
 * Laid out as a real [Column] with [Arrangement.SpaceBetween] rather than as glyph/text/arrow
 * absolutely positioned in a [Box]: with a subtitle, two lines of title plus two of subtitle ran
 * straight into a bottom-anchored glyph, because neither knew the other's height. In flow the
 * text always pushes the glyph row down, and the tile grows past [minHeight] if it has to.
 */
@Composable
fun PokyhFeatureTile(
    title: String,
    tone: DecorativeTone,
    glyph: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    minHeight: Dp = 148.dp,
    /** A fixed height instead of [minHeight] — for a grid whose tiles must line up regardless of
     * how long each label is. The title is held to one (fitted) line so it always fits. */
    height: Dp? = null,
    glyphAlpha: Float = 0.20f,
    /** A page of nothing but tiles: larger words, and a sign that grows with the tile. */
    large: Boolean = false,
    /** How much is waiting there, small in the top corner; 0 shows nothing. */
    count: Int = 0,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val sign = if (large && height != null) (height * 0.42f).coerceIn(56.dp, 84.dp) else 52.dp
    val arrow = if (large) 36.dp else 30.dp
    Column(
        modifier = modifier
            .then(if (height != null) Modifier.height(height) else Modifier.heightIn(min = minHeight))
            .pressable(interactionSource)
            .clip(PokyhShapes.xxl)
            .then(Modifier.cardSurface(shape = PokyhShapes.xxl, color = tone.fill))
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(PokyhSpacing.row),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(PokyhSpacing.xs)) {
            // A tile is half the screen wide minus its padding — about 120dp of text column —
            // and the labels on it are words like "Abwesenheiten" and
            // "Fehlstunden & Entschuldigungen". Fitted text shrinks those to fit instead of
            // letting the line breaker cut one in half, and it holds up at large system font
            // scales, where every one of them overflows.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PokyhSpacing.sm)) {
                PokyhFittedText(
                    text = title,
                    style = if (large) PokyhType.title2 else PokyhType.title3,
                    color = tone.ink,
                    maxLines = if (height != null) 1 else 2,
                    modifier = Modifier.weight(1f),
                )
                if (count > 0) {
                    Text(
                        text = if (count > 99) "99+" else count.toString(),
                        style = PokyhType.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
                        color = tone.ink,
                        maxLines = 1,
                        modifier = Modifier.background(tone.ink.copy(alpha = 0.14f), PokyhShapes.pill).padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            if (subtitle != null) {
                PokyhFittedText(
                    text = subtitle,
                    style = PokyhType.caption,
                    color = tone.ink.copy(alpha = 0.78f),
                    maxLines = if (height != null) 1 else 2,
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = PokyhSpacing.md),
            verticalAlignment = Alignment.Bottom,
        ) {
            Icon(
                imageVector = glyph,
                contentDescription = null,
                tint = tone.ink.copy(alpha = glyphAlpha),
                modifier = Modifier.size(sign),
            )
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(arrow)
                    .background(tone.ink.copy(alpha = 0.14f), PokyhShapes.pill),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = PokyhIcons.openTile,
                    contentDescription = null,
                    tint = tone.ink,
                    modifier = Modifier.size(arrow / 2),
                )
            }
        }
    }
}

// ── Statistics ──────────────────────────────────────────────────────────────

