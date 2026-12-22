package dev.plattnericus.pokyh.core.shortcuts

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.DrawableRes
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import dev.plattnericus.pokyh.R
import dev.plattnericus.pokyh.core.diagnostics.CrashLog
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.core.i18n.WidgetStrings
import dev.plattnericus.pokyh.core.notifications.NotificationRoute
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** The pages that open from outside the app: holding its icon, and tiles in the quick settings. */
enum class AppPage(val route: String, @param:DrawableRes val icon: Int, val title: (WidgetStrings) -> String) {
    Timetable(PokyhDestinations.TIMETABLE, R.drawable.ic_page_timetable, WidgetStrings::timetable),
    Grades(PokyhDestinations.GRADES, R.drawable.ic_page_grades, WidgetStrings::grades),
    Messages(PokyhDestinations.MESSAGES, R.drawable.ic_page_messages, WidgetStrings::messages),
    Mensa(PokyhDestinations.MENSA, R.drawable.ic_page_mensa, WidgetStrings::mensa),

    /** The camera that signs a computer in to the website. */
    Scan(NotificationRoute.SCAN, R.drawable.ic_page_scan, WidgetStrings::scan),
}

object AppShortcuts {
    /** Published now and again whenever the app's language changes; off the main thread, it is a call to the system. */
    fun follow(context: Context) {
        CoroutineScope(SupervisorJob() + Dispatchers.Default + CrashLog.background).launch {
            I18n.lang.collect { runCatching { publish(context) } }
        }
    }

    private fun publish(context: Context) {
        val most = ShortcutManagerCompat.getMaxShortcutCountPerActivity(context)
        ShortcutManagerCompat.setDynamicShortcuts(
            context,
            AppPage.entries.take(most).mapIndexed { i, page ->
                ShortcutInfoCompat.Builder(context, page.route)
                    .setShortLabel(page.title(I18n.s.widget))
                    .setIcon(IconCompat.createWithResource(context, page.icon))
                    .setIntent(NotificationRoute.intent(context, page.route))
                    .setRank(i)
                    .build()
            },
        )
    }
}

/** A tile opens its page; the phone asks to be unlocked first, then the app does. */
abstract class PageTile(private val page: AppPage) : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            label = page.title(I18n.s.widget)
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val intent = NotificationRoute.intent(this, page.route).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, page.route.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        } else {
            startActivityAndCollapse(intent)
        }
    }
}

class TimetableTile : PageTile(AppPage.Timetable)
class GradesTile : PageTile(AppPage.Grades)
class MessagesTile : PageTile(AppPage.Messages)
class MensaTile : PageTile(AppPage.Mensa)
class ScanTile : PageTile(AppPage.Scan)
