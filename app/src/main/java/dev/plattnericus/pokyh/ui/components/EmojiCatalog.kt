package dev.plattnericus.pokyh.ui.components

import android.content.Context
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// Every emoji to react with and the words it is found by, from assets/emoji-data.json: the file the
// website searches in too (built by the web repository's scripts/emoji-data.mjs). Read only when
// someone opens the whole sheet, and then once.

/** One emoji: its group, its names in German, Italian and English, and what the search reads. */
internal class EmojiEntry(val emoji: String, val group: Int, private val names: List<String>, keywords: String, extra: String) {
    // Spaces around, so " word " and " word" find whole words and starts: the extra words, then
    // the names, then the keywords.
    private val fields = listOf(extra, names.joinToString(" "), keywords).map { " $it " }

    /** How well one word fits, lower is better; null when it is nowhere. */
    fun fit(word: String): Int? {
        fields.forEachIndexed { f, field ->
            if (field.contains(" $word ")) return f * 2
            if (field.contains(" $word")) return f * 2 + 1
        }
        return if (fields.any { it.contains(word) }) 6 else null
    }

    /** The shortest of its names that holds [word], for "red heart" before "heart with arrow". */
    fun nameLength(word: String): Int = names.filter { it.contains(word) }.minOfOrNull { it.length } ?: 99
}

internal class EmojiCatalog(
    /** The groups' names by language code, by index. */
    private val groups: Map<String, List<String>>,
    val emojis: List<EmojiEntry>,
) {
    fun groupNames(lang: String): List<String> = groups[lang] ?: groups.getValue("de")

    /**
     * The emojis that have every word of the query, best first: the extra words before the names
     * before the keywords, whole words before starts of words, then the shortest name, then in
     * Unicode's order — as the website ranks them.
     */
    fun search(query: String): List<String> {
        val words = plain(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        data class Hit(val emoji: String, val rank: Int, val length: Int)
        val hits = emojis.mapNotNull { entry ->
            var rank = 0
            for (word in words) rank += entry.fit(word) ?: return@mapNotNull null
            Hit(entry.emoji, rank, entry.nameLength(words[0]))
        }
        return hits.sortedWith(compareBy<Hit>({ it.rank }, { it.length })).map { it.emoji }
    }

    companion object {
        private val mutex = Mutex()
        @Volatile
        private var loaded: EmojiCatalog? = null

        /** The catalog if it was read before, so a sheet opened again shows it at once. */
        val cached: EmojiCatalog? get() = loaded

        /** Read and kept the first time; later calls return it at once. */
        suspend fun load(context: Context): EmojiCatalog = mutex.withLock {
            loaded ?: withContext(Dispatchers.IO) { read(context.applicationContext) }.also { loaded = it }
        }

        private fun read(context: Context): EmojiCatalog {
            val root = Json.parseToJsonElement(context.assets.open("emoji-data.json").bufferedReader().use { it.readText() }).jsonObject
            val groups = root.getValue("groups").jsonObject.mapValues { (_, names) -> names.jsonArray.map { it.jsonPrimitive.content } }
            val emojis = root.getValue("emojis").jsonArray.map { item ->
                val e = item.jsonArray
                EmojiEntry(
                    emoji = e[0].jsonPrimitive.content,
                    group = e[1].jsonPrimitive.int,
                    names = e[2].jsonPrimitive.content.split('|'),
                    keywords = e[3].jsonPrimitive.content,
                    extra = e[4].jsonPrimitive.content,
                )
            }
            return EmojiCatalog(groups, emojis)
        }

        private val marks = Regex("\\p{M}+")

        /** Lower case and without accents, as the words are stored, so "cafe" finds "caffè". */
        private fun plain(text: String): String =
            Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(marks, "").replace("ß", "ss")
    }
}
