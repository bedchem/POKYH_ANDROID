package dev.plattnericus.pokyh.core.notifications

import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations

/** Which notifications go once a page is open: what they are about has been seen then. */
object NoticePages {
    /** "reminders/{reminderId}" with its values filled in, without what follows a "?". */
    fun page(pattern: String, value: (String) -> String?): String =
        PLACE.replace(pattern.substringBefore('?')) { m -> value(m.groupValues[1]) ?: m.value }

    /** [kind]: null for a word from POKYH's team. [route]: where the notification leads. */
    fun clears(page: String, kind: NotificationKind?, route: String?): Boolean = when (kind) {
        NotificationKind.Messages -> page == PokyhDestinations.MESSAGES
        NotificationKind.Grades -> page == PokyhDestinations.GRADES || page.startsWith("${PokyhDestinations.GRADES}/")
        NotificationKind.Classreg -> page == PokyhDestinations.CLASSREG_EVENTS
        NotificationKind.Cancellations -> page == PokyhDestinations.TIMETABLE
        NotificationKind.Todos -> page == PokyhDestinations.TODOS
        NotificationKind.Reminders -> page == PokyhDestinations.REMINDERS || page == route?.substringBefore('?')
        // The open app shows an announcement by itself, whatever page it is on.
        NotificationKind.News -> true
        // The thread, or the team's chat. Home shows none of them: one that leads there waits for a tap.
        NotificationKind.Comments, NotificationKind.Likes, null -> page != PokyhDestinations.HOME && page == route?.substringBefore('?')
    }

    private val PLACE = Regex("""\{(\w+)\}""")
}
