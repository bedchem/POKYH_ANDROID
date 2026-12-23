package dev.plattnericus.pokyh.data.untis

import dev.plattnericus.pokyh.data.json.JsonDyn
import dev.plattnericus.pokyh.data.model.TimetableResource

/**
 * The entries of WebUntis' "Weitere Stundenpläne" picker (`timetable/filter?resourceType=…`): the
 * classes, teachers or rooms whose timetable the school shows the account. Each kind has its own
 * list, and an entry holds the resource itself beside what belongs to it (`classes[]: { class,
 * classTeacher1, classTeacher2, department }`). Only the resource is a timetable to open: a class's
 * teachers and the departments used to be listed as classes too, and opening one ended in WebUntis'
 * 404. Same rule as the backend (webuntis/timetableFilter.ts) and iOS (TimetableFilter).
 */
object TimetableFilter {
    /** Where the answer keeps each kind: its list, and the resource in an entry of it. */
    private val places = mapOf(
        "CLASS" to ("classes" to "class"),
        "TEACHER" to ("teachers" to "teacher"),
        "ROOM" to ("rooms" to "room"),
    )

    fun read(json: JsonDyn, type: String): List<TimetableResource> {
        val (list, item) = places[type] ?: return emptyList()
        val found = LinkedHashMap<Int, TimetableResource>()
        for (entry in json[list].array) {
            // The resource, or an entry that is the resource itself.
            val o = entry[item].takeIf { it.dictionary.isNotEmpty() } ?: entry
            val id = o["id"].int ?: continue
            val display = text(o["displayName"])
            val name = text(o["shortName"]).ifEmpty { display.ifEmpty { text(o["name"]) } }
            if (id <= 0 || name.isEmpty() || id in found) continue
            found[id] = TimetableResource(id, name, text(o["longName"]).ifEmpty { if (display != name) display else "" })
        }
        val collator = java.text.Collator.getInstance(java.util.Locale.GERMAN)
        return found.values.sortedWith { a, b -> collator.compare(a.name, b.name) }
    }

    private fun text(node: JsonDyn) = node.string?.trim().orEmpty()
}
