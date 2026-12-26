package dev.plattnericus.pokyh.data.untis

import dev.plattnericus.pokyh.data.json.JsonDyn
import dev.plattnericus.pokyh.data.model.ParentDay
import dev.plattnericus.pokyh.data.model.ParentDayPhase
import java.time.LocalDate
import java.time.OffsetDateTime

/**
 * Parent-teacher days ("Sprechtage") as WebUntis shows them to a pupil or guardian; the server reads
 * them the same way (pokyh-backend, src/webuntis/parentDays.ts). WebUntis says them in two places,
 * and neither has everything:
 *
 * `/api/rest/view/v1/parent-teacher-day/dashboard` knows the id (its page is /parent-teacher-day/<id>)
 * and how far the registration is, but has no state for "not open yet": before the registration starts
 * it answers 500.
 *
 * `/main.do`, the classic "Today" page, says that one is coming and from when one can register, in the
 * language of the WebUntis account, as an entry `pd-message` with a `label` and `dimmed` lines.
 *
 * So both are read and joined. A sentence that is not understood here is passed on as it is
 * ([ParentDay.note]): nothing is guessed.
 */
internal object ParentDaysReader {

    // ── The API's answer ─────────────────────────────────────────────────────

    private val PHASES = mapOf(
        "PARENT_STUDENT_TEACHERSELECTION_OR_APPOINTMENTSELECTION" to ParentDayPhase.Open,
        "PARENT_STUDENT_REWORK_PHASE" to ParentDayPhase.Assigned,
        "PARENT_STUDENT_OPTIMIZATION" to ParentDayPhase.Waiting,
        "PARENT_STUDENT_FINISHED" to ParentDayPhase.Done,
    )

    private val MOMENT = Regex("""^(\d{4}-\d{2}-\d{2})(?:[T ](\d{2}:\d{2})(?::\d{2}(?:\.\d+)?)?(Z|[+-]\d{2}:?\d{2})?)?$""")

    /** "2027-01-16T00:30:00" → "2027-01-16T00:30"; with a zone, on the school's clock. */
    private fun moment(value: String?): String? {
        val m = MOMENT.find(value ?: return null) ?: return null
        val (day, time, zone) = m.destructured
        if (zone.isEmpty()) return "${day}T${time.ifEmpty { "00:00" }}"
        val colon = if (zone.length == 5) zone.take(3) + ":" + zone.drop(3) else zone
        return runCatching { ParentDay.onSchoolClock(OffsetDateTime.parse("${day}T$time:00$colon")) }.getOrNull()
    }

    /** The days the API lists; null when the answer is not one of its. */
    fun listed(json: JsonDyn): List<ParentDay>? {
        val list = json["parentTeacherDayDashboardDtos"]
        if (!list.exists) return null
        return list.array.mapNotNull { d ->
            val title = clean(d["title"].string.orEmpty()).take(200)
            if (title.isEmpty()) return@mapNotNull null
            val start = moment(d["startDateTime"].string)
            val end = moment(d["endDateTime"].string)
            val phase = PHASES[d["status"].string]
            ParentDay(
                id = d["id"].long?.takeIf { it > 0 },
                title = title,
                start = start?.take(10),
                end = (end ?: start)?.take(10),
                // Appointments can be changed up to the day itself.
                until = when (phase) {
                    ParentDayPhase.Open -> moment(d["endOfRegistrationDateTime"].string)
                    ParentDayPhase.Assigned -> start
                    else -> null
                },
                phase = phase,
                // WebUntis' own page shows the figure beside the day.
                enrolled = d["enrolled"].int?.coerceAtLeast(0) ?: 0,
            )
        }
    }

    // ── The Today page ───────────────────────────────────────────────────────

    private val TAG = Regex("<[^>]*>")
    private val GAP = Regex("""[\s\u00A0]+""")
    private val ENTITY = Regex("""&(?:#(\d{1,7})|#[xX]([0-9a-fA-F]{1,6})|([a-zA-Z]{2,8}));""")
    private val NAMED = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "ndash" to "–", "mdash" to "—",
        "auml" to "ä", "ouml" to "ö", "uuml" to "ü", "Auml" to "Ä", "Ouml" to "Ö", "Uuml" to "Ü", "szlig" to "ß",
        "agrave" to "à", "egrave" to "è", "eacute" to "é", "igrave" to "ì", "ograve" to "ò", "ugrave" to "ù",
    )

    private fun decoded(html: String): String = ENTITY.replace(html) { m ->
        val (dec, hex, name) = m.destructured
        val code = dec.toIntOrNull() ?: hex.takeIf { it.isNotEmpty() }?.toIntOrNull(16)
        when {
            code != null -> if (Character.isValidCodePoint(code) && code > 0) String(Character.toChars(code)) else ""
            else -> NAMED[name] ?: m.value
        }
    }

    private fun clean(text: String): String = GAP.replace(text, " ").trim()
    private fun textOf(html: String): String = clean(decoded(TAG.replace(html, " "))).take(400)

    /** What is inside each element with this class, tags and all. */
    private fun insideOf(html: String, className: String): List<String> {
        val opening = Regex("""<([a-z][a-z0-9]*)\b[^>]*\bclass\s*=\s*(["'])(?:[^"']*\s)?$className(?:\s[^"']*)?\2[^>]*>""", RegexOption.IGNORE_CASE)
        return opening.findAll(html).map { m ->
            val from = m.range.last + 1
            var depth = 1
            val close = Regex("<(/?)${m.groupValues[1]}\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(html, from).firstOrNull { t ->
                depth += if (t.groupValues[1].isEmpty()) 1 else -1
                depth == 0
            }
            html.substring(from, close?.range?.first ?: html.length)
        }.toList()
    }

    // The dates WebUntis writes, by the account's language there: 25.01.2027, 25/01/2027, 2027-01-25,
    // with a time behind it or without.
    private val DATE = Regex(
        """(?:(\d{1,2})([./-])(\d{1,2})\2(\d{4})|(\d{4})-(\d{2})-(\d{2}))(?:,?\s+(\d{1,2}):(\d{2})(?:\s*([ap])\.?m\b\.?)?)?""",
        RegexOption.IGNORE_CASE,
    )
    private val SLASHED = Regex("""(\d{1,2})/(\d{1,2})/\d{4}""")

    private class Found(val at: Int, val day: String, val time: String?) {
        val moment get() = "${day}T${time ?: "00:00"}"
    }

    /** Every date in a text. 1/16/2027 is read month first when a date beside it can only be meant like that. */
    private fun datesIn(text: String, monthFirst: Boolean): List<Found> = DATE.findAll(text).mapNotNull { m ->
        val g = m.groupValues
        val (y, mo, d) = when {
            g[5].isNotEmpty() -> Triple(g[5], g[6], g[7])
            g[2] == "/" && monthFirst -> Triple(g[4], g[1], g[3])
            else -> Triple(g[4], g[3], g[1])
        }
        val day = runCatching { LocalDate.of(y.toInt(), mo.toInt(), d.toInt()) }.getOrNull() ?: return@mapNotNull null
        var hour = g[8].toIntOrNull()
        if (hour != null && g[10].isNotEmpty()) hour = hour % 12 + if (g[10].lowercase() == "p") 12 else 0
        val time = if (hour == null || hour > 23 || g[9].toInt() > 59) null else "${hour.toString().padStart(2, '0')}:${g[9]}"
        Found(m.range.first, day.toString(), time)
    }.toList()

    /** Words that say the date behind them is a beginning, in the languages WebUntis has here. */
    private val BEGINS = Regex(
        """\b(?:beginnt|startet|begins?|starts?|opens?|inizia|inizier[àa]|comincia|apre|parte|(?:ab|from|dal)(?=\s+(?:dem\s+)?\d))""",
        RegexOption.IGNORE_CASE,
    )
    private val TODAY = Regex("""messageOfDayList|\bpd-message\b""", RegexOption.IGNORE_CASE)
    private val ID = Regex("""(?:parent-teacher-day/|\bselId=)(\d{1,12})""", RegexOption.IGNORE_CASE)

    /**
     * The days the Today page announces; null when it is not that page. To someone signed out it is the
     * same page without the days (its `class="anonymous"` stands there either way): whoever gets an empty
     * list has to know that the session lives.
     */
    fun onPage(html: String): List<ParentDay>? {
        if (!TODAY.containsMatchIn(html)) return null
        return insideOf(html, "pd-message").mapNotNull { block ->
            // The address may be on the entry's own link, so it is looked for in all of the block.
            val id = ID.find(decoded(block))?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 }
            val body = insideOf(block, "pd-text").firstOrNull() ?: block
            val title = textOf(insideOf(body, "label").firstOrNull().orEmpty()).take(200)
            if (title.isEmpty()) return@mapNotNull null
            val lines = insideOf(body, "dimmed").map(::textOf).filter { it.isNotEmpty() }
            val slashed = SLASHED.findAll(lines.joinToString(" ")).map { it.groupValues[1].toInt() to it.groupValues[2].toInt() }.toList()
            val monthFirst = slashed.none { it.first > 12 } && slashed.any { it.second > 12 }

            // The line with nothing but dates says when it is, the others what comes next.
            val range = lines.firstOrNull()?.takeIf { !BEGINS.containsMatchIn(it) }?.let { datesIn(it, monthFirst) }.orEmpty()
            val note = (if (range.isEmpty()) lines else lines.drop(1)).joinToString(" ")
            val begins = BEGINS.find(note)?.range?.first
            val next = if (begins == null) emptyList() else datesIn(note, monthFirst).filter { it.at > begins }
            ParentDay(
                id = id,
                title = title,
                start = range.firstOrNull()?.day,
                end = range.lastOrNull()?.day,
                opens = next.firstOrNull()?.moment,
                until = if (next.size > 1) next.last().moment else null,
                note = note,
            )
        }
    }

    // ── Together ─────────────────────────────────────────────────────────────

    private fun same(a: ParentDay, b: ParentDay): Boolean =
        (a.id != null && a.id == b.id) ||
            (a.title.equals(b.title, ignoreCase = true) && (a.start == null || b.start == null || a.start == b.start))

    /**
     * What both say, each day once and in order. The API's word counts where both know a day; the page
     * adds when the registration starts and its sentence.
     */
    fun joined(api: List<ParentDay>, page: List<ParentDay>): List<ParentDay> {
        val left = page.toMutableList()
        val both = api.map { a ->
            val p = left.firstOrNull { same(a, it) } ?: return@map a
            left.remove(p)
            a.copy(
                id = a.id ?: p.id,
                start = a.start ?: p.start,
                end = a.end ?: p.end,
                // Once the API names a state, the start of the registration is behind us.
                opens = if (a.phase != null) null else p.opens,
                until = a.until ?: if (a.phase != null) null else p.until,
                note = p.note,
            )
        }
        return (both + left).sortedWith(compareBy({ it.start ?: "9999" }, { it.title })).take(30)
    }

    /**
     * The page in WebUntis: the day's own where its id is known, else the Today page, which links it as
     * soon as one can register. WebUntis passes `school` on to its sign-in page.
     */
    fun address(base: String, school: String, id: Long?): String =
        "${base.removeSuffix("/").removeSuffix("/WebUntis")}/${if (id != null) "parent-teacher-day/$id" else "today"}?school=$school"
}
