package dev.plattnericus.pokyh.core.recap

import dev.plattnericus.pokyh.data.backend.BackendClient
import kotlin.math.floor

/**
 * The pages of a recap story (the web's `lib/recap-story.ts`): which pages there are, what each
 * says (keys of the recap texts with their values) and how the mascot reacts. Every figure has
 * its own tiers, from the crown for not one hour missed to covering its eyes above 25 %. A page
 * without data is left out.
 *
 * The story has an arc: the school year first (the hours, the absences, the grades, the homework,
 * the class register), building to what is most personal: the subject and the teacher seen most,
 * each guessed first. Then, with a turn of its own, the student and POKYH. At the top the school
 * type; the card to share ends it. Every figure is announced first, in one sentence, on a page of
 * its own ([pages]).
 */
object RecapStoryModel {
    enum class Mood { Wave, Legend, Great, Good, Ok, Meh, Worried, Alarm, Proud, Love, Focused, Sleepy, Party, Cool, Curious, Peek, Angry, Angel, Zap, Night, Early, Cheer }
    enum class Theme { Night, Ocean, Sunset, Forest, Dusk, Candy, Gold, Mint, Grape, Teal, Ember, Alarm, Brand, Sky, Rose }
    enum class Tier { Legend, Great, Good, Ok, Meh, Worried, Alarm }

    /**
     * Intro: hello and the start; Number: a figure or a name, large; List: a top five; Status: the
     * school type; Thanks: thank you, and how many use POKYH; Summary: the card to share.
     */
    enum class Layout { Intro, Number, List, Status, Thanks, Summary }
    enum class Place { Bottom, Left, Right, Corner }

    data class Text(val key: String, val vars: Map<String, Any> = emptyMap())

    sealed interface Value {
        data class Count(val n: Double, val decimals: Int = 0, val prefix: String = "", val suffix: String = "", val from: Double = 0.0) : Value
        data class Words(val text: String) : Value
    }

    /**
     * A row of a top list. [labelKey] is said in the reader's language instead of [label]; [value]
     * sets the bar's length; [rank] is its place, the same for rows with the same value (1, 1, 3 …).
     */
    data class ListRow(val label: String, val labelKey: String? = null, val value: Double, val display: String, val rank: Int? = null)

    /** A guess before a figure: the question, three answers, and which one is right. */
    data class Guess(val question: Text, val options: List<Text>, val answer: Int)

    /** Every school type, best first (the server counts the same list: pokyh-backend, RECAP_TYPES). */
    enum class StatusId {
        Legend, Ace, Natural, Unstoppable, Rock, Regular, Steady, Freespirit, Monday, Friday, Fighter, Dreamer, Comeback, Explorer;

        /** As the server and the web name it: "freespirit". */
        val id: String get() = name.lowercase()
        /** "statusLegend": the type's name. */
        val nameKey: String get() = "status$name"
        /** "statusWhyLegend": what it means. */
        val whyKey: String get() = "statusWhy$name"
        /** A placeholder rating for each type, until there is a real one: the order of the types. */
        val rating: Int get() = 99 - ordinal * 3

        companion object {
            fun of(id: String): StatusId? = entries.firstOrNull { it.id == id }
        }
    }

    /** A figure the school type rests on: its label and value. */
    data class StatusStat(val label: String, val value: String)

    /** The school type, what it means ([why]) and the figures it rests on. */
    data class Status(val id: StatusId, val why: Text, val stats: List<StatusStat>)

    data class Meter(val value: Double, val limit: Double)

    data class Slide(
        val id: String,
        val theme: Theme,
        val mood: Mood,
        val layout: Layout,
        /** Where the mascot stands on this page. */
        val place: Place,
        /** The sentence that comes first, on a page of its own: what the next page is about. */
        val announce: Text? = null,
        /** Asked in the announcement's place. */
        val guess: Guess? = null,
        val lead: Text? = null,
        val value: Value? = null,
        val unit: Text? = null,
        /** A small line below the unit. */
        val sub: Text? = null,
        val body: List<Text> = emptyList(),
        val quip: Text? = null,
        val list: List<ListRow> = emptyList(),
        /** The absence rate against the 25 % limit. */
        val meter: Meter? = null,
        val status: Status? = null,
    )

    data class SummaryItem(val id: String, val label: String, val value: String)

    interface Fmt {
        /** YYYYMMDD → "Dienstag, 14. März" */
        fun date(n: Int): String
        /** YYYY-MM-DD → "1. September 2025" */
        fun day(iso: String): String
        /** Monday = 0 → "Montag" */
        fun weekday(i: Int): String
        /** Minutes of the day → "07:45" */
        fun time(minutes: Int): String
        fun num(n: Double, digits: Int = 0): String
        fun dish(name: BackendClient.RecapDishName): String
    }

    class Input(
        val title: String,
        val firstName: String,
        val periodFrom: String,
        val periodTo: String,
        val sections: List<String>,
        val untis: RecapFigures.Untis?,
        val pokyh: BackendClient.RecapPokyh?,
    ) {
        fun wants(section: String) = section in sections
    }

    /** The limit most schools set: three quarters of the lessons attended. */
    const val ABSENCE_LIMIT = 25.0

    /** The fewest things done in POKYH (to-dos, reminders, comments, ratings) for the page about them. */
    const val MADE_MIN = 5

    fun absenceTier(rate: Double, missedMinutes: Int): Tier = when {
        missedMinutes <= 0 -> Tier.Legend
        rate < 2 -> Tier.Great
        rate < 5 -> Tier.Good
        rate < 10 -> Tier.Ok
        rate < 15 -> Tier.Meh
        rate < ABSENCE_LIMIT -> Tier.Worried
        else -> Tier.Alarm
    }

    /** Tiers of an average on the 1–10 scale (6 is a pass). */
    private fun gradeTier(average: Double): String = italian(average).let {
        when {
            it >= 9 -> "legend"
            it >= 8 -> "great"
            it >= 7 -> "good"
            it >= 6 -> "ok"
            else -> "low"
        }
    }

    /** An average on the school's scale as one on the 1–10 scale the tiers are made for. */
    private fun italian(average: Double): Double {
        val scale = dev.plattnericus.pokyh.core.util.GradeScales.current
        return if (scale.kind == dev.plattnericus.pokyh.core.util.GradeScale.Kind.It10) average else scale.italianEquivalent(average)
    }

    private fun tierMood(t: Tier) = Mood.valueOf(t.name)
    private fun tierTheme(t: Tier) = when (t) {
        Tier.Legend -> Theme.Gold; Tier.Great -> Theme.Mint; Tier.Good -> Theme.Teal; Tier.Ok -> Theme.Sky
        Tier.Meh -> Theme.Dusk; Tier.Worried -> Theme.Ember; Tier.Alarm -> Theme.Alarm
    }

    /** JavaScript's Math.round: halves up. */
    fun round(x: Double): Int {
        if (x.isNaN()) return 0
        val r = floor(x + 0.5)
        return if (r >= Int.MAX_VALUE) Int.MAX_VALUE else if (r <= Int.MIN_VALUE) Int.MIN_VALUE else r.toInt()
    }

    private fun hours(minutes: Int) = round(minutes / 60.0)

    /** A sum that stops at the largest Int instead of wrapping round on figures no server should send. */
    private fun sum(vararg values: Int): Int = sum(values.toList())
    private fun sum(values: List<Int>): Int = values.fold(0L) { a, v -> a + v }.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()

    private fun maxIndex(values: List<Int>): Int = values.indices.fold(0) { best, i -> if (values[i] > values[best]) i else best }

    /** The rows' places, the same where the values are the same (1, 1, 3 …). */
    private fun ranks(rows: List<ListRow>): List<ListRow> =
        rows.mapIndexed { i, row -> row.copy(rank = rows.indexOfFirst { it.value == row.value }.let { if (it < 0) i else it } + 1) }

    /** The first ones, as many as share the first place (at most three), and their names together. */
    private fun leaders(rows: List<RecapFigures.Ranked>): Pair<List<RecapFigures.Ranked>, String> {
        val first = rows.filter { it.value == rows[0].value }.take(3)
        val names = if (first.size == 1) first[0].name else first.dropLast(1).joinToString(", ") { it.name } + " & " + first.last().name
        return first to names
    }

    /** The school days: hours in class, what was cancelled. */
    private fun schoolSlides(u: RecapFigures.Untis, withAbsences: Boolean, f: Fmt): List<Slide> {
        val s = u.school ?: return emptyList()
        if (s.lessons <= 0) return emptyList()
        val missed = if (withAbsences) u.absences?.missedMinutes ?: 0 else 0
        val attended = maxOf(0, sum(s.minutes, -missed))
        val hoursBody = Text("hoursBody", mapOf("days" to f.num(s.days.toDouble()), "lessons" to f.num(s.lessons.toDouble())))
        val body = mutableListOf(hoursBody)
        if (!u.complete) body.add(Text("partial", mapOf("n" to sum(u.weeksTotal, -u.weeksLoaded).toString())))
        val subs = when {
            s.substitutions == 1 -> listOf(Text("cancelledSubsOne"))
            s.substitutions > 1 -> listOf(Text("cancelledSubs", mapOf("n" to f.num(s.substitutions.toDouble()))))
            else -> emptyList()
        }
        return listOf(
            Slide(
                "hours", Theme.Ocean, Mood.Proud, Layout.Number, Place.Bottom,
                announce = Text("announceHours"),
                lead = Text("hoursLead"), value = Value.Count(hours(attended).toDouble()), unit = Text("hoursUnit"), sub = hoursBody, body = body,
                quip = Text("hoursQuip", mapOf("days" to f.num(attended / 60.0 / 24, 1))),
            ),
            Slide(
                "cancelled",
                if (s.cancelled == 0) Theme.Teal else Theme.Candy,
                if (s.cancelled == 0) Mood.Cool else if (s.cancelled >= 30) Mood.Party else Mood.Cheer,
                Layout.Number, Place.Bottom,
                announce = Text("announceCancelled"),
                lead = Text("cancelledLead"), value = Value.Count(s.cancelled.toDouble()),
                unit = Text(if (s.cancelled == 1) "cancelledUnitOne" else "cancelledUnit"),
                body = if (s.cancelled == 0) listOf(Text("cancelledNone")) + subs else subs,
                quip = Text(if (s.cancelled == 0) "cancelledQuipNone" else if (s.cancelled >= 30) "cancelledQuipMany" else "cancelledQuipSome"),
            ),
        )
    }

    /** A name as an answer. */
    private fun plain(text: String) = Text("plain", mapOf("text" to text))

    /** A text as JavaScript's JSON.stringify writes it, for the same order of answers as the web. */
    private fun json(s: String): String {
        val out = StringBuilder("\"")
        for (c in s) {
            when {
                c == '"' -> out.append("\\\"")
                c == '\\' -> out.append("\\\\")
                c == '\b' -> out.append("\\b")
                c == '\u000C' -> out.append("\\f")
                c == '\n' -> out.append("\\n")
                c == '\r' -> out.append("\\r")
                c == '\t' -> out.append("\\t")
                c.code < 0x20 -> out.append("\\u%04x".format(c.code))
                else -> out.append(c)
            }
        }
        return out.append('"').toString()
    }

    /**
     * Three answers in an order that does not give the right one away (the same each time for the
     * same names); the right one is the first given. The web's order exactly: the same hash over
     * the same JSON of each answer.
     */
    fun guessOf(question: String, names: List<String>): Guess {
        var h = 2166136261u
        for (name in names) {
            val text = "{\"key\":\"plain\",\"vars\":{\"text\":${json(name)}}}"
            // for…of goes by code points; charCodeAt(0) is the first UTF-16 unit of each.
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                h = (h xor text[i].code.toUInt()) * 16777619u
                i += Character.charCount(cp)
            }
        }
        val n = names.size
        val shift = (h % n.toUInt()).toInt()
        val order = (0 until n).map { (it + shift) % n }
        return Guess(Text(question), order.map { plain(names[it]) }, order.indexOf(0).coerceAtLeast(0))
    }

    /** How often a share comes round: 1 in every n lessons (at least 2), or null for most of them. */
    private fun every(part: Int, total: Int): Int? {
        val n = round(total.toDouble() / maxOf(1, part))
        return if (n >= 2) n else null
    }

    /**
     * The subjects: with three or more, the favourite guessed, then straight the top five (the
     * first on top); with fewer, the favourite large, with how often it came.
     */
    private fun subjectSlides(u: RecapFigures.Untis, f: Fmt): List<Slide> {
        val s = u.school ?: return emptyList()
        if (s.lessons <= 0) return emptyList()
        val top = s.subjects.firstOrNull() ?: return emptyList()
        val n = every(top.lessons, s.lessons)
        val h = f.num(hours(top.value).toDouble())
        // Subjects as often as each other share the first place: no guess, all of them named.
        val (first, names) = leaders(s.subjects)
        val tie = first.size > 1
        val list = s.subjects
        val clear = list.size >= 3 && list[1].value != top.value && list[2].value != list[1].value
        if (list.size >= 3) {
            return listOf(Slide(
                "subject", Theme.Sunset, Mood.Love, Layout.List, Place.Corner,
                announce = Text("announceSubject"),
                guess = if (clear) guessOf("guessSubject", list.take(3).map { it.name }) else null,
                lead = Text("subjectsLead", mapOf("n" to minOf(5, list.size).toString())),
                quip = Text("subjectsQuip"),
                list = ranks(list.map { ListRow(it.name, value = it.value.toDouble(), display = "${f.num(hours(it.value).toDouble())} h") }),
            ))
        }
        return listOf(Slide(
            "subject", Theme.Sunset, Mood.Love, Layout.Number, Place.Right,
            announce = Text("announceSubject"),
            value = Value.Words(names),
            unit = when {
                tie -> Text("subjectTie")
                n != null -> Text("subjectEvery", mapOf("n" to n.toString(), "subject" to top.name))
                else -> Text("subjectMost", mapOf("subject" to top.name))
            },
            sub = when {
                tie -> Text("subjectSubTie", mapOf("hours" to h))
                top.teacher != null -> Text("subjectSub", mapOf("hours" to h, "teacher" to top.teacher))
                else -> Text("subjectSubPlain", mapOf("hours" to h))
            },
            quip = Text("subjectQuip"),
        ))
    }

    /** The teachers, as the subjects: with three or more the one seen most guessed, then straight the top five; else that one large. */
    private fun teacherSlides(u: RecapFigures.Untis, f: Fmt): List<Slide> {
        val s = u.school ?: return emptyList()
        if (s.lessons <= 0) return emptyList()
        val teacher = s.teachers.firstOrNull() ?: return emptyList()
        val n = every(teacher.lessons, s.lessons)
        val lessons = f.num(teacher.lessons.toDouble())
        val (first, names) = leaders(s.teachers)
        val tie = first.size > 1
        val list = s.teachers
        val clear = list.size >= 3 && list[1].value != teacher.value && list[2].value != list[1].value
        if (list.size >= 3) {
            return listOf(Slide(
                "teacher", Theme.Forest, Mood.Wave, Layout.List, Place.Corner,
                announce = Text("announceTeachers"),
                guess = if (clear) guessOf("guessTeacher", list.take(3).map { it.name }) else null,
                lead = Text("teachersLead", mapOf("n" to minOf(5, list.size).toString())),
                quip = Text("teacherQuip"),
                list = ranks(list.map { ListRow(it.name, value = it.value.toDouble(), display = it.subject ?: f.num(it.lessons.toDouble())) }),
            ))
        }
        return listOf(Slide(
            "teacher", Theme.Forest, Mood.Wave, Layout.Number, Place.Right,
            announce = Text("announceTeachers"),
            value = Value.Words(names),
            unit = when {
                tie -> Text("teacherTie")
                n != null -> Text("teacherEvery", mapOf("n" to n.toString(), "name" to teacher.name))
                else -> Text("teacherMost", mapOf("name" to teacher.name))
            },
            sub = when {
                tie -> Text("teacherSubTie", mapOf("n" to lessons))
                teacher.subject != null -> Text("teacherSub", mapOf("n" to lessons, "subject" to teacher.subject))
                else -> Text("teacherSubPlain", mapOf("n" to lessons))
            },
            quip = Text("teacherQuip"),
        ))
    }

    /** The rate in three brackets: below 5 %, 5 to 15 %, above. */
    private fun rateGuess(rate: Double) = Guess(
        Text("guessRate"), listOf(Text("guessRateLow"), Text("guessRateMid"), Text("guessRateHigh")),
        if (rate < 5) 0 else if (rate < 15) 1 else 2,
    )

    private fun absenceSlides(u: RecapFigures.Untis, f: Fmt): List<Slide> {
        val a = u.absences ?: return emptyList()
        val out = ArrayList<Slide>()
        val missedHours = a.missedMinutes / 60.0
        val rate = a.rate
        val possible = a.possibleMinutes
        if (rate != null && possible != null && possible != 0) {
            val tier = absenceTier(rate, a.missedMinutes)
            val left = maxOf(0.0, possible * ABSENCE_LIMIT / 100 - a.missedMinutes) / 60
            out.add(Slide(
                "rate", tierTheme(tier), tierMood(tier), Layout.Number,
                if (tier == Tier.Alarm || tier == Tier.Worried) Place.Right else Place.Bottom,
                announce = Text("announceAbsences"),
                guess = rateGuess(rate),
                lead = Text("rateLead"),
                value = Value.Count(rate, decimals = if (rate == 0.0) 0 else 1, suffix = " %"),
                unit = Text("rateUnit"),
                body = listOf(Text("rateBody${tier.name}", mapOf("hours" to f.num(round(missedHours).toDouble()), "left" to f.num(floor(left))))),
                quip = Text("quip${tier.name}"),
                meter = Meter(rate, ABSENCE_LIMIT),
            ))
        } else {
            // Without every week, no rate: the hours alone.
            val tier = if (a.missedMinutes == 0) Tier.Legend else Tier.Ok
            out.add(Slide(
                "missed", tierTheme(tier), tierMood(tier), Layout.Number, Place.Bottom,
                announce = Text("announceAbsences"),
                lead = Text("missedLead"), value = Value.Count(round(missedHours).toDouble()), unit = Text("missedUnit"),
                body = if (a.missedMinutes == 0) listOf(Text("missedNone")) else emptyList(),
                quip = Text("quip${tier.name}"),
            ))
        }
        if (a.missedMinutes <= 0) return out
        a.bySubject.firstOrNull()?.let { subject ->
            val days = a.byWeekday.toList()
            val day = maxIndex(days)
            out.add(Slide(
                "pattern", Theme.Rose, Mood.Peek, Layout.Number, Place.Right,
                announce = Text("announcePattern"),
                lead = Text("patternLead"), value = Value.Words(subject.name),
                unit = Text("patternUnit", mapOf("hours" to f.num(maxOf(1, round(subject.value / 60.0)).toDouble()))),
                body = if ((days.getOrNull(day) ?: 0) > 0) listOf(Text("patternBody", mapOf("weekday" to f.weekday(day)))) else emptyList(),
                quip = Text(if (day == 0) "patternQuipMonday" else if (day == 4) "patternQuipFriday" else "patternQuip"),
            ))
        }
        return out
    }

    private fun gradeSlides(u: RecapFigures.Untis, f: Fmt): List<Slide> {
        val g = u.grades ?: return emptyList()
        if (g.count <= 0) return emptyList()
        val tier = gradeTier(g.average)
        val mood = when (tier) { "legend" -> Mood.Legend; "great" -> Mood.Great; "good" -> Mood.Good; "ok" -> Mood.Ok; else -> Mood.Worried }
        val out = arrayListOf(Slide(
            "grades", if (tier == "low") Theme.Ember else Theme.Grape, mood, Layout.Number, Place.Bottom,
            announce = Text("announceGrades"),
            lead = Text("gradesLead"), value = Value.Count(g.count.toDouble()),
            unit = Text(if (g.count == 1) "gradesUnitOne" else "gradesUnit"),
            body = listOf(
                Text("gradesBody", mapOf("avg" to f.num(g.average, 2))),
                if (g.negative > 0) Text("gradesMixed", mapOf("pos" to f.num(g.positive.toDouble()), "neg" to f.num(g.negative.toDouble()))) else Text("gradesAllPositive"),
            ),
            quip = Text("gradesQuip" + tier.replaceFirstChar { it.uppercase() }),
        ))
        g.best?.let { best ->
            val avg = f.num(best.average, 2)
            out.add(Slide(
                "best", Theme.Gold, if (gradeTier(best.average) == "legend") Mood.Party else Mood.Proud, Layout.List, Place.Corner,
                announce = Text("announceBest"),
                lead = Text("bestLead"), value = Value.Words(best.name),
                unit = if (best.count == 1) Text("bestUnitOne", mapOf("avg" to avg)) else Text("bestUnit", mapOf("avg" to avg, "n" to best.count.toString())),
                body = g.top?.let { (v, name, date) -> listOf(Text("bestTop", mapOf("value" to f.num(v, if (v % 1 != 0.0) 2 else 0), "subject" to name, "date" to f.date(date)))) } ?: emptyList(),
                quip = Text("bestQuip"),
                list = g.subjects.take(4).map { ListRow(it.name, value = it.average, display = f.num(it.average, 2)) },
            ))
        }
        return out
    }

    /** The homework done (the number of exams is not shown). */
    private fun homeworkSlides(u: RecapFigures.Untis): List<Slide> {
        val homework = u.homework ?: 0
        if (homework == 0) return emptyList()
        return listOf(Slide(
            "homework", Theme.Teal, Mood.Focused, Layout.Number, Place.Right,
            announce = Text("announceHomework"),
            value = Value.Count(homework.toDouble()), unit = Text("homeworkUnit"), quip = Text("examsQuip"),
        ))
    }

    /** The class register: a page only from two entries on (none or one says little). */
    private fun classregSlides(u: RecapFigures.Untis): List<Slide> {
        val n = u.classreg ?: return emptyList()
        if (n < 2) return emptyList()
        // Only what counts against the student sets the tone; notes and messages only inform.
        val serious = u.classregSerious ?: n
        val info = sum(n, -serious)
        val level = if (serious == 0) "info" else if (serious <= 3) "few" else "many"
        val body = mutableListOf(Text(when (level) { "info" -> "classregInfo"; "few" -> "classregFew"; else -> "classregMany" }))
        if (serious > 0 && info > 0) body.add(Text("classregSplit", mapOf("serious" to serious.toString(), "info" to info.toString())))
        return listOf(Slide(
            "classreg",
            when (level) { "info" -> Theme.Sky; "few" -> Theme.Dusk; else -> Theme.Ember },
            when (level) { "info" -> Mood.Angel; "few" -> Mood.Meh; else -> Mood.Angry },
            Layout.Number, Place.Bottom,
            announce = Text("announceClassreg"),
            lead = Text("classregLead"), value = Value.Count(n.toDouble()),
            body = body,
            quip = Text(when (level) { "info" -> "classregQuipNone"; "few" -> "classregQuipFew"; else -> "classregQuipMany" }),
        ))
    }

    private fun pokyhSlides(p: BackendClient.RecapPokyh, f: Fmt, schoolDays: Int): List<Slide> {
        val c = p.created
        val madeCount = if (c != null) sum(c.todosDone, c.reminders, c.comments, c.ratings) else 0
        val t = p.totals
        if (t == null || t.activeDays == 0) {
            // Nothing kept from the period (a year whose rows went at the rollover without an
            // archive): said so, instead of leaving it out.
            if (madeCount > 0 || p.favouriteDish != null || p.covered == null) return emptyList()
            return listOf(Slide(
                "pokyh-none", Theme.Night, Mood.Curious, Layout.Number, Place.Right,
                lead = Text("pokyhNoneLead"), unit = Text("pokyhNoneUnit"), body = listOf(Text("pokyhNoneBody")), quip = Text("pokyhNoneQuip"),
            ))
        }
        val out = ArrayList<Slide>()
        // Open on most school days: full of energy.
        val zap = schoolDays > 0 && t.activeDays >= schoolDays * 0.6
        out.add(Slide(
            "days", Theme.Brand, if (zap) Mood.Zap else Mood.Wave, Layout.Number, Place.Bottom,
            announce = Text("announceDays"),
            lead = Text("daysLead"), value = Value.Count(t.activeDays.toDouble()),
            unit = Text(if (t.activeDays == 1) "daysUnitOne" else "daysUnit"),
            body = listOf(if (t.longestStreak == 1) Text("daysBodyOne") else Text("daysBody", mapOf("n" to f.num(t.longestStreak.toDouble())))),
            quip = Text(if (zap) "daysQuipZap" else "daysQuip"),
        ))
        val day = maxIndex(p.weekdays)
        val hoursOfDay = p.hours
        if (p.usageConsent && t.activeSeconds >= 60 && hoursOfDay != null) {
            val hour = maxIndex(hoursOfDay)
            val night = hour >= 21 || hour < 5
            val early = hour in 5..7
            val asHours = t.activeSeconds >= 3600
            out.add(Slide(
                "time", if (night) Theme.Night else if (early) Theme.Sky else Theme.Sunset, if (night) Mood.Night else if (early) Mood.Early else Mood.Cool,
                Layout.Number, Place.Left,
                announce = Text("announceTime"),
                lead = Text("timeLead"),
                value = Value.Count(round(t.activeSeconds / if (asHours) 3600.0 else 60.0).toDouble()),
                unit = Text(if (asHours) "timeUnitHours" else "timeUnitMinutes"),
                body = listOf(Text("timeBody", mapOf("hour" to hour.toString(), "weekday" to f.weekday(day)))),
                quip = Text(if (night) "timeQuipNight" else if (early) "timeQuipEarly" else "timeQuipDay"),
            ))
        }
        val made = if (c != null) listOf("madeTodos" to c.todosDone, "madeReminders" to c.reminders, "madeComments" to c.comments, "madeRatings" to c.ratings) else emptyList()
        val rows = made.filter { it.second > 0 }.map { (key, n) -> ListRow("", labelKey = key, value = n.toDouble(), display = f.num(n.toDouble())) }
        // A page only when there is something to show: a handful at least.
        if (sum(made.map { it.second }) >= MADE_MIN) {
            out.add(Slide(
                "made", Theme.Mint, if (p.favouriteDish != null) Mood.Love else Mood.Cheer, Layout.List, Place.Corner,
                announce = Text("announceMade"),
                lead = Text("madeLead"),
                body = p.favouriteDish?.let { listOf(Text("madeDish", mapOf("dish" to f.dish(it.name)))) } ?: emptyList(),
                quip = Text("madeQuip"),
                list = rows,
            ))
        }
        // How one compares with the school: a line on the time in POKYH (or the days), not a page.
        val rank = p.rank
        if (rank != null && rank.topPercent <= 50) {
            val i = out.indexOfFirst { it.id == "time" }.let { if (it < 0) 0 else it }
            out[i] = out[i].copy(sub = Text("rankSub", mapOf("n" to f.num(rank.topPercent.toDouble()))))
        }
        return out
    }

    fun statusMood(id: StatusId): Mood = when (id) {
        StatusId.Legend -> Mood.Legend
        StatusId.Ace -> Mood.Great
        StatusId.Natural -> Mood.Cool
        StatusId.Unstoppable -> Mood.Zap
        StatusId.Rock -> Mood.Angel
        StatusId.Regular -> Mood.Cheer
        StatusId.Steady -> Mood.Good
        StatusId.Freespirit -> Mood.Cool
        StatusId.Monday -> Mood.Sleepy
        StatusId.Friday -> Mood.Party
        StatusId.Fighter -> Mood.Proud
        StatusId.Dreamer -> Mood.Curious
        StatusId.Comeback -> Mood.Focused
        StatusId.Explorer -> Mood.Curious
    }

    fun statusTheme(id: StatusId): Theme = when (id) {
        StatusId.Legend, StatusId.Ace -> Theme.Gold
        StatusId.Natural -> Theme.Candy
        StatusId.Unstoppable -> Theme.Ocean
        StatusId.Rock -> Theme.Sky
        StatusId.Regular -> Theme.Brand
        StatusId.Steady -> Theme.Forest
        StatusId.Freespirit -> Theme.Dusk
        StatusId.Monday -> Theme.Night
        StatusId.Friday -> Theme.Sunset
        StatusId.Fighter -> Theme.Ember
        StatusId.Dreamer -> Theme.Dusk
        StatusId.Comeback -> Theme.Teal
        StatusId.Explorer -> Theme.Brand
    }

    /** Each type's share among everyone counted, as a fraction, and how many that is ([of]). */
    data class Shares(val shares: Map<StatusId, Double>, val of: Int)

    /**
     * Each type's share among everyone a recap counted. The student is always among them: when
     * the totals do not hold them yet (not sent, or counted before as another type), they are
     * added here, so even the first to open sees their share.
     */
    fun typeShares(totals: BackendClient.RecapTypeTotals, own: StatusId): Shares {
        val counts = StatusId.entries.associateWith { maxOf(0, totals.types[it.id] ?: 0) }.toMutableMap()
        if (!totals.included || counts[own] == 0) counts[own] = sum(counts[own] ?: 0, 1)
        val of = sum(StatusId.entries.map { counts[it] ?: 0 })
        return Shares(StatusId.entries.associateWith { (counts[it] ?: 0).toDouble() / of }, of)
    }

    /** A share as people read it: whole percent, "<1" for a few, never 0 for someone who has it. */
    fun shareText(share: Double, num: (Double) -> String): String = when {
        share <= 0 -> "${num(0.0)} %"
        share < 0.01 -> "<${num(1.0)} %"
        else -> "${num(round(share * 100).toDouble())} %"
    }

    /** The figures every type card shows, in this order: always all three. */
    val TYPE_FIGURES = listOf("statAttendance", "statAverage", "statWeekday")

    /** The student's own figures, one for each of [TYPE_FIGURES] ("–" where there is none). */
    fun ownFigures(status: Status): List<StatusStat> =
        TYPE_FIGURES.map { label -> StatusStat(label, status.stats.firstOrNull { it.label == label }?.value ?: "–") }

    /**
     * What each type needs, one for each of [TYPE_FIGURES] ("–" where it does not matter):
     * attendance, average, the weekday most absences fall on.
     */
    fun typeNeeds(id: StatusId, f: Fmt): List<StatusStat> {
        fun n(v: Double) = f.num(v, if (v % 1 != 0.0) 1 else 0)
        fun at(v: String) = "$v %"
        val any = "–"
        val solid = "${n(6.5)}–${n(8.0)}"
        val need = when (id) {
            StatusId.Legend -> listOf(at(n(100.0)), "≥ ${n(9.0)}", any)
            StatusId.Ace -> listOf(at("≥ ${n(90.0)}"), "≥ ${n(8.0)}", any)
            StatusId.Natural -> listOf(at("${n(75.0)}–${n(90.0)}"), "≥ ${n(8.0)}", any)
            StatusId.Unstoppable -> listOf(at(n(100.0)), "< ${n(8.0)}", any)
            StatusId.Rock -> listOf(at("≥ ${n(97.0)}"), solid, any)
            StatusId.Regular -> listOf(at("${n(90.0)}–${n(97.0)}"), any, any)
            StatusId.Steady -> listOf(at("${n(90.0)}–${n(97.0)}"), solid, any)
            StatusId.Freespirit -> listOf(at("${n(75.0)}–${n(90.0)}"), solid, any)
            StatusId.Monday -> listOf(at("< ${n(97.0)}"), "< ${n(8.0)}", f.weekday(0))
            StatusId.Friday -> listOf(at("< ${n(97.0)}"), "< ${n(8.0)}", f.weekday(4))
            StatusId.Fighter -> listOf(at("≥ ${n(75.0)}"), "< ${n(6.5)}", any)
            StatusId.Dreamer -> listOf(at("${n(75.0)}–${n(90.0)}"), "< ${n(6.5)}", any)
            StatusId.Comeback -> listOf(at("< ${n(75.0)}"), any, any)
            StatusId.Explorer -> listOf(any, any, any)
        }
        return TYPE_FIGURES.zip(need).map { (label, value) -> StatusStat(label, value) }
    }

    /**
     * The school type, one of 14, from what the school year showed (never the subjects):
     *  - the grades: top from an average of 8 (a legend from 9), solid from 6.5, shaky below; at
     *    least three grades;
     *  - the attendance: always below 3 % absences (unstoppable at none at all), often below 10,
     *    sometimes below the 25 % limit, rarely above;
     *  - the absences' weekday: over 40 % of them on a Monday or a Friday.
     */
    fun schoolStatus(input: Input, f: Fmt): Status? {
        val u = input.untis
        val school = if (input.wants("school")) u?.school else null
        val a = if (input.wants("absences")) u?.absences else null
        val g = if (input.wants("grades")) u?.grades else null
        val lessons = (school?.lessons ?: 0) > 0
        val rate = a?.rate
        val presence = rate?.let { if (it < 3) "always" else if (it < 10) "often" else if (it < ABSENCE_LIMIT) "sometimes" else "rarely" }
        val grades = g?.let { if (it.count >= 3) (if (italian(it.average) >= 8) "top" else if (italian(it.average) >= 6.5) "solid" else "shaky") else null }
        // Without the school's figures there is nothing to say what kind of student one is.
        if (presence == null && grades == null && !lessons) return null

        // The weekday most of the absences fall on, if it is a clear one.
        val days = a?.byWeekday?.toList().orEmpty()
        val missed = sum(days)
        val peak = days.maxOrNull()?.let { days.indexOf(it) } ?: -1
        var pattern: StatusId? = null
        if (rate != null && rate >= 3 && missed > 0 && peak >= 0 && days[peak].toDouble() / missed > 0.4) {
            pattern = if (peak == 0) StatusId.Monday else if (peak == 4) StatusId.Friday else null
        }

        val id = when {
            grades == "top" && g != null && g.average >= 9 && rate == 0.0 -> StatusId.Legend
            presence == "rarely" -> StatusId.Comeback
            pattern != null && grades != "top" -> pattern
            grades == "top" -> if (presence == "sometimes") StatusId.Natural else StatusId.Ace
            grades == "solid" -> when {
                presence == "sometimes" -> StatusId.Freespirit
                rate == 0.0 -> StatusId.Unstoppable
                presence == "always" -> StatusId.Rock
                else -> StatusId.Steady
            }
            grades == "shaky" -> if (presence == "sometimes") StatusId.Dreamer else StatusId.Fighter
            rate == 0.0 -> StatusId.Unstoppable
            presence == "always" -> StatusId.Rock
            presence == "often" -> StatusId.Regular
            presence == "sometimes" -> StatusId.Freespirit
            else -> StatusId.Explorer
        }

        // Every figure the type was read from.
        val stats = ArrayList<StatusStat>()
        if (rate != null) stats.add(StatusStat("statAttendance", "${f.num(maxOf(0.0, 100 - rate), if (rate > 0 && rate < 1) 1 else 0)} %"))
        if (g != null && g.count > 0) stats.add(StatusStat("statAverage", f.num(g.average, 1)))
        if (missed > 0 && peak >= 0) {
            stats.add(StatusStat("statWeekday", "${f.weekday(peak)} · ${f.num(round(days[peak].toDouble() / missed * 100).toDouble())} %"))
        }
        return Status(id, Text(id.whyKey), stats)
    }

    /** The first page. It's there at once, before any figure has been loaded. */
    fun intro(title: String, firstName: String, periodFrom: String, periodTo: String, f: Fmt) = Slide(
        "intro", Theme.Night, Mood.Wave, Layout.Intro, Place.Bottom,
        lead = if (firstName.isNotEmpty()) Text("introHello", mapOf("name" to firstName)) else Text("introHelloAnon"),
        value = Value.Words(title),
        body = listOf(Text("introLead", mapOf("from" to f.day(periodFrom), "to" to f.day(periodTo)))),
        quip = Text("introQuip"),
    )

    /**
     * The story's pages, in order: hello; the school days, the absences, the grades, the homework,
     * the class register; the subjects and the teachers; POKYH; the school type as the peak; thank
     * you; the card to share.
     */
    fun build(input: Input, f: Fmt): List<Slide> {
        val slides = arrayListOf(intro(input.title, input.firstName, input.periodFrom, input.periodTo, f))
        val u = input.untis
        if (u != null) {
            if (input.wants("school")) slides += schoolSlides(u, input.wants("absences"), f)
            if (input.wants("absences")) slides += absenceSlides(u, f)
            if (input.wants("grades")) slides += gradeSlides(u, f)
            if (input.wants("exams")) slides += homeworkSlides(u)
            if (input.wants("classreg")) slides += classregSlides(u)
            if (input.wants("school")) slides += subjectSlides(u, f) + teacherSlides(u, f)
        }
        val p = input.pokyh
        if (p != null && input.wants("pokyh")) {
            val pokyh = pokyhSlides(p, f, u?.school?.days ?: 0).toMutableList()
            // After the school year, POKYH is announced as a turn of its own.
            if (pokyh.isNotEmpty() && slides.size > 1) pokyh[0] = pokyh[0].copy(announce = Text("announcePokyh"))
            slides += pokyh
        }
        // The type sums up a story with something in it.
        val figures = slides.count { (it.layout == Layout.Number || it.layout == Layout.List) && it.id != "pokyh-none" }
        val status = if (figures >= 2) schoolStatus(input, f) else null
        if (status != null) {
            slides += Slide(
                "status", statusTheme(status.id), statusMood(status.id), Layout.Status, Place.Right,
                announce = Text("announceStatus"), lead = Text("statusLead"), quip = Text("statusQuip"), status = status,
            )
        }
        slides += Slide("thanks", Theme.Brand, Mood.Love, Layout.Thanks, Place.Bottom)
        slides += Slide("summary", Theme.Night, Mood.Party, Layout.Summary, Place.Corner, value = Value.Words(input.title), quip = Text("summaryQuip"))
        return slides
    }

    /**
     * Every figure the card to share can show, the most telling first; the student picks which
     * (the first few are chosen at the start).
     */
    fun summaryItems(input: Input, f: Fmt): List<SummaryItem> {
        val out = ArrayList<SummaryItem>()
        fun add(id: String, label: String, value: String) = out.add(SummaryItem(id, label, value))
        val u = input.untis
        val p = input.pokyh
        val school = u?.school
        val wantsSchool = input.wants("school")
        val wantsAbsences = input.wants("absences")
        val wantsGrades = input.wants("grades")
        val wantsPokyh = input.wants("pokyh")
        if (school != null && wantsSchool && school.lessons > 0) {
            add("hours", "cardHours", f.num(hours(maxOf(0, sum(school.minutes, -(if (wantsAbsences) u.absences?.missedMinutes ?: 0 else 0)))).toDouble()))
        }
        u?.absences?.rate?.let { r -> if (wantsAbsences) add("rate", "cardRate", "${f.num(r, if (r == 0.0) 0 else 1)} %") }
        u?.grades?.let { g -> if (g.count > 0 && wantsGrades) add("average", "cardAverage", f.num(g.average, 2)) }
        // The days in POKYH among the first five (chosen at the start), the favourite subject just after.
        p?.totals?.let { t -> if (t.activeDays > 0 && wantsPokyh) add("days", "cardDays", f.num(t.activeDays.toDouble())) }
        p?.rank?.let { r -> if (r.topPercent <= 50 && wantsPokyh) add("rank", "cardRank", "Top ${r.topPercent} %") }
        school?.subjects?.takeIf { it.isNotEmpty() }?.let { if (wantsSchool) add("subject", "cardSubject", leaders(it).second) }
        u?.grades?.best?.let { if (wantsGrades) add("best", "cardBest", it.name) }
        u?.homework?.takeIf { it != 0 }?.let { if (input.wants("exams")) add("homework", "cardHomework", f.num(it.toDouble())) }
        u?.absences?.let { if (wantsAbsences) add("missed", "cardMissed", f.num(round(it.missedMinutes / 60.0).toDouble())) }
        if (school != null && wantsSchool && school.lessons > 0) add("cancelled", "cardCancelled", f.num(school.cancelled.toDouble()))
        school?.teachers?.firstOrNull()?.let { if (wantsSchool) add("teacher", "cardTeacher", it.name) }
        p?.totals?.let { t -> if (t.longestStreak > 1 && wantsPokyh) add("streak", "cardStreak", f.num(t.longestStreak.toDouble())) }
        p?.created?.let { c -> if (c.todosDone > 0 && wantsPokyh) add("todos", "cardTodos", f.num(c.todosDone.toDouble())) }
        u?.classreg?.let { if (input.wants("classreg")) add("classreg", "cardClassreg", f.num(it.toDouble())) }
        return out
    }

    /** A page of the story as it is shown: a slide's announcement (or its guess) is a page of its own before it. */
    data class Page(val id: String, val kind: Kind, val slide: Slide) {
        enum class Kind { Intro, Announce, Guess, Show, Summary }
    }

    fun pages(slides: List<Slide>): List<Page> {
        val out = ArrayList<Page>()
        for (slide in slides) {
            when (slide.layout) {
                Layout.Thanks -> out.add(Page(slide.id, Page.Kind.Show, slide))
                Layout.Intro -> out.add(Page(slide.id, Page.Kind.Intro, slide))
                Layout.Summary -> out.add(Page(slide.id, Page.Kind.Summary, slide))
                else -> {
                    if (slide.guess != null) out.add(Page("${slide.id}-ask", Page.Kind.Guess, slide))
                    else if (slide.announce != null) out.add(Page("${slide.id}-say", Page.Kind.Announce, slide))
                    out.add(Page(slide.id, Page.Kind.Show, slide))
                }
            }
        }
        return out
    }

    /**
     * WebUntis gives "Pfeifer Emanuel", surname first, so the word a part of the login name starts
     * with is the first name. The Digitales Register names the person "first names, surname", and
     * its user names are codes: there the first word is the first name. Guardians are greeted
     * without one.
     */
    fun firstName(personName: String?, username: String, isParent: Boolean, hasUntis: Boolean, isRegister: Boolean = false): String {
        if (isParent) return ""
        if (!hasUntis) return username
        val words = personName.orEmpty().trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (isRegister) return words.firstOrNull().orEmpty()
        val parts = username.lowercase().split(Regex("[-._\\s]+")).filter { it.length >= 2 }
        for (part in parts.reversed()) {
            words.firstOrNull { it.lowercase().startsWith(part) }?.let { return it }
        }
        return ""
    }
}
