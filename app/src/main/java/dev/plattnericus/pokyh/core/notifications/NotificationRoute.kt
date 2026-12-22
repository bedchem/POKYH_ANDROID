package dev.plattnericus.pokyh.core.notifications

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import dev.plattnericus.pokyh.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Where a tapped notification leads. Every notification opens [MainActivity] with the route of
 * its screen as an extra (a new grade its subject, a message the message, a reminder the
 * reminder, a cancelled lesson the timetable); the activity hands the route here, and the
 * signed-in shell goes there as soon as it is on screen — after the lock screen when the app was
 * locked, or after starting when it wasn't running at all.
 */
object NotificationRoute {
    const val EXTRA_ROUTE = "pokyh_route"

    /** Not a screen: the camera for the website's sign-in code. */
    const val SCAN = "scan"

    /** The account the notification is about. */
    const val EXTRA_ACCOUNT = "pokyh_account"

    /** The comment to scroll to in the opened thread. */
    const val EXTRA_COMMENT = "pokyh_comment"

    private val _pending = MutableStateFlow<String?>(null)

    /** The screen a tapped notification asked for, until the shell has gone there. */
    val pending: StateFlow<String?> = _pending.asStateFlow()

    private val _account = MutableStateFlow<String?>(null)

    /** Whose it is; the lock screen opens this account first. Null: whichever is open. */
    val account: StateFlow<String?> = _account.asStateFlow()

    /** Takes the route out of the intent the activity was started (or brought back) with. */
    fun offer(intent: Intent?) {
        val route = intent?.getStringExtra(EXTRA_ROUTE)?.takeIf { it.isNotBlank() }
        val account = intent?.getStringExtra(EXTRA_ACCOUNT)?.takeIf { it.isNotBlank() }
        if (route == null && account == null) return
        intent?.getStringExtra(EXTRA_COMMENT)?.let(SharedLink::show)
        // Only once: the activity keeps its intent, and a recreation must not open it again.
        intent?.removeExtra(EXTRA_ROUTE)
        intent?.removeExtra(EXTRA_ACCOUNT)
        intent?.removeExtra(EXTRA_COMMENT)
        _account.value = account
        _pending.value = route
    }

    /** Asks the shell to go to [route], as a tapped notification does. */
    fun open(route: String) {
        _account.value = null
        _pending.value = route
    }

    /** The shell went to [route]. */
    fun consumed(route: String) {
        if (_pending.compareAndSet(route, null)) _account.value = null
    }

    /** [username] was opened: the account is settled, and a screen waiting in another one is off. */
    fun opened(username: String) {
        val wanted = _account.value ?: return
        _account.value = null
        if (!wanted.equals(username, ignoreCase = true)) _pending.value = null
    }

    /** Opens the app, at [route] when there is one: notifications, widgets, tiles and shortcuts. */
    fun intent(context: Context, route: String?, account: String? = null, comment: String? = null): Intent =
        Intent(Intent.ACTION_VIEW, null, context, MainActivity::class.java).apply {
            // The running app comes forward (onNewIntent) instead of a second one starting.
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (route != null) putExtra(EXTRA_ROUTE, route)
            if (account != null) putExtra(EXTRA_ACCOUNT, account)
            if (comment != null) putExtra(EXTRA_COMMENT, comment)
        }

    /** What a notification does when tapped. */
    fun contentIntent(context: Context, requestCode: Int, route: String?, account: String? = null, comment: String? = null): PendingIntent =
        PendingIntent.getActivity(context, requestCode, intent(context, route, account, comment), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}
