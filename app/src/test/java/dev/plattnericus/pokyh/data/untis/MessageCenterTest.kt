package dev.plattnericus.pokyh.data.untis

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The writes as WebUntis' own web client makes them; the same cases as iOS' MessageCenterTests. Names made up. */
class MessageCenterTest {
    private val teacher = MessageCenter.Permissions("TEACHER", 7_000_000, 5)
    private operator fun MessageCenter.Write.get(key: String) = request[key]?.jsonPrimitive?.content

    @Test
    fun `reads the permissions and falls back on nonsense`() {
        assertEquals(MessageCenter.Permissions("STAFF", 5_000_000, 3), MessageCenter.Permissions.read("""{"recipientOptions":["staff"],"maxFileSize":5000000,"maxFileCount":3}"""))
        for (odd in listOf("", "<html>", """{"recipientOptions":[],"maxFileSize":-1,"maxFileCount":"x"}""")) assertEquals(MessageCenter.Permissions.Fallback, MessageCenter.Permissions.read(odd))
        assertTrue(teacher.singleRecipient)
        assertFalse(MessageCenter.Permissions("CLASS", 1, 1).sendsToUsers)
    }

    @Test
    fun `messages to teachers go to the users route`() {
        val w = MessageCenter.send(teacher, "  Ausflug  ", "Hallo\n\nbis morgen", listOf(9))
        assertEquals("/api/rest/view/v2/messages/users", w.path)
        assertEquals("POST", w.method)
        assertEquals("Ausflug", w["subject"])
        assertEquals("Hallo<br><br>bis morgen", w["content"])
        assertEquals(listOf("9"), w.request.getValue("recipientUserIds").jsonArray.map { it.jsonPrimitive.content })
        // The field names WebUntis turns down.
        assertTrue(listOf("recipientPersons", "recipientGroups", "recipientOption").none { it in w.request })
    }

    @Test
    fun `other options name persons, drafts name nobody`() {
        val w = MessageCenter.send(MessageCenter.Permissions("CLASS", 1, 1), "S", "T", listOf(1, 2))
        assertEquals("/api/rest/view/v2/messages", w.path)
        assertEquals(2, w.request.getValue("recipientPersonIds").jsonArray.size)
        val new = MessageCenter.draft(teacher, "S", "", null)
        assertEquals("POST" to "/api/rest/view/v2/messages/drafts", new.method to new.path)
        assertTrue(new.request.keys.none { it.startsWith("recipient") && it != "recipientOption" })
        val saved = MessageCenter.draft(teacher, "S", "T", 44)
        assertEquals("PUT" to "/api/rest/view/v2/messages/drafts/44", saved.method to saved.path)
        assertTrue("attachmentIdsToDelete" in saved.request)
        assertEquals(setOf("subject", "content", "oneDriveAttachments"), MessageCenter.reply(7, "AW", "Danke").request.keys)
    }

    @Test
    fun `text is escaped, and its lines are kept apart by breaks alone`() {
        assertEquals("a &lt; b &amp; &quot;c&quot; &#39;d&#39;", MessageCenter.html("a < b & \"c\" 'd'"))
        assertEquals("one<br>two<br><br>three", MessageCenter.html("one  \r\ntwo\n\n\n\nthree"))
        assertEquals("", MessageCenter.html("   \n\n "))
        assertEquals(MessageCenter.TEXT_LIMIT, MessageCenter.html("x".repeat(20_000)).length)
    }

    @Test
    fun `each person once, class teachers marked`() {
        val people = MessageCenter.people(
            """[{"type":"TEACHERS","persons":[{"userId":9,"displayName":"Huber Anna"},{"userId":10,"displayName":" Kofler Martin "},{"userId":0,"displayName":"Nobody"}]},
                {"type":"CLASS_TEACHERS","persons":[{"userId":9,"displayName":"Huber Anna"}]}]""",
        )
        assertEquals(listOf(9, 10), people.map { it.id })
        assertTrue(people[0].isClassTeacher)
        assertEquals("Kofler Martin", people[1].name)
    }

    @Test
    fun `the school's own reason, never a page or a link`() {
        assertEquals("Nur an eine Lehrkraft", MessageCenter.reason("""{"validationErrors":[{"errorMessage":" Nur an eine Lehrkraft "}]}"""))
        assertEquals("Zu groß", MessageCenter.reason("""{"errors":[{"title":"Zu groß"}]}"""))
        assertNull(MessageCenter.reason("""{"errorMessage":"<b>x</b>"}"""))
        assertNull(MessageCenter.reason("<html>"))
    }

    @Test
    fun `an error page is not the end of the session`() {
        assertTrue(MessageCenter.refusedAsSignedOut(401, ""))
        assertTrue(MessageCenter.refusedAsSignedOut(200, " <!doctype html>"))
        assertFalse(MessageCenter.refusedAsSignedOut(502, "<html>"))
        assertFalse(MessageCenter.refusedAsSignedOut(403, "{}"))
    }
}
