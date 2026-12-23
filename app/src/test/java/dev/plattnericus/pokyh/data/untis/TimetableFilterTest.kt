package dev.plattnericus.pokyh.data.untis

import dev.plattnericus.pokyh.data.json.JsonDyn
import dev.plattnericus.pokyh.data.model.TimetableResource
import org.junit.Assert.assertEquals
import org.junit.Test

/** The backend's rule (tests/webuntisTimetableFilter.test.mjs): only what the school shows is offered. */
class TimetableFilterTest {
    /** As WebUntis answers a pupil who may see the own class only (names made up). */
    private val own = JsonDyn.parse(
        """
        { "resourceType": "CLASS",
          "preSelected": { "id": 1962, "shortName": "4.BFS-FI", "longName": "4. Fachschule Informatik", "displayName": "4.BFS-FI" },
          "departments": [{ "id": 9, "shortName": "INF", "longName": "Informatik", "displayName": "INF" }],
          "classes": [{
            "class": { "id": 1962, "shortName": "4.BFS-FI", "longName": "4. Fachschule Informatik", "displayName": "4.BFS-FI" },
            "classTeacher1": { "id": 501, "shortName": "Hu-An", "longName": "Huber Anna", "displayName": "Huber Anna (Hu-An)" },
            "classTeacher2": { "id": 502, "shortName": "Ko-Ma", "longName": "Kofler Max", "displayName": "Kofler Max (Ko-Ma)" },
            "department": null }],
          "rooms": [], "teachers": [], "students": [] }
        """.trimIndent(),
    )

    @Test
    fun `a class's teachers and the departments are not classes`() {
        assertEquals(listOf(TimetableResource(1962, "4.BFS-FI", "4. Fachschule Informatik")), TimetableFilter.read(own, "CLASS"))
        assertEquals(emptyList<TimetableResource>(), TimetableFilter.read(own, "TEACHER"))
        assertEquals(emptyList<TimetableResource>(), TimetableFilter.read(own, "ROOM"))
    }

    @Test
    fun `each kind from its own list`() {
        val all = JsonDyn.parse(
            """
            { "classes": [{ "class": { "id": 1, "shortName": "4A" } }, { "id": 5, "shortName": "1C", "displayName": "1. C" }],
              "teachers": [{ "teacher": { "id": 2, "shortName": "MUE", "longName": "Müller Hans" }, "department": { "id": 9, "shortName": "INF" } }],
              "rooms": [{ "room": { "id": 3, "shortName": "2.05" }, "building": { "id": 7, "shortName": "Haus B" } }] }
            """.trimIndent(),
        )
        assertEquals(listOf(TimetableResource(5, "1C", "1. C"), TimetableResource(1, "4A", "")), TimetableFilter.read(all, "CLASS"))
        assertEquals(listOf(2), TimetableFilter.read(all, "TEACHER").map { it.id })
        assertEquals(listOf(3), TimetableFilter.read(all, "ROOM").map { it.id })
    }

    @Test
    fun `nothing usable gives an empty list`() {
        for (json in listOf("null", "{}", """{"classes":"all"}""", """{"classes":[null,3,{"class":{"id":"x","name":"y"}},{"class":{"id":6}}]}""")) {
            assertEquals(json, emptyList<TimetableResource>(), TimetableFilter.read(JsonDyn.parse(json), "CLASS"))
        }
    }
}
