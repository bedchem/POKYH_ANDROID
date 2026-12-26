package dev.plattnericus.pokyh.ui.navigation

/**
 * Every navigation route in the app, one const per screen (kebab-case, no leading slash).
 * Ported from the set of destinations reachable across RootTabView.swift's five tabs.
 */
object PokyhDestinations {
    const val HOME = "home"
    const val TIMETABLE = "timetable"
    const val SCHOOL_HUB = "school_hub"
    const val GRADES = "grades"
    const val GRADE_SUBJECT = "grades/{subjectId}?year={year}"
    const val MENSA = "mensa"
    const val MENSA_DISH = "mensa/{dishId}"
    /** The chat with the team about the account's Mensa request. */
    const val MENSA_CHAT = "mensa-chat"
    const val TODOS = "todos"
    const val REMINDERS = "reminders"
    const val REMINDER_DETAIL = "reminders/{reminderId}"
    const val ABSENCES = "absences"
    const val ABSENCE_CALC = "absences/calc?absent={absent}&total={total}&year={year}"
    const val SETTINGS = "settings"
    const val DEVICES = "settings/devices"
    /** One topic of the settings, see [dev.plattnericus.pokyh.ui.settings.SettingsPage]. */
    const val SETTINGS_PAGE = "settings/page/{page}"
    const val SEARCH = "search"
    const val MESSAGES = "messages"
    const val MESSAGE_DETAIL = "messages/{id}?reply={reply}"
    const val CLASSREG_EVENTS = "classreg_events"
    const val CLASSROOM = "classroom"
    /** Sprechtage: listed only while the school has one coming up. */
    const val PARENT_DAYS = "parent-days"
    /** The Digitales Register's own places (only its accounts reach them). */
    const val REGISTER_NOTEBOOK = "register/notebook"
    const val REGISTER_DOCUMENTS = "register/documents"
    const val PROFILE = "profile"
    const val PROFILE_STATS = "profile/stats"
    const val CONNECTION_STATUS = "connection_status"
    const val BLOCKED_PEOPLE = "blocked_people"

    /** The selected school YEAR travels with the route: the detail screen loads its own grades
     * and would otherwise always fetch the current year, so opening a subject from 2024/25 found
     * nothing and showed "Fach nicht gefunden". */
    fun settingsPage(page: dev.plattnericus.pokyh.ui.settings.SettingsPage): String = "settings/page/${page.name}"
    fun gradeSubject(subjectId: Int, year: Int): String = "grades/$subjectId?year=$year"
    fun dishDetail(dishId: String): String = "mensa/$dishId"
    /** Nachrichten with "Mitteilung verfassen" open (Home's "Nachricht schreiben"). */
    fun messagesCompose(): String = "$MESSAGES?compose=true"
    /** The to-dos with a new one open (the widget's plus). */
    fun todosNew(): String = "$TODOS?new=true"
    /** Abwesenheiten with "Abwesenheit melden" open (Home's button). */
    fun absencesReport(): String = "$ABSENCES?report=true"
    fun reminderDetail(reminderId: String): String = "reminders/$reminderId"
    /** [reply]: opened from the inbox, so "Antworten" is offered (sent and draft messages have none). */
    fun messageDetail(id: Int, reply: Boolean = false): String = "messages/$id?reply=$reply"

    /** The calculator, filled in with the year's own numbers when there are any (hours). */
    fun absenceCalculator(absentHours: Double? = null, totalHours: Double? = null, yearHours: Double? = null): String {
        fun f(v: Double?) = v?.let { "%.1f".format(java.util.Locale.ROOT, it) } ?: ""
        return "absences/calc?absent=${f(absentHours)}&total=${f(totalHours)}&year=${f(yearHours)}"
    }
}

/** Store.swift `AppTab` — the 5 bottom-navigation roots; [route] is that tab's NavHost start destination. */
enum class AppTab(val route: String) {
    Home(PokyhDestinations.HOME),
    Timetable(PokyhDestinations.TIMETABLE),
    School(PokyhDestinations.SCHOOL_HUB),
    Grades(PokyhDestinations.GRADES),
    Mensa(PokyhDestinations.MENSA),
}
