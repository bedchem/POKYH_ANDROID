package dev.plattnericus.pokyh.core.mensa

import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.model.MensaRequestFields
import java.io.IOException
import java.security.GeneralSecurityException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MensaRequestRulesTest {
    @Test
    fun `links become full addresses, or are refused`() {
        assertEquals("", MensaRequestRules.cleanLink("  "))
        assertEquals("https://www.gemeinde.it/mensa", MensaRequestRules.cleanLink("www.gemeinde.it/mensa"))
        assertEquals("http://gemeinde.it/", MensaRequestRules.cleanLink("HTTP://Gemeinde.it#plan"))
        assertEquals("https://a.it/speise%20plan.pdf", MensaRequestRules.cleanLink("https://a.it/speise plan.pdf"))
        for (bad in listOf("javascript:alert(1)", "ftp://a.it", "https://user:pw@a.it", "https://127.0.0.1/x", "https://printer.local", "localhost:3000", "mensa", "https://a.it/" + "x".repeat(1000))) {
            assertNull(bad, MensaRequestRules.cleanLink(bad))
        }
    }

    @Test
    fun `any one detail is enough`() {
        assertEquals(MensaRequestRules.Problem.Empty, MensaRequestRules.problem(MensaRequestFields(note = " \u200B\n ")))
        assertEquals(MensaRequestRules.Problem.Link, MensaRequestRules.problem(MensaRequestFields(link = "nix", note = "x")))
        assertNull(MensaRequestRules.problem(MensaRequestFields(note = "Im Keller")))
    }

    @Test
    fun `texts are tidied`() {
        assertEquals("a b", MensaRequestRules.line(" a\n\t b ", 10))
        assertEquals("a\n\nb", MensaRequestRules.text("a \r\n\r\n\r\n\r\n b", 10))
        assertNull(MensaRequestRules.message(" \n "))
        // Half an emoji is no character.
        assertEquals("ab", MensaRequestRules.cut("ab🍝", 3))
        assertEquals("ab🍝", MensaRequestRules.cut("ab🍝", 4))
    }

    @Test
    fun `why the chat didn't work`() {
        assertEquals(ChatFailure.Offline, ChatFailure.of(IOException()))
        assertEquals(ChatFailure.Offline, ChatFailure.of(AppError("", isNetwork = true)))
        assertEquals(ChatFailure.Key, ChatFailure.of(GeneralSecurityException()))
        assertEquals(ChatFailure.Session, ChatFailure.of(AppError("", httpCode = 401)))
        assertEquals(ChatFailure.Full, ChatFailure.of(AppError("", httpCode = 429, code = "conversation_full")))
        assertEquals(ChatFailure.TooMany, ChatFailure.of(AppError("", httpCode = 429)))
        assertEquals(ChatFailure.Closed, ChatFailure.of(AppError("", httpCode = 404)))
        assertEquals(ChatFailure.Server, ChatFailure.of(AppError("", httpCode = 503)))
        assertEquals(ChatFailure.Generic, ChatFailure.of(IllegalStateException()))
    }
}
