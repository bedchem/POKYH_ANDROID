package dev.plattnericus.pokyh.core.chat

/** A piece of a line in the chat. */
sealed interface ChatInline {
    data class Text(val text: String) : ChatInline
    data class Code(val text: String) : ChatInline
    data class Bold(val content: List<ChatInline>) : ChatInline
    data class Italic(val content: List<ChatInline>) : ChatInline
    data class Strike(val content: List<ChatInline>) : ChatInline
    data class Link(val href: String, val content: List<ChatInline>) : ChatInline
}

sealed interface ChatBlock {
    data class Para(val lines: List<List<ChatInline>>) : ChatBlock
    data class Bullets(val items: List<List<ChatInline>>) : ChatBlock
    data class Numbers(val start: Int, val items: List<List<ChatInline>>) : ChatBlock
    data class Quote(val lines: List<List<ChatInline>>) : ChatBlock
    data class Code(val text: String) : ChatBlock
}

/**
 * The little Markdown of the Mensa chat, read exactly as iOS (PokyhCore/Chat/ChatMarkdown.swift),
 * the website and the admin panel read it. It yields a tree, never markup, so a message cannot
 * bring its own.
 *
 *     **bold**  __bold__  *italic*  _italic_  ~~struck~~  `code`  [text](https://…)
 *     bare https://… and www.… links · "- " / "* " lists · "1. " lists · "> " quotes
 *     ``` fenced code ``` · a backslash keeps the next character as it is
 */
object ChatMarkdown {
    private const val ESCAPABLE = "\\`*_~[]()>#-.!"
    private const val FORBIDDEN = "<>\""
    private const val TRAILING = ".,;:!?)]'\"»"

    private fun plainAddress(s: String) = s.isNotEmpty() && s.none { it.isWhitespace() || it in FORBIDDEN }

    /** Only addresses that open a page or write an e-mail; anything else stays text. */
    fun safeHref(raw: String): String? {
        val href = raw.trim()
        val lower = href.lowercase()
        return when {
            lower.startsWith("https://") -> href.takeIf { plainAddress(it.drop(8)) }
            lower.startsWith("http://") -> href.takeIf { plainAddress(it.drop(7)) }
            lower.startsWith("www.") -> href.drop(4).let { rest -> if (plainAddress(rest) && '.' in rest.drop(1).dropLast(1)) "https://$href" else null }
            lower.startsWith("mailto:") -> href.drop(7).let { rest ->
                val at = rest.indexOf('@')
                href.takeIf { at >= 0 && plainAddress(rest.take(at)) && plainAddress(rest.drop(at + 1)) }
            }
            else -> null
        }
    }

    private fun isWord(c: Char?) = c?.isLetterOrDigit() ?: false
    private fun isSpace(c: Char?) = c?.isWhitespace() ?: true

    private fun MutableList<ChatInline>.push(text: String) {
        if (text.isEmpty()) return
        val last = lastOrNull()
        if (last is ChatInline.Text) this[lastIndex] = ChatInline.Text(last.text + text) else add(ChatInline.Text(text))
    }

    // Where a run of [mark] that opened before [from] closes. A closing mark has no space before it;
    // for `_` and `*` emphasis it must not sit inside a word either (snake_case, 2*3*4).
    private fun closing(s: String, from: Int, mark: String): Int? {
        var i = from
        while (i <= s.length - mark.length) {
            val c = s[i]
            if (c == '\\') {
                i += 2
                continue
            }
            if (c == '`') {
                val end = s.indexOf('`', i + 1)
                if (end < 0) return null
                i = end + 1
                continue
            }
            when {
                !s.startsWith(mark, i) || i == from || isSpace(s.getOrNull(i - 1)) -> i += 1
                mark.length == 1 && s.getOrNull(i + 1) == mark[0] -> i += 2
                (mark == "_" || mark == "*") && isWord(s.getOrNull(i + 1)) -> i += 1
                else -> return i
            }
        }
        return null
    }

    /** One line's inline marks. */
    fun inline(s: String): List<ChatInline> {
        val out = mutableListOf<ChatInline>()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            val next = s.getOrNull(i + 1)
            if (c == '\\' && next != null && next in ESCAPABLE) {
                out.push(next.toString())
                i += 2
                continue
            }
            if (c == '`') {
                val end = s.indexOf('`', i + 1)
                if (end > i + 1) {
                    out += ChatInline.Code(s.substring(i + 1, end))
                    i = end + 1
                    continue
                }
            }
            if (c == '[') {
                val close = s.indexOf("](", i + 1)
                val end = if (close > i + 1) s.indexOf(')', close + 2) else -1
                val href = if (end >= 0) safeHref(s.substring(close + 2, end)) else null
                if (href != null) {
                    out += ChatInline.Link(href, inline(s.substring(i + 1, close)))
                    i = end + 1
                    continue
                }
            }
            // A bare address, from the start of a word on; trailing punctuation stays outside.
            if (c in "hHwW" && !isWord(s.getOrNull(i - 1))) {
                val raw = bareLink(s, i)
                val href = raw?.let(::safeHref)
                if (raw != null && href != null && raw.length > 4) {
                    out += ChatInline.Link(href, listOf(ChatInline.Text(raw)))
                    i += raw.length
                    continue
                }
            }
            val mark = listOf("**", "__", "~~").firstOrNull { s.startsWith(it, i) } ?: c.toString().takeIf { c == '*' || c == '_' }
            if (mark != null && !isSpace(s.getOrNull(i + mark.length)) &&
                !(mark == "_" && isWord(s.getOrNull(i - 1))) &&
                !(mark == "*" && isWord(s.getOrNull(i - 1)) && isWord(next))
            ) {
                val end = closing(s, i + mark.length, mark)
                if (end != null) {
                    val inner = inline(s.substring(i + mark.length, end))
                    out += if (mark == "~~") ChatInline.Strike(inner) else if (mark.length == 2) ChatInline.Bold(inner) else ChatInline.Italic(inner)
                    i = end + mark.length
                    continue
                }
            }
            out.push(c.toString())
            i += 1
        }
        return out
    }

    private fun bareLink(s: String, i: Int): String? {
        val prefix = listOf("https://", "http://", "www.").firstOrNull { s.startsWith(it, i, ignoreCase = true) } ?: return null
        var j = i + prefix.length
        while (j < s.length && !s[j].isWhitespace() && s[j] !in FORBIDDEN) j += 1
        if (j == i + prefix.length) return null
        var raw = s.substring(i, j)
        while (raw.isNotEmpty() && raw.last() in TRAILING) {
            if (raw.last() == ')' && raw.count { it == '(' } >= raw.count { it == ')' }) break
            raw = raw.dropLast(1)
        }
        return raw
    }

    // ── Blocks ──────────────────────────────────────────────────────────────

    private val bullet = Regex("""^\s{0,3}[-*•]\s+(.*)$""")
    private val number = Regex("""^\s{0,3}([0-9]{1,3})[.)]\s+(.*)$""")
    private val quote = Regex("""^\s{0,3}>\s?(.*)$""")
    private val fence = Regex("""^\s{0,3}```.*$""")

    /** A message as blocks: paragraphs, lists, quotes and code. */
    fun blocks(text: String): List<ChatBlock> {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val blocks = mutableListOf<ChatBlock>()
        fun <T : ChatBlock> grow(last: T?, longer: (T) -> ChatBlock, fresh: ChatBlock) {
            if (last != null) blocks[blocks.lastIndex] = longer(last) else blocks += fresh
        }
        var i = 0
        while (i < lines.size) {
            val line = lines[i++]
            if (fence.matches(line)) {
                val end = (i until lines.size).firstOrNull { fence.matches(lines[it]) }
                if (end != null) {
                    blocks += ChatBlock.Code(lines.subList(i, end).joinToString("\n"))
                    i = end + 1
                    continue
                }
            }
            if (line.isBlank()) {
                blocks += ChatBlock.Para(emptyList())
                continue
            }
            val last = blocks.lastOrNull()
            bullet.matchEntire(line)?.let { m ->
                val item = inline(m.groupValues[1])
                grow(last as? ChatBlock.Bullets, { it.copy(items = it.items + listOf(item)) }, ChatBlock.Bullets(listOf(item)))
                continue
            }
            number.matchEntire(line)?.let { m ->
                val item = inline(m.groupValues[2])
                grow(last as? ChatBlock.Numbers, { it.copy(items = it.items + listOf(item)) }, ChatBlock.Numbers(m.groupValues[1].toInt(), listOf(item)))
                continue
            }
            quote.matchEntire(line)?.let { m ->
                val content = inline(m.groupValues[1])
                grow(last as? ChatBlock.Quote, { it.copy(lines = it.lines + listOf(content)) }, ChatBlock.Quote(listOf(content)))
                continue
            }
            val content = inline(line)
            grow((last as? ChatBlock.Para)?.takeIf { it.lines.isNotEmpty() }, { it.copy(lines = it.lines + listOf(content)) }, ChatBlock.Para(listOf(content)))
        }
        // Empty paragraphs only separated others; they go.
        return blocks.filterNot { it is ChatBlock.Para && it.lines.isEmpty() }
    }

    /** The text without its marks, for previews and screen readers. */
    fun plainText(text: String): String {
        fun flat(xs: List<ChatInline>): String = xs.joinToString("") { x ->
            when (x) {
                is ChatInline.Text -> x.text
                is ChatInline.Code -> x.text
                is ChatInline.Bold -> flat(x.content)
                is ChatInline.Italic -> flat(x.content)
                is ChatInline.Strike -> flat(x.content)
                is ChatInline.Link -> flat(x.content)
            }
        }
        return blocks(text).joinToString("\n") { block ->
            when (block) {
                is ChatBlock.Code -> block.text
                is ChatBlock.Bullets -> block.items.joinToString("\n") { "• ${flat(it)}" }
                is ChatBlock.Numbers -> block.items.withIndex().joinToString("\n") { (n, item) -> "${block.start + n}. ${flat(item)}" }
                is ChatBlock.Para -> block.lines.joinToString("\n", transform = ::flat)
                is ChatBlock.Quote -> block.lines.joinToString("\n", transform = ::flat)
            }
        }
    }
}
