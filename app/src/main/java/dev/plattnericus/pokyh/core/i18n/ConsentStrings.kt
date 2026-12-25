package dev.plattnericus.pokyh.core.i18n

/**
 * The question before anything that needs a yes (ui/privacy/ConsentSheet.kt). It is a consent under
 * GDPR art. 6(1)(a) and 7: it says what is done, who sees it and how to take it back. Changing what
 * it says about the background in substance means raising Consents.BACKGROUND_VERSION, and the
 * privacy policy on the website has to say the same.
 */
class ConsentStrings(
    val title: String,
    /** Below the choices: that they are free, how to take them back, from what age. */
    val lead: String,
    val statsTitle: String,
    val stats: String,
    val bgTitle: String,
    val bg: String,
    val accounts: String,
    val others: String,
    val policy: String,
    val acceptAll: String,
    val declineAll: String,
    val accept: String,
    val decline: String,
    val save: String,
    val failed: String,
    /** Opens [points]. */
    val more: String,
    /** What the notifications come to in detail, one point each. The sheet itself stays short. */
    val points: List<String>,
)

val ConsentDe = ConsentStrings(
    title = "Nichts mehr verpassen?",
    lead = "Freiwillig und jederzeit in den Einstellungen änderbar. Ab 14 Jahren oder mit Zustimmung deiner Eltern.",
    statsTitle = "Persönliche Statistik",
    stats = "Du siehst, wofür du POKYH nutzt. Dauer, Seiten, Gerät, IP-Adresse und Ort sehen dann auch die Administratoren von POKYH.",
    bgTitle = "Benachrichtigungen",
    bg = "Neues kommt auch an, wenn POKYH geschlossen ist. Dafür speichert der POKYH-Server deine WebUntis-Sitzung, nie dein Passwort.",
    accounts = "Für diese Konten",
    others = "Stimme nur für Konten zu, die dir gehören oder deren Inhaber einverstanden ist.",
    policy = "Datenschutzerklärung",
    acceptAll = "Alle annehmen",
    declineAll = "Alle ablehnen",
    accept = "Zustimmen",
    decline = "Ablehnen",
    save = "Auswahl speichern",
    failed = "Deine Auswahl konnte nicht gespeichert werden. Prüfe die Verbindung und versuche es noch einmal.",
    more = "Mehr dazu",
    points = listOf(
        "Mit der Sitzung sieht der Server regelmäßig nach neuen Nachrichten, Noten und Vermerken. Er merkt sich dabei Nummern, keine Inhalte.",
        "Endet sie, meldet sich POKYH auf diesem Handy selbst neu an. Dein Passwort bleibt hier verschlüsselt und geht nur an WebUntis.",
        "Google stellt alles verschlüsselt zu und sieht nur, dass und wann etwas kommt.",
        "Nach Stundenausfällen sieht die App selbst nach, beim Digitalen Register auch nach dem Rest. Dort läuft die Anmeldung über den POKYH-Server, der das Passwort nicht speichert.",
        "Es wird nur gelesen. Schaltest du es aus oder meldest dich ab, löscht der Server die Sitzung. Deine Antwort merkt sich dein POKYH-Konto, damit du nur einmal gefragt wirst.",
    ),
)

val ConsentIt = ConsentStrings(
    title = "Non perderti più nulla?",
    lead = "Facoltativo e modificabile in qualsiasi momento nelle impostazioni. Dai 14 anni o con il consenso dei genitori.",
    statsTitle = "Statistiche personali",
    stats = "Vedi per cosa usi POKYH. Durata, pagine, dispositivo, indirizzo IP e luogo li vedono allora anche gli amministratori di POKYH.",
    bgTitle = "Notifiche",
    bg = "Le novità arrivano anche quando POKYH è chiusa. Per questo il server di POKYH salva la tua sessione WebUntis, mai la tua password.",
    accounts = "Per questi account",
    others = "Acconsenti solo per account tuoi o se il titolare è d’accordo.",
    policy = "Informativa sulla privacy",
    acceptAll = "Accetta tutto",
    declineAll = "Rifiuta tutto",
    accept = "Acconsento",
    decline = "Rifiuto",
    save = "Salva la scelta",
    failed = "Non è stato possibile salvare la scelta. Controlla la connessione e riprova.",
    more = "Scopri di più",
    points = listOf(
        "Con la sessione il server controlla regolarmente se ci sono nuovi messaggi, voti e annotazioni. Ricorda solo numeri, non contenuti.",
        "Quando finisce, POKYH accede di nuovo da sola su questo telefono. La tua password resta qui, cifrata, e va solo a WebUntis.",
        "Google consegna tutto in forma cifrata e vede solo che arriva qualcosa e quando.",
        "Le ore annullate le controlla l’app stessa, con il Digitales Register anche il resto. Lì l’accesso passa dal server di POKYH, che non salva la password.",
        "Si legge soltanto. Se lo disattivi o esci dall’account, il server cancella la sessione. Il tuo account POKYH ricorda la risposta, così te lo chiediamo una volta sola.",
    ),
)

val ConsentEn = ConsentStrings(
    title = "Never miss anything?",
    lead = "Optional, and you can change it in the settings at any time. From age 14, or with a parent’s consent.",
    statsTitle = "Personal statistics",
    stats = "See what you use POKYH for. POKYH’s administrators then also see duration, pages, device, IP address and place.",
    bgTitle = "Notifications",
    bg = "News arrives even when POKYH is closed. For that, the POKYH server stores your WebUntis session, never your password.",
    accounts = "For these accounts",
    others = "Only agree for accounts that are yours or whose owner agrees.",
    policy = "Privacy policy",
    acceptAll = "Accept all",
    declineAll = "Decline all",
    accept = "Agree",
    decline = "Decline",
    save = "Save choice",
    failed = "Your choice couldn’t be saved. Check the connection and try again.",
    more = "More about this",
    points = listOf(
        "With the session the server looks regularly for new messages, grades and class register entries. It remembers numbers, not contents.",
        "When it ends, POKYH signs in again by itself on this phone. Your password stays encrypted here and only goes to WebUntis.",
        "Google delivers everything encrypted and only sees that something comes, and when.",
        "The app itself looks for cancelled lessons, and with the Digitales Register for the rest as well. There the sign-in goes through the POKYH server, which doesn’t store the password.",
        "It only reads. If you turn it off or sign out, the server deletes the session. Your POKYH account remembers your answer, so you are only asked once.",
    ),
)
