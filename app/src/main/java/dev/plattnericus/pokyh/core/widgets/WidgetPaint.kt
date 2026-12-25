package dev.plattnericus.pokyh.core.widgets

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.core.content.res.ResourcesCompat
import dev.plattnericus.pokyh.R
import dev.plattnericus.pokyh.core.art.ArtStyle
import dev.plattnericus.pokyh.ui.clean.CleanPainter
import dev.plattnericus.pokyh.ui.clean.Worn
import dev.plattnericus.pokyh.ui.clean.cleanScene
import dev.plattnericus.pokyh.ui.clean.restingMascot
import dev.plattnericus.pokyh.ui.pixel.Mascot
import dev.plattnericus.pokyh.ui.pixel.MascotLook
import dev.plattnericus.pokyh.ui.pixel.PixelScene
import dev.plattnericus.pokyh.ui.pixel.PixelSprite
import dev.plattnericus.pokyh.ui.pixel.mascotLayers
import dev.plattnericus.pokyh.ui.pixel.stateScene
import dev.plattnericus.pokyh.ui.pixel.toBitmap
import java.io.File
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Draws what a widget can only show as a picture. White where the widget tints it. */
internal object WidgetPaint {

    // ── Words ───────────────────────────────────────────────────────────────

    /** Large system letters make the words larger, up to where a small tile still holds them. */
    private const val MOST_SCALE = 1.2f

    private fun paint(context: Context, size: Float, weight: Int): TextPaint {
        val metrics = context.resources.displayMetrics
        return TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = Color.WHITE
            typeface = ResourcesCompat.getFont(context, R.font.plus_jakarta_sans_variable)
            fontVariationSettings = "'wght' $weight"
            textSize = size * metrics.density * context.resources.configuration.fontScale.coerceIn(0.9f, MOST_SCALE)
            // The website's tight headings.
            letterSpacing = if (size >= 20f) -0.03f else if (size >= 14f) -0.012f else 0f
        }
    }

    // Lint wants LineBreaker's constants: the same values, in a class only Android 10 and later have.
    @SuppressLint("WrongConstant")
    private fun layout(text: CharSequence, paint: TextPaint, width: Int, lines: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(1))
            .setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false)
            .setLineSpacing(0f, if (paint.textSize > 0 && lines > 1) 0.98f else 1f)
            .setBreakStrategy(if (lines > 1) Layout.BREAK_STRATEGY_BALANCED else Layout.BREAK_STRATEGY_SIMPLE)
            .build()

    fun words(context: Context, text: String, size: Float, weight: Int, most: Int, lines: Int, struck: Boolean): Bitmap {
        val paint = paint(context, size, weight).apply { isStrikeThruText = struck }
        val said = if (lines == 1) TextUtils.ellipsize(text.replace('\n', ' '), paint, most.toFloat(), TextUtils.TruncateAt.END) else text
        val laid = layout(said, paint, if (lines == 1) min(most, ceil(paint.measureText(said, 0, said.length)).toInt() + 1) else most, lines)
        val wide = (0 until laid.lineCount).maxOf { ceil(laid.getLineWidth(it)).toInt() }.coerceIn(1, max(1, most)) + 1
        val picture = Bitmap.createBitmap(wide, laid.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        laid.draw(Canvas(picture))
        return picture
    }

    fun widthOf(context: Context, text: String, size: Float, weight: Int): Float = ceil(paint(context, size, weight).measureText(text)) + 2

    /** How high one line of [size] is. */
    fun highOf(context: Context, size: Float): Int = paint(context, size, 500).fontMetricsInt.let { it.descent - it.ascent }

    fun fitting(context: Context, text: String, sizes: List<Float>, weight: Int, width: Int, lines: Int, high: Int): Float? = sizes.firstOrNull { size ->
        val paint = paint(context, size, weight)
        text.split(' ', '-').all { paint.measureText(it) <= width } &&
            layout(text, paint, width, 20).let { it.lineCount <= lines && it.height <= high }
    }

    fun hasEmoji(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val c = text.codePointAt(i)
            if (c >= 0x1F000 || c == 0xFE0F || c in 0x2600..0x27BF || c in 0x2B00..0x2BFF) return true
            i += Character.charCount(c)
        }
        return false
    }

    // ── Icons ───────────────────────────────────────────────────────────────

    fun icon(vector: ImageVector, px: Int): Bitmap {
        val picture = Bitmap.createBitmap(max(1, px), max(1, px), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        canvas.scale(px / vector.viewportWidth, px / vector.viewportHeight)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        for (node in vector.root) {
            if (node is VectorPath) canvas.drawPath(node.pathData.toPath().apply { fillType = node.pathFillType }.asAndroidPath(), paint)
        }
        return picture
    }

    /** The empty circle of an open to-do. */
    fun circle(px: Int, line: Float): Bitmap {
        val picture = Bitmap.createBitmap(max(1, px), max(1, px), Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = line }
        Canvas(picture).drawCircle(px / 2f, px / 2f, (px - line) / 2f, paint)
        return picture
    }

    // ── The mascot and the scenes ───────────────────────────────────────────

    /** How far the clean mascot's hands and hat reach over its own box. */
    private const val REACH = 5f

    fun mascot(style: ArtStyle, pose: Mascot.Pose, dark: Boolean, width: Int, shades: Boolean = false): Bitmap = when (style) {
        ArtStyle.Clean -> {
            val s = width / (Mascot.W + 2 * REACH)
            val picture = Bitmap.createBitmap(max(1, width), max(1, ((Mascot.H + REACH + 1) * s).roundToInt()), Bitmap.Config.ARGB_8888)
            Canvas(picture).apply {
                scale(s, s)
                translate(REACH, REACH)
                CleanPainter(dark, pictures = false).draw(this, restingMascot(pose, if (shades) Worn.Shades else null))
            }
            picture
        }
        ArtStyle.Pixel -> PixelScene(Mascot.W + 2, Mascot.H + 1, mascotLayers(MascotLook(pose), "widget"), x0 = -1, y0 = 0).toBitmap(width, dark)
    }

    fun scene(style: ArtStyle, sprite: PixelSprite, dark: Boolean, width: Int): Bitmap = when (style) {
        ArtStyle.Clean -> {
            val drawing = cleanScene(sprite)
            val s = width / drawing.w
            val picture = Bitmap.createBitmap(max(1, width), max(1, (drawing.h * s).roundToInt()), Bitmap.Config.ARGB_8888)
            Canvas(picture).apply {
                scale(s, s)
                translate(-drawing.x0, -drawing.y0)
                CleanPainter(dark, pictures = false).draw(this, drawing.nodes)
            }
            picture
        }
        ArtStyle.Pixel -> stateScene(sprite).toBitmap(width, dark)
    }

    // ── Photos ──────────────────────────────────────────────────────────────

    /**
     * The photo in [file], cut to [width] × [height] with corners of [radius]; [words] says how much of
     * it, from below, white words lie on: that much gets dark.
     */
    fun photo(file: File, width: Int, height: Int, radius: Float): Bitmap? {
        if (width <= 0 || height <= 0) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= width && bounds.outHeight / (sample * 2) >= height) sample *= 2
        val source = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val scale = max(width / source.width.toFloat(), height / source.height.toFloat())
        val cutW = (width / scale).roundToInt().coerceIn(1, source.width)
        val cutH = (height / scale).roundToInt().coerceIn(1, source.height)
        val from = Rect((source.width - cutW) / 2, (source.height - cutH) / 2, (source.width + cutW) / 2, (source.height + cutH) / 2)
        val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        val all = RectF(0f, 0f, width.toFloat(), height.toFloat())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawPath(Path().apply { addRoundRect(all, radius, radius, Path.Direction.CW) }, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(source, from, all, paint)
        source.recycle()
        return picture
    }
}
