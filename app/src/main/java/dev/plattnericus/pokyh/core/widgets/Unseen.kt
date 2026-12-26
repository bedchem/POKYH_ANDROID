package dev.plattnericus.pokyh.core.widgets

/**
 * What nobody sees while the app is on the screen, and is therefore done once it isn't: drawing the
 * home screen's widgets. Glance composes each of them on the main thread, a hundred milliseconds and
 * more on a slow phone, and the app reads everything they show in its first seconds: that is where the
 * app stuttered. Several changes to a widget become one.
 */
internal class Unseen<T> {
    private val waiting = LinkedHashSet<T>()
    private var appShown = false

    /** Those of [what] to be done at once: all without the app on the screen, else none, they wait for [hidden]. */
    @Synchronized
    fun due(what: Collection<T>): List<T> {
        if (!appShown) return what.distinct()
        waiting += what
        return emptyList()
    }

    /** Whether [what] has to wait for [hidden], and does from now on. */
    @Synchronized
    fun holds(what: T): Boolean {
        if (appShown) waiting += what
        return appShown
    }

    @Synchronized
    fun shown() {
        appShown = true
    }

    /** The app has left the screen: what waited for that, each once. */
    @Synchronized
    fun hidden(): List<T> {
        appShown = false
        return waiting.toList().also { waiting.clear() }
    }
}
