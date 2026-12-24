package dev.plattnericus.pokyh.debug

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationManagerCompat
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.notifications.NoticeText
import dev.plattnericus.pokyh.core.notifications.NoticeTexts
import dev.plattnericus.pokyh.core.notifications.NotificationKind
import dev.plattnericus.pokyh.core.notifications.NotificationRoute
import dev.plattnericus.pokyh.core.notifications.PokyhNotifications
import dev.plattnericus.pokyh.core.util.toYyyyMMdd
import java.time.LocalDate
import kotlin.concurrent.thread
import kotlinx.datetime.toKotlinLocalDate

/**
 * Debug builds only: every notification at once, with made-up names, to look at them on a phone.
 * adb shell am start -n …/dev.plattnericus.pokyh.debug.NoticeSamplesActivity
 */
class NoticeSamplesActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val allowed = Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (allowed) showAll() else requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) showAll() else finish()
    }

    private fun samples(): List<Pair<NotificationKind, NoticeText>> {
        val t = NoticeTexts(I18n.s.notify, I18n.lang.value)
        val tomorrow = LocalDate.now().plusDays(1).toKotlinLocalDate().toYyyyMMdd()
        return listOf(
            NotificationKind.News to t.news(listOf("Schulfest am Freitag")),
            NotificationKind.Likes to t.likes(3, ""),
            NotificationKind.Comments to t.comment("Lena Hofer", "Mathetest", ""),
            NotificationKind.Cancellations to t.cancelled(listOf("Mathematik"), tomorrow, 800),
            NotificationKind.Reminders to t.reminder("Mathetest", "Kapitel 3 und 4", dayBefore = true),
            NotificationKind.Todos to t.todo("Referat abgeben", dayBefore = false),
            NotificationKind.Classreg to t.classreg(1),
            NotificationKind.Grades to t.grades(1, listOf("Mathematik")),
            NotificationKind.Messages to t.messages(1, listOf("Anna Berger")),
        )
    }

    // Asked for in onCreate.
    @android.annotation.SuppressLint("MissingPermission")
    private fun showAll() {
        val context = applicationContext
        val list = samples()
        thread {
            list.forEachIndexed { i, (kind, text) ->
                val tap = NotificationRoute.contentIntent(context, "sample$i".hashCode(), null)
                runCatching {
                    NotificationManagerCompat.from(context).notify("sample", i, PokyhNotifications.build(context, PokyhNotifications.channel(kind), text, null, tap))
                }
                // The system drops notifications that come all at the same moment.
                Thread.sleep(250)
            }
        }
        finish()
    }
}
