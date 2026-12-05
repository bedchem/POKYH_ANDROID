package dev.plattnericus.pokyh.ui.theme

import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Every icon in the app, in one place, drawn from one family — Phosphor (see [Ph]).
 *
 * The rule, and the whole reason this file exists: **[Ph] regular for everything**. The [PhFill]
 * weight appears in exactly three situations, each of which is a state and not a style choice:
 *
 *  - the selected bottom-nav tab ([navSelected])
 *  - a status badge whose colored disc *is* the signal (ok / error / warning / verified)
 *  - a filled rating star
 *
 * That replaces the previous arrangement, where screens imported `Icons.Filled.*`,
 * `Icons.Outlined.*` and `Icons.AutoMirrored.Filled.*` ad hoc, so a filled 24dp Material glyph
 * could sit next to an outlined one in the same row.
 *
 * Names are grouped by what the icon is *for*, not by what it looks like, so picking one is a
 * question about the UI rather than about the icon set. Never import [Ph]/[PhFill] from a
 * screen — add a semantic name here instead, and the substitution stays in one file.
 */
object PokyhIcons {

    // ── Navigation: tabs ─────────────────────────────────────────────────────

    val tabHome = Ph.House
    val tabTimetable = Ph.CalendarBlank
    // The web's tabs (components/app/nav.ts): SquaresFour for "Schule", ChartLineUp for "Noten".
    val tabSchool = Ph.SquaresFour
    val tabGrades = Ph.ChartLineUp
    val tabMensa = Ph.ForkKnife

    /** The [PhFill] twin of a tab icon, for the selected tab only. */
    fun navSelected(icon: ImageVector): ImageVector = when (icon) {
        Ph.House -> PhFill.House
        Ph.CalendarBlank -> PhFill.CalendarBlank
        Ph.SquaresFour -> PhFill.SquaresFour
        Ph.ChartLineUp -> PhFill.ChartLineUp
        Ph.ForkKnife -> PhFill.ForkKnife
        else -> icon
    }

    // ── Navigation: chrome ───────────────────────────────────────────────────

    val back = Ph.ArrowLeft
    val forward = Ph.ArrowRight
    val chevronRight = Ph.CaretRight
    val chevronLeft = Ph.CaretLeft

    /** The caret on a menu trigger — rotates 180° when the menu is open. */
    val expandMenu = Ph.CaretDown
    val collapseMenu = Ph.CaretUp
    val close = Ph.X
    val add = Ph.Plus
    val more = Ph.DotsThreeVertical
    val search = Ph.MagnifyingGlass
    val share = Ph.Export
    val send = Ph.ArrowCircleUp

    // The web’s glyphs at the web’s weights: the top bar, the dish page and the comments.
    val topSearch = PhBold.MagnifyingGlass
    val topMessages = PhBold.EnvelopeSimple
    val topBell = PhBold.Bell
    val topBellOpen = PhFill.Bell
    val backBold = PhBold.ArrowLeft
    val commentCount = PhBold.ChatCircle
    val commentHeart = PhBold.Heart
    val commentBroken = PhBold.HeartBreak
    val commentBrokenFilled = PhFill.HeartBreak
    val commentReact = PhBold.Smiley
    val commentMoreEmojis = PhBold.Plus
    val commentSort = PhBold.SortDescending
    val commentMore = PhBold.DotsThree
    val commentAnswers = PhBold.CaretDown
    val commentStarEmpty = PhBold.Star
    val commentReply = PhBold.ArrowBendUpLeft
    val commentShare = PhBold.ShareNetwork
    val commentEdit = PhBold.PencilSimple
    val commentReport = PhBold.Flag
    val commentDelete = PhBold.Trash
    val commentSave = PhBold.Check
    val commentCancel = PhBold.X
    val commentSend = PhFill.PaperPlaneRight

    /** The diagonal "open this" arrow in the corner of a feature tile. */
    val openTile = Ph.ArrowUpRight

    // ── Status ───────────────────────────────────────────────────────────────

    val ok = PhFill.CheckCircle
    val verified = PhFill.SealCheck
    val failed = PhFill.XCircle
    val warningBadge = PhFill.WarningCircle
    val warningSign = Ph.Warning

    // ── Moderation (a moderator's warning, mute or ban) ──────────────────────
    val moderationWarn = PhFill.Warning
    val moderationMute = PhFill.SpeakerSlash
    val moderationBan = PhFill.Prohibit
    val moderationQuote = PhFill.Quotes
    val info = Ph.Info
    val unknown = Ph.Question
    val check = Ph.Check
    val refresh = Ph.ArrowClockwise
    val offline = Ph.WifiSlash
    val serverUnreachable = Ph.CloudSlash
    val notAStudent = Ph.UserMinus
    val noClass = Ph.UsersThree
    val locked = Ph.LockSimple

    // ── School domain ────────────────────────────────────────────────────────

    val timetable = Ph.CalendarBlank
    val calendarDay = Ph.CalendarDots
    val exam = Ph.ClipboardText
    /** The web's class page glyphs (Phosphor bold): exams, homework, an open absence. */
    val classExams = PhBold.Exam
    val classHomework = PhBold.NotePencil
    val absenceOpen = PhBold.XCircle
    val noExam = PhFill.SealCheck
    val grades = Ph.ChartBar
    val gradeTrend = Ph.ChartLineUp
    val todos = Ph.ListChecks
    val reminders = Ph.Bell
    val classRegister = Ph.BookBookmark
    val classMembers = Ph.UsersThree
    val absences = Ph.CalendarX
    val subjects = Ph.Books
    val school = Ph.GraduationCap
    val mensa = Ph.ForkKnife
    val dish = Ph.Pizza
    val holiday = Ph.Umbrella
    val weekend = Ph.Sun
    val room = Ph.MapPin
    // The lesson popup, as the website's.
    val lessonTeacher = Ph.ChalkboardTeacher
    val lessonContent = Ph.BookOpenText
    val lessonExam = Ph.ExamRegular
    val lessonAbsent = Ph.UserMinus
    /** The website's sheet close button (bold). */
    val sheetClose = PhBold.X
    /** The recap story's buttons (bold, as the website's). */
    val recapDown = PhBold.CaretDown
    val recapUp = PhBold.CaretUp
    val recapClose = PhBold.X
    val recapBack = PhBold.ArrowLeft
    val recapCheck = PhBold.Check
    /** The last page: the whole story again (a rewind sign), one change back, the poster as it started, save, share. */
    val recapReplay = PhFill.Rewind
    val recapUndo = PhBold.ArrowUUpLeft
    val recapReset = PhBold.ArrowCounterClockwise
    val recapSave = PhBold.DownloadSimple
    val recapShare = PhBold.ShareNetwork
    val print = Ph.Printer
    val openOut = Ph.ArrowSquareOut
    val replacement = Ph.ArrowsLeftRight
    val recent = Ph.ClockCounterClockwise
    val calculator = Ph.Function
    val target = Ph.Target
    val document = Ph.FileText
    val live = PhFill.Lightning

    // ── People / auth ────────────────────────────────────────────────────────

    val person = Ph.User
    val profile = Ph.UserCircle
    val addAccount = Ph.UserPlus
    val biometrics = Ph.Fingerprint
    val password = Ph.Key
    val signOut = Ph.SignOut
    val delete = Ph.Trash
    val clearCache = Ph.ArrowsCounterClockwise
    val pendingSync = Ph.ClockCounterClockwise
    val edit = Ph.PencilSimple
    /** Reporting someone else's comment. */
    val report = Ph.Flag
    val reply = Ph.ArrowBendUpLeft
    val heart = Ph.Heart
    val heartFilled = Ph.HeartFill
    val comment = Ph.ChatCircle
    val privacy = Ph.HandPalm
    val security = Ph.ShieldCheck
    val shield = Ph.Shield
    /** "Am Computer anmelden": the website's QR code. */
    val webSignIn = Ph.QrCode

    // ── Messages ─────────────────────────────────────────────────────────────

    val messages = Ph.Envelope
    val attachment = Ph.Paperclip
    val file = Ph.File
    val emptyFolder = Ph.Tray
    val compose = Ph.PencilSimple
    val sendMessage = Ph.PaperPlaneTilt
    val markAllRead = Ph.Checks
    val download = Ph.DownloadSimple
    val filePdf = Ph.FilePdf
    val fileImage = Ph.FileImage

    // ── Time ─────────────────────────────────────────────────────────────────

    val clock = Ph.Clock
    val clockExact = Ph.Alarm

    // ── Ratings ──────────────────────────────────────────────────────────────

    val starFilled = PhFill.Star
    val starEmpty = Ph.Star

    // ── Settings ─────────────────────────────────────────────────────────────

    val appearance = Ph.PaintBrush
    val themeSystem = Ph.CircleHalf
    val themeLight = Ph.Sun
    val themeDark = Ph.Moon

    // ── Controls ─────────────────────────────────────────────────────────────

    val sort = Ph.ArrowsDownUp

    // ── Editing a list (Home-Anpassung) ──────────────────────────────────────

    /**
     * The grab handle on a row that can be dragged into a different position.
     *
     * Up/down arrows rather than the usual six-dot grip: the app's icon family has no grip
     * glyph, and a pair of arrows says "this moves, vertically" without one. Same vector as
     * [sort], which is the correct coincidence — both are about the order of a list.
     */
    val dragHandle = Ph.ArrowsDownUp

    /**
     * Whether a section is switched on. A filled check and an empty ring, not an eye: the
     * control is a choice about what the list contains, and a check reads as a choice where an
     * eye reads as a preview. [PhFill] is allowed here for the same reason it is allowed on a
     * status badge — the fill *is* the state.
     */
    val sectionShown = PhFill.CheckCircle
    val sectionHidden = Ph.Circle
    val reset = Ph.ArrowsCounterClockwise
    val undo = Ph.ArrowUUpLeft
    val radioOn = PhFill.CheckCircle
    val radioOff = Ph.Circle
    val dot = PhFill.Circle

    // ── Decorative ───────────────────────────────────────────────────────────
    // Large, low-opacity glyphs used as the illustration on a color-blocked category tile.
    // Same family as every functional icon, so a tile reads as part of the app rather than as
    // pasted-in artwork — which is what the PNG doodles they replaced looked like.

    val decorSubjects = Ph.Books
    val decorMessages = Ph.Envelope
    /** A subject's trend: up (and turned down for falling), level. */
    val trendUp = Ph.ArrowUpRight
    val trendFlat = Ph.ArrowRight
    val decorAbsences = Ph.CalendarX
    val decorTodos = Ph.PencilRuler
    val decorReminders = Ph.Bell
    val decorClassRegister = Ph.BookBookmark
    val decorClassMembers = Ph.UsersThree
    val decorDish = Ph.Pizza
    val decorCelebrate = Ph.Confetti
    val decorMood = Ph.Smiley
    val decorBackpack = Ph.Backpack

    // ── Lesson marks ─────────────────────────────────────────────────────────
    // What WebUntis's per-period `icons` array can say. See [lessonMarkIcon].

    val markHomework = Ph.Backpack
    val markNote = Ph.FileText
    val markExam = Ph.ClipboardText
    val markAttachment = Ph.Paperclip
    val markSubstitution = Ph.ArrowsLeftRight
    val markOnline = Ph.Lightning
    val markClassRegister = Ph.BookBookmark
    val markUnknown = Ph.Info

    // ── Added with the web features (bell, settings, language, password, support) ──

    val showPassword = Ph.Eye
    val hidePassword = Ph.EyeSlash
    val notifications = Ph.Bell
    /** The streak is lit: one of the filled states (a status, like a badge). */
    val streak = PhFill.Fire
    val streakOut = Ph.Fire
    val reminderSoon = PhFill.BellRinging
    val reminderNew = Ph.BellRinging
    val settings = Ph.GearSix
    val language = Ph.Globe
    val support = Ph.Coffee
    val copy = Ph.Copy
    val absenceCalculator = Ph.Calculator
    val switchCanteen = Ph.ArrowsLeftRight
}

/**
 * One of WebUntis's period icon names → the glyph the grid draws for it.
 *
 * **Matched loosely and never dropped.** Servers spell these differently across versions
 * (`HOMEWORK`, `HOMEWORK_DUE`, `homeworkGiven`), and the set grows; matching on a substring of
 * the upper-cased name covers the variants, and anything still unrecognised falls through to
 * [PokyhIcons.markUnknown] rather than vanishing. A mark the user can ask about beats a lesson
 * that quietly hides the fact that something is attached to it.
 */
fun lessonMarkIcon(untisIconName: String): ImageVector {
    val name = untisIconName.uppercase()
    fun has(vararg keys: String) = keys.any { it in name }
    return when {
        has("HOMEWORK") -> PokyhIcons.markHomework
        has("EXAM", "TEST") -> PokyhIcons.markExam
        has("ATTACH", "FILE", "DOCUMENT") -> PokyhIcons.markAttachment
        has("SUBSTITUT", "STANDIN", "STAND_IN") -> PokyhIcons.markSubstitution
        has("ONLINE", "VIDEO", "TEAMS", "ZOOM") -> PokyhIcons.markOnline
        has("CLASSREG", "CLASS_REG", "REGISTER") -> PokyhIcons.markClassRegister
        has("NOTE", "INFO", "TEXT", "COMMENT") -> PokyhIcons.markNote
        else -> PokyhIcons.markUnknown
    }
}
