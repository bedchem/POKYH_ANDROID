package dev.plattnericus.pokyh.data.model

import kotlinx.serialization.Serializable

/**
 * Domain models mirroring `Models.swift`. These are built manually from [dev.plattnericus.
 * pokyh.data.json.JsonDyn] by the WebUntis client (matching the messy real-world WebUntis
 * JSON) — so none of them is decoded *from the wire* by kotlinx-serialization. Backend DTOs
 * (safe to decode directly) live in `BackendDtos.kt`.
 *
 * Some are `@Serializable` anyway, and the distinction matters: that annotation is here only so
 * the model can round-trip through the app's **own** [dev.plattnericus.pokyh.data.storage.
 * DiskCache] — a file this app wrote, in this app's sandbox. It is never used to parse a server
 * response. Keeping that line means a change to WebUntis's JSON can never quietly become a
 * deserialization contract.
 */

// ── Session ──────────────────────────────────────────────────────────────

// UserSession is our own clean, already-normalized domain object (not decoded directly from
// WebUntis's wire JSON — UntisClient builds it manually field-by-field), so it's safe to make
// @Serializable purely for AppState's own offline DiskCache round-trip.
/**
 * A school, as the school search names it: the login name, the server it is on and its name.
 * [Default] is the one the app was made for (LBS Brixen); a session or a saved account without a
 * school belongs to it. [provider]: WebUntis, or the Digitales Register many schools in South
 * Tyrol use (login name = its address label, server = `<label>.digitalesregister.it`).
 */
@Serializable
data class School(
    val loginName: String,
    val server: String,
    val name: String = "",
    val address: String = "",
    val provider: String = WEBUNTIS,
) {
    /** A school of the Digitales Register: signed in and read through pokyh-backend (data/register). */
    val isRegister: Boolean get() = provider == REGISTER

    companion object {
        const val WEBUNTIS = "webuntis"
        const val REGISTER = "digitalesregister"

        val Default: School by lazy {
            School(
                loginName = dev.plattnericus.pokyh.data.network.Config.school,
                server = java.net.URI(dev.plattnericus.pokyh.data.network.Config.untisBase).host,
                name = "LBS Brixen",
            )
        }
    }

    /** WebUntis' address for this school ("https://<server>/WebUntis"). */
    val base: String
        get() = if (this == Default || (loginName == Default.loginName && server == Default.server)) {
            dev.plattnericus.pokyh.data.network.Config.untisBase
        } else {
            "https://$server/WebUntis"
        }

    /** The login name for a `?school=` query: school names may hold spaces, `&`, `+` or brackets. */
    val query: String
        get() = java.net.URLEncoder.encode(loginName, "UTF-8").replace("+", "%20")

    /** The schoolname cookie: "_" + base64(loginName). */
    val cookie: String
        get() = "_" + android.util.Base64.encodeToString(loginName.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
}

@Serializable
data class UserSession(
    var sessionId: String,
    var bearerToken: String,
    var studentId: Int,
    var klasseId: Int,
    var klasseName: String,
    var username: String,
    var personName: String? = null,
    var personType: Int? = null,
    var isParent: Boolean,
    /** POKYH backend tokens (for todos / reminders / class). */
    var apiToken: String? = null,
    var apiRefresh: String? = null,
    var stableUid: String? = null,
    var classId: String? = null,
    /** Profile image URL from the WebUntis app data (`user.person.imageUrl`). */
    var imageUrl: String? = null,
    /** The WebUntis school of the account; null: the default one ([School.Default]). */
    var school: School? = null,
) {
    /** The account's school, the default one when none was chosen. */
    val schoolRef: School get() = school ?: School.Default

    /** An account of the Digitales Register: [sessionId] holds the backend's sealed register session. */
    val isRegister: Boolean get() = school?.isRegister == true

    /** Does this session have a linked WebUntis account (timetable/grades)?
     * Pure POKYH backend accounts (login fallback) have `studentId == 0`. Also applies
     * to the token-less offline session (timetable then comes from cache). */
    val hasUntis: Boolean get() = studentId > 0

    /** The copy kept on the phone, without a session of its own: the sign-in is still on its way, or there is no connection. */
    val isStored: Boolean get() = hasUntis && sessionId.isEmpty()

    /** WebUntis `personType` 5 = student. Parents are excluded. If `personType` is absent,
     * an own class context (klasseId > 0, not a parent) counts as a student indicator. */
    val isStudent: Boolean
        get() {
            if (isParent) return false
            personType?.let { return it == 5 }
            return klasseId > 0
        }
}

// ── Saved accounts (multi-user + Face ID) ───────────────────────────────

@Serializable
data class SavedAccount(
    var username: String, // serves as ID & keystore key
    var displayName: String, // class name or username
    var nickname: String? = null, // optional, locally assigned nickname
    var imageUrl: String? = null, // profile image URL (WebUntis) for the account list
    /** The WebUntis school it signs in at; null: the default one. */
    var school: School? = null,
    /** A guardian's account; null for one saved before this was kept, until its stored copy says so. */
    val isParent: Boolean? = null,
) {
    val id: String get() = username

    /** The line under the account in the lists: the class for a pupil, the role for a guardian. */
    fun subtitle(parent: String): String = if (isParent == true) parent else displayName

    /** Primary display name: nickname if present, otherwise username. */
    val title: String
        get() {
            val n = nickname?.trim()
            if (!n.isNullOrEmpty()) return n
            return username
        }
}

/** How many accounts a list shows before "Alle … Konten". */
const val ACCOUNTS_SHOWN = 3

/** [first] first, then the others as they were open last ([recent]), then those never open here. */
fun List<SavedAccount>.byUse(first: String?, recent: List<String>): List<SavedAccount> {
    val order = listOfNotNull(first) + recent
    return sortedBy { a -> order.indexOfFirst { it.equals(a.username, ignoreCase = true) }.let { if (it < 0) order.size else it } }
}

// ── Timetable ────────────────────────────────────────────────────────────

// @Serializable for the offline timetable cache (see the file header — our own file, not
// WebUntis's JSON). Every field is a primitive, so the round-trip is lossless.
@Serializable
data class TimetableEntry(
    var id: Int,
    var lessonId: Int,
    var date: Int, // YYYYMMDD
    var startTime: Int, // HHMM
    var endTime: Int, // HHMM
    var subjectName: String,
    var subjectLong: String,
    var teacherName: String,
    var teacherLongName: String? = null,
    var roomName: String,
    var isExam: Boolean,
    var isCancelled: Boolean,
    var isSubstitution: Boolean,
    var isAdditional: Boolean,
    var originalSubject: String? = null,
    var originalSubjectLong: String? = null,
    var originalTeacher: String? = null,
    var originalTeacherLong: String? = null,
    var originalRoom: String? = null,
    var note: String? = null,
    var examDescription: String? = null,
    /**
     * The teachers/subjects/rooms WebUntis marks as *not regular* for this occurrence — the
     * stand-in teacher, the swapped subject, the room that was added.
     *
     * These come from `position*[].current.status` and are the only signal WebUntis gives for
     * most changes: it leaves `removed` null and simply flags the new value as `ADDED` (or
     * `SUBSTITUTED`) next to the ones that stayed `REGULAR`. Reading only `original*` therefore
     * missed every room change in practice — see `parseTimetable`.
     *
     * They are subsets of [teacherName]/[subjectName]/[roomName], which stay the full list, so a
     * cell can draw all its rooms and highlight only the one that is new.
     */
    var addedTeachers: List<String> = emptyList(),
    var addedSubjects: List<String> = emptyList(),
    var addedRooms: List<String> = emptyList(),
    /**
     * WebUntis's own `icons` array for this period, verbatim — `"HOMEWORK"`, `"NOTES"`,
     * `"EXAM"`, `"ATTACHMENT"`, and whatever else a given server sends.
     *
     * Kept as the raw strings rather than mapped to an enum at the edge, so a name this app has
     * never seen still arrives intact and can be shown as a generic marker instead of being
     * silently dropped. [dev.plattnericus.pokyh.ui.theme.lessonMarkIcon] does the mapping.
     */
    var icons: List<String> = emptyList(),
    /** The stand-in note WebUntis attaches to a substitution, separate from [note]. */
    var substitutionText: String? = null,
    /** `lessonText` — the teacher's free text for the period, separate from `lessonInfo`. */
    var lessonText: String? = null,
    /** Every text WebUntis attaches to the period (`texts`), each with its type — kinds the
     * fields above don't cover show under "Info" (web lib/timetable-logic.ts). */
    var texts: List<PeriodText> = emptyList(),
)

@Serializable
data class PeriodText(val type: String, val text: String)

/** Another timetable shown instead of the own one ("Weitere Stundenpläne"): CLASS, TEACHER or ROOM. */
@Serializable
data class TimetableSource(val type: String, val id: Int, val name: String)

/** A class (teacher, room) whose timetable the school shows this account. */
data class TimetableResource(val id: Int, val name: String, val longName: String)

// ── Grades ───────────────────────────────────────────────────────────────

// @Serializable for the offline grades cache — see [TimetableEntry].
@Serializable
data class GradeEntry(
    var id: Long,
    var text: String,
    var date: Int,
    var markName: String,
    var markValue: Double,
    var markDisplayValue: Double,
    var examType: String,
    /** When WebUntis says the grade was entered (epoch ms), when its answer carries it. */
    var enteredAt: Long? = null,
    /** How much it counts in an average: 1 in full, 0.5 half. Only the Digitales Register weighs its grades. */
    var weight: Double = 1.0,
)

@Serializable
data class SubjectGrades(
    var lessonId: Int,
    var subjectName: String,
    var teacherName: String,
    var grades: List<GradeEntry>,
    var average: Double,
    var positiveCount: Int,
    var negativeCount: Int,
) {
    val id: Int get() = lessonId
}

// ── Absences ─────────────────────────────────────────────────────────────

@Serializable
data class AbsenceEntry(
    var id: Int,
    var startDate: Int,
    var endDate: Int,
    var startTime: Int,
    var endTime: Int,
    var isExcused: Boolean,
    var reasonName: String? = null,
    var absenceType: String? = null,
    var hours: Int,
    var note: String? = null,
    var excuseNote: String? = null,
    var teacherName: String? = null,
    var subjectName: String? = null,
    /** The register: announced ahead ("vorgemerkt"), its reason given already; taken back, never justified. */
    var isAnnounced: Boolean = false,
)

// ── Messages ─────────────────────────────────────────────────────────────

@Serializable
data class MessagePreview(
    var id: Int,
    var subject: String,
    var contentPreview: String,
    var senderName: String,
    var senderId: Int,
    var sentDate: String,
    var isRead: Boolean,
    var hasAttachments: Boolean,
    /** The sender asked this reader to confirm reading (inbox). */
    var needsConfirmation: Boolean = false,
    /** How many recipients confirmed reading, of how many asked (sent). */
    var readConfirmed: Int? = null,
    var readTotal: Int? = null,
)

data class MessageDetail(
    var id: Int,
    var subject: String,
    var senderName: String,
    var sentDate: String,
    var body: String,
    var attachments: List<MessageAttachment>,
    /** The message says it has files, even when the list came back empty. */
    var hasAttachments: Boolean = false,
    /** A read confirmation asked of this reader (inbox). */
    var confirmation: ReadConfirmation? = null,
    /** How many recipients confirmed reading (sent). */
    var readConfirmed: Int? = null,
    var readTotal: Int? = null,
    /** A sent message WebUntis lets the sender take back. */
    var canRevoke: Boolean = false,
    var isRevoked: Boolean = false,
    var outgoing: Boolean = false,
    /** The Digitales Register: what the message asks of its reader. */
    var registerAsk: RegisterAsk? = null,
    /** The school system takes no answer to this message. */
    var replyRefused: Boolean = false,
)

data class ReadConfirmation(val canConfirm: Boolean, val confirmedAt: String?, val confirmedBy: String?)

/**
 * What a Digitales Register message asks of its reader: a confirmation signed with one's name
 * ("read"), or agree / not agree ("agree"). [byParent]: only a parent may give it.
 */
data class RegisterAsk(val kind: String, val done: Boolean, val answer: String?, val byParent: Boolean, val signer: String?) {
    val isAgree: Boolean get() = kind == "agree"
    /** Still to be given by this account. */
    val pending: Boolean get() = !done && !byParent
}

/** Who of a sent message's recipients confirmed reading; a class lists its people. */
data class ReadStatusRecipient(val name: String, val className: String, val confirmedAt: String?, val people: List<Pair<String, String?>>)

data class MessageAttachment(
    /** WebUntis numeric attachment id. 0 when the message only carries storage attachments. */
    var id: Int,
    /** UUID the MessageCenter storage is keyed on — the only id the S3 download flow accepts. */
    var storageId: String,
    var name: String,
    var size: Int,
)

/** A person the account may write to (WebUntis "Mitteilung an Lehrkraft" picker). */
data class MessageRecipient(
    val id: Int,
    /** Group type: CLASS_TEACHERS | TEACHERS | OTHERS. */
    val type: String,
    val name: String,
    /** Sub-label from the person tags, e.g. "Administrator*in". */
    val role: String? = null,
    val isClassTeacher: Boolean = false,
    /** The register: a group (all teachers of a class, the class council) its message goes to everyone of. */
    val isGroup: Boolean = false,
)

/** A file picked on the device, ready to be uploaded with a message. */
data class OutgoingAttachment(
    val name: String,
    val mimeType: String,
    val bytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean = this === other
    override fun hashCode(): Int = System.identityHashCode(this)
}

enum class MessageFolder(val rawValue: String) {
    Inbox("inbox"), Sent("sent"), Drafts("drafts");

    val id: String get() = rawValue
}

// ── Cafeteria ────────────────────────────────────────────────────────────

data class Dish(
    var id: String,
    var name: String,
    var extras: List<String> = emptyList(),
    /** How many comments it has; null when unknown. */
    var commentCount: Int? = null,
    /** The own school has no lessons on the day of the dish. */
    var noSchool: Boolean = false,
    var date: String,
    var imageUrl: String? = null,
    var price: Double? = null,
    var allergens: List<String>,
    var tags: List<String>,
    var calories: Double? = null,
    var protein: Double? = null,
    var carbs: Double? = null,
    var fat: Double? = null,
)

@Serializable
data class DishRatingsData(
    var ratings: Map<String, Double>, // votes per entry
    var myRating: Int? = null,
) {
    val average: Double
        get() {
            val vals = ratings.values
            return if (vals.isEmpty()) 0.0 else vals.sum() / vals.size
        }

    val count: Int get() = ratings.size
}

// ── Classregister ────────────────────────────────────────────────────────

@Serializable
data class ClassregEvent(
    var id: Int,
    var subjectName: String,
    var creatorName: String,
    var createDate: Int, // YYYYMMDD
    var eventReasonName: String,
    var categoryName: String,
    var text: String,
    /** When it was noted: HHMM (sometimes minutes since midnight, see the web's entryTime). */
    var createTime: Int = 0,
    /** What it is about when there is no subject (a class, a person). */
    var elementName: String = "",
)

// ── Abwesenheit melden / entschuldigen ───────────────────────────────────

data class AbsenceReason(
    val id: Int,
    val name: String,
    /** The register's self-declarations: their wording, and whether they need a detail. */
    val text: String? = null,
    val inputRequired: Boolean = false,
)

/**
 * What WebUntis' own report dialog loads first (`/api/classreg/absences/meta`): the reasons, the
 * preset reason and the preset range. Times are HHMM; WebUntis sometimes sends minutes since
 * midnight instead, which the client already converted.
 */
data class AbsenceMeta(
    val reasons: List<AbsenceReason>,
    val defaultReasonId: Int? = null,
    val defaultDate: Int? = null, // YYYYMMDD
    val defaultStartTime: Int? = null, // HHMM
    val defaultEndTime: Int? = null, // HHMM
    /** The register: one of the self-declarations must be picked. */
    val reasonRequired: Boolean = false,
)

// ── Klasse: Klassendienste und Hausaufgaben ──────────────────────────────

/** A class duty and who holds it ("Klassensprecher: Anna Mair"). */
@Serializable
data class ClassService(
    val id: Int,
    val personName: String,
    val duty: String,
)

@Serializable
data class HomeworkItem(
    val id: Int,
    val subject: String,
    val dueDate: Int, // YYYYMMDD
    val text: String,
    val completed: Boolean,
)

// ── Stundenplan: Details einer Stunde ────────────────────────────────────

/**
 * What a lesson's detail (WebUntis `calendar-entry/detail`) adds to the timetable's own fields:
 * the lesson texts, classes, group, exam and the homework due. Every field is optional.
 */
data class LessonDetail(
    val texts: List<Pair<String, String>> = emptyList(), // label to text
    val classes: List<String> = emptyList(),
    val group: String = "",
    val examName: String = "",
    val examDescription: String = "",
    val homeworks: List<String> = emptyList(),
)

// ── Nachrichten: Antworten ───────────────────────────────────────────────

/** WebUntis' reply form: the prefilled subject and who the answer goes to. */
data class ReplyForm(val subject: String, val recipientName: String)

// ── Digitales Register: its own places (backend docs/digitalesregister.md) ─────

/** One entry of the register's notebook ("Merkheft"). */
data class NotebookItem(
    val id: Int,
    val type: String,
    val title: String,
    val subtitle: String,
    val label: String,
    val checkable: Boolean,
    val checked: Boolean,
    val deleteable: Boolean,
    val homework: Int?,
    val grade: Double?,
    val warning: Boolean,
    /** Files a teacher put on the test or homework (gradeGroupId, id, name). */
    val files: List<NotebookFile>,
) {
    /** The register's own app: homework > 0 is homework, 0 a test; its own reminders are "homework" one can delete. */
    val kind: String get() = when {
        type == "grade" -> "grade"
        type == "observation" -> "observation"
        type == "homework" && deleteable -> "reminder"
        type == "gradeGroup" && (homework ?: 0) <= 0 -> "test"
        else -> "homework"
    }
}

data class NotebookFile(val id: Int, val parentId: Int, val name: String)

data class NotebookDay(val date: String, val items: List<NotebookItem>)

data class RegisterDocumentEntry(val id: Int, val type: String, val title: String, val typeName: String, val changed: String, val text: String?)

data class RegisterDocumentTopic(val id: Int, val title: String, val entries: List<RegisterDocumentEntry>)

data class RegisterDocuments(val course: Int, val topics: List<RegisterDocumentTopic>)

/** What a teacher noted about the pupil in a subject (the register's "Beobachtungen"). */
data class RegisterObservation(val id: Int, val note: String, val date: String, val kind: String)
