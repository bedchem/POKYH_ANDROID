package dev.plattnericus.pokyh.core.recap

import dev.plattnericus.pokyh.data.backend.BackendClient
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The recap routes' real answers, as a running pokyh-backend gave them (its
 * tests/recaps/client.e2e.mjs with RECAP_FIXTURES), read with this app's own types and the
 * BackendClient's decoder settings.
 */
class RecapServerAnswersTest {
    private val json = Json { ignoreUnknownKeys = true }
    private fun answer(name: String) = javaClass.classLoader!!.getResource("recap-server/$name.json")!!.readText()

    @Test
    fun theListWithItsKeptPlace() {
        val recaps = json.decodeFromString<BackendClient.RecapList>(answer("list")).recaps
        assertEquals(1, recaps.size)
        val r = recaps.first()
        assertEquals(listOf("school", "absences", "grades", "exams", "classreg", "pokyh"), r.sections)
        assertNotNull(r.openedAt)
        assertNotNull(r.finishedAt)
        val mark = r.mark
        assertNotNull(mark)
        assertEquals("teacher-ask", mark!!.page)
        assertEquals(mapOf("rate-ask" to 1, "subject-ask" to 0, "teacher-ask" to 2), mark.answers)
        // Sent back as it came, it is what the server keeps.
        assertEquals(mark, mark.sendable)
    }

    @Test
    fun oneRecapWithItsFigures() {
        val detail = json.decodeFromString<BackendClient.RecapDetail>(answer("detail"))
        assertNull(detail.recap.mark)
        val p = detail.pokyh
        assertNotNull(p)
        assertEquals(7, p!!.weekdays.size)
        assertNotNull(p.covered)
        assertNotNull(p.totals)
        // The story is built from it without failing.
        val input = RecapStoryModel.Input(
            detail.recap.title, "Anna", detail.recap.periodFrom, detail.recap.periodTo, detail.recap.sections, null, p,
        )
        val pages = RecapStoryModel.pages(RecapStoryModel.build(input, RecapGoldenTest.Plain))
        assertTrue(pages.isNotEmpty())
        assertTrue(pages.all { BackendClient.RecapProgressMark.valid(it.id) })
    }

    @Test
    fun viewTypeToCountAndTotals() {
        val view = json.decodeFromString<BackendClient.RecapView>(answer("view"))
        assertNotNull(view.openedAt)
        assertNull(view.finishedAt)
        val type = BackendClient.RecapTypeTotals.read(answer("type"))
        assertTrue(type.included)
        assertEquals(1, type.types["ace"])
        val counted = RecapStoryModel.typeShares(type, RecapStoryModel.StatusId.Ace)
        assertTrue(counted.shares.isNotEmpty())
        val toCount = json.decodeFromString<BackendClient.RecapToCountList>(answer("to-count")).recaps
        assertEquals(1, toCount.size)
        assertTrue(toCount.first().sections.contains("school"))
        val totals = json.decodeFromString<BackendClient.PublicTotals>(answer("totals"))
        assertTrue(totals.users >= 0 && totals.schools >= 0)
    }
}
