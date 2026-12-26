package dev.plattnericus.pokyh.ui.messages

import dev.plattnericus.pokyh.data.untis.MessageCenter
import org.junit.Assert.assertEquals
import org.junit.Test

/** What becomes of a message's HTML on the screen. */
class MessageFormatTest {
    @Test
    fun `lines and paragraphs stay apart`() {
        assertEquals("Guten Tag,\n\nbis morgen\nEmma", MessageFormat.plainText("<p>Guten Tag,</p><p>bis morgen<br/>Emma</p>"))
        assertEquals("eins\nzwei", MessageFormat.plainText("<div>eins</div><DIV class=\"x\">zwei</DIV>"))
        assertEquals("a\n\nb", MessageFormat.plainText("<p>a</p><p><br></p><p>b</p>"))
    }

    @Test
    fun `characters come back as written`() {
        assertEquals("a < b & \"c\" 'd'", MessageFormat.plainText("a &lt; b &amp; &quot;c&quot; &#39;d&#39;"))
        assertEquals("&lt;", MessageFormat.plainText("&amp;lt;"))
        assertEquals("3 < 5 und 7 > 6", MessageFormat.plainText(" 3 < 5 und 7 > 6 "))
    }

    @Test
    fun `what is sent reads the same again`() {
        val written = "Guten Tag,\n\nhiermit \"entschuldige\" ich <mich> & Co.\nGrund: krank\n\nEmma"
        assertEquals(written, MessageFormat.plainText(MessageCenter.html(written)))
    }
}
