package dev.plattnericus.pokyh.core.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.plattnericus.pokyh.R
import dev.plattnericus.pokyh.core.checks.ClassregWatch
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.util.Fmt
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

    /**
     * New unread messages: one says itself, several come as one that takes the last one's place.
     * Returns the total unread count, which drives the badge in the app.
     */
    suspend fun checkInbox(messages: List<MessagePreview>, account: String, discreet: Boolean = false): Int {
        val unread = messages.filter { !it.isRead }
        val stored = prefsStore.seen(NotificationKind.Messages, account)
        val seen = stored.orEmpty().toHashSet()
        if (wants(NotificationKind.Messages, account)) {
            when (val plan = NotificationBatch.plan(unread.filter { it.id.toString() !in seen }, firstLook = stored == null)) {
                NotificationBatch.Plan.None -> Unit
                is NotificationBatch.Plan.One -> {
                    val m = plan.item
                    post(
                        NotificationKind.Messages, account, m.id.toString(), I18n.s.system.newMessage,
                        if (m.subject.isEmpty() || discreet) m.senderName else "${m.senderName}: ${m.subject}",
                        PokyhDestinations.messageDetail(m.id, reply = true), number = unread.size,
                    )
                }
                is NotificationBatch.Plan.Many -> {
                    val names = plan.first.map { it.senderName }.filter { it.isNotBlank() }.distinct()
                    post(
                        NotificationKind.Messages, account, BATCH, I18n.s.system.newMessages(plan.count),
                        I18n.s.notify.andMore(names.joinToString(", "), (plan.count - names.size).coerceAtLeast(0)),
                        PokyhDestinations.MESSAGES, number = unread.size,
                    )
                }
            }
        }
        remember(NotificationKind.Messages, account, messages.map { it.id.toString() }, stored)
        // Read meanwhile (here, on another device, on the website): their notifications go.
        if (unread.isEmpty()) dismiss(NotificationKind.Messages, account)
        else messages.filter { it.isRead }.forEach { cancel(idFor(NotificationKind.Messages, account, it.id.toString())) }
        return unread.size
    }

    suspend fun checkGrades(subjects: List<SubjectGrades>, account: String, discreet: Boolean = false) {
        GradeEntryOrder.observe(subjects)
        val marks = subjects.flatMap { s -> s.grades.filter { it.markDisplayValue > 0 }.map { s to it } }
        val stored = prefsStore.seen(NotificationKind.Grades, account)
        val seen = stored.orEmpty().toHashSet()
        if (wants(NotificationKind.Grades, account)) {
            when (val plan = NotificationBatch.plan(marks.filter { (_, g) -> g.id.toString() !in seen }, firstLook = stored == null)) {
                NotificationBatch.Plan.None -> Unit
                is NotificationBatch.Plan.One -> {
                    val (subject, grade) = plan.item
                    post(
                        NotificationKind.Grades, account, grade.id.toString(), I18n.s.system.newGrade,
                        if (discreet) subject.subjectName else "${subject.subjectName}: ${Fmt.num(grade.markDisplayValue)}",
                        PokyhDestinations.gradeSubject(subject.lessonId, SchoolDates.currentSchoolYear),
                    )
                }
                is NotificationBatch.Plan.Many -> post(
                    NotificationKind.Grades, account, BATCH, I18n.s.notify.newGrades(plan.count),
                    I18n.s.notify.andMore(plan.first.map { it.first.subjectName }.distinct().joinToString(", "), plan.count - plan.first.size),
                    PokyhDestinations.GRADES,
                )
            }
        }
        remember(NotificationKind.Grades, account, marks.map { it.second.id.toString() }, stored)
    }

    /** Lessons still to come; each cancellation speaks up once. */
    suspend fun checkTimetable(entries: List<TimetableEntry>, account: String) {
        val today = todayLocalDate().toYyyyMMdd()
        val cancelled = entries.filter { it.isCancelled && it.date >= today }
        fun key(e: TimetableEntry) = "${e.date}-${e.startTime}-${e.lessonId}"
        val stored = prefsStore.seen(NotificationKind.Cancellations, account)
        val seen = stored.orEmpty().toHashSet()
        if (wants(NotificationKind.Cancellations, account)) {
            when (val plan = NotificationBatch.plan(cancelled.filter { key(it) !in seen }, firstLook = stored == null)) {
                NotificationBatch.Plan.None -> Unit
                is NotificationBatch.Plan.One -> {
                    val e = plan.item
                    post(
                        NotificationKind.Cancellations, account, key(e), I18n.s.system.lessonCancelled,
                        I18n.s.system.cancelledBody(e.subjectName, Fmt.dateShort(e.date), Fmt.time(e.startTime)), PokyhDestinations.TIMETABLE,
                    )
                }
                is NotificationBatch.Plan.Many -> post(
                    NotificationKind.Cancellations, account, BATCH, I18n.s.notify.lessonsCancelled(plan.count),
                    I18n.s.notify.andMore(plan.first.map { it.subjectName }.distinct().joinToString(", "), plan.count - plan.first.size),
                    PokyhDestinations.TIMETABLE,
                )
            }
        }
        remember(NotificationKind.Cancellations, account, cancelled.map(::key), stored)
    }

    /** Class register entries, new or changed. Only that there are some: what they say is read in the app. */
    suspend fun checkClassreg(entries: List<ClassregEvent>, account: String) {
        val stored = prefsStore.seen(NotificationKind.Classreg, account)
        val result = ClassregWatch.compare(stored, entries)
        if ((result.added > 0 || result.changed > 0) && wants(NotificationKind.Classreg, account)) {
            val t = I18n.s.notify
            val title = when {
                result.added > 1 -> t.newClassregs(result.added)
                result.added == 1 -> t.newClassreg
                result.changed > 1 -> t.classregsChanged(result.changed)
                else -> t.classregChanged
            }
            post(NotificationKind.Classreg, account, BATCH, title, t.classregBody, PokyhDestinations.CLASSREG_EVENTS)
        }
        if (result.next != stored) prefsStore.setSeen(NotificationKind.Classreg, account, result.next)
    }

    /** Comments, answers and hearts on the account's own posts. */
    suspend fun checkSocial(items: List<ApiSocialItem>, account: String, discreet: Boolean = false) {
        val t = I18n.s.notify
        fun body(i: ApiSocialItem) = if (discreet || i.preview.isEmpty()) t.tapToOpen else i.preview
        val (likes, comments) = items.partition { it.kind == "likes" }

        val storedComments = prefsStore.seen(NotificationKind.Comments, account)
        val seenComments = storedComments.orEmpty().toHashSet()
        if (wants(NotificationKind.Comments, account)) {
            when (val plan = NotificationBatch.plan(comments.filter { it.key !in seenComments }, firstLook = storedComments == null)) {
                NotificationBatch.Plan.None -> Unit
                is NotificationBatch.Plan.One -> {
                    val i = plan.item
                    val who = i.author.orEmpty()
                    val title = if (i.kind == "reply") t.replied(who) else t.commented(who, i.title)
                    post(NotificationKind.Comments, account, i.commentId, title, body(i), routeOf(i), comment = i.commentId)
                }
                is NotificationBatch.Plan.Many -> {
                    val names = plan.first.mapNotNull { it.author?.takeIf(String::isNotBlank) }.distinct()
                    val first = plan.first.first()
                    post(
                        NotificationKind.Comments, account, BATCH, t.newComments(plan.count),
                        t.andMore(names.joinToString(", "), (plan.count - names.size).coerceAtLeast(0)), routeOf(first), comment = first.commentId,
                    )
                }
            }
        }
        remember(NotificationKind.Comments, account, comments.map { it.key }, storedComments)

        val storedLikes = prefsStore.seen(NotificationKind.Likes, account)
        val seenLikes = storedLikes.orEmpty().toHashSet()
        if (storedLikes != null && wants(NotificationKind.Likes, account)) {
            // Collected per comment already; the same comment's next hearts take the notice's place.
            for (i in likes.filter { it.key !in seenLikes }.take(NotificationBatch.NAMED)) {
                post(NotificationKind.Likes, account, i.commentId, t.liked(i.count), body(i), routeOf(i), comment = i.commentId)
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
        val stored = prefsStore.seen(NotificationKind.News, account)
        val seen = stored.orEmpty().toHashSet() + shown
        val fresh = lasting.filter { popupKey(it) !in seen }
        if (stored != null && fresh.isNotEmpty() && wants(NotificationKind.News, account)) {
            val titles = fresh.take(NotificationBatch.NAMED).map { it.textIn(I18n.lang.value).title }.filter { it.isNotBlank() }
            post(
                NotificationKind.News, account, BATCH, I18n.s.notify.newNews,
                if (titles.isEmpty()) I18n.s.notify.tapToOpen else I18n.s.notify.andMore(titles.joinToString(", "), (fresh.size - titles.size).coerceAtLeast(0)),
                PokyhDestinations.HOME,
            )
        }
        remember(NotificationKind.News, account, lasting.map(::popupKey), stored)
    }

    private suspend fun remember(kind: NotificationKind, account: String, listed: List<String>, stored: List<String>?) {
        val next = SeenList.next(listed, stored)
        if (next.toSet() != stored?.toSet()) prefsStore.setSeen(kind, account, next)
    }

    // ── To-dos and reminders: alarms, so they fire with the app closed ────────

    suspend fun scheduleReminders(reminders: List<ApiReminder>, account: String) = schedule(
        NotificationKind.Reminders, account,
        reminders.mapNotNull { r -> parseRemindAt(r.remindAt)?.let { DueNotice(r.id, r.title, r.body, it.toEpochMilli()) } },
    )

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
        val fresh = NoticeSchedule.alarms(kind, account, notices, due = on, ahead = on && prefsStore.dayBefore.first(), now = System.currentTimeMillis())
        val mine = NoticeSchedule.prefix(kind, account)
        val keys = fresh.mapTo(HashSet()) { it.key }
        prefsStore.scheduledNotices.first().filter { it.startsWith(mine) && it !in keys }.forEach { cancelAlarm(alarmManager, it) }

        val exact = Build.VERSION.SDK_INT < 31 || runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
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
        val t = I18n.s.notify
        val n = alarm.notice
        val todo = kind == NotificationKind.Todos
        val intent = alarmIntent(alarm.key).apply {
            putExtra(
                ReminderAlarmReceiver.EXTRA_TITLE,
                when {
                    todo -> if (alarm.dayBefore) t.todoDayBefore(n.title) else t.todoDue(n.title)
                    else -> if (alarm.dayBefore) t.reminderDayBefore(n.title) else n.title
                },
            )
            putExtra(ReminderAlarmReceiver.EXTRA_BODY, if (todo) t.tapToOpen else n.body.ifEmpty { t.classReminder })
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

    /** The message is open: its notification goes. */
    fun dismissMessage(id: Int, account: String) = cancel(idFor(NotificationKind.Messages, account, id.toString()))

    /** The grades were looked at (the Noten tab or a subject): the new-grade notifications go. */
    fun dismissGrades(account: String) = dismiss(NotificationKind.Grades, account)

    private fun dismiss(kind: NotificationKind, account: String) {
        runCatching { manager.activeNotifications.filter { it.tag == tag(kind, account) }.forEach { manager.cancel(it.tag, it.id) } }
    }

    private fun cancel(id: Pair<String, Int>) {
        runCatching { NotificationManagerCompat.from(context).cancel(id.first, id.second) }
    }

    // ── Posting ──────────────────────────────────────────────────────────────

    /** "Send test" in the settings. */
    fun postTest() {
        show("test", 0, CHANNEL_ID, I18n.s.notify.testTitle, I18n.s.notify.testBody, null, NotificationRoute.contentIntent(context, 0, null), 0)
    }

    /** An account's checks in the background stopped until the person does something. */
    suspend fun postChecksStopped(account: String) {
        show(
            "checks:${account.lowercase()}", 0, CHANNEL_ID, I18n.s.notify.checks, I18n.s.notify.refused, whose(account),
            NotificationRoute.contentIntent(context, "checks:$account".hashCode(), null, account), 0,
        )
    }

    private suspend fun post(
        kind: NotificationKind, account: String, item: String, title: String, body: String, route: String,
        number: Int = 0, comment: String? = null,
    ) {
        val (tag, id) = idFor(kind, account, item)
        val tap = NotificationRoute.contentIntent(context, "$tag:$item".hashCode(), route, account, comment)
        show(tag, id, channel(kind), title, body, whose(account), tap, number)
    }

    /** Whose notification it is, said only when the phone has several accounts. */
    private suspend fun whose(account: String): String? {
        val saved = prefsStore.accounts.first()
        return if (saved.size > 1) saved.firstOrNull { it.username.equals(account, ignoreCase = true) }?.title else null
    }

    private fun tag(kind: NotificationKind, account: String) = "${kind.wire}:${account.lowercase()}"

    private fun idFor(kind: NotificationKind, account: String, item: String): Pair<String, Int> = tag(kind, account) to item.hashCode()

    private fun show(tag: String, id: Int, channel: String, title: String, body: String, whose: String?, tap: PendingIntent, number: Int) {
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        ) return
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(BRAND_ACCENT)
            .setContentTitle(title)
            .setContentText(body)
            .setSubText(whose)
            // Long bodies are cut to one line in the collapsed shade; expanded, the whole text shows.
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .apply {
                if (number > 0) {
                    setNumber(number)
                    setBadgeIconType(NotificationCompat.BADGE_ICON_SMALL)
                }
            }
            .build()
        // One the system refuses (a full shade, a vendor's own rules) is skipped.
        runCatching { NotificationManagerCompat.from(context).notify(tag, id, notification) }
            .onFailure { android.util.Log.w("POKYH", "Notification not posted", it) }
    }

    companion object {
        /** For what is about the app itself. */
        const val CHANNEL_ID = "pokyh_app"

        /** The running lesson (core/live/LessonNotice.kt). */
        const val LESSON_CHANNEL = "pokyh_lesson"

        /** The one channel for everything, before each kind had its own. */
        private const val OLD_CHANNEL = "pokyh_general"
        private const val BATCH = "batch"

        fun channel(kind: NotificationKind) = "pokyh_${kind.wire}"

        /** The brand's accent as an ARGB int: this class is framework-side and doesn't depend on the Compose theme. */
        const val BRAND_ACCENT = 0xFF6366F1.toInt()
    }
}
