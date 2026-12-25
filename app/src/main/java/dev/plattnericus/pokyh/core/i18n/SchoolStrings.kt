package dev.plattnericus.pokyh.core.i18n

/** Schule: the hub of the school's parts. */
class SchoolStrings(
    /** The two groups of tiles on Schule. */
    val absences: String,
    val klasse: String,
    val classreg: String,
    val reminders: String,
    val todos: String,
    val unread: (Int) -> String,
)

val SchoolDe = SchoolStrings(
    absences = "Abwesenheiten",
    klasse = "Klasse",
    classreg = "Klassenbuch",
    reminders = "Erinnerungen",
    todos = "Eigene To-dos",
    unread = { "$it ungelesen" },
)

val SchoolIt = SchoolStrings(
    absences = "Assenze",
    klasse = "Classe",
    classreg = "Registro di classe",
    reminders = "Promemoria",
    todos = "I miei to-do",
    unread = { "$it non letti" },
)

val SchoolEn = SchoolStrings(
    absences = "Absences",
    klasse = "Class",
    classreg = "Class register",
    reminders = "Reminders",
    todos = "My to-dos",
    unread = { "$it unread" },
)
