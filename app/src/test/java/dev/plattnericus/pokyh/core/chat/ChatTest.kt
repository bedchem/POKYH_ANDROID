package dev.plattnericus.pokyh.core.chat

import java.security.GeneralSecurityException
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** Against the cases the website, the admin panel and iOS are tested with (src/test/resources/chat-*.json). */
class ChatTest {
    private fun fixture(name: String) = Json.parseToJsonElement(javaClass.getResource("/$name")!!.readText()).jsonObject
    private val v = fixture("chat-v1.json")
    private fun text(key: String) = v.getValue(key).jsonPrimitive.content
    private fun hex(key: String) = text(key).chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun bytes(key: String): ByteArray = Base64.getDecoder().decode(text(key))

    private val thread = text("thread")
    private val device = text("device")
    private val message = text("message")
    private val wrapped = Json.decodeFromJsonElement<ChatCrypto.WrappedKey>(v.getValue("wrapped"))
    private val sealed = Json.decodeFromJsonElement<ChatCrypto.Sealed>(v.getValue("sealed"))

    @Test
    fun `the same bytes as everywhere else`() {
        assertEquals(text("devicePublic"), ChatCrypto.publicKeyOf(hex("devicePrivate")))
        assertEquals(wrapped, ChatCrypto.wrap(bytes("key"), thread, device, text("devicePublic"), hex("ephemeralPrivate"), bytes("wrapNonce")))
        assertEquals(sealed, ChatCrypto.seal(text("text"), bytes("key"), thread, message, ChatCrypto.Side.User, bytes("messageNonce")))
    }

    @Test
    fun `what another device wrapped and sealed opens`() {
        val key = ChatCrypto.unwrap(wrapped, thread, device, hex("devicePrivate"))
        assertArrayEquals(bytes("key"), key)
        assertEquals(text("text"), ChatCrypto.open(sealed, key, thread, message, ChatCrypto.Side.User))
    }

    @Test
    fun `nothing opens for another device, conversation, message or side`() {
        val private = hex("devicePrivate")
        val key = bytes("key")
        fun refused(work: () -> Unit) = assertThrows(GeneralSecurityException::class.java) { work() }
        refused { ChatCrypto.unwrap(wrapped, thread, "other", private) }
        refused { ChatCrypto.unwrap(wrapped, "other", device, private) }
        refused { ChatCrypto.unwrap(wrapped, thread, device, ChatCrypto.newPrivateKey()) }
        refused { ChatCrypto.unwrap(wrapped.copy(v = 2), thread, device, private) }
        refused { ChatCrypto.unwrap(wrapped.copy(epk = "AAAA"), thread, device, private) }
        refused { ChatCrypto.unwrap(wrapped.copy(n = "%"), thread, device, private) }
        refused { ChatCrypto.open(sealed, key, thread, "other", ChatCrypto.Side.User) }
        refused { ChatCrypto.open(sealed, key, thread, message, ChatCrypto.Side.Admin) }
        refused { ChatCrypto.open(sealed.copy(c = "A" + sealed.c.drop(1)), key, thread, message, ChatCrypto.Side.User) }
    }

    @Test
    fun `new keys round trip`() {
        val private = ChatCrypto.newPrivateKey()
        val key = ChatCrypto.newConversationKey()
        val wrap = ChatCrypto.wrap(key, "t", "d", ChatCrypto.publicKeyOf(private))
        assertArrayEquals(key, ChatCrypto.unwrap(wrap, "t", "d", private))
        assertEquals("ü 🍝", ChatCrypto.open(ChatCrypto.seal("ü 🍝", key, "t", "m", ChatCrypto.Side.User), key, "t", "m", ChatCrypto.Side.User))
    }

    // ── Markdown ────────────────────────────────────────────────────────────

    private fun json(xs: List<ChatInline>): JsonArray = buildJsonArray {
        fun node(kind: String, content: List<ChatInline>, href: String? = null) = add(buildJsonObject {
            put("t", kind)
            if (href != null) put("href", href)
            put("children", json(content))
        })
        for (x in xs) when (x) {
            is ChatInline.Text -> add(buildJsonObject { put("t", "text"); put("text", x.text) })
            is ChatInline.Code -> add(buildJsonObject { put("t", "code"); put("text", x.text) })
            is ChatInline.Bold -> node("bold", x.content)
            is ChatInline.Italic -> node("italic", x.content)
            is ChatInline.Strike -> node("strike", x.content)
            is ChatInline.Link -> node("link", x.content, x.href)
        }
    }

    private fun json(block: ChatBlock): JsonElement = buildJsonObject {
        fun lists(xs: List<List<ChatInline>>) = buildJsonArray { xs.forEach { add(json(it)) } }
        when (block) {
            is ChatBlock.Para -> { put("kind", "para"); put("lines", lists(block.lines)) }
            is ChatBlock.Quote -> { put("kind", "quote"); put("lines", lists(block.lines)) }
            is ChatBlock.Bullets -> { put("kind", "bullets"); put("items", lists(block.items)) }
            is ChatBlock.Numbers -> { put("kind", "numbers"); put("start", block.start); put("items", lists(block.items)) }
            is ChatBlock.Code -> { put("kind", "code"); put("text", block.text) }
        }
    }

    @Test
    fun `Markdown reads as on the website`() {
        val file = fixture("chat-markdown-v1.json")
        assertEquals(1, file.getValue("v").jsonPrimitive.int)
        for (case in file.getValue("cases").jsonArray.map { it.jsonObject }) {
            val input = case.getValue("input").jsonPrimitive.content
            assertEquals(input, case.getValue("blocks"), buildJsonArray { ChatMarkdown.blocks(input).forEach { add(json(it)) } })
            assertEquals(input, case.getValue("plain").jsonPrimitive.content, ChatMarkdown.plainText(input))
        }
    }

    @Test
    fun `only web pages and e-mail open`() {
        for (bad in listOf("javascript:alert(1)", "intent://x#Intent;end", "file:///etc/hosts", "https://", "content://x", "data:text/html,x")) {
            assertEquals(bad, null, ChatMarkdown.safeHref(bad))
        }
        assertEquals("https://www.a.it", ChatMarkdown.safeHref("www.a.it"))
        assertEquals("mailto:a@b.it", ChatMarkdown.safeHref("mailto:a@b.it"))
    }
}
