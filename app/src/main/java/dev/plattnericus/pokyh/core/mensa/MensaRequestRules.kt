package dev.plattnericus.pokyh.core.mensa

import dev.plattnericus.pokyh.data.model.MensaRequestFields
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * What an account sends in for its school's canteen, checked and tidied as the backend does it
 * (pokyh-backend utils/mensaRequest.ts), so a typo shows at once; the server's answer is still
 * the one that counts. As iOS (PokyhCore/Mensa/MensaRequestRules.swift).
 */
object MensaRequestRules {
    const val MAX_LINK = 1000
    const val MAX_CANTEEN = 120
    const val MAX_PLACE = 200
    const val MAX_NOTE = 1000
    const val MAX_MESSAGE = 2000

    enum class Problem { Link, Empty }

    /** A message of the request's conversation, tidied like a note; null when nothing is left. */
    fun message(value: String): String? = text(value, MAX_MESSAGE).ifEmpty { null }

    /** What is wrong with the request, or null; any one of its parts is enough, a note alone too. */
    fun problem(input: MensaRequestFields): Problem? {
        val link = cleanLink(input.link) ?: return Problem.Link
        val rest = line(input.canteen, MAX_CANTEEN) + line(input.place, MAX_PLACE) + text(input.note, MAX_NOTE)
        return Problem.Empty.takeIf { link.isEmpty() && rest.isEmpty() }
    }

    private val scheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:.*")

    /**
     * A link to the canteen's page or menu as a full http(s) address, "" for none, null for one
     * that won't do: "www.gemeinde.it/mensa" gets its https://; another scheme, a user name in it
     * or a host that is not a public name is refused.
     */
    fun cleanLink(value: String): String? {
        val raw = line(value, MAX_LINK + 20)
        if (raw.isEmpty()) return ""
        val url = (if (scheme.matches(raw)) raw else "https://" + raw.trimStart('/')).toHttpUrlOrNull() ?: return null
        if (url.encodedUsername.isNotEmpty() || url.encodedPassword.isNotEmpty() || !publicHost(url.host)) return null
        return url.newBuilder().fragment(null).build().toString().takeIf { it.length <= MAX_LINK }
    }

    private val name = Regex("""^(?=.{4,253}$)([a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$""")
    private val local = Regex("""(^|\.)(localhost|local|internal|lan|home|corp)$""")

    /** A name with a dot and a top-level domain of letters, not one of a local network. */
    private fun publicHost(host: String) = name.matches(host) && !local.containsMatchIn(host)

    // Control characters, invisible and direction-changing ones, line separators.
    private val junk = Regex("[\\u0000-\\u001F\\u007F\\u200B-\\u200F\\u2028\\u2029\\u202A-\\u202E]")
    private val junkButBreaks = Regex("[\\u0000-\\u0009\\u000B-\\u001F\\u007F\\u200B-\\u200F\\u2028\\u2029\\u202A-\\u202E]")
    private val spaces = Regex("[\\s\\u00A0]+")
    private val emptyLines = Regex("\n{3,}")

    private fun collapsed(value: String) = value.replace(spaces, " ").trim()

    /** At most [max] characters as a browser's maxLength and the server count them, no half ones. */
    fun cut(value: String, max: Int): String = when {
        value.length <= max -> value
        value[max - 1].isHighSurrogate() -> value.take(max - 1)
        else -> value.take(max)
    }

    /** One line: no control characters, single spaces. */
    fun line(value: String, max: Int): String = cut(collapsed(value.replace(junk, " ")), max)

    /** Several lines: line breaks kept, at most one empty line between paragraphs. */
    fun text(value: String, max: Int): String {
        val lines = value.replace("\r\n", "\n").replace('\r', '\n').replace(junkButBreaks, " ").split('\n').joinToString("\n", transform = ::collapsed)
        return cut(lines.replace(emptyLines, "\n\n").trim(), max)
    }
}
