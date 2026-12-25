package dev.plattnericus.pokyh.core.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.os.bundleOf
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.plattnericus.pokyh.R
import dev.plattnericus.pokyh.core.checks.ClassregWatch
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.push.PushNews
import dev.plattnericus.pokyh.core.util.GradeEntryOrder
import dev.plattnericus.pokyh.core.util.SchoolDates
import dev.plattnericus.pokyh.core.util.todayLocalDate
import dev.plattnericus.pokyh.core.util.toYyyyMMdd
import dev.plattnericus.pokyh.data.model.ApiPopup
import dev.plattnericus.pokyh.data.model.ApiReminder
import dev.plattnericus.pokyh.data.model.ApiSocialItem
import dev.plattnericus.pokyh.data.model.ApiTodo
import dev.plattnericus.pokyh.data.model.ClassregEvent
import dev.plattnericus.pokyh.data.model.MessagePreview
import dev.plattnericus.pokyh.data.model.SubjectGrades
import dev.plattnericus.pokyh.data.model.TimetableEntry
import dev.plattnericus.pokyh.data.storage.PreferencesStore
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import dev.plattnericus.pokyh.ui.popups.popupKey
import dev.plattnericus.pokyh.ui.popups.textIn
import dev.plattnericus.pokyh.ui.reminders.parseRemindAt
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * What the phone tells about by itself, one system channel per kind. Everything here belongs to an
 * account: what it has seen, which kinds it wants, the alarms that wait and the notifications
 * themselves. An account's first look at a kind only takes stock.
 *
 * `discreet`: found without anyone looking, so it may light up a locked phone in front of others.
 * It says what kind of thing is new and from whom or where, never a grade or a subject line.
 */
@Singleton
class PokyhNotifications @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefsStore: PreferencesStore,
) {
    private val manager get() = context.getSystemService(NotificationManager::class.java)

    /** The channels, named in the app's language: called at start and after the language changed. */
    fun ensureChannels() {
        val old = manager.getNotificationChannel(OLD_CHANNEL)
        for (kind in NotificationKind.entries) {
            // Muted before there was a channel per kind stays muted.
            val importance = old?.importance ?: NotificationManager.IMPORTANCE_DEFAULT
            manager.createNotificationChannel(
                NotificationChannel(channel(kind), I18n.s.notify.title(kind), importance).apply { description = I18n.s.notify.hint(kind) },
            )
        }
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, I18n.s.settings.notifications, old?.importance ?: NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = I18n.s.system.channelInfo },
        )
        // Always there while a lesson runs, so it makes no sound.
        manager.createNotificationChannel(
            NotificationChannel(LESSON_CHANNEL, I18n.s.widget.lesson, NotificationManager.IMPORTANCE_LOW).apply {
                description = I18n.s.widget.lessonHint
                setShowBadge(false)
            },
        )
        if (old != null) manager.deleteNotificationChannel(OLD_CHANNEL)
    }

    private suspend fun wants(kind: NotificationKind, account: String) = prefsStore.wants(kind, account)

    // ── Checks ───────────────────────────────────────────────────────────────

    /** What the notification of a kind will be about; null when it stays as it is. */
    private class Waiting<T>(val items: List<T>, val ids: List<String>, val quiet: Boolean) {
        val only: T? get() = items.singleOrNull()
    }

    private suspend fun <T> waiting(kind: NotificationKind, account: String, listed: List<T>, seen: List<String>?, key: (T) -> String): Waiting<T>? {
        val told = takeTold(kind, account)
        if (!wants(kind, account)) return null
        return when (val plan = NoticeMerge.plan(listed.map(key), seen, shown(kind, account)?.ids, told)) {
            NoticeMerge.Plan.Leave -> null
            NoticeMerge.Plan.Cancel -> null.also { cancel(idFor(kind, account, BATCH)) }
            is NoticeMerge.Plan.Show -> {
                val ids = plan.ids.toHashSet()
                Waiting(listed.filter { key(it) in ids }, plan.ids, plan.quiet)
            }
        }
    }

    /** New unread messages. Returns the total unread count, which drives the badge in the app. */
    suspend fun checkInbox(messages: List<MessagePreview>, account: String, discreet: Boolean = false): Int {
        val kind = NotificationKind.Messages
        val unread = messages.filter { !it.isRead }
        val stored = prefsStore.seen(kind, account)
        waiting(kind, account, unread, stored) { it.id.toString() }?.let { w ->
            val names = w.items.map { it.senderName }
            val text = texts().messages(w.items.size, names)
            val only = w.only
            post(
                kind, account, w.ids, names,
                // Its subject only while the app is open.
                if (only == null || discreet || only.subject.isBlank()) text else text.copy(body = only.subject),
                if (only == null) PokyhDestinations.MESSAGES else PokyhDestinations.messageDetail(only.id, reply = true),
                quiet = w.quiet, number = unread.size,
            )
        }
        remember(kind, account, messages.map { it.id.toString() }, stored)
        // Read meanwhile (here, on another device, on the website): the notification goes.
        if (unread.isEmpty()) dismiss(kind, account)
        return unread.size
    }

    suspend fun checkGrades(subjects: List<SubjectGrades>, account: String) {
        GradeEntryOrder.observe(subjects)
        val kind = NotificationKind.Grades
        val marks = subjects.flatMap { s -> s.grades.filter { it.markDisplayValue > 0 }.map { s to it } }
        val stored = prefsStore.seen(kind, account)
        waiting(kind, account, marks, stored) { it.second.id.toString() }?.let { w ->
            val names = w.items.map { it.first.subjectName }
            val subject = w.items.map { it.first }.distinctBy { it.lessonId }.singleOrNull()
            post(
                kind, account, w.ids, names, texts().grades(w.items.size, names),
                if (subject == null) PokyhDestinations.GRADES else PokyhDestinations.gradeSubject(subject.lessonId, SchoolDates.currentSchoolYear),
                quiet = w.quiet,
            )
        }
        remember(kind, account, marks.map { it.second.id.toString() }, stored)
    }

    /** Lessons still to come; each cancellation speaks up once. */
    suspend fun checkTimetable(entries: List<TimetableEntry>, account: String) {
        val kind = NotificationKind.Cancellations
        val today = todayLocalDate().toYyyyMMdd()
        val cancelled = entries.filter { it.isCancelled && it.date >= today }
        fun key(e: TimetableEntry) = "${e.date}-${e.startTime}-${e.lessonId}"
        val stored = prefsStore.seen(kind, account)
        waiting(kind, account, cancelled, stored, ::key)?.let { w ->
            val names = w.items.map { it.subjectName }
            val first = w.items.first()
            post(kind, account, w.ids, names, texts().cancelled(names, first.date, first.startTime), PokyhDestinations.TIMETABLE, quiet = w.quiet)
        }
        remember(kind, account, cancelled.map(::key), stored)
    }

    /** Class register entries, new or changed. Only that there are some: what they say is read in the app. */
    suspend fun checkClassreg(entries: List<ClassregEvent>, account: String) {
        val kind = NotificationKind.Classreg
        val stored = prefsStore.seen(kind, account)
        val result = ClassregWatch.compare(stored, entries)
        val told = takeTold(kind, account)
        val before = shown(kind, account)
        if ((result.added > 0 || result.changed > 0) && wants(kind, account) && !(told && before == null)) {
            // Together with the ones still on the screen.
            val ids = before?.ids.orEmpty() + List(result.added) { NEW } + List(result.changed) { CHANGED }
            post(kind, account, ids, emptyList(), texts().classreg(ids.count { it == NEW }, ids.count { it == CHANGED }), PokyhDestinations.CLASSREG_EVENTS, quiet = told)
        }
        if (result.next != stored) prefsStore.setSeen(kind, account, result.next)
    }

    /** Comments, answers and hearts on the account's own posts. */
    suspend fun checkSocial(items: List<ApiSocialItem>, account: String, discreet: Boolean = false) {
        fun preview(i: ApiSocialItem) = if (discreet) "" else i.preview
        val (likes, comments) = items.partition { it.kind == "likes" }

        val storedComments = prefsStore.seen(NotificationKind.Comments, account)
        waiting(NotificationKind.Comments, account, comments, storedComments) { it.key }?.let { w ->
            val names = w.items.map { it.author.orEmpty() }
            val first = w.items.first()
            val text = w.only?.let { i -> texts().comment(i.author.orEmpty(), i.title.takeIf { _ -> i.kind != "reply" }, preview(i)) } ?: texts().comments(w.items.size, names)
            post(NotificationKind.Comments, account, w.ids, names, text, routeOf(first), quiet = w.quiet, comment = first.commentId)
        }
        remember(NotificationKind.Comments, account, comments.map { it.key }, storedComments)

        val storedLikes = prefsStore.seen(NotificationKind.Likes, account)
        val seenLikes = storedLikes.orEmpty().toHashSet()
        if (storedLikes != null && wants(NotificationKind.Likes, account)) {
            // Collected per comment already; the same comment's next hearts take the notice's place.
            for (i in likes.filter { it.key !in seenLikes }.take(LIKED)) {
                post(NotificationKind.Likes, account, listOf(i.key), emptyList(), texts().likes(i.count, preview(i)), routeOf(i), item = i.commentId, comment = i.commentId)
            }
        }
        remember(NotificationKind.Likes, account, likes.map { it.key }, storedLikes)
    }

    private fun routeOf(i: ApiSocialItem): String = when {
        i.reminderId != null -> PokyhDestinations.reminderDetail(i.reminderId)
        i.dishId != null -> PokyhDestinations.dishDetail(i.dishId)
        else -> PokyhDestinations.HOME
    }

    /** Announcements, which the app itself shows once it is open. [shown]: the ones it already did. */
    suspend fun checkNews(popups: List<ApiPopup>, shown: Set<String>, account: String) {
        // The server's own come and go with what is wrong right now: nothing to ring for.
        val lasting = popups.filter { !it.automatic }
        val kind = NotificationKind.News
        val stored = prefsStore.seen(kind, account)
        val fresh = lasting.filter { popupKey(it) !in shown }
        waiting(kind, account, fresh, stored, ::popupKey)?.let { w ->
            val titles = w.items.map { it.textIn(I18n.lang.value).title }
            post(kind, account, w.ids, titles, texts().news(titles, w.items.size), PokyhDestinations.HOME, quiet = w.quiet)
        }
        remember(NotificationKind.News, account, lasting.map(::popupKey), stored)
    }

    private suspend fun remember(kind: NotificationKind, account: String, listed: List<String>, stored: List<String>?) {
        val next = SeenList.next(listed, stored)
        if (next.toSet() != stored?.toSet()) prefsStore.setSeen(kind, account, next)
    }

    // ── From the server's push (core/push/PushInbox.kt) ──────────────────────

    /** [count] new ones, which the app could not look at itself just now: said without names, which the next look adds. */
    suspend fun postPushed(kind: NotificationKind, account: String, count: Int, changed: Boolean) {
        if (!wants(kind, account) || prefsStore.pushNote(kind, account).coversPush(kind, System.currentTimeMillis())) return
        val before = shown(kind, account)
        val all = before?.ids.orEmpty().size + count
        val (text, route) = when (kind) {
            NotificationKind.Messages -> texts().messages(all) to PokyhDestinations.MESSAGES
            NotificationKind.Grades -> texts().grades(all) to PokyhDestinations.GRADES
            NotificationKind.Classreg -> (if (changed && before == null) texts().classreg(0, count) else texts().classreg(all)) to PokyhDestinations.CLASSREG_EVENTS
            else -> return
        }
        prefsStore.updatePushNote(kind, account) { it.copy(toldAt = System.currentTimeMillis()) }
        post(kind, account, before?.ids.orEmpty(), before?.names.orEmpty(), text, route)
    }

    /** A to-do or class reminder is due, or is tomorrow. This phone's own alarm says so to the minute; the push is for one it hadn't heard of. */
    suspend fun postDue(due: PushNews.Due, account: String) {
        val kind = due.kind
        if (!wants(kind, account) || (due.dayBefore && !prefsStore.wantsDayBefore(account))) return
        if (kind == NotificationKind.Reminders && prefsStore.isHiddenReminder(account, due.id)) return
        val key = NoticeSchedule.key(kind, account, due.id, due.dayBefore)
        val alarms = context.getSystemService(AlarmManager::class.java)
        if (alarms != null && alarmSet(key)) {
            if (exact(alarms)) return
            // An inexact alarm may be a while: the push is now.
            cancelAlarm(alarms, key)
            prefsStore.updateScheduledNotices { it - key }
        }
        val todo = kind == NotificationKind.Todos
        val text = if (todo) texts().todo(due.title, due.dayBefore) else texts().reminder(due.title, due.body, due.dayBefore)
        val route = if (todo) PokyhDestinations.TODOS else PokyhDestinations.reminderDetail(due.id)
        show(tag(kind, account), key.hashCode(), channel(kind), text, whose(account), NotificationRoute.contentIntent(context, key.hashCode(), route, account), route = route)
    }

    /** A comment, hearts or an announcement, as the server worded it. */
    suspend fun postSaid(said: PushNews.Said, account: String) {
        val kind = said.kind
        if (!wants(kind, account)) return
        val stored = prefsStore.seen(kind, account)
        if (stored != null) {
            // Told about already: the app is open, or its own look was first.
            if (said.seen in stored) return
            prefsStore.setSeen(kind, account, listOf(said.seen) + stored)
        }
        val text = NoticeText(said.title, said.body)
        // The hearts of one comment take the place of its last ones, however many there are.
        if (kind == NotificationKind.Likes) return post(kind, account, listOf(said.seen), emptyList(), text, said.route, item = said.item, comment = said.comment)
        // Together with the ones still on the screen.
        val before = shown(kind, account)
        val ids = before?.ids.orEmpty() + said.seen
        val names = before?.names.orEmpty() + said.who
        val all = when {
            before == null -> text
            kind == NotificationKind.News -> texts().news(names, ids.size)
            else -> texts().comments(ids.size, names)
        }
        post(kind, account, ids, names, all, said.route, comment = said.comment)
    }

    /** POKYH's team to this account: no switch, as there is none for it anywhere. */
    suspend fun postTeam(team: PushNews.Team, account: String) = show(
        teamTag(account), team.tag.hashCode(), CHANNEL_ID, NoticeText(team.title, team.body), whose(account),
        NotificationRoute.contentIntent(context, "${team.tag}:$account".hashCode(), team.route, account), route = team.route,
    )

    /** The settings' "send test", through the server. */
    fun postPlain(title: String, body: String) = show("test", 0, CHANNEL_ID, NoticeText(title, body), null, NotificationRoute.contentIntent(context, 0, null))

    private suspend fun takeTold(kind: NotificationKind, account: String): Boolean {
        if (prefsStore.pushNote(kind, account).toldAt == null) return false
        prefsStore.updatePushNote(kind, account) { it.copy(toldAt = null) }
        return true
    }

    // ── To-dos and reminders: alarms, so they fire with the app closed ────────

    /** Those of blocked people stay quiet, here and when the server pushes them ([postDue]). */
    suspend fun scheduleReminders(reminders: List<ApiReminder>, account: String) {
        val blocked = prefsStore.blockedPeople.first()[account.lowercase()].orEmpty()
        val (hidden, wanted) = reminders.partition { it.createdBy in blocked }
        prefsStore.setHiddenReminders(account, hidden.map { it.id })
        schedule(
            NotificationKind.Reminders, account,
            wanted.mapNotNull { r -> parseRemindAt(r.remindAt)?.let { DueNotice(r.id, r.title, r.body, it.toEpochMilli()) } },
        )
    }

    /** To-dos with a time; open ones only. */
    suspend fun scheduleTodos(todos: List<ApiTodo>, account: String) = schedule(
        NotificationKind.Todos, account,
        todos.filter { !it.done }.mapNotNull { t -> t.dueAt?.let(::parseRemindAt)?.let { DueNotice(t.id, t.title, at = it.toEpochMilli()) } },
    )

    /** The account's whole list of [kind]: what is no longer in it, or no longer wanted, stops waiting. */
    private suspend fun schedule(kind: NotificationKind, account: String, notices: List<DueNotice>) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        cancelOldAlarms(alarmManager)
        val on = wants(kind, account)
        val fresh = NoticeSchedule.alarms(kind, account, notices, due = on, ahead = on && prefsStore.wantsDayBefore(account), now = System.currentTimeMillis())
        val mine = NoticeSchedule.prefix(kind, account)
        val keys = fresh.mapTo(HashSet()) { it.key }
        prefsStore.scheduledNotices.first().filter { it.startsWith(mine) && it !in keys }.forEach { cancelAlarm(alarmManager, it) }

        val exact = exact(alarmManager)
        val set = fresh.filter { alarm ->
            val pending = alarmIntent(alarm, kind, account)
            // One at a time, and an exact alarm the phone refuses (Honor and Huawei cap and police
            // them beyond what Android does) falls back to an inexact one: a few minutes late, not
            // an app that crashes after signing in.
            runCatching {
                if (exact) alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.at, pending)
                else alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.at, pending)
            }.recoverCatching {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.at, pending)
            }.isSuccess
        }.map { it.key }
        prefsStore.updateScheduledNotices { all -> all.filterNotTo(HashSet()) { it.startsWith(mine) } + set }
    }

    private fun exact(alarmManager: AlarmManager) = Build.VERSION.SDK_INT < 31 || runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)

    /** Handed to the system since the phone was started (it forgets them then). */
    private fun alarmSet(key: String) =
        PendingIntent.getBroadcast(context, key.hashCode(), alarmIntent(key), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) != null

    private suspend fun cancelAlarms(prefixes: List<String>) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        fun gone(key: String) = prefixes.any(key::startsWith)
        prefsStore.scheduledNotices.first().filter(::gone).forEach { cancelAlarm(alarmManager, it) }
        prefsStore.updateScheduledNotices { all -> all.filterNotTo(HashSet(), ::gone) }
    }

    private fun cancelAlarm(alarmManager: AlarmManager, key: String) {
        val pending = PendingIntent.getBroadcast(
            context, key.hashCode(), alarmIntent(key), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        alarmManager.cancel(pending)
        pending.cancel()
    }

    /** The key as the intent's data, so two alarms never count as the same one. */
    private fun alarmIntent(key: String) =
        Intent(context, ReminderAlarmReceiver::class.java).setData(Uri.fromParts("pokyh-notice", key, null))

    private suspend fun alarmIntent(alarm: NoticeSchedule.Alarm, kind: NotificationKind, account: String): PendingIntent {
        val n = alarm.notice
        val todo = kind == NotificationKind.Todos
        val text = if (todo) texts().todo(n.title, alarm.dayBefore) else texts().reminder(n.title, n.body, alarm.dayBefore)
        val intent = alarmIntent(alarm.key).apply {
            putExtra(ReminderAlarmReceiver.EXTRA_TITLE, text.title)
            putExtra(ReminderAlarmReceiver.EXTRA_BODY, text.body)
            putExtra(ReminderAlarmReceiver.EXTRA_TAG, tag(kind, account))
            putExtra(ReminderAlarmReceiver.EXTRA_NOTIF_ID, alarm.key.hashCode())
            putExtra(ReminderAlarmReceiver.EXTRA_CHANNEL, channel(kind))
            putExtra(ReminderAlarmReceiver.EXTRA_WHOSE, whose(account))
            putExtra(NotificationRoute.EXTRA_ROUTE, if (todo) PokyhDestinations.TODOS else PokyhDestinations.reminderDetail(n.id))
            putExtra(NotificationRoute.EXTRA_ACCOUNT, account)
        }
        return PendingIntent.getBroadcast(context, alarm.key.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Alarms set by a version that named them differently would ring a second time. */
    private suspend fun cancelOldAlarms(alarmManager: AlarmManager) {
        for (id in prefsStore.takeOldReminderAlarms()) runCatching {
            PendingIntent.getBroadcast(
                context, id.hashCode(), Intent(context, ReminderAlarmReceiver::class.java), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )?.let {
                alarmManager.cancel(it)
                it.cancel()
            }
        }
    }

    // ── A switch was changed, an account left ────────────────────────────────

    /** Switched off, what waits of the kind goes; switched on, the next look only takes stock. */
    suspend fun choiceChanged(kind: NotificationKind, account: String, on: Boolean) {
        if (!on) {
            cancelAlarms(listOf(NoticeSchedule.prefix(kind, account)))
            dismiss(kind, account)
        } else if (kind != NotificationKind.Messages) {
            // The inbox is read either way, so its list is never behind.
            prefsStore.forgetSeen(kind, account)
        }
    }

    /** Signed out or removed: nothing of the account stays waiting or shown. */
    suspend fun forget(account: String) {
        cancelAlarms(NotificationKind.entries.map { NoticeSchedule.prefix(it, account) })
        NotificationKind.entries.forEach { dismiss(it, account) }
    }

    // ── Taking notifications back ────────────────────────────────────────────

    /** The message is open: its notification goes, or tells of the others that still wait. */
    fun dismissMessage(id: Int, account: String) {
        val kind = NotificationKind.Messages
        val shown = shown(kind, account) ?: return
        val at = shown.ids.indexOf(id.toString()).takeIf { it >= 0 } ?: return
        val ids = shown.ids.filterIndexed { i, _ -> i != at }
        val names = shown.names.filterIndexed { i, _ -> i != at }
        val (tag, number) = idFor(kind, account, BATCH)
        if (ids.isEmpty()) return cancel(tag to number)
        val route = ids.singleOrNull()?.toIntOrNull()?.let { PokyhDestinations.messageDetail(it, reply = true) } ?: PokyhDestinations.MESSAGES
        val tap = NotificationRoute.contentIntent(context, "$tag:${ids.singleOrNull() ?: BATCH}".hashCode(), route, account)
        show(tag, number, channel(kind), texts().messages(ids.size, names), shown.whose, tap, ids.size, quiet = true, ids = ids, names = names, route = route)
    }

    /** [page] is on the screen (NoticePages): the notifications about what it shows go. */
    fun pageOpened(page: String, account: String) {
        val kinds = NotificationKind.entries.associateBy { tag(it, account) }
        runCatching {
            manager.activeNotifications
                .filter { it.tag in kinds || it.tag == teamTag(account) }
                .filter { NoticePages.clears(page, kinds[it.tag], it.notification.extras.getString(EXTRA_PAGE)) }
                .forEach { manager.cancel(it.tag, it.id) }
        }
    }

    private fun dismiss(kind: NotificationKind, account: String) {
        runCatching { manager.activeNotifications.filter { it.tag == tag(kind, account) }.forEach { manager.cancel(it.tag, it.id) } }
    }

    private fun cancel(id: Pair<String, Int>) {
        runCatching { NotificationManagerCompat.from(context).cancel(id.first, id.second) }
    }

    // ── Posting ──────────────────────────────────────────────────────────────

    /** "Send test" in the settings. */
    fun postTest() {
        postPlain(I18n.s.notify.testTitle, I18n.s.notify.testBody)
    }

    /** An account's checks in the background stopped until the person does something. */
    suspend fun postChecksStopped(account: String) {
        show(
            "checks:${account.lowercase()}", 0, CHANNEL_ID, NoticeText(I18n.s.notify.checks, I18n.s.notify.refused), whose(account),
            NotificationRoute.contentIntent(context, "checks:$account".hashCode(), null, account),
        )
    }

    /** [ids], [names]: what it is about, kept in the notification itself, so the next one can take it in. */
    private suspend fun post(
        kind: NotificationKind, account: String, ids: List<String>, names: List<String>, text: NoticeText, route: String,
        quiet: Boolean = false, number: Int = 0, item: String = BATCH, comment: String? = null,
    ) {
        val (tag, id) = idFor(kind, account, item)
        val tap = NotificationRoute.contentIntent(context, "$tag:${ids.singleOrNull() ?: item}".hashCode(), route, account, comment)
        show(tag, id, channel(kind), text, whose(account), tap, number, quiet, ids, names, route)
        if (!quiet) prefsStore.updatePushNote(kind, account) { it.copy(rangAt = System.currentTimeMillis()) }
    }

    private class Shown(val ids: List<String>, val names: List<String>, val whose: String?)

    /** The kind's notification while it is on the screen; null once it was swiped away or tapped. */
    private fun shown(kind: NotificationKind, account: String): Shown? {
        val (tag, id) = idFor(kind, account, BATCH)
        val active = runCatching { manager.activeNotifications.firstOrNull { it.tag == tag && it.id == id } }.getOrNull() ?: return null
        val extras = active.notification.extras
        return Shown(
            extras.getStringArrayList(EXTRA_IDS).orEmpty(), extras.getStringArrayList(EXTRA_NAMES).orEmpty(),
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
        )
    }

    /** Whose notification it is, said only when the phone has several accounts. */
    private suspend fun whose(account: String): String? {
        val saved = prefsStore.accounts.first()
        return if (saved.size > 1) saved.firstOrNull { it.username.equals(account, ignoreCase = true) }?.title else null
    }

    private fun tag(kind: NotificationKind, account: String) = "${kind.wire}:${account.lowercase()}"

    private fun teamTag(account: String) = "team:${account.lowercase()}"

    private fun idFor(kind: NotificationKind, account: String, item: String): Pair<String, Int> = tag(kind, account) to item.hashCode()

    private fun show(
        tag: String, id: Int, channel: String, text: NoticeText, whose: String?, tap: PendingIntent, number: Int = 0,
        quiet: Boolean = false, ids: List<String> = emptyList(), names: List<String> = emptyList(), route: String? = null,
    ) {
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        ) return
        val notification = build(context, channel, text, whose, tap, number, quiet, bundleOf(EXTRA_IDS to ArrayList(ids), EXTRA_NAMES to ArrayList(names), EXTRA_PAGE to route))
        // One the system refuses (a full shade, a vendor's own rules) is skipped.
        runCatching { NotificationManagerCompat.from(context).notify(tag, id, notification) }
            .onFailure { android.util.Log.w("POKYH", "Notification not posted", it) }
    }

    private fun texts() = NoticeTexts(I18n.s.notify, I18n.lang.value)

    companion object {
        /** How every one of them looks, the alarms' included (ReminderAlarmReceiver). */
        fun build(
            context: Context, channel: String, text: NoticeText, whose: String?, tap: PendingIntent, number: Int = 0,
            quiet: Boolean = false, about: Bundle = Bundle.EMPTY,
        ): Notification =
            NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(BRAND_ACCENT)
                .setContentTitle(text.title)
                .setContentText(text.body)
                .setSubText(whose)
                // Long bodies are cut to one line in the collapsed shade; expanded, the whole text shows.
                .setStyle(NotificationCompat.BigTextStyle().bigText(text.body))
                .setContentIntent(tap)
                .setAutoCancel(true)
                // One that takes the place of the last rings again, unless nothing new came.
                .setOnlyAlertOnce(quiet)
                .addExtras(about)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(category(channel))
                .apply {
                    if (number > 0) {
                        setNumber(number)
                        setBadgeIconType(NotificationCompat.BADGE_ICON_SMALL)
                    }
                }
                .build()

        /** For what is about the app itself. */
        const val CHANNEL_ID = "pokyh_app"

        /** The running lesson (core/live/LessonNotice.kt). */
        const val LESSON_CHANNEL = "pokyh_lesson"

        /** The one channel for everything, before each kind had its own. */
        private const val OLD_CHANNEL = "pokyh_general"
        private const val BATCH = "batch"
        private const val EXTRA_IDS = "pokyh_ids"
        private const val EXTRA_NAMES = "pokyh_names"

        /** Where it leads: opened by hand, that page takes it away too. */
        const val EXTRA_PAGE = "pokyh_page"

        // A class register entry says nothing about itself, not even which one it is.
        private const val NEW = "new"
        private const val CHANGED = "changed"

        /** At most this many comments with new hearts at once. */
        private const val LIKED = 3

        fun channel(kind: NotificationKind) = "pokyh_${kind.wire}"

        /** What the system may take it for, such as in "do not disturb" or on a watch. */
        private fun category(channel: String): String? = when (channel) {
            channel(NotificationKind.Messages) -> NotificationCompat.CATEGORY_MESSAGE
            channel(NotificationKind.Todos), channel(NotificationKind.Reminders) -> NotificationCompat.CATEGORY_REMINDER
            channel(NotificationKind.Cancellations) -> NotificationCompat.CATEGORY_EVENT
            channel(NotificationKind.Comments), channel(NotificationKind.Likes) -> NotificationCompat.CATEGORY_SOCIAL
            else -> null
        }

        /** The brand's accent as an ARGB int: this class is framework-side and doesn't depend on the Compose theme. */
        const val BRAND_ACCENT = 0xFF6366F1.toInt()
    }
}
