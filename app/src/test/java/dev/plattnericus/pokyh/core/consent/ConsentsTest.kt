package dev.plattnericus.pokyh.core.consent

import dev.plattnericus.pokyh.core.checks.CheckState
import dev.plattnericus.pokyh.core.i18n.ConsentDe
import dev.plattnericus.pokyh.core.i18n.ConsentEn
import dev.plattnericus.pokyh.core.i18n.ConsentIt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsentsTest {
    private fun answer(agreed: Boolean, version: Int = Consents.BACKGROUND_VERSION) = BackgroundAnswer(agreed, version, 1L)

    private fun due(
        answered: Boolean = false,
        answers: Map<String, BackgroundAnswer> = emptyMap(),
        canCheck: Boolean = true,
        problem: CheckState.Problem? = null,
    ) = Consents.due("Anna", answered, answers, canCheck, problem)

    @Test
    fun `nothing runs in the background without a yes`() {
        assertFalse(Consents.covers(emptyMap(), "anna"))
        assertFalse(Consents.covers(mapOf("anna" to answer(false)), "anna"))
        assertFalse(Consents.covers(mapOf("ben" to answer(true)), "anna"))
        assertTrue(Consents.covers(mapOf("anna" to answer(true)), "Anna"))
    }

    @Test
    fun `a yes to an older text keeps the app's own looks, never gives the server the session, and is asked for again`() {
        val old = mapOf("anna" to answer(true, Consents.BACKGROUND_VERSION - 1))
        assertTrue(Consents.covers(old, "anna"))
        assertFalse(Consents.coversPush(old, "anna"))
        assertEquals(listOf(ConsentPurpose.Background), due(answered = true, answers = old))
        assertTrue(Consents.coversPush(mapOf("anna" to answer(true)), "Anna"))
        assertFalse(Consents.coversPush(mapOf("anna" to answer(false)), "anna"))
    }

    @Test
    fun `a no to an older text stays a no`() {
        val old = mapOf("anna" to answer(false, Consents.BACKGROUND_VERSION - 1))
        assertFalse(Consents.covers(old, "anna") || Consents.coversPush(old, "anna"))
        assertEquals(emptyList<ConsentPurpose>(), due(answered = true, answers = old))
    }

    @Test
    fun `the first start asks for both, each answer is asked for once`() {
        assertEquals(listOf(ConsentPurpose.Background, ConsentPurpose.Statistics), due())
        assertEquals(listOf(ConsentPurpose.Statistics), due(answers = mapOf("anna" to answer(false))))
        assertEquals(emptyList<ConsentPurpose>(), due(answered = true, answers = mapOf("anna" to answer(false))))
        assertEquals(emptyList<ConsentPurpose>(), due(answered = true, answers = mapOf("anna" to answer(true))))
    }

    @Test
    fun `the later answer counts, on whichever device it was given`() {
        val yes = BackgroundAnswer(true, 2, at = 10)
        val no = BackgroundAnswer(false, 2, at = 20)
        assertEquals(no, Consents.latest(yes, no))
        assertEquals(no, Consents.latest(no, yes))
        assertEquals(yes, Consents.latest(yes, null))
        assertEquals(yes, Consents.latest(null, yes))
        assertEquals(null, Consents.latest(null, null))
    }

    @Test
    fun `what cannot work is not asked for`() {
        assertEquals(emptyList<ConsentPurpose>(), due(answered = true, canCheck = false))
        assertEquals(emptyList<ConsentPurpose>(), due(answered = true, problem = CheckState.Problem.NeedsCode))
        assertEquals(emptyList<ConsentPurpose>(), due(answered = true, problem = CheckState.Problem.NoUntis))
        assertEquals(listOf(ConsentPurpose.Background), due(answered = true, problem = CheckState.Problem.Refused))
    }

    @Test
    fun `every language says as much as the others`() {
        assertEquals(ConsentDe.points.size, ConsentIt.points.size)
        assertEquals(ConsentDe.points.size, ConsentEn.points.size)
    }
}
