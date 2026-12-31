package dev.plattnericus.pokyh.ui.stage

import androidx.compose.ui.input.pointer.pointerInput
import dev.plattnericus.pokyh.ui.theme.FirstStrokes
import dev.plattnericus.pokyh.ui.theme.FAINT
import dev.plattnericus.pokyh.ui.clean.FIRST_MOODS
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.runtime.SideEffect
import kotlinx.coroutines.withContext
import dev.plattnericus.pokyh.ui.theme.untilSmooth
import dev.plattnericus.pokyh.ui.clean.paintAhead
import dev.plattnericus.pokyh.core.calm.Work
import dev.plattnericus.pokyh.ui.theme.PokyhShapes
import dev.plattnericus.pokyh.ui.season.Snowfall
import dev.plattnericus.pokyh.ui.pixel.Wear
import dev.plattnericus.pokyh.core.art.Season
import dev.plattnericus.pokyh.core.art.LocalSeason
import androidx.compose.animation.core.animateFloatAsState
import dev.plattnericus.pokyh.R
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.Image
import androidx.compose.animation.EnterTransition
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.plattnericus.pokyh.core.art.ArtStyle
import dev.plattnericus.pokyh.core.art.LocalArtStyle
import dev.plattnericus.pokyh.core.i18n.strings
import dev.plattnericus.pokyh.ui.clean.CleanPainter
import dev.plattnericus.pokyh.ui.clean.Leave
import dev.plattnericus.pokyh.ui.clean.Mood
import dev.plattnericus.pokyh.ui.clean.Moods
import dev.plattnericus.pokyh.ui.clean.Stance
import dev.plattnericus.pokyh.ui.clean.at
import dev.plattnericus.pokyh.ui.pixel.Mascot
import dev.plattnericus.pokyh.ui.pixel.MascotLook
import dev.plattnericus.pokyh.ui.pixel.MascotMotion
import dev.plattnericus.pokyh.ui.pixel.PixelArt
import dev.plattnericus.pokyh.ui.pixel.PixelIconName
import dev.plattnericus.pokyh.ui.pixel.PixelScene
import dev.plattnericus.pokyh.ui.pixel.mascotLayers
import dev.plattnericus.pokyh.ui.theme.Brand
import dev.plattnericus.pokyh.ui.theme.PokyhDecorative
import dev.plattnericus.pokyh.ui.theme.PokyhTheme
import dev.plattnericus.pokyh.ui.theme.PokyhType
import dev.plattnericus.pokyh.ui.theme.ownLayer
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.roundToInt

/** The stage's own colour: the app's indigo, light as air. */
@Composable
internal fun stageColor(): Color = PokyhDecorative.periwinkle(PokyhTheme.colors.isDark).fill

/** The bar over the stage: room for the way back. */
private val BAR = 56.dp

/** The widest a sheet gets on a window that has room for more. */
private val SHEET = 480.dp

/**
 * The stage with its sheet. The sheet is exactly as tall as what is in it and stands on the keyboard
 * when that is open, so there is never an empty half of a screen; [full] pulls it up to the bar (a
 * search that needs the room). [away]: it is gone, the mascot has the stage to itself.
 *
 * [picture]: the app begins with this screen, so the mascot is there with reduced motion, too. Everywhere
 * else it isn't then, and the sheet has all the room.
 *
 * [footer] stays at the bottom of the sheet, over the keyboard, whatever else is scrolled.
 */
@Composable
internal fun StageScaffold(
    stage: Stage,
    full: Boolean,
    away: Boolean,
    picture: Boolean = false,
    bar: @Composable () -> Unit = {},
    behind: @Composable BoxScope.() -> Unit = {},
    footer: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val bare = stage.still && !picture
    val whole = full || bare
    val fullness = remember { Animatable(if (whole) 1f else 0f) }
    LaunchedEffect(whole) { fullness.animateTo(if (whole) 1f else 0f, spring(dampingRatio = 1f, stiffness = 340f)) }
    // While the app starts there is only the logo: the sheet comes with its first leap.
    val down = away || stage.starting
    val gone = remember { Animatable(if (down) 1f else 0f) }
    LaunchedEffect(down) {
        if (down) gone.animateTo(1f, tween(380, easing = { Leave.at(it) }))
        else gone.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 300f))
    }
    // Another screen with a sheet of its own: this one goes on from its height, only the contents change.
    val before = remember { stage.sheetTall }
    val carry = remember { Animatable(if (before > 0) 1f else 0f) }
    LaunchedEffect(Unit) { carry.animateTo(0f, spring(dampingRatio = 1f, stiffness = 340f)) }
    val paper = PokyhTheme.colors.surface
    val ime = WindowInsets.ime
    val nav = WindowInsets.navigationBars
    val status = WindowInsets.statusBars

    // The logo of the start stays until the sheet is there.
    // Over the app (another account): a touch beside the fields must not reach what lies beneath.
    StageRoom(stage, Modifier.pointerInput(Unit) {}, figure = !bare || stage.starting) {
        behind()
        Layout(
            contents = listOf(
                { Box(Modifier.fillMaxSize().clip(if (stage.panel == null) PokyhShapes.sheet else PokyhShapes.side).background(paper)) },
                content,
                footer,
            ),
            modifier = Modifier.fillMaxSize(),
        ) { (surfaces, bodies, feet), constraints ->
            val w = constraints.maxWidth
            val h = constraints.maxHeight
            val beside = !bare && (w > h && h < 520.dp.roundToPx() || w >= 840.dp.roundToPx())
            val top = status.getTop(this)
            val low = max(ime.getBottom(this), nav.getBottom(this))
            val sheet = if (beside) max(SHEET.roundToPx(), (w * 0.44f).roundToInt()).coerceAtMost((w * 0.62f).roundToInt()) else w
            val inner = minOf(sheet, SHEET.roundToPx() + 48.dp.roundToPx())
            val foot = feet.map { it.measure(Constraints(minWidth = inner, maxWidth = inner)) }
            val under = foot.sumOf { it.height }
            val ceiling = if (beside) top else top + BAR.roundToPx()
            val room = (h - low - ceiling).coerceAtLeast(0)
            val body = bodies.map { it.measure(Constraints(minWidth = inner, maxWidth = inner, maxHeight = (room - under).coerceAtLeast(0))) }
            val hug = body.maxOfOrNull { it.height } ?: 0
            // As tall as its contents, or all the room there is.
            val own = if (beside) room.toFloat() else lerp((hug + under).toFloat(), room.toFloat(), fullness.value)
            val tall = if (beside) own else lerp(own, before, carry.value)
            val fall = gone.value * (tall + low + 48.dp.toPx())
            val y = h - low - tall + if (beside) 0f else fall
            val x = if (beside) w - sheet + (gone.value * sheet) else 0f
            stage.top = top.toFloat()
            stage.sheetTop = y
            stage.sheetTall = tall
            stage.panel = if (beside) Rect(0f, top.toFloat(), x, h.toFloat()) else null
            val surface = surfaces.map { it.measure(Constraints.fixed(sheet, if (beside) h else (tall + low + 64.dp.toPx()).roundToInt().coerceAtLeast(0))) }
            layout(w, h) {
                val sx = x.roundToInt()
                val sy = y.roundToInt()
                surface.forEach { it.place(sx, if (beside) 0 else sy) }
                val left = sx + (sheet - inner) / 2
                // Beside the stage the form stands in the middle of its height.
                val lead = if (beside) ((tall - hug - under) / 2).roundToInt().coerceAtLeast(0) else 0
                // While the logo stands the sheet is where it will be, but not to be seen: its letters and
                // shapes are painted for the first time then, and not on its way up.
                val seen: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = {
                    val rehearses = stage.starting && !away && !beside
                    alpha = if (rehearses) FAINT else 1 - carry.value
                    translationY = if (rehearses) -fall else 0f
                    compositingStrategy = if (rehearses) CompositingStrategy.ModulateAlpha else CompositingStrategy.Auto
                }
                body.forEach { it.placeWithLayer(left, sy + lead, layerBlock = seen) }
                foot.forEach { it.placeWithLayer(left, if (beside) sy + lead + hug else sy + tall.roundToInt() - under, layerBlock = seen) }
            }
        }
        Row(Modifier.fillMaxWidth().statusBarsPadding().height(BAR).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) { bar() }
    }
}


/** The empty stage with the mascot on it (without: not [figure]), and whatever [content] puts between the two. */
@Composable
internal fun StageRoom(stage: Stage, modifier: Modifier = Modifier, ground: Boolean = true, figure: Boolean = true, content: @Composable BoxScope.() -> Unit) {
    if (!stage.still) LaunchedEffect(stage) { while (true) withFrameNanos(stage::tick) }
    val color = stageColor()
    val dark = PokyhTheme.colors.isDark
    Box(
        modifier
            .fillMaxSize()
            .then(if (ground) Modifier.background(color) else Modifier)
            .onGloballyPositioned {
                stage.root = it
                stage.width = it.size.width.toFloat()
                stage.height = it.size.height.toFloat()
            },
    ) {
        if (ground) Snowfall()
        if (ground && figure) Spotlight(stage, dark)
        content()
        StartName(stage)
        if (figure) Figure(stage, dark)
        if (stage.starting && !stage.still) FirstStrokes(stage.drawn)
        if (!stage.still) {
            Bubble(stage)
            Touch(stage)
        }
    }
}

/** The moment to draw; with reduced motion one at which everything has long arrived. */
internal fun Stage.now() = if (still) seconds() + 60f else seconds()

/** The app's name under the logo while it starts: the system's own picture of it, gone as the mascot leaves. */
@Composable
private fun BoxScope.StartName(stage: Stage) {
    AnimatedVisibility(stage.starting && stage.openedAt < 0, Modifier.align(Alignment.Center), enter = EnterTransition.None, exit = fadeOut(tween(140))) {
        Image(
            painterResource(R.drawable.pokyh_splash_name),
            contentDescription = null,
            modifier = Modifier.requiredSize(288.dp),
            colorFilter = ColorFilter.tint(PokyhDecorative.periwinkle(PokyhTheme.colors.isDark).ink),
        )
    }
}

/** Soft light behind it where it stands free. */
@Composable
private fun Spotlight(stage: Stage, dark: Boolean) {
    val light = rememberLight(stage, dark)
    Canvas(Modifier.fillMaxSize().ownLayer()) { light(stage, light()) }
}

/** The light's colour, nothing at all where the mascot does not stand free. Asked while drawing. */
@Composable
internal fun rememberLight(stage: Stage, dark: Boolean): () -> Color {
    // Deeper than the stage in light, so the white sheet in front of it stays an edge of its own.
    val light = if (dark) Color.White.copy(alpha = 0.045f) else Brand.accent.copy(alpha = 0.13f)
    val lit = stage.seat !is Seat.Field && stage.seat != Seat.Logo
    val seen = remember { Animatable(if (lit) 1f else 0f) }
    LaunchedEffect(lit) { seen.animateTo(if (lit) 1f else 0f, tween(300)) }
    return { light.copy(alpha = light.alpha * seen.value) }
}

/**
 * Draws the light. It lies on the stage: right after the stage's colour, beneath all that stands or slides in
 * front of it. [open]: the app is open that far already (pixels), and the light only round it.
 */
internal fun DrawScope.light(stage: Stage, color: Color, open: Float = 0f) {
    val p = stage.lightAt(stage.now()) ?: return
    val far = Stage.LIGHT * p.unit
    if (color.alpha <= 0.001f || p.unit < 2f * density || open >= far) return
    if (open <= 0f) drawCircle(color, far, lightMiddle(p))
    else drawCircle(color, (far + open) / 2, lightMiddle(p), style = Stroke(far - open))
}

/** The middle of the light, and of the circle the app opens in. */
internal fun lightMiddle(p: Perch) = Offset(p.x, p.groundY - Stage.LIGHT_MIDDLE * p.unit)

// ── The mascot ───────────────────────────────────────────────────────────────

@Composable
internal fun Figure(stage: Stage, dark: Boolean) {
    if (LocalArtStyle.current == ArtStyle.Pixel) {
        SideEffect { stage.painted.complete() }
        PixelFigure(stage)
        return
    }
    val painter = remember(dark) { CleanPainter(dark, pictures = true) }
    val stance = remember { Stance() }
    LaunchedEffect(stage, dark) {
        // What it does first is needed in a moment, all the rest once it stands there itself.
        if (stage.starting) withContext(Work.reading) { paintAhead(stage.quality, dark, FIRST_MOODS) }
        stage.painted.complete()
        untilSmooth()
        withContext(Work.reading) { paintAhead(stage.quality, dark) }
    }
    // The system's own picture of it has no hat: it is put on as it wakes.
    val hat = animateFloatAsState(if (LocalSeason.current == Season.Christmas && !stage.starting) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 380f), label = "hat")
    Canvas(Modifier.fillMaxSize().ownLayer()) {
        val t = stage.now()
        val p = stage.where(t) ?: return@Canvas
        val out = stage.leaving(t)
        if (out >= 1f) return@Canvas
        stance.cut = p.cut
        stance.grip = p.grip
        drawIntoCanvas {
            val canvas = it.nativeCanvas
            val save = canvas.save()
            // The app opens where it stands: it jumps in.
            canvas.translate(p.x, p.groundY - out * 40.dp.toPx())
            val size = 1 - Leave.at(out)
            canvas.scale(size, size, 0f, -14 * p.unit)
            // Behind a field it only shows above it; at the bottom of the screen the sheet's edge is enough.
            stage.film.draw(canvas, painter, t, p.unit, stage.quality, stance, shadow = p.ground, still = stage.still, hat = hat.value)
            canvas.restoreToCount(save)
        }
    }
}

/** The pixel mascot has poses, no film: the same places, its lower part hidden behind the edge. */
@Composable
private fun PixelFigure(stage: Stage) {
    val look = stage.mood.pixels()
    val key = stage.moodKey
    val hat = Wear.Item.SantaHat.takeIf { LocalSeason.current == Season.Christmas }
    val scene = remember(look, key, hat) { PixelScene(PIXEL_W, Mascot.H + PIXEL_TOP, mascotLayers(look, key, marksBeside = false, wear = hat), x0 = (Mascot.W - PIXEL_W) / 2, y0 = -PIXEL_TOP) }
    Box(
        Modifier
            .fillMaxSize()
            .ownLayer()
            .drawWithContent {
                val p = stage.where(stage.now())
                if (p != null && !p.ground && p.cut < Perch.STANDING) clipRect(bottom = p.y) { this@drawWithContent.drawContent() } else drawContent()
            },
    ) {
        PixelArt(
            scene,
            clip = false,
            modifier = Modifier.layout { measurable, constraints ->
                val t = stage.now()
                val p = stage.where(t)
                val unit = p?.unit ?: 1f
                val child = measurable.measure(Constraints.fixedWidth((PIXEL_W * unit).roundToInt().coerceAtLeast(1)))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    if (p != null && stage.leaving(t) < 1f) child.placeWithLayer((p.x - child.width / 2).roundToInt(), (p.groundY - 33 * unit - PIXEL_TOP * unit).roundToInt()) {
                        val size = 1 - Leave.at(stage.leaving(t))
                        scaleX = size; scaleY = size
                    }
                }
            },
        )
    }
}

private const val PIXEL_W = 56
private const val PIXEL_TOP = 12

/** The nearest pose the pixel mascot has. */
private fun Mood.pixels(): MascotLook {
    val arms = when (hands) {
        dev.plattnericus.pokyh.ui.clean.Hands.Wave -> Mascot.Arms.Wave
        dev.plattnericus.pokyh.ui.clean.Hands.Cheer -> Mascot.Arms.Cheer
        dev.plattnericus.pokyh.ui.clean.Hands.Fists -> Mascot.Arms.Fists
        dev.plattnericus.pokyh.ui.clean.Hands.Thumb -> Mascot.Arms.Thumb
        dev.plattnericus.pokyh.ui.clean.Hands.Lens -> Mascot.Arms.Lens
        dev.plattnericus.pokyh.ui.clean.Hands.Cover -> Mascot.Arms.Cover
        dev.plattnericus.pokyh.ui.clean.Hands.Peek -> Mascot.Arms.Peek
        else -> Mascot.Arms.Down
    }
    val motion = when (does) {
        dev.plattnericus.pokyh.ui.clean.Act.Hop -> MascotMotion.Hop
        dev.plattnericus.pokyh.ui.clean.Act.Jump -> MascotMotion.Jump
        dev.plattnericus.pokyh.ui.clean.Act.Flip -> MascotMotion.Flip
        dev.plattnericus.pokyh.ui.clean.Act.Shake -> MascotMotion.Shake
        else -> if (anger) MascotMotion.Fume else if (zap) MascotMotion.Buzz else MascotMotion.Bob
    }
    return MascotLook(
        Mascot.Pose(eyes, lookX.roundToInt() to lookY.roundToInt(), mouth, arms),
        blink = blink, wave = arms == Mascot.Arms.Wave, mark = mark, sweat = sweat, think = think, anger = anger, zap = zap, motion = motion,
    )
}

/** How far it is gone when the app opens, 0…1. */
private fun Stage.leaving(t: Float) = if (openedAt < 0) 0f else ((t - openedAt) / 0.32f).coerceIn(0f, 1f)

// ── What it says ─────────────────────────────────────────────────────────────

@Composable
private fun Bubble(stage: Stage) {
    var shown by remember { mutableStateOf<Say?>(null) }
    val pop = remember { Animatable(0f) }
    val say = stage.say.takeIf { stage.seat !is Seat.Field && !stage.starting }
    LaunchedEffect(say?.key) {
        if (say == null) {
            pop.animateTo(0f, tween(110))
            shown = null
        } else {
            if (shown != null) pop.animateTo(0f, tween(90))
            shown = say
            // After whatever it does with its hands.
            delay(260)
            pop.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 520f))
        }
    }
    LaunchedEffect(say?.words) { if (say != null && shown?.key == say.key) shown = say }
    val words = shown?.words ?: return
    val paper = PokyhTheme.colors.surface
    val beside = remember { booleanArrayOf(false) }
    // Where the tail starts, from the bubble's left edge. A hat sits on the right: the bubble makes room for it.
    val tailX = remember { floatArrayOf(0f) }
    val hat = LocalSeason.current == Season.Christmas
    Box(
        Modifier
            .layout { measurable, constraints ->
                val p = stage.where(stage.now())
                beside[0] = !stage.tall
                val margin = 16.dp.roundToPx()
                val width = (if (beside[0] && p != null) constraints.maxWidth - (p.x + 17 * p.unit).roundToInt() - margin - TAIL.roundToPx() else 280.dp.roundToPx())
                    .coerceIn(80.dp.roundToPx(), max(80.dp.roundToPx(), constraints.maxWidth - 2 * margin))
                val child = measurable.measure(Constraints(maxWidth = width))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    if (p == null) return@layout
                    val x: Float
                    val y: Float
                    if (beside[0]) {
                        x = p.x + 16.5f * p.unit + TAIL.toPx()
                        y = p.headY + 5 * p.unit - child.height / 2
                    } else {
                        val centred = p.x - child.width / 2
                        x = (if (hat) minOf(centred, p.x + 1.5f * p.unit - child.width) else centred).coerceIn(margin.toFloat(), max(margin, constraints.maxWidth - margin - child.width).toFloat())
                        tailX[0] = (if (hat) p.x - 5 * p.unit else p.x) - x
                        y = p.headY - TAIL.toPx() - 6.dp.toPx() - child.height - (if (stage.mood.mark != null || stage.mood.anger) 9 * p.unit else 0f)
                    }
                    child.placeWithLayer(x.roundToInt().coerceIn(margin, max(margin, constraints.maxWidth - margin - child.width)), y.roundToInt()) {
                        val v = pop.value
                        alpha = (v * 1.6f).coerceIn(0f, 1f)
                        scaleX = 0.5f + 0.5f * v
                        scaleY = 0.5f + 0.5f * v
                        transformOrigin = if (beside[0]) TransformOrigin(0f, 0.6f) else TransformOrigin(tailX[0] / child.width.coerceAtLeast(1), 1.15f)
                    }
                }
            }
            .drawBehind {
                val r = 17.dp.toPx()
                val tail = TAIL.toPx()
                val path = Path().apply {
                    addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, r, r))
                    if (beside[0]) {
                        val m = size.height / 2
                        moveTo(1f, m - 7.dp.toPx())
                        quadraticTo(-tail * 0.35f, m + 1.dp.toPx(), -tail, m + 7.dp.toPx())
                        quadraticTo(-tail * 0.1f, m + 9.dp.toPx(), 1f, m + 8.dp.toPx())
                    } else {
                        val m = tailX[0].coerceIn(r + 9.dp.toPx(), max(r + 9.dp.toPx(), size.width - r - 9.dp.toPx()))
                        moveTo(m - 9.dp.toPx(), size.height - 1)
                        quadraticTo(m - 1.dp.toPx(), size.height + tail * 0.4f, m, size.height + tail)
                        quadraticTo(m + 1.dp.toPx(), size.height + tail * 0.4f, m + 9.dp.toPx(), size.height - 1)
                    }
                    close()
                }
                drawPath(path, paper)
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(words, style = PokyhType.headline.copy(fontWeight = FontWeight.Bold), color = PokyhTheme.colors.textPrimary, maxLines = 2)
    }
}

private val TAIL = 10.dp

/** The mascot can be tapped: it is glad about it, but not six times in a row. */
@Composable
private fun Touch(stage: Stage) {
    val t = strings().login
    val taps = remember { ArrayDeque<Long>() }
    var mad by remember { mutableStateOf(0) }
    if (stage.seat == Seat.Floor) return
    Box(
        Modifier
            .layout { measurable, constraints ->
                val p = stage.where(stage.now())
                val side = ((p?.unit ?: 0f) * 30).roundToInt().coerceAtLeast(1)
                val tall = if (p == null) 1 else (if (p.standing) side else (p.unit * 20).roundToInt()).coerceAtLeast(1)
                val child = measurable.measure(Constraints.fixed(side, tall))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    if (p != null) child.place((p.x - side / 2).roundToInt(), p.headY.roundToInt())
                }
            }
            .clickable(interactionSource = null, indication = null, onClickLabel = t.mascotTapLabel) {
                val now = System.currentTimeMillis()
                taps.addLast(now)
                while (taps.isNotEmpty() && now - taps.first() > 3_000) taps.removeFirst()
                if (taps.size >= 6) {
                    taps.clear()
                    mad++
                } else if (mad == 0 || stage.mood != Moods.angry) {
                    stage.key()
                }
            },
    )
    LaunchedEffect(mad) {
        if (mad == 0) return@LaunchedEffect
        val before = stage.mood
        val said = stage.say
        stage.feel(Moods.angry)
        stage.say = Say(t.mascotTooMuch, "mad")
        delay(2200)
        if (stage.mood == Moods.angry) stage.feel(if (before == Moods.angry) Moods.calm else before.copy(does = null))
        if (stage.say?.key == "mad") stage.say = said
    }
}

/** What the app is for, in the order of its tabs. */
internal val THINGS = listOf(PixelIconName.Timetable, PixelIconName.Mail, PixelIconName.Grades, PixelIconName.Meal)


/**
 * The app's name over the mascot, where there is room for it: at the very top, or [large] in the middle
 * of what is empty above the light.
 */
@Composable
internal fun BoxScope.Wordmark(stage: Stage, shown: Boolean, large: Boolean = false) {
    val roomy = with(LocalDensity.current) { if (large) stage.skyline - stage.top > 104.dp.toPx() else stage.sheetTop - stage.top > 400.dp.toPx() }
    // Only once the sheet stands: while it still comes up there is room that is gone a moment later.
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(shown) {
        settled = false
        if (shown) { delay(420); settled = true }
    }
    AnimatedVisibility(shown && settled && roomy, Modifier.align(Alignment.TopCenter), enter = fadeIn(tween(300)), exit = fadeOut(tween(110))) {
        Text(
            "POKYH",
            style = if (large) PokyhType.display.copy(fontSize = 56.sp, lineHeight = 60.sp, letterSpacing = (-0.045).em) else PokyhType.title2.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp),
            color = PokyhDecorative.periwinkle(PokyhTheme.colors.isDark).ink,
            modifier = Modifier.layout { measurable, constraints ->
                val child = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                layout(child.width, constraints.maxHeight) {
                    child.place(0, (if (large) (stage.top + stage.skyline - child.height) / 2 else stage.top + 18.dp.toPx()).roundToInt())
                }
            },
        )
    }
}

/** What it is busy with while the app signs in, once that takes a while: a word of its own and what it is at, another one every moment. */
@Composable
internal fun BoxScope.WorkWords(stage: Stage, status: String, register: Boolean) {
    val t = strings().errors
    // Without a status the app is done already, and only the stage has not opened yet.
    val waiting = status.isNotEmpty()
    LaunchedEffect(stage, waiting) { if (waiting) stage.strain() }
    val long = stage.strainsAt >= 0
    // What the app itself has to say comes first.
    if (long && waiting && status != t.connecting) return StageWords(stage, status, "", large = false)
    val words = remember(t, stage.words) { t.workWords.shuffled(kotlin.random.Random(stage.words)) }
    val on = listOf(if (register) t.workRegister else "WebUntis", t.workData, "POKYH")
    // By the stage's clock: from the sign-in to the app's opening the same words go on.
    val n by remember { derivedStateOf { stage.wordsSaid() } }
    StageWords(stage, if (long) words[n % words.size] else "", if (long) on[n % on.size] else "", large = false)
}

/** The words under the mascot while it works, and its hello when it is done. */
@Composable
internal fun BoxScope.StageWords(stage: Stage, title: String, sub: String, large: Boolean) {
    androidx.compose.animation.AnimatedContent(
        targetState = Triple(title, sub, large),
        transitionSpec = {
            androidx.compose.animation.ContentTransform(
                androidx.compose.animation.fadeIn(tween(220, delayMillis = 90)),
                androidx.compose.animation.fadeOut(tween(110)),
                sizeTransform = null,
            )
        },
        contentAlignment = Alignment.TopCenter,
        label = "stageWords",
        modifier = Modifier.align(Alignment.TopCenter).layout { measurable, constraints ->
            val child = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
            layout(constraints.maxWidth, constraints.maxHeight) {
                child.place((constraints.maxWidth - child.width) / 2, (stage.underLight + 20.dp.toPx()).roundToInt())
            }
        },
    ) { (words, more, big) ->
        Column(Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val ink = PokyhDecorative.periwinkle(PokyhTheme.colors.isDark).ink
            Text(
                words,
                style = if (big) PokyhType.display.copy(fontWeight = FontWeight.ExtraBold) else PokyhType.headline,
                color = if (big) PokyhTheme.colors.textPrimary else ink,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            if (more.isNotEmpty()) Text(more, style = PokyhType.body, color = ink, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        }
    }
}
