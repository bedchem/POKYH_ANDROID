package dev.plattnericus.pokyh.core.notifications

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.plattnericus.pokyh.R

/**
 * Shows one to-do's or reminder's notification when its alarm ([PokyhNotifications.scheduleReminders])
 * goes off. No dependencies: the alarm can wake a cold process, and the intent's extras hold all it
 * takes. [dev.plattnericus.pokyh.PokyhApplication.onCreate] has run by then, so the channels exist.
 */
class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() } ?: return
        val body = intent.getStringExtra(EXTRA_BODY) ?: ""
        val id = intent.getIntExtra(EXTRA_NOTIF_ID, 0)
        // Tapped, it opens what it is about, in its account (after the lock screen when locked).
        val route = intent.getStringExtra(NotificationRoute.EXTRA_ROUTE)
        val account = intent.getStringExtra(NotificationRoute.EXTRA_ACCOUNT)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val channel = intent.getStringExtra(EXTRA_CHANNEL) ?: PokyhNotifications.channel(NotificationKind.Reminders)
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(PokyhNotifications.BRAND_ACCENT)
            .setContentTitle(title)
            .setContentText(body)
            .setSubText(intent.getStringExtra(EXTRA_WHOSE))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(NotificationRoute.contentIntent(context, id, route, account))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        // A refused notification is a missed reminder, not a crash in the background.
        runCatching { NotificationManagerCompat.from(context).notify(intent.getStringExtra(EXTRA_TAG), id, notification) }
    }

    companion object {
        const val EXTRA_TITLE = "title"
        const val EXTRA_BODY = "body"
        const val EXTRA_TAG = "tag"
        const val EXTRA_NOTIF_ID = "notif_id"
        const val EXTRA_CHANNEL = "channel"

        /** The account's name, when the phone has several. */
        const val EXTRA_WHOSE = "whose"
    }
}
