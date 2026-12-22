package dev.plattnericus.pokyh.core.notifications

import android.content.Intent
import android.net.Uri
import dev.plattnericus.pokyh.ui.navigation.PokyhDestinations
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A shared comment's link (https://www.pokyh.com/de/canteen/dish/<id>/?comment=…, …/reminders/
 * ?reminder=…&comment=…): opened on a phone with the app, it leads here instead of to the
 * website. The screen opens like a tapped notification's ([NotificationRoute]); the comment
 * waits until its thread is on screen.
 */
object SharedLink {
    private val ID = Regex("^[A-Za-z0-9_-]{1,200}$")

    private val _comment = MutableStateFlow<String?>(null)

    /** The comment to show, until its thread has. */
    val comment: StateFlow<String?> = _comment.asStateFlow()

    /** Takes the link out of the intent the activity was started (or brought back) with. */
    fun offer(intent: Intent?) {
        val uri = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data ?: return
        val route = routeOf(uri) ?: return
        // Only once: the activity keeps its intent, and a recreation must not open it again.
        intent.data = null
        _comment.value = uri.getQueryParameter("comment")?.takeIf(ID::matches)
        NotificationRoute.open(route)
    }

    /** The comment a tapped notification is about. */
    fun show(comment: String) {
        _comment.value = comment.takeIf(ID::matches)
    }

    /** The thread showed the comment. */
    fun consumed(id: String) {
        _comment.compareAndSet(id, null)
    }

    private fun routeOf(uri: Uri): String? {
        if (uri.scheme != "https" || uri.host?.lowercase()?.removePrefix("www.") != dev.plattnericus.pokyh.data.network.Config.Site.host) return null
        val path = uri.pathSegments
        return when {
            path.size == 4 && path[1] in setOf("canteen", "mensa") && path[2] == "dish" && ID.matches(path[3]) -> PokyhDestinations.dishDetail(path[3])
            path.size == 2 && path[1] == "reminders" ->
                uri.getQueryParameter("reminder")?.takeIf(ID::matches)?.let { PokyhDestinations.reminderDetail(it) } ?: PokyhDestinations.REMINDERS
            else -> null
        }
    }
}
