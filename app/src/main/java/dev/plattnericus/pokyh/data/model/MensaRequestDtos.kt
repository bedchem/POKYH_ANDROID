package dev.plattnericus.pokyh.data.model

import dev.plattnericus.pokyh.core.chat.ChatCrypto
import kotlinx.serialization.Serializable

// A school without a menu in the app: the account tells where its canteen's menu can be found, so
// the team can add it, and can write with the team while the request exists (pokyh-backend
// routes/mensaRequests.ts).

@Serializable
data class MensaRequestFields(val link: String = "", val canteen: String = "", val place: String = "", val note: String = "")

@Serializable
data class MensaRequest(
    val link: String = "",
    val canteen: String = "",
    val place: String = "",
    val note: String = "",
    /** "open" | "done" | "dismissed" */
    val status: String = OPEN,
    val answer: String = "",
    val createdAt: String = "",
    val updatedAt: String = "",
) {
    val fields: MensaRequestFields get() = MensaRequestFields(link, canteen, place, note)

    companion object {
        const val OPEN = "open"
        const val DONE = "done"
        const val DISMISSED = "dismissed"
    }
}

/** How the request's conversation stands, without any text: those are only read in the chat. */
@Serializable
data class MensaChatSummary(
    val threadId: String? = null,
    /** The team's messages not opened yet. */
    val unread: Int = 0,
    val messages: Int = 0,
)

@Serializable
data class MensaRequestState(
    val request: MensaRequest? = null,
    /** The account's school as the backend names it. */
    val school: SchoolName? = null,
    val hasMenu: Boolean = false,
    /** Open requests of other accounts at the same school. */
    val others: Int = 0,
    /** Null without a request. */
    val chat: MensaChatSummary? = null,
) {
    @Serializable
    data class SchoolName(val name: String = "")
}

// ── The conversation, as the server knows it: public keys, wrapped keys, encrypted texts ────────

@Serializable
data class ChatWireMessage(
    val id: String,
    /** "user" | "admin" */
    val side: String,
    val mine: Boolean = false,
    val cipher: ChatCrypto.Sealed? = null,
    val createdAt: String = "",
    val editedAt: String? = null,
    val seen: Boolean = false,
)

@Serializable
data class ChatWireState(
    val threadId: String,
    /** The conversation has its key; made by the first device to write. */
    val keyed: Boolean = false,
    /** The key, wrapped for this device; null while no other device has passed it on. */
    val key: ChatCrypto.WrappedKey? = null,
    val participants: List<Participant> = emptyList(),
    /** Devices that joined later and wait for the key. */
    val missing: List<String> = emptyList(),
    val messages: List<ChatWireMessage> = emptyList(),
    val unread: Int = 0,
) {
    @Serializable
    data class Participant(val id: String, val publicKey: String)
}

/** What happened in the conversation, over the account's live stream. */
@Serializable
data class MensaChatEvent(
    /** "message" | "edit" | "read" | "typing" | "key" */
    val kind: String,
    /** "user" | "admin" */
    val from: String = "",
) {
    val fromTeam: Boolean get() = from == "admin"
}
