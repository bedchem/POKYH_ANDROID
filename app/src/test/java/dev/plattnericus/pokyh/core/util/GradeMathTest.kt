package dev.plattnericus.pokyh.core.util

import dev.plattnericus.pokyh.data.model.GradeEntry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The website's cases (its tests/fixtures/grade-math.json, copied to resources): both work out the same. */
class GradeMathTest {
    private val cases: JsonObject by lazy {
        Json.parseToJsonElement(javaClass.classLoader!!.getResource("grade-math.json")!!.readText()).jsonObject
    }

    private val scales = mapOf(
        "it10" to GradeScale(GradeScale.Kind.It10, 1.0, 10.0, true, 6.0, 9.0, 4.0),
        "at5" to GradeScale(GradeScale.Kind.At5, 1.0, 5.0, false, 4.0, 1.5, 5.0),
        "de6" to GradeScale(GradeScale.Kind.De6, 1.0, 6.0, false, 4.0, 1.5, 5.5),
        "ch6" to GradeScale(GradeScale.Kind.Ch6, 1.0, 6.0, true, 4.0, 5.5, 3.0),
        "de15" to GradeScale(GradeScale.Kind.De15, 0.0, 15.0, true, 5.0, 13.0, 3.0),
    )

    private fun grades(e: JsonElement?) = e!!.jsonArray.map { g -> WeightedMark(g.jsonArray[0].jsonPrimitive.double, g.jsonArray[1].jsonPrimitive.double) }
    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    @After
    fun italianAgain() {
        GradeScales.current = GradeScales.Italian
    }

    @Test
    fun averagesByWeight() {
        for (c in cases.getValue("averages").jsonArray.map { it.jsonObject }) {
            assertEquals(c.text("name"), c.getValue("average").jsonPrimitive.double, GradeMath.averageOf(grades(c["grades"])), 1e-9)
        }
    }

    @Test
    fun targetsOnEveryScale() {
        for (c in cases.getValue("targets").jsonArray.map { it.jsonObject }) {
            GradeScales.current = scales.getValue(c.text("scale"))
            val r = GradeMath.target(c.text("target"), grades(c["grades"]))!!
            assertEquals(c.text("name"), c.text("status"), r.status.name.lowercase())
            assertEquals(c.text("name"), c.getValue("count").jsonPrimitive.int, r.count)
            assertEquals(c.text("name"), c.getValue("needed").jsonPrimitive.double, r.needed, 1e-9)
        }
    }

    @Test
    fun wholeMarksOfEveryScale() {
        for ((kind, marks) in cases.getValue("wholeMarks").jsonObject) {
            GradeScales.current = scales.getValue(kind)
            assertEquals(kind, marks.jsonArray.map { it.jsonPrimitive.int }, GradeMath.wholeMarks)
        }
    }

    @Test
    fun noGradesNoAnswer() = assertNull(GradeMath.target("7", emptyList()))

    /** Grades stored on the phone before weights were kept still load, and count in full. */
    @Test
    fun storedGradesWithoutAWeightCountInFull() {
        val stored = """{"id":1,"text":"","date":20261201,"markName":"8","markValue":8.0,"markDisplayValue":8.0,"examType":""}"""
        assertEquals(1.0, Json.decodeFromString(GradeEntry.serializer(), stored).weight, 0.0)
    }
}
