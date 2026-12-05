package dev.plattnericus.pokyh.ui.recap

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import androidx.core.content.FileProvider
import dev.plattnericus.pokyh.core.recap.RecapTerrain
import java.io.File
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One page of the story as a picture to share (pageShot.ts): a story's size (1080 × 1920 at scale
 * 2), in the page's colors over the same contour lines, its words with the figure (or name) large
 * in the middle, POKYH's name and address at the foot.
 */
internal object PageShot {
    class Row(val label: String, val value: String)
    class Meter(val value: Double, val limit: Double, val you: String, val limitLabel: String)

    class Shot(
        val bg: Int,
        val soft: Int,
        val chip: Int,
        val accent: Int,
        /** The story's landscape and the page's place in it. */
        val seed: String,
        val index: Int,
        val title: String,
        val site: String,
        var lead: String? = null,
        var big: String? = null,
        var line: String? = null,
        var small: String? = null,
        var rows: List<Row> = emptyList(),
        var meter: Meter? = null,
    )

    const val W = 540f
    const val H = 960f
    private const val COLUMN = 460f

    private class Block(val lines: List<String>, val paint: Paint, val gap: Float, val height: Float)

    private fun color(hex: Int, alpha: Float = 1f) = ((alpha * 255).toInt().coerceIn(0, 255) shl 24) or (hex and 0xFFFFFF)

    private fun paint(size: Float, weight: Int, color: Int, align: Paint.Align = Paint.Align.CENTER) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Typeface.create(Typeface.DEFAULT, weight, false)
        else Typeface.create(Typeface.DEFAULT, if (weight >= 700) Typeface.BOLD else Typeface.NORMAL)
        textSize = size
        this.color = color
        textAlign = align
    }

    private fun wrap(text: String, paint: Paint, max: Float): List<String> {
        val lines = ArrayList<String>()
        var line = ""
        for (word in text.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
            val next = if (line.isEmpty()) word else "$line $word"
            if (line.isNotEmpty() && paint.measureText(next) > max) {
                lines.add(line)
                line = word
            } else {
                line = next
            }
        }
        if (line.isNotEmpty()) lines.add(line)
        return lines
    }

    /** [scale] 2 for sharing; smaller for the overview's tiles. */
    fun image(shot: Shot, scale: Float = 2f): Bitmap {
        val bitmap = Bitmap.createBitmap(ceil(W * scale).toInt(), ceil(H * scale).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(scale, scale)
        draw(shot, canvas)
        return bitmap
    }

    private fun draw(shot: Shot, cg: Canvas) {
        val soft = color(shot.soft)
        val accent = color(shot.accent)
        val white = 0xFFFFFFFF.toInt()
        // The ground: the page's color, the contour lines over it.
        cg.drawColor(color(shot.bg))
        val lines = RecapTerrain.lines(RecapTerrain.waves(shot.seed), W.toDouble(), H.toDouble(), shot.index, 0.0, null)
        cg.drawLines(lines.plain, 0, lines.plainSize, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = 1f; color = color(shot.soft, 0.1f) })
        cg.drawLines(lines.strong, 0, lines.strongSize, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = 1.6f; color = color(shot.soft, 0.22f) })

        fun block(text: String?, size: Float, weight: Int, color: Int, gap: Float): Block? {
            if (text.isNullOrEmpty()) return null
            val p = paint(size, weight, color)
            val l = wrap(text, p, COLUMN)
            return Block(l, p, gap, l.size * size * 1.18f)
        }

        // The figure or the name: one line as large as fits, or two for a long name.
        var big: Block? = null
        val text = shot.big
        if (!text.isNullOrEmpty()) {
            fun fits(l: List<String>, size: Float) = l.all { paint(size, 800, accent).measureText(it) <= COLUMN + 10 }
            var size = 190f
            var l = listOf(text)
            while (size > 40 && !fits(l, size)) size -= 4
            if (size < 84 && text.contains(" ")) {
                val words = text.split(" ")
                val half = ceil(words.size / 2.0).toInt()
                l = listOf(words.take(half).joinToString(" "), words.drop(half).joinToString(" "))
                size = 150f
                while (size > 36 && !fits(l, size)) size -= 4
            }
            big = Block(l, paint(size, 800, accent), 18f, l.size * size * 0.98f)
        }
        val blocks = listOfNotNull(block(shot.lead, 26f, 700, soft, 16f), big, block(shot.line, 30f, 800, white, 12f), block(shot.small, 21f, 600, soft, 0f))
        val rowsHeight = if (shot.rows.isEmpty()) 0f else 26f + shot.rows.size * 46f
        val meterHeight = if (shot.meter == null) 0f else 110f
        val total = blocks.sumOf { (it.height + it.gap).toDouble() }.toFloat() + rowsHeight + meterHeight
        var y = max(150f, (H - total) / 2 - 10)

        for (b in blocks) {
            val lineHeight = b.height / b.lines.size
            for (l in b.lines) {
                y += lineHeight
                cg.drawText(l, W / 2, y - lineHeight * 0.2f, b.paint)
            }
            y += b.gap
        }

        val fill = Paint()
        shot.meter?.let { m ->
            val left = (W - 420) / 2
            val at = m.value.coerceIn(0.0, 100.0).toFloat()
            y += 46
            fill.color = color(shot.chip); cg.drawRect(left, y, left + 420, y + 12, fill)
            fill.color = accent; cg.drawRect(left, y, left + 420 * at / 100, y + 12, fill)
            val mark = left + 420 * m.limit.toFloat() / 100
            fill.color = white; cg.drawRect(mark - 1.5f, y - 8, mark + 1.5f, y + 20, fill)
            val f = paint(17f, 700, soft, Paint.Align.LEFT)
            val youWidth = f.measureText(m.you)
            cg.drawText(m.you, min(left + 420 - youWidth, max(left, left + 420 * at / 100 - youWidth / 2)), y - 14, f)
            cg.drawText(m.limitLabel, mark, y + 46, paint(17f, 700, soft))
            y += 64
        }

        if (shot.rows.isNotEmpty()) {
            val left = (W - COLUMN) / 2
            y += 26
            fill.color = color(shot.soft, 0.22f)
            cg.drawRect(left, y, left + COLUMN, y + 1, fill)
            val valuePaint = paint(22f, 800, white, Paint.Align.RIGHT)
            val labelPaint = paint(21f, 600, soft, Paint.Align.LEFT)
            for (row in shot.rows) {
                val valueWidth = valuePaint.measureText(row.value)
                var label = row.label
                while (label.length > 1 && labelPaint.measureText(label) > COLUMN - valueWidth - 24) label = label.dropLast(2) + "…"
                cg.drawText(label, left, y + 30, labelPaint)
                cg.drawText(row.value, left + COLUMN, y + 30, valuePaint)
                y += 46
                fill.color = color(shot.soft, 0.22f)
                cg.drawRect(left, y, left + COLUMN, y + 1, fill)
            }
        }

        // The recap's title above, POKYH and its address below.
        cg.drawText(shot.title, W / 2, 78f, paint(21f, 700, soft))
        cg.drawText("POKYH", W / 2, H - 78, paint(32f, 800, white))
        cg.drawText(shot.site, W / 2, H - 48, paint(18f, 600, soft))
    }

    /** Shares the page as a PNG of its own name, with a line about the recap. */
    suspend fun share(context: Context, shot: Shot, name: String, text: String, subject: String) {
        // Drawn and written off the main thread; the share sheet opens on it.
        val file = withContext(Dispatchers.IO) {
            val bitmap = image(shot)
            val dir = File(context.cacheDir, "shared").apply { mkdirs() }
            File(dir, name).also { f -> f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, text)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
