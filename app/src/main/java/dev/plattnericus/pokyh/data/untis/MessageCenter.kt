package dev.plattnericus.pokyh.data.untis

import dev.plattnericus.pokyh.data.json.JsonDyn
import dev.plattnericus.pokyh.data.model.MessageRecipient
import dev.plattnericus.pokyh.data.network.Config
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/**
 * WebUntis' MessageCenter writes, built the way its own web client builds them (the same as
 * PokyhCore/Untis/MessageCenter.swift and the backend's `/webuntis/messages/send`). Plain data in
 * and out; [UntisClient] adds the network.
 *
 * A write is multipart: one JSON part `request` plus an `attachments` part per file.
 *  - TEACHER / STAFF / CUSTOM option: POST v2/messages/users (`recipientUserIds`)
 *  - any other option: POST v2/messages (`recipientPersonIds`)
 *  - drafts: POST v2/messages/drafts, a saved one PUT …/drafts/{id}; they carry no recipients
 *  - reply: POST v2/messages/{id}/reply
 *
 * The text is HTML, as the rich-text composer stores it. Each write goes to one place and is
 * never retried elsewhere: a second try could send it twice.
 */
internal object MessageCenter {
    const val SUBJECT_LIMIT = 255
    const val TEXT_LIMIT = 10_000
    private const val REASON_LIMIT = 300

    /** What the account may do, from `/messages/permissions`. */
    data class Permissions(val recipientOption: String, val maxFileSize: Long, val maxFileCount: Int) {
        /** The official teacher picker takes exactly one person for the TEACHER option. */
        val singleRecipient: Boolean get() = recipientOption == "TEACHER"

        /** TEACHER, STAFF and CUSTOM name users; the other options name persons and groups. */
        val sendsToUsers: Boolean get() = recipientOption in setOf("TEACHER", "STAFF", "CUSTOM")

        companion object {
            /** WebUntis' own limits when the permissions can't be read. */
            val Fallback = Permissions("TEACHER", 7_000_000, 5)

            fun read(body: String): Permissions {
                val json = JsonDyn.parse(body)
                return Permissions(
                    recipientOption = json["recipientOptions"].array.firstNotNullOfOrNull { it.string?.takeIf(String::isNotEmpty) }?.uppercase() ?: Fallback.recipientOption,
                    maxFileSize = json["maxFileSize"].long?.takeIf { it > 0 } ?: Fallback.maxFileSize,
                    maxFileCount = json["maxFileCount"].int?.takeIf { it > 0 } ?: Fallback.maxFileCount,
                )
            }
        }
    }

    /** One write: where it goes and its `request` part. */
    data class Write(val path: String, val method: String, val request: JsonObject)

    fun send(p: Permissions, subject: String, text: String, recipientIds: List<Int>): Write {
        val ids = JsonArray(recipientIds.map(::JsonPrimitive))
        return if (p.sendsToUsers) {
            Write(Config.Routes.messagesV2Users, "POST", message(subject, text) {
                put("recipientUserIds", ids)
                put("requestConfirmation", JsonPrimitive(false))
                put("forbidReply", JsonPrimitive(false))
            })
        } else {
            Write(Config.Routes.messagesV2, "POST", message(subject, text) {
                put("recipientOption", JsonPrimitive(p.recipientOption))
                put("recipientPersonIds", ids)
                put("recipientGroupIds", JsonArray(emptyList()))
                put("copyToStudent", JsonPrimitive(false))
                put("requestConfirmation", JsonPrimitive(false))
                put("forbidReply", JsonPrimitive(false))
            })
        }
    }

    /** A new draft, or a saved one in its place (its files stay, none are removed). */
    fun draft(p: Permissions, subject: String, text: String, draftId: Int?): Write = Write(
        path = if (draftId == null) Config.Routes.messagesV2Drafts else "${Config.Routes.messagesV2Drafts}/$draftId",
        method = if (draftId == null) "POST" else "PUT",
        request = message(subject, text) {
            put("recipientOption", JsonPrimitive(p.recipientOption))
            put("copyToStudent", JsonPrimitive(false))
            put("requestConfirmation", JsonPrimitive(false))
            put("forbidReply", JsonPrimitive(false))
            if (draftId != null) put("attachmentIdsToDelete", JsonArray(emptyList()))
        },
    )

    fun reply(messageId: Int, subject: String, text: String): Write =
        Write(Config.Routes.messageReply(messageId), "POST", message(subject, text) {})

    private fun message(subject: String, text: String, more: JsonObjectBuilder.() -> Unit): JsonObject = buildJsonObject {
        put("subject", JsonPrimitive(subject.trim().take(SUBJECT_LIMIT)))
        put("content", JsonPrimitive(html(text)))
        put("oneDriveAttachments", JsonArray(emptyList()))
        more()
    }

    /**
     * Plain text as a message is stored: escaped, each line break a `<br>`, at most one blank line in
     * a row (the backend's `plainTextToHtml`). Never in `<p>`: WebUntis drops those from what it
     * stores and shows, and the paragraphs ran together ("Guten Tag,hiermit …").
     */
    fun html(text: String): String = text.take(TEXT_LIMIT).replace("\r\n", "\n").replace('\r', '\n')
        .lineSequence().joinToString("\n", transform = String::trimEnd)
        .replace(BlankLines, "\n\n").trim()
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")
        .replace("\n", "<br>")

    private val BlankLines = Regex("\n{3,}")

    /**
     * Who the account may write to. A class teacher is listed again among the teachers; each
     * person comes once, marked as class teacher.
     */
    fun people(body: String): List<MessageRecipient> {
        val found = LinkedHashMap<Int, MessageRecipient>()
        for (group in JsonDyn.parse(body).array) {
            val type = (group["type"].string ?: "TEACHERS").uppercase()
            val classTeacher = type == "CLASS_TEACHERS"
            for (person in group["persons"].array) {
                val id = (person["userId"].int ?: person["id"].int)?.takeIf { it > 0 } ?: continue
                val name = (person["displayName"].string ?: person["name"].string).orEmpty().trim()
                if (name.isEmpty()) continue
                val known = found[id]
                if (known != null) {
                    if (classTeacher) found[id] = known.copy(type = type, isClassTeacher = true)
                    continue
                }
                val tags = person["tags"].array.mapNotNull { it.string }.filter { it.isNotEmpty() }
                found[id] = MessageRecipient(id = id, type = type, name = name, role = tags.joinToString(", ").ifEmpty { null }, isClassTeacher = classTeacher)
            }
        }
        return found.values.toList()
    }

    /**
     * WebUntis' own reason for a refused write, so a school's rule ("nur an eine Lehrkraft")
     * reaches the person as WebUntis words it.
     */
    fun reason(body: String): String? {
        fun tidy(s: String?) = s?.trim()?.takeIf { it.isNotEmpty() && it.length <= REASON_LIMIT && !it.startsWith("<") && !it.startsWith("http", ignoreCase = true) }
        val json = JsonDyn.parse(body)
        tidy(json["errorMessage"].string)?.let { return it }
        json["validationErrors"].array.mapNotNull { tidy(it["errorMessage"].string) }.joinToString(" ").takeIf { it.isNotEmpty() }?.let { return it }
        val first = json["errors"][0]
        return tidy(first["detail"].string) ?: tidy(first["title"].string)
    }

    /**
     * A 401, or the login page in place of an answer: WebUntis refused before doing anything. A
     * server error's own HTML page is not that: the write may have gone through.
     */
    fun refusedAsSignedOut(code: Int, body: String): Boolean = code == 401 || (code < 400 && body.trimStart().startsWith("<"))
}
