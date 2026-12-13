package dev.plattnericus.pokyh.core.recap

import dev.plattnericus.pokyh.data.backend.BackendClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow

/**
 * The website's own lib/recap-story.ts, run over 500 random inputs (resources/recap-golden.json),
 * against this port: every page, every text key and value, the guesses' order, the school type,
 * the poster's figures, what each type needs and the shares must come out the same.
 */
class RecapGoldenTest {
    /** The same plain formatting the fixture was made with: JavaScript's toFixed, halves up. */
    object Plain : RecapStoryModel.Fmt {
        override fun date(n: Int) = "D$n"
        override fun day(iso: String) = "Y$iso"
        override fun weekday(i: Int) = "W$i"
        override fun time(minutes: Int) = "%02d:%02d".format(minutes / 60, minutes % 60)
        override fun num(n: Double, digits: Int) = fixed(n, digits)
        override fun dish(name: BackendClient.RecapDishName) = name.de

        fun fixed(n: Double, d: Int): String {
            val r = floor(abs(n) * 10.0.pow(d) + 0.5).toLong()
            val digits = r.toString().padStart(d + 1, '0')
            val sign = if (n < 0 && r != 0L) "-" else ""
            return if (d == 0) sign + digits else sign + digits.dropLast(d) + "." + digits.takeLast(d)
        }
    }

    private val golden: JsonObject by lazy {
        val text = javaClass.classLoader!!.getResource("recap-golden.json")!!.readText()
        Json.parseToJsonElement(text).jsonObject
    }

    // ── Canonical text, as gen.mjs writes it ────────────────────────────────

    private fun num(x: Double) = if (x == floor(x) && abs(x) < 1e15) x.toLong().toString() else String.format(Locale.ROOT, "%.6f", x)

    private fun txt(t: RecapStoryModel.Text?): String =
        if (t == null) "" else "${t.key}{${t.vars.entries.sortedBy { it.key }.joinToString(";") { "${it.key}=${it.value}" }}}"

    private fun value(v: RecapStoryModel.Value?) = when (v) {
        is RecapStoryModel.Value.Count -> "count/${num(v.n)}/${v.decimals}/${v.prefix}/${v.suffix}/${num(v.from)}"
        is RecapStoryModel.Value.Words -> "text/${v.text}"
        null -> ""
    }

    private fun status(s: RecapStoryModel.Status?) =
        if (s == null) "" else "${s.id.id}/${txt(s.why)}/${s.stats.joinToString(",") { "${it.label}=${it.value}" }}"

    private fun canon(s: RecapStoryModel.Slide) = listOf(
        "id:${s.id}", "theme:${s.theme.name.lowercase()}", "mood:${s.mood.name.lowercase()}", "layout:${s.layout.name.lowercase()}", "place:${s.place.name.lowercase()}",
        "announce:${txt(s.announce)}",
        "guess:" + (s.guess?.let { g -> "${txt(g.question)}|${g.options.joinToString("|") { txt(it) }}|${g.answer}" } ?: ""),
        "lead:${txt(s.lead)}", "value:${value(s.value)}", "unit:${txt(s.unit)}", "sub:${txt(s.sub)}",
        "body:${s.body.joinToString("|") { txt(it) }}", "quip:${txt(s.quip)}",
        "list:${s.list.joinToString("|") { "${it.label}/${it.labelKey ?: ""}/${num(it.value)}/${it.display}/${it.rank ?: ""}" }}",
        "meter:" + (s.meter?.let { "${num(it.value)}/${num(it.limit)}" } ?: ""),
        "status:${status(s.status)}",
    ).joinToString("\n")

    // ── The fixture's inputs as this port's types ───────────────────────────

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.int(): Int? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.intOrNull
    private fun JsonElement?.dbl(): Double? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull
    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonElement?.arr(): List<JsonElement> = (this as? JsonArray).orEmpty()

    private fun ranked(e: JsonElement?) = e.arr().map {
        val o = it.jsonObject
        RecapFigures.Ranked(o["name"].str() ?: "", o["value"].int() ?: 0, o["lessons"].int() ?: 0, o["teacher"].str(), o["subject"].str())
    }

    private fun average(e: JsonElement?) = e.obj()?.let { RecapFigures.SubjectAverage(it["name"].str() ?: "", it["average"].dbl() ?: 0.0, it["count"].int() ?: 0) }

    private fun untis(e: JsonElement?): RecapFigures.Untis? {
        val u = e.obj() ?: return null
        val school = u["school"].obj()?.let { s ->
            RecapFigures.School(
                s["days"].int() ?: 0, s["lessons"].int() ?: 0, s["minutes"].int() ?: 0, s["cancelled"].int() ?: 0, s["substitutions"].int() ?: 0,
                ranked(s["subjects"]), ranked(s["teachers"]), ranked(s["rooms"]), null, null, null,
            )
        }
        val absences = u["absences"].obj()?.let { a ->
            RecapFigures.Absences(
                a["entries"].int() ?: 0, a["openEntries"].int() ?: 0, a["missedMinutes"].int() ?: 0, a["excusedMinutes"].int() ?: 0,
                a["possibleMinutes"].int(), a["rate"].dbl(), a["missedDays"].int() ?: 0, ranked(a["bySubject"]),
                a["byWeekday"].arr().map { it.int() ?: 0 }.toIntArray(),
            )
        }
        val grades = u["grades"].obj()?.let { g ->
            val top = g["top"].obj()?.let { Triple(it["value"].dbl() ?: 0.0, it["name"].str() ?: "", it["date"].int() ?: 0) }
            RecapFigures.Grades(
                g["count"].int() ?: 0, g["average"].dbl() ?: 0.0, g["positive"].int() ?: 0, g["negative"].int() ?: 0,
                g["subjects"].arr().mapNotNull { average(it) }, average(g["best"]), top,
            )
        }
        return RecapFigures.Untis(
            u["complete"]?.jsonPrimitive?.booleanOrNull ?: false, u["weeksLoaded"].int() ?: 0, u["weeksTotal"].int() ?: 0,
            school, absences, grades, u["exams"].int(), u["homework"].int(), u["classreg"].int(), u["classregSerious"].int(),
        )
    }

    private val lenient = Json { ignoreUnknownKeys = true }

    private fun input(c: JsonObject): RecapStoryModel.Input {
        val i = c["input"]!!.jsonObject
        val pokyh = i["pokyh"].obj()?.let { lenient.decodeFromJsonElement<BackendClient.RecapPokyh>(it) }
        return RecapStoryModel.Input(
            i["title"].str() ?: "", i["firstName"].str() ?: "", i["periodFrom"].str() ?: "", i["periodTo"].str() ?: "",
            i["sections"].arr().mapNotNull { it.str() }, untis(i["untis"]), pokyh,
        )
    }

    private fun strings(e: JsonElement?) = e.arr().map { it.str() ?: "" }

    // ── What the backend and the strings take ───────────────────────────────

    /** The school types pokyh-backend counts (src/services/recapRules.ts RECAP_TYPES). */
    private val backendTypes = setOf(
        "legend", "ace", "natural", "unstoppable", "rock", "regular", "steady", "freespirit",
        "monday", "friday", "fighter", "dreamer", "comeback", "explorer",
    )
    /** PUT /recaps/:id/progress: page ids, and at most 30 answers of 0…9. */
    private val pageId = Regex("^[a-z0-9-]{1,40}$")

    private fun keysOf(t: RecapStoryModel.Text?): List<RecapStoryModel.Text> = listOfNotNull(t)

    private fun placeholders(s: String) = Regex("\\{(\\w+)\\}").findAll(s).map { it.groupValues[1] }.toSet()

    @Test
    fun everyStoryFitsTheBackendAndTheStrings() {
        val maps = mapOf("de" to dev.plattnericus.pokyh.core.i18n.RecapDe, "it" to dev.plattnericus.pokyh.core.i18n.RecapIt, "en" to dev.plattnericus.pokyh.core.i18n.RecapEn)
        val used = HashSet<String>()
        var stories = 0
        for (c in golden["cases"]!!.jsonArray) {
            val input = input(c.jsonObject)
            val slides = RecapStoryModel.build(input, Plain)
            val pages = RecapStoryModel.pages(slides)
            stories++
            assertEquals("page ids repeat", pages.size, pages.map { it.id }.toSet().size)
            for (p in pages) assertTrue("page id ${p.id} would be refused", pageId.matches(p.id))
            val guesses = pages.filter { it.kind == RecapStoryModel.Page.Kind.Guess }
            assertTrue("too many guesses: ${guesses.size}", guesses.size <= 30)
            for (g in guesses) {
                val guess = g.slide.guess!!
                assertTrue("guess ${g.id} has ${guess.options.size} options", guess.options.size in 2..10)
                assertTrue("guess ${g.id} answer ${guess.answer}", guess.answer in guess.options.indices)
            }
            for (sl in slides) {
                val texts = keysOf(sl.announce) + keysOf(sl.lead) + keysOf(sl.unit) + keysOf(sl.sub) + keysOf(sl.quip) + sl.body +
                    (sl.guess?.let { listOf(it.question) + it.options } ?: emptyList()) + keysOf(sl.status?.why)
                texts.forEach { used += it.key }
                sl.list.mapNotNull { it.labelKey }.forEach { used += it }
                sl.status?.let { st ->
                    assertTrue("type ${st.id.id} unknown to the backend", st.id.id in backendTypes)
                    used += st.id.nameKey; used += st.id.whyKey
                    st.stats.forEach { used += it.label }
                }
                RecapMotion.TILE_HEADING[sl.id]?.let { used += it }
            }
            RecapStoryModel.summaryItems(input, Plain).forEach { used += it.label }
        }
        RecapStoryModel.StatusId.entries.forEach {
            assertTrue("type ${it.id} unknown to the backend", it.id in backendTypes)
            used += it.nameKey; used += it.whyKey
            RecapStoryModel.typeNeeds(it, Plain).forEach { n -> used += n.label }
        }
        assertEquals(backendTypes, RecapStoryModel.StatusId.entries.map { it.id }.toSet())
        assertTrue(stories >= 100)
        for (key in used.sorted()) {
            val de = maps["de"]!![key]
            assertTrue("missing de text $key", de != null)
            for ((lang, m) in maps) {
                val text = m[key]
                assertTrue("missing $lang text $key", text != null)
                assertEquals("placeholders of $key in $lang", placeholders(de!!), placeholders(text!!))
            }
        }
    }

    // ── The checks ──────────────────────────────────────────────────────────

    @Test
    fun everyStoryIsTheWebsites() {
        val cases = golden["cases"]!!.jsonArray
        assertEquals(500, cases.size)
        var mismatches = 0
        val report = StringBuilder()
        for ((n, e) in cases.withIndex()) {
            val c = e.jsonObject
            val input = input(c)
            val slides = RecapStoryModel.build(input, Plain)
            val expected = strings(c["slides"])
            val got = slides.map { canon(it) }
            if (got != expected) {
                mismatches++
                if (mismatches <= 3) {
                    val i = (0 until minOf(got.size, expected.size)).firstOrNull { got[it] != expected[it] } ?: minOf(got.size, expected.size)
                    report.append("case $n, slide $i:\nweb:\n${expected.getOrNull(i)}\napp:\n${got.getOrNull(i)}\n\n")
                }
            }
            assertEquals("pages of case $n", strings(c["pages"]), RecapStoryModel.pages(slides).map { "${it.id}:${it.kind.name.lowercase()}:${it.slide.id}" })
            assertEquals("summary of case $n", strings(c["summary"]), RecapStoryModel.summaryItems(input, Plain).map { "${it.id}/${it.label}/${it.value}" })
            val st = RecapStoryModel.schoolStatus(input, Plain)
            assertEquals("status of case $n", c["status"].str() ?: "", status(st))
            assertEquals("own figures of case $n", strings(c["own"]), st?.let { s -> RecapStoryModel.ownFigures(s).map { "${it.label}=${it.value}" } } ?: emptyList<String>())
        }
        assertEquals(report.toString(), 0, mismatches)
    }

    @Test
    fun whatEachTypeNeeds() {
        val needs = golden["needs"]!!.jsonObject
        assertEquals(RecapStoryModel.StatusId.entries.size, needs.size)
        for (id in RecapStoryModel.StatusId.entries) {
            assertEquals(id.id, strings(needs[id.id]), RecapStoryModel.typeNeeds(id, Plain).map { "${it.label}=${it.value}" })
        }
    }

    @Test
    fun sharesOfTheTypes() {
        for (e in golden["shares"]!!.jsonArray) {
            val s = e.jsonObject
            val t = s["totals"]!!.jsonObject
            val totals = BackendClient.RecapTypeTotals(
                t["types"].obj().orEmpty().mapValues { it.value.int() ?: 0 },
                t["included"]?.jsonPrimitive?.booleanOrNull ?: false,
            )
            val own = RecapStoryModel.StatusId.of(s["own"].str()!!)!!
            val got = RecapStoryModel.typeShares(totals, own)
            assertEquals(s["of"].int(), got.of)
            assertEquals(strings(s["shares"]), RecapStoryModel.StatusId.entries.map { "${it.id}=${String.format(Locale.ROOT, "%.9f", got.shares[it] ?: -1.0)}" })
            assertEquals(strings(s["texts"]), RecapStoryModel.StatusId.entries.map { RecapStoryModel.shareText(got.shares[it] ?: 0.0) { x -> Plain.fixed(x, 0) } })
        }
    }

    @Test
    fun misconductWords() {
        val words = golden["misconduct"]!!.jsonArray
        assertTrue(words.isNotEmpty())
        for (e in words) {
            val w = e.jsonObject
            val category = w["category"].str() ?: ""
            val reason = w["reason"].str() ?: ""
            assertEquals("$category $reason", w["is"]?.jsonPrimitive?.booleanOrNull, RecapFigures.isMisconduct(category, reason))
        }
    }

    @Test
    fun theTypesAreTheServers() {
        // pokyh-backend src/services/recapRules.ts RECAP_TYPES, in this order.
        assertEquals(
            listOf("legend", "ace", "natural", "unstoppable", "rock", "regular", "steady", "freespirit", "monday", "friday", "fighter", "dreamer", "comeback", "explorer"),
            RecapStoryModel.StatusId.entries.map { it.id },
        )
        assertEquals(99, RecapStoryModel.StatusId.Legend.rating)
        assertEquals(60, RecapStoryModel.StatusId.Explorer.rating)
    }
}
