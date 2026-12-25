package dev.plattnericus.pokyh.ui.recap

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import dev.plattnericus.pokyh.core.i18n.Lang
import dev.plattnericus.pokyh.core.i18n.recapText
import dev.plattnericus.pokyh.core.recap.RecapPixelFont
import dev.plattnericus.pokyh.core.recap.RecapStoryModel
import dev.plattnericus.pokyh.ui.pixel.Mascot
import dev.plattnericus.pokyh.ui.pixel.PixelPalette
import dev.plattnericus.pokyh.ui.pixel.Sprite
import dev.plattnericus.pokyh.ui.pixel.Wear
import dev.plattnericus.pokyh.ui.pixel.rememberReducedMotion
import dev.plattnericus.pokyh.ui.clean.CleanArt
import dev.plattnericus.pokyh.ui.clean.Worn
import dev.plattnericus.pokyh.ui.components.ArtSwitch
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.RectangleShape
import dev.plattnericus.pokyh.ui.theme.PokyhIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// The recap's last card, to keep and to share (web components/recap/ShareCard.tsx): a poster in
// pixel art — the title, the first figure huge, the others each on a row of its own, the mascot
// peeking in at the bottom in the pose picked (with its hat or shades), on a bold colour. Drawn at
// 180 × 320 card pixels; the picture to share is exactly this drawing at six times the size.
//
// And the story's last page, where it is made (web components/recap/RecapSummary.tsx).

internal const val CARD_W = 180
internal const val CARD_H = 320
private const val GLYPH_H = RecapPixelFont.GLYPH_HEIGHT
private const val LINE = GLYPH_H + 3
internal const val CARD_SLOTS = 5

/** How many changes "Rückgängig" can take back. */
private const val UNDO_STEPS = 50

private val POSTER_COLORS = listOf(0xFFFF5D3A, 0xFF2F6BFF, 0xFF0F9D63, 0xFFFFBF1F, 0xFF8B3DFF, 0xFFFF4F9A, 0xFF1B1640).map { it.toInt() }

/** The web's poses (components/recap/reactions.ts): the mascot's look and what it wears. */
internal enum class CardPose(val key: String, val pose: Mascot.Pose, val head: Wear.Item? = null, val face: Wear.Item? = null) {
    Cool("poseCool", Mascot.Pose(Mascot.Eyes.Open, 1 to 0, Mascot.Mouth.Smile, Mascot.Arms.Thumb), face = Wear.Item.Shades),
    Legend("poseLegend", Mascot.Pose(Mascot.Eyes.Stars, 0 to 0, Mascot.Mouth.Grin, Mascot.Arms.Cheer), head = Wear.Item.Crown),
    Wave("poseWave", Mascot.Pose(Mascot.Eyes.Happy, 0 to 0, Mascot.Mouth.Grin, Mascot.Arms.Wave)),
    Proud("poseProud", Mascot.Pose(Mascot.Eyes.Happy, 0 to 0, Mascot.Mouth.Grin, Mascot.Arms.Thumb), head = Wear.Item.GradCap),
    Party("poseParty", Mascot.Pose(Mascot.Eyes.Happy, 0 to 0, Mascot.Mouth.Grin, Mascot.Arms.Cheer), head = Wear.Item.PartyHat),
    Love("poseLove", Mascot.Pose(Mascot.Eyes.Hearts, 0 to 0, Mascot.Mouth.Grin, Mascot.Arms.Wave)),
    Cheer("poseCheer", Mascot.Pose(Mascot.Eyes.Happy, 0 to 0, Mascot.Mouth.Grin, Mascot.Arms.Cheer)),
    Zap("poseZap", Mascot.Pose(Mascot.Eyes.Wide, 0 to 0, Mascot.Mouth.Grin, Mascot.Arms.Cheer)),
    Sleepy("poseSleepy", Mascot.Pose(Mascot.Eyes.Closed, 0 to 0, Mascot.Mouth.O, Mascot.Arms.Down)),
    Angel("poseAngel", Mascot.Pose(Mascot.Eyes.Closed, 0 to 0, Mascot.Mouth.Smile, Mascot.Arms.Down)),
    ;

    /** What the drawn one wears. */
    val worn: Worn? get() = when (head ?: face) {
        Wear.Item.PartyHat -> Worn.PartyHat
        Wear.Item.GradCap -> Worn.GradCap
        Wear.Item.Crown -> Worn.Crown
        Wear.Item.Shades -> Worn.Shades
        Wear.Item.SantaHat -> Worn.SantaHat
        null -> null
    }

    /** Its shadow, the mascot, the magnifier's glass, shades (never over shut eyes or hands), the hat. */
    val sprites: List<Sprite> by lazy {
        val p = pose
        buildList {
            add(Mascot.SHADOW)
            add(Mascot.sprite(p))
            if (p.arms == Mascot.Arms.Lens) add(Mascot.LENS_GLASS)
            val eyesOpen = p.eyes != Mascot.Eyes.Closed && p.eyes != Mascot.Eyes.Happy
            val handsAway = p.arms != Mascot.Arms.Cover && p.arms != Mascot.Arms.Peek && p.arms != Mascot.Arms.Lens
            if (face != null && eyesOpen && handsAway) add(Wear.sprite(face))
            head?.let { add(Wear.sprite(it)) }
        }
    }
}

internal data class PosterData(val title: String, val name: String, val items: List<Pair<String, String>>, val pose: CardPose, val color: Int)

/** A grid of pixels to draw on; see-through colours (the shadow, glass) lie over what is below. */
private class PixelCanvas(val w: Int, val h: Int, fill: Int) {
    val px = IntArray(w * h) { fill }

    fun plot(x: Int, y: Int, c: Int) {
        if (x < 0 || y < 0 || x >= w || y >= h) return
        val a = c ushr 24
        if (a == 0) return
        val i = y * w + x
        px[i] = if (a == 255) c else over(c, px[i])
    }

    fun rect(x: Int, y: Int, rw: Int, rh: Int, c: Int) {
        for (yy in max(0, y) until min(h, y + rh)) for (xx in max(0, x) until min(w, x + rw)) plot(xx, yy, c)
    }

    fun sprites(list: List<Sprite>, x: Int, y: Int, scale: Int) {
        val tones = PixelPalette.tones(false)
        for (s in list) s.forEachCell { cx, cy, tone -> tones[tone]?.let { rect(x + cx * scale, y + cy * scale, scale, scale, it) } }
    }

    fun bitmap(): Bitmap = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
}

/** [src] over [dst], both ARGB. */
private fun over(src: Int, dst: Int): Int {
    val sa = (src ushr 24) / 255f
    val da = (dst ushr 24) / 255f
    val oa = sa + da * (1 - sa)
    if (oa <= 0f) return 0
    fun ch(shift: Int) = ((((src shr shift) and 255) * sa + ((dst shr shift) and 255) * da * (1 - sa)) / oa).roundToInt().coerceIn(0, 255)
    return ((oa * 255).roundToInt() shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
}

/** The poster's text in the recap's pixel font (web ShareCard.tsx: T, wrapped, Lines). */
private class PosterText(val c: PixelCanvas) {
    fun width(text: String) = RecapPixelFont.width(text)

    /** JavaScript's Math.round. */
    private fun round(v: Double) = floor(v + 0.5).toInt()

    private fun paint(shape: RecapPixelFont.Shape, left: Int, top: Int, color: Int) {
        for (r in shape.rects) c.rect(left + r.x.toInt(), top + r.y.toInt(), r.w.toInt(), r.h.toInt(), color)
    }

    /**
     * Text at (x, y) at [size] at most, shrunk to fit [max] (cut off with "..." only below size 1).
     * A shrunk text keeps its bottom where the full size would have it.
     */
    fun text(text: String, x: Int, y: Int, size: Int, color: Int, max: Int, align: RecapPixelFont.Align = RecapPixelFont.Align.Left) {
        var s = size
        while (s > 1 && width(text) * s > max) s--
        val shape = RecapPixelFont.rects(RecapPixelFont.clip(text, max / s), s.toDouble())
        val left = when (align) {
            RecapPixelFont.Align.Center -> x - shape.width / 2
            RecapPixelFont.Align.Right -> x - shape.width
            RecapPixelFont.Align.Left -> x.toDouble()
        }
        paint(shape, round(left), y + (size - s) * GLYPH_H, color)
    }

    /** Text over up to [lines] lines, as large as fits. */
    class Wrapped(val set: List<String>, val size: Int, val height: Int)

    fun wrapped(text: String, size: Int, max: Int, lines: Int): Wrapped {
        var s = size
        var set = RecapPixelFont.lines(text, max / s)
        while (s > 1 && (set.size > lines || set.any { width(it) * s > max })) { s--; set = RecapPixelFont.lines(text, max / s) }
        set = set.take(lines).map { RecapPixelFont.clip(it, max / s) }
        return Wrapped(set, s, (set.size * LINE - 3) * s)
    }

    fun lines(w: Wrapped, x: Int, y: Int, color: Int, center: Boolean = false) {
        val shape = RecapPixelFont.rects(w.set, w.size.toDouble(), if (center) RecapPixelFont.Align.Center else RecapPixelFont.Align.Left)
        paint(shape, round(if (center) x - shape.width / 2 else x.toDouble()), y, color)
    }
}

/** Text on a poster colour (dark on the light ones), and its rows: the colour a step darker. */
internal class Inks(val ink: Int, val soft: Int, val box: Int)

internal fun inks(color: Int): Inks {
    val r = (color shr 16) and 255
    val g = (color shr 8) and 255
    val b = color and 255
    val light = 0.299 * r + 0.587 * g + 0.114 * b > 150
    fun shade(v: Int) = (v * if (light) 0.86 else 0.78).roundToInt()
    fun mix(v: Int, to: Int) = (v + (to - v) * 0.7).roundToInt()
    val ink = if (light) 0xFF1A1405.toInt() else 0xFFFFFFFF.toInt()
    val soft = if (light) argb(mix(r, 26), mix(g, 20), mix(b, 5)) else argb(mix(r, 255), mix(g, 255), mix(b, 255))
    return Inks(ink, soft, argb(shade(r), shade(g), shade(b)))
}

private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

private fun drawPoster(d: PosterData): Bitmap {
    val c = PixelCanvas(CARD_W, CARD_H, d.color)
    val tx = PosterText(c)
    val ink = inks(d.color)
    val big = d.items.firstOrNull()
    val rest = d.items.drop(1).take(CARD_SLOTS - 1)
    // Top down: the title (up to three lines), the name, the huge figure and its label, the rows;
    // then the mascot below them, peeking in.
    val title = tx.wrapped(d.title, 2, 156, 3)
    var y = 12 + title.height + 6
    val nameY = y
    if (d.name.isNotEmpty()) y += LINE + 4
    val bigTop = y + 2
    val bigLabelY = bigTop + 7 * 8 + 5
    val bigLabel = big?.let { tx.wrapped(it.first, 2, 160, 1) }
    y = bigLabelY + (bigLabel?.height ?: 0) + 8
    // A row is the label on the left and the figure on the right when both fit on one line; else
    // the label above and the figure large below it.
    val rows = rest.map { row ->
        val oneLine = tx.width(row.first) + 8 + tx.width(row.second) * 2 <= 144
        val top = y
        y += (if (oneLine) 20 else 30) + 3
        Triple(row, top, oneLine)
    }
    // The mascot stands behind the rows (a hat may tuck behind one, never over a figure), never so
    // low that its face leaves the poster; far enough left that a raised hand stays on it.
    c.sprites(d.pose.sprites, 66, max(232, min(y + 4, 262)), 3)
    tx.lines(title, 12, 12, ink.ink)
    if (d.name.isNotEmpty()) tx.text(d.name, 12, nameY, 1, ink.soft, 156)
    if (big != null) {
        tx.text(big.second, 90, bigTop, 8, ink.ink, 164, RecapPixelFont.Align.Center)
        bigLabel?.let { tx.lines(it, 90, bigLabelY, ink.ink, center = true) }
    }
    for ((row, top, oneLine) in rows) {
        c.rect(12, top, 156, if (oneLine) 20 else 30, ink.box)
        if (oneLine) {
            tx.text(row.first, 18, top + 10, 1, ink.soft, 144)
            tx.text(row.second, 162, top + 3, 2, ink.ink, 144, RecapPixelFont.Align.Right)
        } else {
            tx.text(row.first, 18, top + 4, 1, ink.soft, 144)
            tx.text(row.second, 18, top + 13, 2, ink.ink, 144)
        }
    }
    tx.text("POKYH.COM", 10, 306, 1, ink.ink, 70)
    return c.bitmap()
}

/** The poster the overview shows: the first figures, the first pose and color. */
internal fun firstPoster(title: String, name: String, figures: List<Pair<String, String>>) =
    PosterData(title, name, figures.take(CARD_SLOTS), CardPose.entries.first(), POSTER_COLORS.first())

/** The poster on the screen, in the art style chosen. */
@Composable
internal fun PosterPicture(d: PosterData, description: String, modifier: Modifier) {
    ArtSwitch(
        modifier.aspectRatio(CARD_W.toFloat() / CARD_H),
        pixel = {
            val picture = remember(d) { drawPoster(d).asImageBitmap() }
            Image(picture, contentDescription = description, filterQuality = FilterQuality.None, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        },
        clean = {
            val context = LocalContext.current
            CleanArt(remember(d) { cleanPoster(d, context) }, Modifier.fillMaxSize(), contentDescription = description, keepAspect = false, animate = false)
        },
    )
}

/** The picture to keep and to share: the poster at six times its size. */
private fun bigPng(d: PosterData, clean: Boolean, context: Context): Bitmap =
    if (clean) cleanPosterPicture(d, context, 6) else Bitmap.createScaledBitmap(drawPoster(d), CARD_W * 6, CARD_H * 6, false)

/** A pose on its own, as its tile shows it: the web's PoseIcon (viewBox -4 -16 48 54). */
private val poseIcons = HashMap<CardPose, ImageBitmap>()

private fun poseIcon(pose: CardPose): ImageBitmap = poseIcons.getOrPut(pose) {
    val c = PixelCanvas(48, 54, 0)
    c.sprites(pose.sprites, 4, 16, 1)
    c.bitmap().asImageBitmap()
}

private suspend fun shareImage(context: Context, bitmap: Bitmap, text: String) {
    val uri = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "pokyh-recap.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TEXT, text)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Into the gallery (Pictures/POKYH); true when it worked. */
private suspend fun saveImage(context: Context, bitmap: Bitmap): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "pokyh-recap-${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/POKYH")
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching false
        context.contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } != null
    }.getOrDefault(false)
}

// ── The last page: the poster and what can be changed on it ─────────────────

/** Everything that makes the poster: what a step back returns to. */
private data class Look(
    val pose: CardPose,
    val color: Int,
    /** The figures picked by hand, in their order on the poster; null keeps the first ones. */
    val chosen: List<String>?,
    val showName: Boolean,
)

private enum class Tab { Pose, Color, Figures }

/**
 * The web's sizes for a phone, a small phone and an upright tablet (recap.module.css). [tools]: the
 * tools' width, from which the tiles in a row are sized.
 */
private class EditSizes(small: Boolean, tablet: Boolean, tools: Float) {
    // The tiles are as wide as makes the last one in view cut in half, whatever the width, so it
    // shows there is more to swipe to (the web's 100cqw is the tools' width less their padding).
    private val room = tools - 32
    private val roomy = room >= 500
    val top = if (tablet) 78f else if (small) 56f else 62f
    val posterPad = if (tablet) PaddingValues(start = 40.dp, end = 40.dp, top = 4.dp, bottom = 20.dp) else PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 14.dp)
    val gap = if (tablet) 12f else if (small) 8f else 10f
    val bottom = if (tablet) 28f else if (small) 12f else 16f
    val head = if (small) 26f else 30f
    val tab = if (tablet) 46f else if (small) 38f else 42f
    val tabFont = if (tablet) 15f else if (small) 13f else 14f
    val strip = if (tablet) 108f else if (small) 82f else 96f
    val poseW = if (roomy) (room - 32) / 6.5f else (room - 16) / 4.5f
    val poseIcon = if (tablet) 54f else if (small) 40f else 46f
    val poseFont = if (tablet) 13.5f else 12.5f
    val posePad = if (small) PaddingValues(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 6.dp) else PaddingValues(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 8.dp)
    val figW = if (roomy) (room - 16) / 4.5f else room / 2.5f
    val figPad = if (small) PaddingValues(start = 9.dp, end = 9.dp, top = 8.dp, bottom = 7.dp) else PaddingValues(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 9.dp)
    val figValue = if (small) 16f else 18f
    val btn = if (small) 48f else 54f
}

private val OUT = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * The story's last page (web RecapSummary.tsx): the poster to share and, always in sight beside
 * or under it, what can be changed on it — the mascot, the colour, which figures it shows and
 * whether the name is on it. Every choice is a tile, as the overview's figures are, and the
 * poster changes the moment one is tapped. "Rückgängig" takes back the last change, one at a
 * time; "Zurücksetzen" puts the poster back as it started; "Speichern" puts the picture in the
 * gallery; "Teilen" hands it to the system's share sheet with a line of text and POKYH's address.
 * Watching the story again is the top bar's business, at the top left (RecapStory.kt).
 *
 * A phone: the poster on top, three tabs under it, the chosen tab's tiles in one row to swipe
 * through, the buttons at the foot. A sideways swipe on the poster changes the mascot too. A wide
 * screen: the poster on the left; on the right every setting at once, the buttons below them.
 */
@Composable
internal fun PosterEditor(
    title: String,
    firstName: String,
    items: List<RecapStoryModel.SummaryItem>,
    colors: StoryColors,
    screenW: Float,
    screenH: Float,
    safeTop: Float,
    safeBottom: Float,
    lang: Lang,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reduced = rememberReducedMotion()
    val density = LocalDensity.current
    fun t(key: String, vars: Map<String, Any> = emptyMap()) = recapText(lang, key, vars)

    val start = remember(firstName) { Look(CardPose.entries.first(), POSTER_COLORS.first(), null, firstName.isNotEmpty()) }
    var look by remember { mutableStateOf(start) }
    val past = remember { mutableStateListOf<Look>() }
    var tab by remember { mutableStateOf(Tab.Pose) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    // At the start the most telling figures, as many as the poster has room for.
    val order = (look.chosen ?: items.take(CARD_SLOTS).map { it.id }).filter { id -> items.any { it.id == id } }
    val shown = order.mapNotNull { id -> items.firstOrNull { it.id == id } }.take(CARD_SLOTS)
    val data = PosterData(title, if (look.showName) firstName else "", shown.map { t(it.label) to it.value }, look.pose, look.color)
    val clean = isClean()
    val changed = look != start

    // Every change can be taken back, one at a time.
    fun change(next: Look) {
        if (next == look) return
        if (past.size >= UNDO_STEPS) past.removeAt(0)
        past.add(look)
        look = next
    }
    fun undo() { past.removeLastOrNull()?.let { look = it } }
    fun step(by: Int) {
        val n = CardPose.entries.size
        change(look.copy(pose = CardPose.entries[(look.pose.ordinal + by + n) % n]))
        tab = Tab.Pose
    }
    // At most CARD_SLOTS figures: a full poster says so instead of taking another.
    fun toggle(id: String) {
        val on = id in order
        if (!on && order.size >= CARD_SLOTS) { note = t("customizeFull", mapOf("n" to CARD_SLOTS)); return }
        change(look.copy(chosen = if (on) order - id else order + id))
    }
    val shareText = t("shareText", mapOf("title" to title, "url" to RECAP_SITE))
    fun share() {
        if (busy) return
        busy = true
        scope.launch {
            val png = withContext(Dispatchers.Default) { bigPng(data, clean, context) }
            shareImage(context, png, shareText)
            busy = false
        }
    }
    fun save() {
        if (busy) return
        busy = true
        scope.launch {
            val png = withContext(Dispatchers.Default) { bigPng(data, clean, context) }
            // Where the gallery can't take it (older Android), the share sheet can save it.
            if (saveImage(context, png)) note = t("shareSaved") else shareImage(context, png, shareText)
            busy = false
        }
    }

    LaunchedEffect(note) {
        if (note != null) { delay(2400); note = null }
    }

    // The poster comes in, and gives a little bounce each time something on it changes.
    val enter = remember { Animatable(if (reduced) 1f else 0f) }
    val tools = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (reduced) return@LaunchedEffect
        launch { delay(100); enter.animateTo(1f, tween(650, easing = OUT)) }
        launch { delay(200); tools.animateTo(1f, tween(550, easing = OUT)) }
    }
    val bump = remember { Animatable(1f) }
    var drawn by remember { mutableStateOf(false) }
    LaunchedEffect(data) {
        if (!drawn) { drawn = true; return@LaunchedEffect }
        if (reduced) return@LaunchedEffect
        bump.snapTo(0.96f)
        bump.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 700f))
    }

    val wide = screenW >= 640 && screenW / screenH >= 0.8f
    val swipe = Modifier.pointerInput(Unit) {
        var dx = 0f
        detectHorizontalDragGestures(onDragStart = { dx = 0f }, onDragEnd = { if (abs(dx) > 40.dp.toPx()) step(if (dx < 0) 1 else -1) }) { change, amount ->
            dx += amount
            change.consume()
        }
    }
    val posterLayer = Modifier.graphicsLayer {
        val k = enter.value
        alpha = k
        translationY = 28.dp.toPx() * (1 - k)
        val s = (0.94f + 0.06f * k) * bump.value
        scaleX = s
        scaleY = s
    }
    val toolsLayer = Modifier.graphicsLayer {
        alpha = tools.value
        translationY = 14.dp.toPx() * (1 - tools.value)
    }

    @Composable
    fun Poster(modifier: Modifier, cut: Dp) {
        PosterPicture(data, title, modifier.then(posterLayer).clip(storyCorners(cut, round = 22.dp)))
    }

    @Composable
    fun ResetButton(height: Float, font: Float, icon: Float) {
        val pop = remember { Animatable(if (reduced) 1f else 0.6f) }
        LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 600f)) }
        PressBox(
            Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = ((pop.value - 0.6f) / 0.4f).coerceIn(0f, 1f) }
                .height(height.dp).background(colors.chip, storyCorners(3.dp)),
            role = Role.Button, onClick = { change(start) },
        ) {
            Row(Modifier.padding(horizontal = 12.dp).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(PokyhIcons.recapReset, null, tint = Color.White, modifier = Modifier.size(icon.dp))
                Text(t("customizeReset"), style = heavy(font, density, line = 1.2f), color = Color.White, maxLines = 1)
            }
        }
    }

    @Composable
    fun Actions(height: Float, font: Float, quiet: Color, modifier: Modifier = Modifier) {
        val cut = if (wide) 5.dp else 4.dp
        Row(modifier.fillMaxWidth().height(height.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val canUndo = past.isNotEmpty()
            PressBox(
                Modifier.size(height.dp).graphicsLayer { alpha = if (canUndo) 1f else 0.4f }.background(quiet, storyCorners(cut)),
                role = Role.Button, enabled = canUndo, label = t("customizeUndo"), onClick = { undo() },
            ) { Icon(PokyhIcons.recapUndo, null, tint = Color.White, modifier = Modifier.size(21.dp)) }
            PressBox(
                Modifier.weight(1f).fillMaxHeight().background(quiet, storyCorners(cut)),
                role = Role.Button, enabled = !busy, label = t("downloadPngLong"), onClick = { save() },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(PokyhIcons.recapSave, null, tint = Color.White, modifier = Modifier.size(19.dp))
                    Text(t("downloadPng"), style = heavy(font, density, tracking = -0.01f, line = 1.2f), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            PressBox(
                Modifier.weight(1.5f).fillMaxHeight().background(colors.accent, storyCorners(cut)),
                role = Role.Button, enabled = !busy, onClick = { share() },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(PokyhIcons.recapShare, null, tint = colors.accentInk, modifier = Modifier.size(19.dp))
                    Text(t("share"), style = heavy(font, density, tracking = -0.01f, line = 1.2f), color = colors.accentInk, maxLines = 1)
                }
            }
        }
    }

    val count = "${order.size}/$CARD_SLOTS"
    val figures = figureEntries(items, order, firstName, look.showName, lang)
    fun tap(f: FigureEntry) { if (f.id == null) change(look.copy(showName = !look.showName)) else toggle(f.id) }

    Box(Modifier.fillMaxSize()) {
        if (wide) {
            // ── A wide screen: the poster on the left, every setting beside it ──
            val short = screenH <= 560
            fun clamp(lo: Float, v: Float, hi: Float) = v.coerceIn(lo, hi)
            val skyTop = if (short) 58f else clamp(64f, screenH * 0.12f, 172f)
            val btn = if (short) 46f else clamp(48f, screenH * 0.066f, 80f)
            val gutter = maxOf(40f, screenW * 0.05f, screenW / 2 - screenH * 0.75f)
            val gap = clamp(28f, screenW * 0.04f, 80f)
            val side = clamp(340f, screenW * 0.3f, 540f)
            val deskBottom = clamp(20f, screenH * 0.05f, 64f) + safeBottom
            val posterH = min(screenH - skyTop - deskBottom, (screenW - 2 * gutter - side - gap) * 16 / 9)
            val roomH = screenH - skyTop - deskBottom
            Row(
                Modifier.fillMaxSize().padding(start = gutter.dp, end = gutter.dp, top = skyTop.dp, bottom = deskBottom.dp),
                horizontalArrangement = Arrangement.spacedBy(gap.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Poster(Modifier.size((posterH * 9 / 16).dp, posterH.dp).then(swipe), 8.dp)
                Column(Modifier.width(side.dp).heightIn(max = min(roomH, max(posterH, 560f)).dp).then(toolsLayer)) {
                    Row(Modifier.padding(bottom = clamp(10f, screenH * 0.018f, 20f).dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            t("customize"), style = heavy(clamp(20f, screenH * 0.028f, 32f), density, tracking = -0.02f, line = 1.1f), color = Color.White,
                            modifier = Modifier.weight(1f).semantics { heading() },
                        )
                        if (changed) ResetButton(34f, 13.5f, 16f)
                    }
                    val labelFont = clamp(12f, screenH * 0.014f, 14f)
                    val groupGap = clamp(12f, screenH * 0.02f, 24f)
                    // Scrolls only where the screen is too short for it all.
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        GroupLabel(t("customizePose"), labelFont, colors, screenH)
                        val poseIconSize = clamp(30f, screenH * 0.044f, 48f)
                        val posePadV = clamp(4f, screenH * 0.008f, 8f)
                        CardPose.entries.chunked(5).forEachIndexed { r, row ->
                            Row(Modifier.padding(top = if (r > 0) 6.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (p in row) PoseTile(
                                    p, t(p.key), p == look.pose, colors, reduced, poseIconSize, clamp(11.5f, screenH * 0.014f, 13.5f),
                                    PaddingValues(start = 4.dp, end = 4.dp, top = posePadV.dp, bottom = (posePadV + 1.5f).dp), Modifier.weight(1f),
                                ) { change(look.copy(pose = p)) }
                            }
                        }
                        Spacer(Modifier.height(groupGap.dp))
                        GroupLabel(t("customizeColor"), labelFont, colors, screenH)
                        Row(Modifier.height(clamp(36f, screenH * 0.05f, 56f).dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            POSTER_COLORS.forEachIndexed { i, c ->
                                Swatch(c, c == look.color, colors, "${t("customizeColor")} ${i + 1}", 5f, Modifier.weight(1f).fillMaxHeight()) { change(look.copy(color = c)) }
                            }
                        }
                        Spacer(Modifier.height(groupGap.dp))
                        GroupLabel(t("customizeFigures"), labelFont, colors, screenH, count)
                        val minCol = clamp(118f, screenH * 0.15f, 172f)
                        val cols = max(1, floor((side + 6) / (minCol + 6)).toInt())
                        figures.chunked(cols).forEachIndexed { r, row ->
                            Row(Modifier.padding(top = if (r > 0) 6.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (f in row) FlatFigureTile(f, colors, screenH, Modifier.weight(1f)) { tap(f) }
                                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                    Actions(btn, clamp(16f, screenH * 0.021f, 24f), colors.edge, Modifier.padding(top = clamp(12f, screenH * 0.02f, 24f).dp))
                }
            }
            note?.let { Note(it, colors, skyTop - 4, 15f) }
        } else {
            // ── A phone: the poster on top, the tools under it ──
            val tablet = screenW >= 640
            val z = EditSizes(small = screenH < 700, tablet = tablet, tools = if (tablet) min(screenW, 620f) else screenW)
            Column(Modifier.fillMaxSize().padding(top = (z.top + safeTop).dp)) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(z.posterPad).then(swipe), contentAlignment = Alignment.Center) {
                    val h = min(maxHeight.value, maxWidth.value * 16 / 9)
                    Poster(Modifier.size((h * 9 / 16).dp, h.dp), 6.dp)
                }
                Column(
                    Modifier.align(Alignment.CenterHorizontally).then(if (tablet) Modifier.widthIn(max = 620.dp) else Modifier).fillMaxWidth()
                        .padding(bottom = (z.bottom + safeBottom).dp).then(toolsLayer),
                    verticalArrangement = Arrangement.spacedBy(z.gap.dp),
                ) {
                    // What the tools are for; "Zurücksetzen" in words, never mistaken for watching it again.
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = z.head.dp).padding(horizontal = 16.dp).offset(y = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(t("customize").uppercase(), style = heavy(12.5f, density, tracking = 0.05f, line = 1.2f), color = colors.soft, modifier = Modifier.semantics { heading() })
                        if (changed) ResetButton(z.head, 13.5f, 15f)
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TabButton(t("customizePose"), null, tab == Tab.Pose, colors, z.tab, z.tabFont, Modifier.weight(1f)) { tab = Tab.Pose }
                        TabButton(t("customizeColor"), null, tab == Tab.Color, colors, z.tab, z.tabFont, Modifier.weight(1f)) { tab = Tab.Color }
                        TabButton(t("customizeFiguresShort"), count, tab == Tab.Figures, colors, z.tab, z.tabFont, Modifier.weight(1f)) { tab = Tab.Figures }
                    }
                    val row = rememberLazyListState()
                    // The chosen tile stays in sight in its row (also after a swipe on the poster).
                    LaunchedEffect(look.pose, tab) { if (tab == Tab.Pose) row.center(look.pose.ordinal, animate = !reduced) }
                    when (tab) {
                        Tab.Pose -> LazyRow(
                            Modifier.fillMaxWidth().height(z.strip.dp), state = row,
                            contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(CardPose.entries, key = { it.name }) { p ->
                                PoseTile(p, t(p.key), p == look.pose, colors, reduced, z.poseIcon, z.poseFont, z.posePad, Modifier.width(z.poseW.dp).fillMaxHeight()) {
                                    change(look.copy(pose = p))
                                }
                            }
                        }
                        Tab.Color -> Row(Modifier.fillMaxWidth().height(z.strip.dp).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            POSTER_COLORS.forEachIndexed { i, c ->
                                Swatch(c, c == look.color, colors, "${t("customizeColor")} ${i + 1}", 6f, Modifier.weight(1f).fillMaxHeight()) { change(look.copy(color = c)) }
                            }
                        }
                        Tab.Figures -> LazyRow(
                            Modifier.fillMaxWidth().height(z.strip.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(figures, key = { it.id ?: "#name" }) { f ->
                                FigureTile(f, colors, z, Modifier.width(z.figW.dp).fillMaxHeight()) { tap(f) }
                            }
                        }
                    }
                    Actions(z.btn, 16.5f, colors.chip, Modifier.padding(horizontal = 16.dp))
                }
            }
            note?.let { Note(it, colors, (if (tablet) 82f else if (screenH < 700) 60f else 66f) + safeTop, 14f) }
        }
    }
}

/** Centres item [index] in the row where the row is wider than the screen. */
private suspend fun LazyListState.center(index: Int, animate: Boolean) {
    var item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (item == null) {
        scrollToItem(index)
        item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return
    }
    val middle = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
    val by = (item.offset + item.size / 2 - middle).toFloat()
    if (animate) animateScrollBy(by) else scrollBy(by)
}

/** A figure to tick; the name's tile has no id. */
private class FigureEntry(val id: String?, val value: String, val label: String, val on: Boolean, val place: Int?, val full: Boolean, val a11y: String)

private fun figureEntries(items: List<RecapStoryModel.SummaryItem>, order: List<String>, firstName: String, showName: Boolean, lang: Lang): List<FigureEntry> = buildList {
    if (firstName.isNotEmpty()) {
        add(FigureEntry(null, firstName, recapText(lang, "customizeNameShort"), showName, null, false, "${recapText(lang, "customizeName")}: $firstName"))
    }
    for (item in items) {
        val on = item.id in order
        val label = recapText(lang, item.label)
        add(FigureEntry(item.id, item.value, label, on, if (on) order.indexOf(item.id) + 1 else null, !on && order.size >= CARD_SLOTS, "$label: ${item.value}"))
    }
}

/** A box that shrinks a little while pressed, as the web's buttons do. */
@Composable
private fun PressBox(
    modifier: Modifier,
    role: Role,
    enabled: Boolean = true,
    label: String? = null,
    scale: Float = 0.95f,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Box(
        modifier
            .graphicsLayer { val s = if (pressed) scale else 1f; scaleX = s; scaleY = s }
            .clickable(interactionSource = source, indication = null, enabled = enabled, role = role, onClick = onClick)
            .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun TabButton(label: String, extra: String?, on: Boolean, colors: StoryColors, height: Float, font: Float, modifier: Modifier, onClick: () -> Unit) {
    val density = LocalDensity.current
    PressBox(
        modifier.height(height.dp).clip(storyCorners(3.dp)).background(if (on) colors.edge else colors.chip)
            .drawBehind { if (on) drawRect(colors.accent, Offset(0f, size.height - 4.dp.toPx()), Size(size.width, 4.dp.toPx())) }
            .semantics { selected = on },
        role = Role.Tab, scale = 0.98f, onClick = onClick,
    ) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, style = heavy(font, density, line = 1.2f), color = if (on) Color.White else colors.soft, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (extra != null) {
                Text(extra, style = heavy(11.5f, density, line = 1.2f), color = colors.soft, maxLines = 1, modifier = Modifier.background(colors.bg, countCorners()).padding(horizontal = 6.dp, vertical = 1.dp))
            }
        }
    }
}

/** A tile: the chip's colour, the accent once chosen. */
@Composable
private fun TileBox(on: Boolean, colors: StoryColors, modifier: Modifier, dim: Boolean = false, a11y: Modifier = Modifier, onClick: () -> Unit, content: @Composable (Color) -> Unit) {
    val fg = if (on) colors.accentInk else Color.White
    PressBox(
        modifier.graphicsLayer { alpha = if (dim) 0.45f else 1f }.background(if (on) colors.accent else colors.chip, storyCorners(3.dp)).then(a11y),
        role = Role.Button, onClick = onClick,
    ) { content(fg) }
}

/** The mascot in a pose, its name under it; the chosen one bobs. */
@Composable
private fun PoseTile(pose: CardPose, label: String, on: Boolean, colors: StoryColors, reduced: Boolean, icon: Float, font: Float, pad: PaddingValues, modifier: Modifier, onClick: () -> Unit) {
    val density = LocalDensity.current
    TileBox(on, colors, modifier, a11y = Modifier.semantics { selected = on; role = Role.RadioButton }, onClick = onClick) { fg ->
        Column(Modifier.padding(pad), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
            val bob = if (on && !reduced) {
                val loop = rememberInfiniteTransition(label = "bob")
                loop.animateFloat(0f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "bob").value
            } else 0f
            ArtSwitch(
                Modifier.size(icon.dp).graphicsLayer { translationY = -bob * 1.5f * icon / 48 * density.density },
                pixel = { Image(poseIcon(pose), null, filterQuality = FilterQuality.None, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) },
                clean = { CleanArt(poseDrawing(pose), Modifier.fillMaxSize(), clip = false, keepAspect = false, animate = false) },
            )
            Text(label, style = heavy(font, density, line = 1.3f), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}

/** A colour: the poster's colour inside, a tick on the chosen one. */
@Composable
private fun Swatch(color: Int, on: Boolean, colors: StoryColors, label: String, pad: Float, modifier: Modifier, onClick: () -> Unit) {
    TileBox(on, colors, modifier, a11y = Modifier.semantics { selected = on; role = Role.RadioButton; contentDescription = label }, onClick = onClick) {
        Box(Modifier.fillMaxSize().padding(pad.dp).background(Color(color), storyCorners(2.dp, round = 9.dp)), contentAlignment = Alignment.Center) {
            if (on) Icon(PokyhIcons.recapCheck, null, tint = Color(inks(color).ink), modifier = Modifier.size(20.dp))
        }
    }
}

/** The corners of a small count. */
@Composable
private fun countCorners() = if (isClean()) RoundedCornerShape(6.dp) else RectangleShape

/** Its place on the poster (or an empty box). */
@Composable
private fun Badge(f: FigureEntry, fg: Color, colors: StoryColors) {
    val density = LocalDensity.current
    if (f.on) {
        Box(Modifier.size(20.dp).background(colors.accentInk, countCorners()), contentAlignment = Alignment.Center) {
            if (f.place != null) Text("${f.place}", style = heavy(11.5f, density, weight = FontWeight.Black, line = 1f), color = colors.accent)
            else Icon(PokyhIcons.recapCheck, null, tint = colors.accent, modifier = Modifier.size(11.dp))
        }
    } else {
        Box(Modifier.size(20.dp).border(2.dp, fg.copy(alpha = 0.5f), countCorners()))
    }
}

private fun Modifier.figureSemantics(f: FigureEntry): Modifier = semantics {
    role = Role.Checkbox
    toggleableState = ToggleableState(f.on)
    contentDescription = f.a11y
    f.place?.let { stateDescription = "$it" }
    if (f.full) disabled()
}

/** A figure on a phone: its box at the top, the figure, its label. */
@Composable
private fun FigureTile(f: FigureEntry, colors: StoryColors, z: EditSizes, modifier: Modifier, onClick: () -> Unit) {
    val density = LocalDensity.current
    TileBox(f.on, colors, modifier, dim = f.full, a11y = Modifier.figureSemantics(f), onClick = onClick) { fg ->
        Box(Modifier.fillMaxSize().padding(z.figPad)) {
            Badge(f, fg, colors)
            Column(Modifier.align(Alignment.BottomStart), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(f.value, style = heavy(z.figValue, density, line = 1.15f), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(f.label, style = heavy(12f, density, weight = FontWeight.Bold, line = 1.25f), color = fg.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A figure beside the poster: the box, then the figure over its label. */
@Composable
private fun FlatFigureTile(f: FigureEntry, colors: StoryColors, screenH: Float, modifier: Modifier, onClick: () -> Unit) {
    val density = LocalDensity.current
    TileBox(f.on, colors, modifier.heightIn(min = (screenH * 0.06f).coerceIn(44f, 68f).dp), dim = f.full, a11y = Modifier.figureSemantics(f), onClick = onClick) { fg ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Badge(f, fg, colors)
            Column(Modifier.weight(1f)) {
                Text(f.value, style = heavy((screenH * 0.018f).coerceIn(14f, 18f), density, line = 1.15f), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(f.label, style = heavy((screenH * 0.013f).coerceIn(11f, 13f), density, weight = FontWeight.Bold, line = 1.25f), color = fg.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun GroupLabel(text: String, font: Float, colors: StoryColors, screenH: Float, count: String? = null) {
    val density = LocalDensity.current
    Row(Modifier.fillMaxWidth().padding(bottom = (screenH * 0.01f).coerceIn(6f, 10f).dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), style = heavy(font, density, tracking = 0.05f, line = 1.2f), color = colors.soft, modifier = Modifier.weight(1f).semantics { heading() })
        if (count != null) {
            Text(count, style = heavy(font, density, line = 1.2f), color = colors.soft, modifier = Modifier.background(colors.chip, countCorners()).padding(horizontal = 7.dp, vertical = 2.dp))
        }
    }
}

/** A short word at the top: saved, full. */
@Composable
private fun Note(text: String, colors: StoryColors, top: Float, font: Float) {
    val density = LocalDensity.current
    val pop = remember { Animatable(0.6f) }
    LaunchedEffect(text) { pop.snapTo(0.6f); pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 600f)) }
    Box(Modifier.fillMaxWidth().padding(top = top.dp, start = 16.dp, end = 16.dp), contentAlignment = Alignment.TopCenter) {
        Text(
            text,
            style = heavy(font, density, line = 1.3f),
            color = colors.accentInk,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .widthIn(max = 440.dp)
                .graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = ((pop.value - 0.6f) / 0.4f).coerceIn(0f, 1f) }
                .background(colors.accent, storyCorners(3.dp))
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}
