package dev.plattnericus.pokyh.data.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.plattnericus.pokyh.core.art.ArtMemory
import dev.plattnericus.pokyh.core.checks.CheckState
import dev.plattnericus.pokyh.core.consent.BackgroundAnswer
import dev.plattnericus.pokyh.core.consent.Consents
import dev.plattnericus.pokyh.core.notifications.DAY_BEFORE
import dev.plattnericus.pokyh.core.notifications.NotificationKind
import dev.plattnericus.pokyh.core.notifications.PushNote
import dev.plattnericus.pokyh.core.push.PushAddress
import dev.plattnericus.pokyh.data.model.SavedAccount
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.serializer
import kotlinx.serialization.json.Json
import dev.plattnericus.pokyh.ui.theme.PokyhThemeMode
import javax.inject.Inject
import javax.inject.Singleton

/**
 * File-scoped DataStore delegate — one instance per process, matches iOS' `UserDefaults.standard`.
 * A file that can't be read any more starts over empty: without that, every read throws and the
 * app waits on its splash screen for ever. The passwords live elsewhere (SecureCredentialStore).
 */
private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "pokyh_prefs",
    corruptionHandler = androidx.datastore.core.handlers.ReplaceFileCorruptionHandler { androidx.datastore.preferences.core.emptyPreferences() },
)

/**
 * Typisierter Wrapper um Jetpack DataStore — Android-Pendant zu den `UserDefaults`-Zugriffen in
 * iOS' `CredentialStore`/`AppState` (Security.swift und andere). Schlüssel behalten bewusst das
 * `pokyh_`-Präfix der iOS-`UserDefaults`-Keys, damit Semantik/Absicht 1:1 nachvollziehbar bleibt.
 *
 * Enthält NIEMALS Zugangsdaten — Passwörter liegen ausschließlich in [SecureCredentialStore].
 */
@Singleton
class PreferencesStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private companion object Keys {
        val ACCOUNTS = stringPreferencesKey("pokyh_accounts")
        val LAST_ACTIVE = stringPreferencesKey("pokyh_last_active")
        val RECENT = stringPreferencesKey("pokyh_recent_accounts")
        val DEFAULT_ACCOUNT = stringPreferencesKey("pokyh_default_account")
        val THEME = stringPreferencesKey("pokyh_theme")
        val ART = stringPreferencesKey("pokyh_art")
        val GRADE_DRAFTS = stringPreferencesKey("pokyh_grade_drafts")
        val SCHEDULED_NOTICES = stringPreferencesKey("pokyh_scheduled_notices")
        val NOTIFY_CHOICES = stringPreferencesKey("pokyh_notify_choices")
        val NOTIFY_DAY_BEFORE = booleanPreferencesKey("pokyh_notify_daybefore")
        val BACKGROUND_ANSWERS = stringPreferencesKey("pokyh_background_answers")
        val CHECK_STATES = stringPreferencesKey("pokyh_background_checks")
        val PUSH_ADDRESSES = stringPreferencesKey("pokyh_push_addresses")
        val PUSH_NOTES = stringPreferencesKey("pokyh_push_notes")

        /** One list for the whole phone, before each account had its own. */
        val OLD_SEEN = listOf("pokyh_seen_message_ids", "pokyh_seen_grade_ids", "pokyh_seen_cancelled_lessons").map { stringPreferencesKey(it) }
        val SCHEDULED_REMINDER_IDS = stringPreferencesKey("pokyh_scheduled_reminder_ids")
        val NOTIF_ASKED = booleanPreferencesKey("pokyh_notif_asked")
        val LESSON_NOTICE = booleanPreferencesKey("pokyh_lesson_notice")
        val POPUPS_SEEN = stringPreferencesKey("pokyh_popups_seen")
        val UPDATE_SNOOZED_UNTIL = longPreferencesKey("pokyh_update_snoozed_until")
        val GRADES_SORT = stringPreferencesKey("pokyh_grades_sort")
        val BLOCKED_PEOPLE = stringPreferencesKey("pokyh_blocked_people")
        val BLOCKED_NAMES = stringPreferencesKey("pokyh_blocked_names")
        val HIDDEN_REMINDERS = stringPreferencesKey("pokyh_hidden_reminders")

        const val KEY_PREFIX = "pokyh_"
    }

    private val json = Json { ignoreUnknownKeys = true }

    // ── Gespeicherte Konten ─────────────────────────────────────────────────

    val accounts: Flow<List<SavedAccount>> = context.dataStore.data.map { prefs ->
        prefs[ACCOUNTS]?.let { decodeOrNull(it, SavedAccountsSerializer) } ?: emptyList()
    }

    suspend fun setAccounts(accounts: List<SavedAccount>) {
        context.dataStore.edit { it[ACCOUNTS] = json.encodeToString(SavedAccountsSerializer, accounts) }
    }

    // ── Zuletzt aktives Konto ───────────────────────────────────────────────

    val lastActive: Flow<String?> = context.dataStore.data.map { it[LAST_ACTIVE] }

    /** The accounts in the order they were open last, the newest first. */
    val recentAccounts: Flow<List<String>> = context.dataStore.data.map(::recent)

    private fun recent(prefs: Preferences): List<String> =
        prefs[RECENT]?.split('\n')?.filter { it.isNotEmpty() } ?: listOfNotNull(prefs[LAST_ACTIVE])

    suspend fun setLastActive(username: String?) {
        context.dataStore.edit { prefs ->
            if (username != null) prefs[RECENT] = (listOf(username) + (recent(prefs) - username)).joinToString("\n")
            if (username == null) prefs.remove(LAST_ACTIVE) else prefs[LAST_ACTIVE] = username
        }
    }

    // ── Standard-Konto ──────────────────────────────────────────────────────

    val defaultAccount: Flow<String?> = context.dataStore.data.map { it[DEFAULT_ACCOUNT] }

    suspend fun setDefaultAccount(username: String?) {
        context.dataStore.edit { prefs ->
            if (username == null) prefs.remove(DEFAULT_ACCOUNT) else prefs[DEFAULT_ACCOUNT] = username
        }
    }

    // ── Theme ────────────────────────────────────────────────────────────────

    /** "system" | "light" | "dark". */
    val theme: Flow<String> = context.dataStore.data.map { it[THEME] ?: "system" }

    suspend fun setTheme(value: String) {
        context.dataStore.edit { it[THEME] = value }
    }

    /** Typed convenience over [theme]/[setTheme] for [dev.plattnericus.pokyh.state.AppState]. */
    val themeMode: Flow<PokyhThemeMode> = theme.map {
        when (it) {
            "light" -> PokyhThemeMode.Light
            "dark" -> PokyhThemeMode.Dark
            else -> PokyhThemeMode.System
        }
    }

    suspend fun setThemeMode(mode: PokyhThemeMode) = setTheme(
        when (mode) {
            PokyhThemeMode.Light -> "light"
            PokyhThemeMode.Dark -> "dark"
            PokyhThemeMode.System -> "system"
        },
    )

    // ── Zeichenstil (state/ArtStyles.kt) ─────────────────────────────────────

    /** POKYH's default style of the drawings and each account's own choice, as last heard. */
    val artMemory: Flow<ArtMemory> = context.dataStore.data.map { prefs ->
        prefs[ART]?.let { decodeOrNull(it, ArtMemory.serializer()) } ?: ArtMemory()
    }

    suspend fun setArtMemory(memory: ArtMemory) {
        context.dataStore.edit { it[ART] = json.encodeToString(ArtMemory.serializer(), memory) }
    }

    // ── Avatar-Farbtöne (Username → Hue 0..1) ──────────────────────────────

    // ── Noten-Entwürfe (lessonId → Draft: entfernte Lehrer-Noten + eigene Noten) ──
    // Entspricht `GradeDraftStore` (GradeMath.swift), dort `[Int: GradeDraft]` als JSON in
    // UserDefaults unter demselben Key.

    val gradeDrafts: Flow<Map<Int, GradeDraftEntry>> = context.dataStore.data.map { prefs ->
        prefs[GRADE_DRAFTS]?.let { decodeOrNull(it, MapIntGradeDraftSerializer) } ?: emptyMap()
    }

    suspend fun setGradeDrafts(drafts: Map<Int, GradeDraftEntry>) {
        context.dataStore.edit { it[GRADE_DRAFTS] = json.encodeToString(MapIntGradeDraftSerializer, drafts) }
    }

    // ── Notifications: what each account has seen ────────────────────────────

    /** The keys of what an account was told about, newest first; null before its first look. */
    suspend fun seen(kind: NotificationKind, account: String): List<String>? =
        context.dataStore.data.first()[seenKey(kind, account)]?.let { decodeOrNull(it, ListStringSerializer) }

    suspend fun setSeen(kind: NotificationKind, account: String, keys: List<String>) {
        context.dataStore.edit { it[seenKey(kind, account)] = json.encodeToString(ListStringSerializer, keys) }
    }

    /** The next look only takes stock: switching a kind back on doesn't bring up everything since. */
    suspend fun forgetSeen(kind: NotificationKind, account: String) {
        context.dataStore.edit { it.remove(seenKey(kind, account)) }
    }

    /** What is meant for everybody is announced once on the phone, not once per account. */
    private fun seenKey(kind: NotificationKind, account: String) =
        stringPreferencesKey(if (kind == NotificationKind.News) "${KEY_PREFIX}seen_news" else "${KEY_PREFIX}seen_${kind.wire}_${account.lowercase()}")

    /** The alarms that wait with the system, which cannot be asked for them (NoticeSchedule keys). */
    val scheduledNotices: Flow<Set<String>> = context.dataStore.data.map { prefs ->
        prefs[SCHEDULED_NOTICES]?.let { decodeOrNull(it, SetStringSerializer) } ?: emptySet()
    }

    suspend fun updateScheduledNotices(transform: (Set<String>) -> Set<String>) {
        context.dataStore.edit { prefs ->
            val current = prefs[SCHEDULED_NOTICES]?.let { decodeOrNull(it, SetStringSerializer) } ?: emptySet()
            prefs[SCHEDULED_NOTICES] = json.encodeToString(SetStringSerializer, transform(current))
        }
    }

    /** Reminder alarms of an older version, whose way of naming them is gone: taken once, to cancel them. */
    suspend fun takeOldReminderAlarms(): Set<String> {
        var old: Set<String> = emptySet()
        if (context.dataStore.data.first()[SCHEDULED_REMINDER_IDS] == null) return old
        context.dataStore.edit { prefs ->
            old = prefs[SCHEDULED_REMINDER_IDS]?.let { decodeOrNull(it, SetStringSerializer) } ?: emptySet()
            prefs.remove(SCHEDULED_REMINDER_IDS)
            OLD_SEEN.forEach(prefs::remove)
        }
        return old
    }

    // ── Notifications: what each account wants ───────────────────────────────

    /** Which kinds are switched off or on, by account ("account" → kind → on). Everything starts on. */
    val notifyChoices: Flow<Map<String, Map<String, Boolean>>> = context.dataStore.data.map { prefs ->
        prefs[NOTIFY_CHOICES]?.let { decodeOrNull(it, ChoicesSerializer) } ?: emptyMap()
    }

    suspend fun wants(kind: NotificationKind, account: String): Boolean =
        notifyChoices.first()[account.lowercase()]?.get(kind.wire) ?: kind.onAtFirst

    suspend fun setWants(account: String, choices: Map<String, Boolean>) {
        context.dataStore.edit { prefs ->
            val current = prefs[NOTIFY_CHOICES]?.let { decodeOrNull(it, ChoicesSerializer) } ?: emptyMap()
            val key = account.lowercase()
            prefs[NOTIFY_CHOICES] = json.encodeToString(ChoicesSerializer, current + (key to current[key].orEmpty() + choices))
        }
    }

    /** To-dos and reminders a day ahead as well: on until switched off, kept with the account like the kinds. */
    fun dayBefore(choices: Map<String, Boolean>, before: Boolean?): Boolean = choices[DAY_BEFORE] ?: before ?: true

    /** The switch from before it belonged to the account: a no given there still counts. */
    val dayBeforeOnPhone: Flow<Boolean?> = context.dataStore.data.map { it[NOTIFY_DAY_BEFORE] }

    suspend fun wantsDayBefore(account: String): Boolean = dayBefore(notifyChoices.first()[account.lowercase()].orEmpty(), dayBeforeOnPhone.first())

    /** The running lesson as a notification: off until it is switched on, as on iOS. */
    val lessonNotice: Flow<Boolean> = context.dataStore.data.map { it[LESSON_NOTICE] ?: false }

    suspend fun setLessonNotice(on: Boolean) {
        context.dataStore.edit { it[LESSON_NOTICE] = on }
    }

    // ── Checks in the background ─────────────────────────────────────────────

    /** Per account what was answered to the question about the checks in the background (Consents). */
    val backgroundAnswers: Flow<Map<String, BackgroundAnswer>> = context.dataStore.data.map { prefs ->
        prefs[BACKGROUND_ANSWERS]?.let { decodeOrNull(it, AnswersSerializer) } ?: emptyMap()
    }

    suspend fun answerBackground(accounts: Collection<String>, agreed: Boolean, at: Long = System.currentTimeMillis()) {
        context.dataStore.edit { prefs ->
            val current = prefs[BACKGROUND_ANSWERS]?.let { decodeOrNull(it, AnswersSerializer) } ?: emptyMap()
            val answer = BackgroundAnswer(agreed, Consents.BACKGROUND_VERSION, at)
            prefs[BACKGROUND_ANSWERS] = json.encodeToString(AnswersSerializer, current + accounts.associate { it.lowercase() to answer })
        }
    }

    /** The answer the account has on the server, given on another device or before signing out here. */
    suspend fun keepBackgroundAnswer(account: String, answer: BackgroundAnswer) {
        context.dataStore.edit { prefs ->
            val current = prefs[BACKGROUND_ANSWERS]?.let { decodeOrNull(it, AnswersSerializer) } ?: emptyMap()
            prefs[BACKGROUND_ANSWERS] = json.encodeToString(AnswersSerializer, current + (account.lowercase() to answer))
        }
    }

    /** The account the widgets show while none is set as the default: the one used last. */
    suspend fun lastUsed(): String? =
        lastActive.first() ?: defaultAccount.first() ?: accounts.first().firstOrNull()?.username

    val checkStates: Flow<Map<String, CheckState>> = context.dataStore.data.map { prefs ->
        prefs[CHECK_STATES]?.let { decodeOrNull(it, CheckStatesSerializer) } ?: emptyMap()
    }

    suspend fun updateCheckState(account: String, transform: (CheckState) -> CheckState) {
        context.dataStore.edit { prefs ->
            val current = prefs[CHECK_STATES]?.let { decodeOrNull(it, CheckStatesSerializer) } ?: emptyMap()
            val key = account.lowercase()
            prefs[CHECK_STATES] = json.encodeToString(CheckStatesSerializer, current + (key to transform(current[key] ?: CheckState())))
        }
    }

    // ── The server's push (core/push) ────────────────────────────────────────

    /** This phone's address at the push service, one per account. */
    val pushAddresses: Flow<Map<String, PushAddress>> = context.dataStore.data.map { prefs ->
        prefs[PUSH_ADDRESSES]?.let { decodeOrNull(it, AddressesSerializer) } ?: emptyMap()
    }

    suspend fun setPushAddress(account: String, address: PushAddress?) {
        context.dataStore.edit { prefs ->
            val current = prefs[PUSH_ADDRESSES]?.let { decodeOrNull(it, AddressesSerializer) } ?: emptyMap()
            val key = account.lowercase()
            prefs[PUSH_ADDRESSES] = json.encodeToString(AddressesSerializer, if (address == null) current - key else current + (key to address))
        }
    }

    private fun noteKey(kind: NotificationKind, account: String) = "${kind.wire}|${account.lowercase()}"

    /** Who rang last for this kind, the server's push or the phone itself. */
    suspend fun pushNote(kind: NotificationKind, account: String): PushNote =
        context.dataStore.data.first()[PUSH_NOTES]?.let { decodeOrNull(it, NotesSerializer) }?.get(noteKey(kind, account)) ?: PushNote()

    suspend fun updatePushNote(kind: NotificationKind, account: String, transform: (PushNote) -> PushNote) {
        context.dataStore.edit { prefs ->
            val current = prefs[PUSH_NOTES]?.let { decodeOrNull(it, NotesSerializer) } ?: emptyMap()
            val key = noteKey(kind, account)
            prefs[PUSH_NOTES] = json.encodeToString(NotesSerializer, current + (key to transform(current[key] ?: PushNote())))
        }
    }

    // ── Blocked people ──────────────────────────────────────────────────────

    /** Whose comments and reminders each account hides (the authors' ids, by the account's name); only on this phone, as on iOS. */
    val blockedPeople: Flow<Map<String, List<String>>> = context.dataStore.data.map { prefs ->
        prefs[BLOCKED_PEOPLE]?.let { decodeOrNull(it, BlockedSerializer) } ?: emptyMap()
    }

    /** Their names, to let them in again one by one; missing for whoever was blocked before names were kept. */
    val blockedNames: Flow<Map<String, Map<String, String>>> = context.dataStore.data.map { prefs ->
        prefs[BLOCKED_NAMES]?.let { decodeOrNull(it, BlockedNamesSerializer) } ?: emptyMap()
    }

    suspend fun nameBlocked(account: String, names: Map<String, String>) {
        val key = account.lowercase()
        context.dataStore.edit { prefs ->
            val all = prefs[BLOCKED_NAMES]?.let { decodeOrNull(it, BlockedNamesSerializer) } ?: emptyMap()
            prefs[BLOCKED_NAMES] = json.encodeToString(BlockedNamesSerializer, all + (key to all[key].orEmpty() + names))
        }
    }

    suspend fun unblock(account: String, person: String) {
        val key = account.lowercase()
        context.dataStore.edit { prefs ->
            prefs[BLOCKED_PEOPLE]?.let { decodeOrNull(it, BlockedSerializer) }?.let { prefs[BLOCKED_PEOPLE] = json.encodeToString(BlockedSerializer, it + (key to it[key].orEmpty() - person)) }
            prefs[BLOCKED_NAMES]?.let { decodeOrNull(it, BlockedNamesSerializer) }?.let { prefs[BLOCKED_NAMES] = json.encodeToString(BlockedNamesSerializer, it + (key to it[key].orEmpty() - person)) }
        }
    }

    suspend fun blockPerson(account: String, person: String) {
        val key = account.lowercase()
        context.dataStore.edit { prefs ->
            val all = prefs[BLOCKED_PEOPLE]?.let { decodeOrNull(it, BlockedSerializer) } ?: emptyMap()
            prefs[BLOCKED_PEOPLE] = json.encodeToString(BlockedSerializer, all + (key to (all[key].orEmpty() + person).distinct()))
        }
    }

    /**
     * The reminders of the people [account] has blocked, as last read: the server doesn't know who is
     * blocked and pushes them all the same, with nothing in them that says whose they are.
     */
    suspend fun setHiddenReminders(account: String, ids: List<String>) {
        val key = account.lowercase()
        context.dataStore.edit { prefs ->
            val all = prefs[HIDDEN_REMINDERS]?.let { decodeOrNull(it, BlockedSerializer) } ?: emptyMap()
            if (all[key].orEmpty() != ids) prefs[HIDDEN_REMINDERS] = json.encodeToString(BlockedSerializer, if (ids.isEmpty()) all - key else all + (key to ids))
        }
    }

    suspend fun isHiddenReminder(account: String, id: String): Boolean =
        context.dataStore.data.first()[HIDDEN_REMINDERS]?.let { decodeOrNull(it, BlockedSerializer) }?.get(account.lowercase()).orEmpty().contains(id)

    suspend fun unblockAll(account: String) {
        context.dataStore.edit { prefs ->
            prefs[BLOCKED_PEOPLE]?.let { decodeOrNull(it, BlockedSerializer) }?.let { prefs[BLOCKED_PEOPLE] = json.encodeToString(BlockedSerializer, it - account.lowercase()) }
            prefs[BLOCKED_NAMES]?.let { decodeOrNull(it, BlockedNamesSerializer) }?.let { prefs[BLOCKED_NAMES] = json.encodeToString(BlockedNamesSerializer, it - account.lowercase()) }
        }
    }

    /** The account left this phone: nothing of what it saw or chose stays. */
    suspend fun forgetAccount(account: String) {
        val key = account.lowercase()
        context.dataStore.edit { prefs ->
            NotificationKind.entries.filter { it != NotificationKind.News }.forEach { prefs.remove(seenKey(it, account)) }
            prefs[NOTIFY_CHOICES]?.let { decodeOrNull(it, ChoicesSerializer) }?.let { prefs[NOTIFY_CHOICES] = json.encodeToString(ChoicesSerializer, it - key) }
            prefs[BACKGROUND_ANSWERS]?.let { decodeOrNull(it, AnswersSerializer) }?.let { prefs[BACKGROUND_ANSWERS] = json.encodeToString(AnswersSerializer, it - key) }
            prefs[CHECK_STATES]?.let { decodeOrNull(it, CheckStatesSerializer) }?.let { prefs[CHECK_STATES] = json.encodeToString(CheckStatesSerializer, it - key) }
            prefs[PUSH_ADDRESSES]?.let { decodeOrNull(it, AddressesSerializer) }?.let { prefs[PUSH_ADDRESSES] = json.encodeToString(AddressesSerializer, it - key) }
            prefs[PUSH_NOTES]?.let { decodeOrNull(it, NotesSerializer) }?.let { notes -> prefs[PUSH_NOTES] = json.encodeToString(NotesSerializer, notes.filterKeys { !it.endsWith("|$key") }) }
            prefs[BLOCKED_PEOPLE]?.let { decodeOrNull(it, BlockedSerializer) }?.let { prefs[BLOCKED_PEOPLE] = json.encodeToString(BlockedSerializer, it - key) }
            prefs[BLOCKED_NAMES]?.let { decodeOrNull(it, BlockedNamesSerializer) }?.let { prefs[BLOCKED_NAMES] = json.encodeToString(BlockedNamesSerializer, it - key) }
            prefs[HIDDEN_REMINDERS]?.let { decodeOrNull(it, BlockedSerializer) }?.let { prefs[HIDDEN_REMINDERS] = json.encodeToString(BlockedSerializer, it - key) }
        }
    }

    // ── Gesehene Admin-Popups ("id:revision" → letzter Slot + Anzahl) ─────────
    // Gerätelokal, wie auf der Website (localStorage). Eine neue Revision ("allen erneut
    // anzeigen" im Admin) ergibt einen neuen Schlüssel und damit ein ungesehenes Popup.

    val popupsSeen: Flow<Map<String, PopupSeenEntry>> = context.dataStore.data.map { prefs ->
        prefs[POPUPS_SEEN]?.let { decodeOrNull(it, MapStringPopupSeenSerializer) } ?: emptyMap()
    }

    /** Lesen und Schreiben in einer Transaktion — zwei schnell hintereinander gezeigte Popups
     * dürfen sich ihren Eintrag nicht gegenseitig überschreiben. */
    suspend fun updatePopupsSeen(transform: (Map<String, PopupSeenEntry>) -> Map<String, PopupSeenEntry>) {
        context.dataStore.edit { prefs ->
            val current = prefs[POPUPS_SEEN]?.let { decodeOrNull(it, MapStringPopupSeenSerializer) } ?: emptyMap()
            prefs[POPUPS_SEEN] = json.encodeToString(MapStringPopupSeenSerializer, transform(current))
        }
    }

    // ── Update-Hinweis "Morgen" (Epoch-ms, bis wann nicht automatisch gefragt wird) ──

    val updateSnoozedUntil: Flow<Long> = context.dataStore.data.map { it[UPDATE_SNOOZED_UNTIL] ?: 0L }

    suspend fun setUpdateSnoozedUntil(epochMillis: Long) {
        context.dataStore.edit { it[UPDATE_SNOOZED_UNTIL] = epochMillis }
    }

    // ── Benachrichtigungs-Berechtigung bereits angefragt? ──────────────────

    val notifAsked: Flow<Boolean> = context.dataStore.data.map { it[NOTIF_ASKED] ?: false }

    suspend fun setNotifAsked(value: Boolean) {
        context.dataStore.edit { it[NOTIF_ASKED] = value }
    }

    // ── Alles löschen ────────────────────────────────────────────────────────

    /** Entfernt jeden Preference-Key mit dem `pokyh_`-Präfix — keine hartkodierte Liste. */
    // ── Noten: the subjects' order ──────────────────────────────────────────

    /** The order picked for the subjects on Noten (a [dev.plattnericus.pokyh.ui.grades.GradesViewModel.SortMode] name). */
    val gradesSort: Flow<String?> = context.dataStore.data.map { it[GRADES_SORT] }

    suspend fun setGradesSort(value: String) {
        context.dataStore.edit { it[GRADES_SORT] = value }
    }

    suspend fun clearAll() {
        context.dataStore.edit { prefs ->
            val toRemove = prefs.asMap().keys.filter { it.name.startsWith(KEY_PREFIX) }
            toRemove.forEach { prefs.remove(it) }
        }
    }

    private fun <T> decodeOrNull(raw: String, serializer: KSerializer<T>): T? = try {
        json.decodeFromString(serializer, raw)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

private val SavedAccountsSerializer = ListSerializer(SavedAccount.serializer())

@kotlinx.serialization.Serializable
data class PopupSeenEntry(val slot: Int, val count: Int, val at: Long)

private val MapStringPopupSeenSerializer = MapSerializer(serializer<String>(), PopupSeenEntry.serializer())
private val ListStringSerializer = ListSerializer(serializer<String>())
private val BlockedSerializer = MapSerializer(serializer<String>(), ListStringSerializer)
private val BlockedNamesSerializer = MapSerializer(serializer<String>(), MapSerializer(serializer<String>(), serializer<String>()))
private val MapStringBooleanSerializer = MapSerializer(serializer<String>(), serializer<Boolean>())
private val AnswersSerializer = MapSerializer(serializer<String>(), BackgroundAnswer.serializer())
private val ChoicesSerializer = MapSerializer(serializer<String>(), MapStringBooleanSerializer)
private val CheckStatesSerializer = MapSerializer(serializer<String>(), CheckState.serializer())
private val AddressesSerializer = MapSerializer(serializer<String>(), PushAddress.serializer())
private val NotesSerializer = MapSerializer(serializer<String>(), PushNote.serializer())
private val SetStringSerializer = SetSerializer(serializer<String>())

/** Port of `GradeDraft` (GradeMath.swift) — local "what-if" grades per lesson (lessonId), kept
 * out of `data.model` since it's calculator-scratch state, not a WebUntis/backend domain model. */
@kotlinx.serialization.Serializable
data class GradeDraftEntry(
    val removedTeacherGradeIds: List<Long> = emptyList(),
    val customGrades: List<Double> = emptyList(),
) {
    val isEmpty: Boolean get() = removedTeacherGradeIds.isEmpty() && customGrades.isEmpty()
}

private val MapIntGradeDraftSerializer = MapSerializer(serializer<Int>(), GradeDraftEntry.serializer())
