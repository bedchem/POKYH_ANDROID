package dev.plattnericus.pokyh.core.checks

import dev.plattnericus.pokyh.data.model.ClassregEvent
import java.security.MessageDigest

/**
 * New and changed class register entries between two looks, by the same rules as the iPhone app
 * and the backend (`utils/classregDiff.ts`): each entry is kept as "id:fingerprint", the
 * fingerprint over what it says, so a rewritten entry counts as changed; one deleted again is
 * forgotten without a word.
 */
object ClassregWatch {
    const val MAX_KNOWN = 600

    data class Result(val added: Int, val changed: Int, val next: List<String>)

    fun fingerprint(e: ClassregEvent): String {
        val joined = listOf(e.text, e.categoryName, e.eventReasonName, e.subjectName, e.createDate.toString()).joinToString("\u001f")
        return MessageDigest.getInstance("SHA-256").digest(joined.toByteArray()).joinToString("") { "%02x".format(it) }.take(10)
    }

    /** [known]: what was seen before, null when nothing was: the first look only takes stock. */
    fun compare(known: List<String>?, entries: List<ClassregEvent>): Result {
        val before = known.orEmpty().mapNotNull { part ->
            val id = part.substringBefore(':').toIntOrNull() ?: return@mapNotNull null
            part.substringAfter(':', "").takeIf { it.isNotEmpty() && id > 0 }?.let { id to it }
        }.toMap()
        var added = 0
        var changed = 0
        val next = entries.filter { it.id > 0 }.map { e ->
            val print = fingerprint(e)
            if (known != null) {
                val old = before[e.id]
                if (old == null) added++ else if (old != print) changed++
            }
            e.id to print
        }
        return Result(added, changed, next.sortedByDescending { it.first }.take(MAX_KNOWN).map { "${it.first}:${it.second}" })
    }
}
