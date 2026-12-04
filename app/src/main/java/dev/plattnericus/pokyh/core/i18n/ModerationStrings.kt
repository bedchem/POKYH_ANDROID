package dev.plattnericus.pokyh.core.i18n

/**
 * A moderator warned, muted or banned the account: the popup it confirms, the banner while a
 * measure runs, the comment field that stays shut, the refusal of a write and the history in the
 * settings. The same words as the website (pokyh-frontend lib/i18n/dictionaries/moderation.ts).
 */
class ModerationStrings(
    val label: String,
    val warnTitle: String,
    val muteTitle: String,
    val banTitle: String,
    val byModerator: String,
    val until: (String) -> String,
    val untilLifted: String,
    val commentLabel: String,
    val warnEffect: String,
    val muteEffect: String,
    val banEffect: String,
    val warnNext: String,
    val stillAllowed: String,
    val understood: String,
    val understoodIn: (Int) -> String,
    val rules: String,
    val mutedBanner: String,
    val bannedBanner: String,
    val indefinitely: String,
    val leftMinutes: (Int) -> String,
    val leftHours: (Int) -> String,
    val leftDays: (Int) -> String,
    val refusedMuted: String,
    val refusedBanned: String,
    val ok: String,
    val composerMuted: String,
    val composerBanned: String,
    val historyTitle: String,
    val historyEmpty: String,
    val historyHint: String,
    val running: String,
    val ended: String,
    val lifted: String,
    val confirmed: String,
    val catInsult: String,
    val catHate: String,
    val catSexual: String,
    val catPersonal: String,
    val catSpam: String,
    val catOther: String,
    val kindWarn: String,
    val kindMute: String,
    val kindBan: String,
    val step: (Int, Int) -> String,
) {
    fun category(key: String): String = when (key) {
        "insult" -> catInsult
        "hate" -> catHate
        "sexual" -> catSexual
        "personal" -> catPersonal
        "spam" -> catSpam
        else -> catOther
    }

    fun title(kind: String): String = when (kind) {
        "ban" -> banTitle
        "mute" -> muteTitle
        else -> warnTitle
    }

    fun kindLabel(kind: String): String = when (kind) {
        "ban" -> kindBan
        "mute" -> kindMute
        else -> kindWarn
    }

    fun effect(kind: String): String = when (kind) {
        "ban" -> banEffect
        "mute" -> muteEffect
        else -> warnEffect
    }

    /** "noch 3 Std."; [indefinitely] without an end. */
    fun left(minutes: Long?): String = when {
        minutes == null -> indefinitely
        minutes < 60 -> leftMinutes(minutes.toInt().coerceAtLeast(1))
        minutes < 48 * 60 -> leftHours(((minutes + 30) / 60).toInt())
        else -> leftDays(((minutes + 12 * 60) / (24 * 60)).toInt())
    }
}

val ModerationDe = ModerationStrings(
    label = "Moderation",
    warnTitle = "Du wurdest verwarnt",
    muteTitle = "Du wurdest stummgeschaltet",
    banTitle = "Dein Konto wurde gesperrt",
    byModerator = "von einem Moderator deiner Schule",
    until = { "Bis $it" },
    untilLifted = "Bis ein Moderator es aufhebt",
    commentLabel = "Dein Kommentar",
    warnEffect = "Das ist ein Hinweis – du kannst POKYH weiter ganz normal nutzen.",
    muteEffect = "Du kannst nichts schreiben, was andere sehen: keine Kommentare, Antworten, Reaktionen oder Klassen-Erinnerungen.",
    banEffect = "Du kannst POKYH weiter lesen, aber nichts mehr schreiben: keine Kommentare, Todos, Bewertungen oder Meldungen.",
    warnNext = "Bei weiteren Verstößen kann dein Konto stummgeschaltet oder gesperrt werden.",
    stillAllowed = "Stundenplan, Noten, Nachrichten, Abmelden, Datenexport und Konto löschen funktionieren weiter.",
    understood = "Verstanden",
    understoodIn = { "Verstanden ($it)" },
    rules = "Nutzungsbedingungen",
    mutedBanner = "Du bist stummgeschaltet",
    bannedBanner = "Dein Konto ist gesperrt – nur lesen",
    indefinitely = "unbefristet",
    leftMinutes = { "noch $it Min." },
    leftHours = { "noch $it Std." },
    leftDays = { "noch $it Tage" },
    refusedMuted = "Das geht gerade nicht: du bist stummgeschaltet.",
    refusedBanned = "Das geht gerade nicht: dein Konto ist gesperrt.",
    ok = "OK",
    composerMuted = "Du bist stummgeschaltet und kannst gerade nicht kommentieren.",
    composerBanned = "Dein Konto ist gesperrt. Du kannst gerade nicht kommentieren.",
    historyTitle = "Verwarnungen & Sperren",
    historyEmpty = "Keine Verwarnungen oder Sperren – alles bestens.",
    historyHint = "Was Moderatoren in den letzten 180 Tagen entschieden haben.",
    running = "Läuft",
    ended = "Vorbei",
    lifted = "Aufgehoben",
    confirmed = "Bestätigt",
    catInsult = "Beleidigung oder Mobbing",
    catHate = "Hass oder Diskriminierung",
    catSexual = "Sexueller Inhalt",
    catPersonal = "Private Daten",
    catSpam = "Spam",
    catOther = "Regelverstoß",
    kindWarn = "Verwarnung",
    kindMute = "Stummschaltung",
    kindBan = "Sperre",
    step = { n, total -> "$n von $total" },
)

val ModerationIt = ModerationStrings(
    label = "Moderazione",
    warnTitle = "Hai ricevuto un avvertimento",
    muteTitle = "Sei stato silenziato",
    banTitle = "Il tuo account è stato bloccato",
    byModerator = "da un moderatore della tua scuola",
    until = { "Fino al $it" },
    untilLifted = "Finché un moderatore non lo revoca",
    commentLabel = "Il tuo commento",
    warnEffect = "È un avviso: puoi continuare a usare POKYH normalmente.",
    muteEffect = "Non puoi scrivere nulla che altri vedono: niente commenti, risposte, reazioni o promemoria di classe.",
    banEffect = "Puoi continuare a leggere POKYH, ma non scrivere più nulla: niente commenti, todo, valutazioni o segnalazioni.",
    warnNext = "In caso di ulteriori violazioni il tuo account può essere silenziato o bloccato.",
    stillAllowed = "Orario, voti, messaggi, logout, esportazione dei dati ed eliminazione dell’account continuano a funzionare.",
    understood = "Ho capito",
    understoodIn = { "Ho capito ($it)" },
    rules = "Condizioni d’uso",
    mutedBanner = "Sei silenziato",
    bannedBanner = "Il tuo account è bloccato – solo lettura",
    indefinitely = "a tempo indeterminato",
    leftMinutes = { "ancora $it min" },
    leftHours = { "ancora $it h" },
    leftDays = { "ancora $it giorni" },
    refusedMuted = "Al momento non è possibile: sei silenziato.",
    refusedBanned = "Al momento non è possibile: il tuo account è bloccato.",
    ok = "OK",
    composerMuted = "Sei silenziato e al momento non puoi commentare.",
    composerBanned = "Il tuo account è bloccato. Al momento non puoi commentare.",
    historyTitle = "Avvertimenti e blocchi",
    historyEmpty = "Nessun avvertimento o blocco – tutto a posto.",
    historyHint = "Le decisioni dei moderatori degli ultimi 180 giorni.",
    running = "In corso",
    ended = "Terminato",
    lifted = "Revocato",
    confirmed = "Confermato",
    catInsult = "Offesa o bullismo",
    catHate = "Odio o discriminazione",
    catSexual = "Contenuto sessuale",
    catPersonal = "Dati privati",
    catSpam = "Spam",
    catOther = "Violazione delle regole",
    kindWarn = "Avvertimento",
    kindMute = "Silenziamento",
    kindBan = "Blocco",
    step = { n, total -> "$n di $total" },
)

val ModerationEn = ModerationStrings(
    label = "Moderation",
    warnTitle = "You have been warned",
    muteTitle = "You have been muted",
    banTitle = "Your account has been banned",
    byModerator = "by a moderator of your school",
    until = { "Until $it" },
    untilLifted = "Until a moderator lifts it",
    commentLabel = "Your comment",
    warnEffect = "This is a notice – you can keep using POKYH as usual.",
    muteEffect = "You can’t write anything others see: no comments, replies, reactions or class reminders.",
    banEffect = "You can still read POKYH but can’t write anything: no comments, to-dos, ratings or reports.",
    warnNext = "Further violations can get your account muted or banned.",
    stillAllowed = "Timetable, grades, messages, signing out, data export and deleting your account keep working.",
    understood = "Got it",
    understoodIn = { "Got it ($it)" },
    rules = "Terms of use",
    mutedBanner = "You are muted",
    bannedBanner = "Your account is banned – read only",
    indefinitely = "indefinitely",
    leftMinutes = { "$it min left" },
    leftHours = { "$it h left" },
    leftDays = { "$it days left" },
    refusedMuted = "Not possible right now: you are muted.",
    refusedBanned = "Not possible right now: your account is banned.",
    ok = "OK",
    composerMuted = "You are muted and can’t comment right now.",
    composerBanned = "Your account is banned. You can’t comment right now.",
    historyTitle = "Warnings & bans",
    historyEmpty = "No warnings or bans – all good.",
    historyHint = "What moderators decided in the last 180 days.",
    running = "Active",
    ended = "Ended",
    lifted = "Lifted",
    confirmed = "Confirmed",
    catInsult = "Insult or bullying",
    catHate = "Hate or discrimination",
    catSexual = "Sexual content",
    catPersonal = "Private data",
    catSpam = "Spam",
    catOther = "Rule violation",
    kindWarn = "Warning",
    kindMute = "Mute",
    kindBan = "Ban",
    step = { n, total -> "$n of $total" },
)
