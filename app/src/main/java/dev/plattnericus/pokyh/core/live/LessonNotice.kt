package dev.plattnericus.pokyh.core.live

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.plattnericus.pokyh.R
import dev.plattnericus.pokyh.core.diagnostics.CrashLog
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.notifications.NotificationRoute
import dev.plattnericus.pokyh.core.notifications.PokyhNotifications
import dev.plattnericus.pokyh.core.widgets.TimetableSnapshot
import dev.plattnericus.pokyh.core.widgets.WidgetRules
import dev.plattnericus.pokyh.core.widgets.widgetGraph
import dev.plattnericus.pokyh.data.storage.PreferencesStore
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The running or next lesson as a silent notification that counts down by itself, what iOS shows
 * on the Lock Screen as a Live Activity (LiveActivityManager). Off until it is switched on. It is
 * drawn from the stored timetable and moves on at each lesson's start and end.
 */
@Singleton
class LessonNotice @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefsStore: PreferencesStore,
) {
    suspend fun refresh(timetable: TimetableSnapshot, now: Long = System.currentTimeMillis()) {
        val lesson = if (prefsStore.lessonNotice.first()) WidgetRules.lessonNow(timetable, now) else null
        if (lesson == null) {
            NotificationManagerCompat.from(context).cancel(TAG, 0)
            again(null)
            return
        }
        val running = lesson.startEpochMs <= now
        val until = if (running) lesson.endEpochMs else lesson.startEpochMs
        // Before the first lesson of the day it waits until that is near.
        if (!running && until - now > AHEAD_MS) {
            NotificationManagerCompat.from(context).cancel(TAG, 0)
            again(until - AHEAD_MS)
            return
        }
        val t = I18n.s
        val name = lesson.subject.ifEmpty { t.system.widgetEvent }
        val notification = NotificationCompat.Builder(context, PokyhNotifications.LESSON_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(PokyhNotifications.BRAND_ACCENT)
            .setContentTitle("${if (running) t.widget.now else t.widget.next}: $name")
            .setContentText(listOf(lesson.room, lesson.teacher).filter { it.isNotEmpty() }.joinToString(" · "))
            .setWhen(until)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setShowWhen(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setRequestPromotedOngoing(true)
            // Should the alarm for the next one come late, this one doesn't count below zero.
            .setTimeoutAfter(until - now + GRACE_MS)
            .setContentIntent(NotificationRoute.contentIntent(context, TAG.hashCode(), PokyhDestinations.TIMETABLE))
            .build()
        // Notifications may be switched off for the app: then there is nothing to show.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) NotificationManagerCompat.from(context).notify(TAG, 0, notification)
        again(until)
    }

    /** Looks again at [at]; null: not any more. */
    private fun again(at: Long?) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = PendingIntent.getBroadcast(
            context, TAG.hashCode(), Intent(context, LessonNoticeReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (at == null) alarms.cancel(pending) else runCatching { alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at + 500, pending) }
    }

    private companion object {
        const val TAG = "lesson"
        const val AHEAD_MS = 60 * 60_000L
        const val GRACE_MS = 60_000L
    }
}

/** A lesson started or ended: the notification moves on. */
class LessonNoticeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val done = goAsync()
        CoroutineScope(Dispatchers.Default + CrashLog.background).launch {
            try {
                // The lesson widgets as well: what they show just ended or began.
                context.widgetGraph().widgetDataBridge().redrawAll()
            } finally {
                done.finish()
            }
        }
    }
}
