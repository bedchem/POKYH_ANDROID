package dev.plattnericus.pokyh.core.i18n

/**
 * The question before anything that needs a yes (ui/privacy/ConsentSheet.kt). It is a consent under
 * GDPR art. 6(1)(a) and 7: it says what is done, who sees it and how to take it back. Changing what
 * it says about the background in substance means raising Consents.BACKGROUND_VERSION, and the
 * privacy policy on the website has to say the same.
 */
class ConsentStrings(
    val title: String,
    val lead: String,
    val leadOne: String,
    val statsTitle: String,
    val stats: String,
    val bgTitle: String,
    val bg: String,
    val accounts: String,
    val age: String,
    val others: String,
    val policy: String,
    val acceptAll: String,
    val declineAll: String,
    val accept: String,
    val decline: String,
    val save: String,
    val failed: String,
    /** What the checks in the background come to, one point each. */
    val points: List<String>,
)

val ConsentDe = ConsentStrings(
    title = "Was darf POKYH?",
    lead = "Beides ist freiwillig. Ohne deine Zustimmung funktioniert alles andere genauso, und du kannst jede Wahl jederzeit in den Einstellungen ändern.",
    leadOne = "Das ist freiwillig. Ohne deine Zustimmung funktioniert alles andere genauso, und du kannst es jederzeit in den Einstellungen ändern.",
    statsTitle = "Persönliche Nutzungsstatistik",
    stats = "Du siehst im Profil, wie lange und wofür du POKYH nutzt. Dafür wird deine Nutzung deinem Konto zugeordnet: Auch die Administratoren von POKYH sehen dann, wie lange, auf welcher Plattform und auf welchen Seiten du POKYH nutzt und von welchen IP-Adressen und Orten. Ohne Zustimmung wird nur anonym gezählt.",
    bgTitle = "Im Hintergrund prüfen",
    bg = "Damit du Benachrichtigungen auch bekommst, wenn POKYH geschlossen ist.",
    accounts = "Für diese Konten",
    age = "Du bist mindestens 14 Jahre alt, oder ein Elternteil hat zugestimmt.",
    others = "Stimme nur für Konten zu, die dir gehören oder deren Inhaber einverstanden ist.",
    policy = "Datenschutzerklärung: wer verantwortlich ist und welche Rechte du hast",
    acceptAll = "Alle annehmen",
    declineAll = "Alle ablehnen",
    accept = "Zustimmen",
    decline = "Ablehnen",
    save = "Auswahl speichern",
    failed = "Deine Auswahl konnte nicht gespeichert werden. Prüfe die Verbindung und versuche es noch einmal.",
    points = listOf(
        "POKYH meldet sich dafür von selbst mit dem Passwort an, das verschlüsselt auf diesem Handy gespeichert ist.",
        "Das WebUntis-Passwort geht nur an WebUntis. Bei Schulen mit dem Digitalen Register läuft die Anmeldung über den POKYH-Server, der das Passwort nicht speichert.",
        "POKYH sieht nach Nachrichten, Noten, Ausfällen, Vermerken, To-dos, Erinnerungen, Kommentaren und Ankündigungen. Es liest nur und schickt, bestätigt oder ändert nichts.",
        "Ausschalten geht sofort in den Einstellungen. Beim Abmelden endet es von selbst.",
    ),
)

val ConsentIt = ConsentStrings(
    title = "Cosa può fare POKYH?",
    lead = "Entrambe le scelte sono facoltative. Senza il tuo consenso tutto il resto funziona allo stesso modo e puoi cambiare ogni scelta in qualsiasi momento nelle impostazioni.",
    leadOne = "È facoltativo. Senza il tuo consenso tutto il resto funziona allo stesso modo e puoi cambiare idea in qualsiasi momento nelle impostazioni.",
    statsTitle = "Statistiche d’uso personali",
    stats = "Nel profilo vedi per quanto tempo e per cosa usi POKYH. Per questo il tuo utilizzo viene associato al tuo account: anche gli amministratori di POKYH vedono allora per quanto tempo, su quale piattaforma e in quali pagine usi POKYH e da quali indirizzi IP e luoghi. Senza consenso si conta solo in forma anonima.",
    bgTitle = "Controlla in background",
    bg = "Così ricevi le notifiche anche quando POKYH è chiusa.",
    accounts = "Per questi account",
    age = "Hai almeno 14 anni oppure un genitore ha dato il consenso.",
    others = "Acconsenti solo per account tuoi o se il titolare è d’accordo.",
    policy = "Informativa sulla privacy: chi è il titolare e quali diritti hai",
    acceptAll = "Accetta tutto",
    declineAll = "Rifiuta tutto",
    accept = "Acconsento",
    decline = "Rifiuto",
    save = "Salva la scelta",
    failed = "Non è stato possibile salvare la scelta. Controlla la connessione e riprova.",
    points = listOf(
        "Per farlo POKYH accede da sola con la password salvata in forma cifrata su questo telefono.",
        "La password di WebUntis va solo a WebUntis. Nelle scuole con il Digitales Register l’accesso passa dal server di POKYH, che non salva la password.",
        "POKYH cerca messaggi, voti, ore annullate, annotazioni, to-do, promemoria, commenti e annunci. Legge soltanto: non invia, non conferma e non modifica nulla.",
        "Puoi disattivarlo subito nelle impostazioni. Se esci dall’account, finisce da solo.",
    ),
)

val ConsentEn = ConsentStrings(
    title = "What may POKYH do?",
    lead = "Both are optional. Without your consent everything else works just the same, and you can change each choice in the settings at any time.",
    leadOne = "This is optional. Without your consent everything else works just the same, and you can change it in the settings at any time.",
    statsTitle = "Personal usage statistics",
    stats = "Your profile shows how long and what for you use POKYH. For that, your use is linked to your account: POKYH’s administrators then also see how long, on which platform and on which pages you use POKYH, and from which IP addresses and places. Without consent it is only counted anonymously.",
    bgTitle = "Check in the background",
    bg = "So you get notifications even when POKYH is closed.",
    accounts = "For these accounts",
    age = "You are at least 14 years old, or a parent has agreed.",
    others = "Only agree for accounts that are yours or whose owner agrees.",
    policy = "Privacy policy: who is responsible and what rights you have",
    acceptAll = "Accept all",
    declineAll = "Decline all",
    accept = "Agree",
    decline = "Decline",
    save = "Save choice",
    failed = "Your choice couldn’t be saved. Check the connection and try again.",
    points = listOf(
        "For that POKYH signs in by itself with the password that is kept encrypted on this phone.",
        "The WebUntis password only goes to WebUntis. For schools on the Digitales Register the sign-in goes through the POKYH server, which doesn’t store the password.",
        "POKYH looks for messages, grades, cancelled lessons, class register entries, to-dos, reminders, comments and announcements. It only reads; it never sends, confirms or changes anything.",
        "You can turn it off in the settings at once. It ends by itself when you sign out.",
    ),
)
