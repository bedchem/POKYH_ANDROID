package dev.plattnericus.pokyh.core.recap

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Base64
import kotlin.math.abs

/**
 * The website's own drawing code (components/recap/terrain.ts, cardFrame.ts, pixelFont.ts,
 * pixelWipe.ts, TypeCard.tsx, RecapStory.tsx), run once into resources/recap-visual-golden.json,
 * against this port: the same contour lines, card pixels, letters, deal and foil.
 */
class RecapArtGoldenTest {
    private val golden: JsonObject by lazy {
        Json.parseToJsonElement(javaClass.classLoader!!.getResource("recap-visual-golden.json")!!.readText()).jsonObject
    }

    private fun numbers(e: JsonElement?) = (e as? JsonArray).orEmpty().map { it.jsonPrimitive.double }

    private fun rects(e: JsonElement?) = (e as? JsonArray).orEmpty().map { r ->
        val n = r.jsonArray.map { it.jsonPrimitive.double }
        PixelRect(n[0], n[1], n[2], n[3])
    }

    /** Two lists of line ends, the same within a hundredth of a dp. */
    private fun same(got: FloatArray, size: Int, want: List<Double>, what: String) {
        assertEquals("$what: segments", want.size / 4, size / 4)
        for (i in 0 until size) {
            if (abs(got[i] - want[i]) > 0.01) throw AssertionError("$what: point $i is ${got[i]}, the website has ${want[i]}")
        }
    }

    @Test
    fun theLandscapeIsTheWebsites() {
        val cases = golden["terrain"]!!.jsonArray
        assertEquals(4, cases.size)
        for (e in cases) {
            val c = e.jsonObject
            val seed = c["seed"]!!.jsonPrimitive.content
            val w = c["w"]!!.jsonPrimitive.double; val h = c["h"]!!.jsonPrimitive.double
            val index = c["index"]!!.jsonPrimitive.int; val t = c["t"]!!.jsonPrimitive.double
            val waves = RecapTerrain.waves(seed)
            (c["waves"] as? JsonArray).orEmpty().forEachIndexed { i, row ->
                val want = row.jsonArray.map { it.jsonPrimitive.double }
                val got = waves[i].let { listOf(it.kx, it.ky, it.phase, it.speed, it.a) }
                got.zip(want).forEach { (a, b) -> if (abs(a - b) > 1e-12) throw AssertionError("wave $i of $seed: $a, the website has $b") }
            }
            var warp: RecapTerrain.Warp? = null
            if ((c["lens"] as? JsonPrimitive)?.booleanOrNull == true) {
                val lens = RecapTerrain.Warp()
                lens.resize(w)
                val y = index * h + 400
                for (i in 0 until 30) lens.step(RecapTerrain.Lens(180.0, y, minOf(1.0, (i + 1) / 10.0)), 1.0 / 60)
                repeat(20) { lens.step(null, 1.0 / 60) }
                val box = lens.box() ?: throw AssertionError("no bend")
                val wantBox = c["box"]!!.jsonObject
                assertArrayEquals(
                    doubleArrayOf(wantBox["x0"]!!.jsonPrimitive.double, wantBox["x1"]!!.jsonPrimitive.double, wantBox["y0"]!!.jsonPrimitive.double, wantBox["y1"]!!.jsonPrimitive.double),
                    box, 0.0,
                )
                val d = DoubleArray(2)
                for (p in c["probe"]!!.jsonArray) {
                    val n = p.jsonArray.map { it.jsonPrimitive.double }
                    lens.at(n[0], n[1], d)
                    assertEquals("bend x at ${n[0]}, ${n[1]}", n[2], d[0], 1e-3)
                    assertEquals("bend y at ${n[0]}, ${n[1]}", n[3], d[1], 1e-3)
                }
                warp = lens
            }
            val lines = RecapTerrain.lines(waves, w, h, index, t, warp)
            same(lines.plain, lines.plainSize, numbers(c["plain"]), "$seed plain")
            same(lines.strong, lines.strongSize, numbers(c["strong"]), "$seed strong")
        }
    }

    @Test
    fun theCardsPixelsAreTheWebsites() {
        val card = golden["card"]!!.jsonObject
        assertEquals(RecapCardFrame.W, card["W"]!!.jsonPrimitive.double, 0.0)
        assertEquals(RecapCardFrame.H, card["H"]!!.jsonPrimitive.double, 0.0)
        val p = RecapCardFrame.pixels
        assertEquals(rects(card["form"]), p.form)
        assertEquals(rects(card["outline"]), p.outline)
        assertEquals(rects(card["picturePath"]), p.picture)
        assertEquals(rects(card["pictureGround"]), p.pictureGround)
        val picture = card["picture"]!!.jsonObject
        assertEquals(
            listOf(RecapCardFrame.PICTURE_X0, RecapCardFrame.PICTURE_Y0, RecapCardFrame.PICTURE_X1, RecapCardFrame.PICTURE_Y1),
            listOf("x0", "y0", "x1", "y1").map { picture[it]!!.jsonPrimitive.double },
        )
    }

    @Test
    fun theLettersAreTheWebsites() {
        for (e in golden["font"]!!.jsonArray) {
            val c = e.jsonObject
            val text = c["text"]!!
            val lines = if (text is JsonArray) text.map { it.jsonPrimitive.content } else listOf(text.jsonPrimitive.content)
            val align = when (c["align"]!!.jsonPrimitive.content) {
                "center" -> RecapPixelFont.Align.Center
                "right" -> RecapPixelFont.Align.Right
                else -> RecapPixelFont.Align.Left
            }
            val got = RecapPixelFont.rects(lines, c["size"]!!.jsonPrimitive.double, align)
            assertEquals("width of $lines", c["width"]!!.jsonPrimitive.double, got.width, 0.0)
            assertEquals("height of $lines", c["height"]!!.jsonPrimitive.double, got.height, 0.0)
            assertEquals("pixels of $lines", rects(c["rects"]), got.rects)
        }
    }

    @Test
    fun theDealIsTheWebsites() {
        val deal = golden["deal"]!!.jsonObject
        val near = golden["near"]!!.jsonObject
        assertEquals(RecapStoryModel.StatusId.entries.size, deal.size)
        for (id in RecapStoryModel.StatusId.entries) {
            assertEquals("near $id", near[id.id]!!.jsonArray.map { it.jsonPrimitive.content }, RecapTypeCard.NEAR[id]!!.map { it.id })
            assertEquals("deal of $id", deal[id.id]!!.jsonArray.map { it.jsonPrimitive.content }, RecapTypeCard.deal(id).map { it.id })
        }
        val t = golden["T"]!!.jsonObject
        val T = RecapTypeCard.T
        assertEquals(
            listOf(T.DROP, T.FAN, T.HOLD, T.GATHER, T.CUT, T.SHOOT, T.LAND, T.END),
            listOf("drop", "fan", "hold", "gather", "cut", "shoot", "land", "end").map { t[it]!!.jsonPrimitive.double },
        )
    }

    @Test
    fun theFoilIsTheWebsites() {
        val marble = golden["marble"]!!.jsonObject
        val want = Base64.getDecoder().decode(marble["rgba"]!!.jsonPrimitive.content)
        val got = RecapTypeCard.marble(96, 122, 14)
        assertArrayEquals(want, got)
    }

    @Test
    fun theStorysMotionsAreTheWebsites() {
        for (e in golden["enters"]!!.jsonArray) {
            val parts = e.jsonPrimitive.content.split(":")
            assertEquals(e.jsonPrimitive.content, parts[2], RecapMotion.enter(parts[0], parts[1].toInt()).name.lowercase())
        }
        for (pair in golden["seeds"]!!.jsonArray) {
            val seed = pair.jsonArray[0].jsonPrimitive.content
            val r = RecapMotion.seeded(seed)
            for (want in numbers(pair.jsonArray[1])) assertEquals(seed, want, r(), 1e-15)
        }
        val iris = RecapMotion.wipeOrder(RecapMotion.WipePattern.Iris, 11, 24, 3)
        assertArrayEquals(numbers(golden["wipeIris"]).toDoubleArray(), iris, 1e-12)
        assertEquals(golden["tileHeading"]!!.jsonObject.mapValues { it.value.jsonPrimitive.content }, RecapMotion.TILE_HEADING)
    }
}
