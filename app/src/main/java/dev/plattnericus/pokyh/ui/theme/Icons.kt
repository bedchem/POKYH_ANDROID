package dev.plattnericus.pokyh.ui.theme

import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Every icon in the app, in one place, drawn from one family — Phosphor (see [Ph]).
 *
 * The rule, and the whole reason this file exists: **[Ph] regular for everything**. The [PhFill]
 * weight appears in exactly four situations, three of them a state and not a style choice:
 *
 *  - the selected bottom-nav tab ([navSelected])
 *  - a status badge whose colored disc *is* the signal (ok / error / warning / verified)
 *  - a filled rating star
 *  - the large faint picture on a coloured tile, as on iOS ([tileMessages] and its siblings)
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

    val tabHome get() = Ph.House
    val tabTimetable get() = Ph.CalendarBlank
    // The web's tabs (components/app/nav.ts): SquaresFour for "Schule", ChartLineUp for "Noten".
    val tabSchool get() = Ph.SquaresFour
    val tabGrades get() = Ph.ChartLineUp
    val tabMensa get() = Ph.ForkKnife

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

    val back get() = Ph.ArrowLeft
    val forward get() = Ph.ArrowRight
    val chevronRight get() = Ph.CaretRight
    val chevronLeft get() = Ph.CaretLeft
    /** Behind a section's title that leads somewhere. */
    val sectionOpen get() = PhBold.CaretRight

    /** The caret on a menu trigger — rotates 180° when the menu is open. */
    val expandMenu get() = Ph.CaretDown
    val close get() = Ph.X
    val add get() = Ph.Plus
    val more get() = Ph.DotsThreeVertical
    val search get() = Ph.MagnifyingGlass
    val share get() = Ph.Export
    val send get() = Ph.ArrowCircleUp

    // The web’s glyphs at the web’s weights: the top bar, the dish page and the comments.
    val topSearch get() = PhBold.MagnifyingGlass
    val topMessages get() = PhBold.EnvelopeSimple
    val topBell get() = PhBold.Bell
    val topBellOpen get() = PhFill.Bell
    val backBold get() = PhBold.ArrowLeft
    val commentCount get() = PhBold.ChatCircle
    val commentHeart get() = PhBold.Heart
    val commentBroken get() = PhBold.HeartBreak
    val commentBrokenFilled get() = PhFill.HeartBreak
    val commentReact get() = PhBold.Smiley
    val commentMoreEmojis get() = PhBold.Plus
    val commentSort get() = PhBold.SortDescending
    val commentMore get() = PhBold.DotsThree
    val commentAnswers get() = PhBold.CaretDown
    val commentStarEmpty get() = PhBold.Star
    val commentReply get() = PhBold.ArrowBendUpLeft
    val commentShare get() = PhBold.ShareNetwork
    val commentEdit get() = PhBold.PencilSimple
    val commentReport get() = PhBold.Flag
    val commentBlock get() = PhBold.Prohibit
    val commentDelete get() = PhBold.Trash
    val commentSave get() = PhBold.Check
    val commentCancel get() = PhBold.X
    val commentSend get() = PhFill.PaperPlaneRight

    /** The diagonal "open this" arrow in the corner of a feature tile. */
    val openTile get() = Ph.ArrowUpRight

    // ── Status ───────────────────────────────────────────────────────────────

    val ok get() = PhFill.CheckCircle
    val verified get() = PhFill.SealCheck
    val failed get() = PhFill.XCircle
    val warningBadge get() = PhFill.WarningCircle
    val infoBadge get() = PhFill.Info
    val warningSign get() = Ph.Warning

    // ── Moderation (a moderator's warning, mute or ban) ──────────────────────
    val moderationWarn get() = PhFill.Warning
    val moderationMute get() = PhFill.SpeakerSlash
    val moderationBan get() = PhFill.Prohibit
    val moderationQuote get() = PhFill.Quotes
    val info get() = Ph.Info
    val unknown get() = Ph.Question
    val check get() = Ph.Check
    val refresh get() = Ph.ArrowClockwise
    val offline get() = Ph.WifiSlash
    val serverUnreachable get() = Ph.CloudSlash
    val notAStudent get() = Ph.UserMinus
    val noClass get() = Ph.UsersThree
    val locked get() = Ph.LockSimple

    // ── School domain ────────────────────────────────────────────────────────

    val timetable get() = Ph.CalendarBlank
    val calendarDay get() = Ph.CalendarDots
    val exam get() = Ph.ClipboardText
    val classHomework get() = PhBold.NotePencil
    val absenceOpen get() = PhBold.XCircle
    val noExam get() = PhFill.SealCheck
    val grades get() = Ph.ChartBar
    val todos get() = Ph.ListChecks
    val reminders get() = Ph.Bell
    val classMembers get() = Ph.UsersThree
    val absences get() = Ph.CalendarX
    val subjects get() = Ph.Books
    val school get() = Ph.GraduationCap
    val mensa get() = Ph.ForkKnife
    val dish get() = Ph.Pizza
    val holiday get() = Ph.Umbrella
    val weekend get() = Ph.Sun
    val place get() = Ph.MapPin
    val room get() = Ph.MapPin
    // The lesson popup, as the website's.
    val lessonTeacher get() = Ph.ChalkboardTeacher
    val lessonContent get() = Ph.BookOpenText
    val lessonExam get() = Ph.ExamRegular
    val lessonAbsent get() = Ph.UserMinus
    /** The website's sheet close button (bold). */
    val sheetClose get() = PhBold.X
    /** The recap story's buttons (bold, as the website's). */
    val recapDown get() = PhBold.CaretDown
    val recapUp get() = PhBold.CaretUp
    val recapClose get() = PhBold.X
    val recapBack get() = PhBold.ArrowLeft
    val recapCheck get() = PhBold.Check
    /** The last page: the whole story again (a rewind sign), one change back, the poster as it started, save, share. */
    val recapReplay get() = PhFill.Rewind
    val recapUndo get() = PhBold.ArrowUUpLeft
    val recapReset get() = PhBold.ArrowCounterClockwise
    val recapSave get() = PhBold.DownloadSimple
    val recapShare get() = PhBold.ShareNetwork
    val print get() = Ph.Printer
    val openOut get() = Ph.ArrowSquareOut
    val replacement get() = Ph.ArrowsLeftRight
    val recent get() = Ph.ClockCounterClockwise
    val target get() = Ph.Target
    val document get() = Ph.FileText
    val live get() = PhFill.Lightning

    // ── People / auth ────────────────────────────────────────────────────────

    val person get() = Ph.User
    val profile get() = Ph.UserCircle
    val addAccount get() = Ph.UserPlus
    val biometrics get() = Ph.Fingerprint
    val password get() = Ph.Key
    val signOut get() = Ph.SignOut
    val delete get() = Ph.Trash
    val clearCache get() = Ph.ArrowsCounterClockwise
    val pendingSync get() = Ph.ClockCounterClockwise
    val edit get() = Ph.PencilSimple
    /** Reporting someone else's comment. */
    val report get() = Ph.Flag
    val reply get() = Ph.ArrowBendUpLeft
    val heart get() = Ph.Heart
    val heartFilled get() = Ph.HeartFill
    val comment get() = Ph.ChatCircle
    val privacy get() = Ph.HandPalm
    val security get() = Ph.ShieldCheck
    val shield get() = Ph.Shield
    /** "Am Computer anmelden": the website's QR code. */
    val webSignIn get() = Ph.QrCode

    // ── Messages ─────────────────────────────────────────────────────────────

    val messages get() = Ph.Envelope
    val attachment get() = Ph.Paperclip
    val file get() = Ph.File
    val emptyFolder get() = Ph.Tray
    val compose get() = Ph.PencilSimple
    val sendMessage get() = Ph.PaperPlaneTilt
    val markAllRead get() = Ph.Checks
    val download get() = Ph.DownloadSimple
    val filePdf get() = Ph.FilePdf
    val fileImage get() = Ph.FileImage

    // ── Time ─────────────────────────────────────────────────────────────────

    val clock get() = Ph.Clock
    val clockExact get() = Ph.Alarm

    // ── Ratings ──────────────────────────────────────────────────────────────

    /** Sends Santa across the screen while the Christmas theme is on. */
    val santa get() = Ph.Gift
    val starFilled get() = PhFill.Star
    val starEmpty get() = Ph.Star

    // ── Settings ─────────────────────────────────────────────────────────────

    val appearance get() = Ph.PaintBrush
    val themeLight get() = Ph.Sun
    val themeDark get() = Ph.Moon

    // ── Controls ─────────────────────────────────────────────────────────────

    val sort get() = Ph.ArrowsDownUp

    // ── Editing a list (Home-Anpassung) ──────────────────────────────────────

    /**
     * The grab handle on a row that can be dragged into a different position.
     *
     * Up/down arrows rather than the usual six-dot grip: the app's icon family has no grip
     * glyph, and a pair of arrows says "this moves, vertically" without one. Same vector as
     * [sort], which is the correct coincidence — both are about the order of a list.
     */
    val dragHandle get() = Ph.ArrowsDownUp

    val reset get() = Ph.ArrowsCounterClockwise
    val undo get() = Ph.ArrowUUpLeft
    val radioOn get() = PhFill.CheckCircle
    val radioOff get() = Ph.Circle
    val dot get() = PhFill.Circle

    // ── Coloured tiles ───────────────────────────────────────────────────────
    // The large, faint, filled picture on a tile of Home and School: iOS' symbols in this family.

    val tileGrades get() = PhFill.ChartBar
    val tileMessages get() = PhFill.Envelope
    val tileAbsences get() = PhFill.UserMinus
    val tileTodos get() = PhFill.ListChecks
    val tileReminders get() = PhFill.Bell
    val tileClassRegister get() = PhFill.Book
    val tileClass get() = PhFill.UsersThree
    val tileNotebook get() = PhFill.Note
    val tileDocuments get() = PhFill.Folder
    val tileParentDays get() = PhFill.ChalkboardTeacher

    // ── Places ───────────────────────────────────────────────────────────────
    // The same places where they stand small, in the search and in lists.

    val decorSubjects get() = Ph.Books
    /** A subject's trend: up (and turned down for falling), level. */
    val trendUp get() = Ph.ArrowUpRight
    val trendFlat get() = Ph.ArrowRight
    val decorAbsences get() = Ph.CalendarX
    val decorTodos get() = Ph.PencilRuler
    val decorReminders get() = Ph.Bell
    val decorClassRegister get() = Ph.BookBookmark
    val decorClassMembers get() = Ph.UsersThree
    val decorParentDays get() = Ph.ChalkboardTeacher

    // ── Lesson marks ─────────────────────────────────────────────────────────
    // What WebUntis's per-period `icons` array can say. See [lessonMarkIcon].

    val markHomework get() = Ph.Backpack
    val markNote get() = Ph.FileText
    val markExam get() = Ph.ClipboardText
    val markAttachment get() = Ph.Paperclip
    val markSubstitution get() = Ph.ArrowsLeftRight
    val markOnline get() = Ph.Lightning
    val markClassRegister get() = Ph.BookBookmark
    val markUnknown get() = Ph.Info

    // ── Added with the web features (bell, settings, language, password, support) ──

    val showPassword get() = Ph.Eye
    val hidePassword get() = Ph.EyeSlash
    val notifications get() = Ph.Bell
    /** The streak is lit: one of the filled states (a status, like a badge). */
    val streak get() = PhFill.Fire
    val streakOut get() = Ph.Fire
    val reminderSoon get() = PhFill.BellRinging
    val reminderNew get() = Ph.BellRinging
    val settings get() = Ph.GearSix
    val language get() = Ph.Globe
    val support get() = Ph.Coffee
    val copy get() = Ph.Copy
    val absenceCalculator get() = Ph.Calculator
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
