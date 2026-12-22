package dev.plattnericus.pokyh.ui.popups

import dev.plattnericus.pokyh.core.i18n.Lang
import dev.plattnericus.pokyh.data.model.ApiPopup
import dev.plattnericus.pokyh.data.model.ApiPopupText
import dev.plattnericus.pokyh.data.storage.PopupSeenEntry
import java.time.Instant

// The rules for announcement popups without storage or network, the same as on the website
// (pokyh-frontend/lib/popup-schedule.ts) and iOS (PokyhCore/Engagement/PopupSchedule.swift).

/**
 * The popups due right now, shown as one stack, which of them is on screen, and which have been
 * on screen for the minimum viewing time ([viewed], by "id:revision").
 */
data class PopupStack(
    val popups: List<ApiPopup> = emptyList(),
    val index: Int = 0,
    val viewed: Set<String> = emptySet(),
) {
    val current: ApiPopup? get() = popups.getOrNull(index)
    val isLast: Boolean get() = index >= popups.lastIndex

    /** One of the server's own is among them. */
    val hasAutomatic: Boolean get() = popups.any { it.automatic }

    /** The current popup hasn't been on screen long enough yet: no closing, no skipping ahead. */
    val locked: Boolean get() = current?.let { popupKey(it) !in viewed } ?: false

    /** Back is always allowed; forward only to viewed popups, or to the next one once unlocked. */
    fun canReach(i: Int): Boolean {
        if (i !in popups.indices || i == index) return false
        return i < index || popupKey(popups[i]) in viewed || (i == index + 1 && !locked)
    }

    /**
     * After asking again: new ones that are [due] join at the end, and the server's own follow it
     * at once, with their latest text, or gone when it no longer sends them. [live] null: there
     * was no answer; then only those go whose time has run out. An admin's stays until it is closed.
     */
    fun refreshed(live: List<ApiPopup>?, due: List<ApiPopup>, now: Long): PopupStack {
        val latest = live?.associateBy(::popupKey)
        val kept = popups.mapNotNull { p ->
            when {
                !p.automatic -> p
                latest != null -> latest[popupKey(p)]
                else -> p.takeUnless { PopupSchedule.ended(it, now) }
            }
        }
        val known = kept.map(::popupKey).toSet()
        val next = kept + due.filter { popupKey(it) !in known }.distinctBy(::popupKey)
        // The one in front stays in front; gone, the next one takes its place.
        val front = current?.let(::popupKey)
        val at = next.indexOfFirst { popupKey(it) == front }
        return copy(popups = next, index = if (at >= 0) at else index.coerceAtMost(next.lastIndex).coerceAtLeast(0))
    }
}

/** An edited popup with "show again" gets a new revision, and so counts as unseen. */
internal fun popupKey(p: ApiPopup) = "${p.id}:${p.revision}"

/** Title and content in the reader's language; as they came where there is only one. */
fun ApiPopup.textIn(lang: Lang): ApiPopupText =
    texts?.get(lang.code) ?: texts?.get(Lang.En.code) ?: ApiPopupText(title, html)

/**
 * The backend only filters by time window; whether a popup is due on this device is decided here:
 * the window is split into `showCount` equal slots and a popup is shown at most once per slot,
 * so "7× in 7 Tagen" is at most once a day. Missed slots are not caught up and nothing shows
 * after the window ends.
 */
internal object PopupSchedule {
    /** How often the open app asks what is due. */
    const val RECHECK_MS = 5 * 60 * 1000L

    /** While one of the server's own is up: how often it is asked whether that is over. */
    const val AUTOMATIC_RECHECK_MS = 60 * 1000L

    /** How often the open app looks whether one of the two is due. */
    const val TICK_MS = 15 * 1000L
    private const val PRUNE_AFTER_MS = 365L * 24 * 60 * 60 * 1000

    private fun parse(iso: String?): Long? = iso?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

    fun ended(p: ApiPopup, now: Long): Boolean = parse(p.endsAt)?.let { it <= now } ?: false

    fun currentSlot(p: ApiPopup, now: Long): Int? {
        if (ended(p, now)) return null
        val start = parse(p.startsAt)
        val slotMs = p.slotMs
        if (slotMs == null || slotMs <= 0 || start == null) return 0
        if (now < start) return null
        return ((now - start) / slotMs).coerceAtMost((p.showCount - 1).coerceAtLeast(0).toLong()).toInt()
    }

    fun isDue(p: ApiPopup, seen: Map<String, PopupSeenEntry>, now: Long): Boolean {
        val slot = currentSlot(p, now) ?: return false
        val entry = seen[popupKey(p)] ?: return true
        return entry.count < p.showCount && slot > entry.slot
    }

    /**
     * Spends the current slot of every popup that is still due. One already recorded for this
     * slot is left alone, so marking the one on screen again when the stack closes never
     * costs it a second showing.
     */
    fun withSeen(seen: Map<String, PopupSeenEntry>, popups: List<ApiPopup>, now: Long): Map<String, PopupSeenEntry> {
        val next = seen.filterValues { now - it.at < PRUNE_AFTER_MS }.toMutableMap()
        for (p in popups) {
            if (!isDue(p, next, now)) continue
            val slot = currentSlot(p, now) ?: continue
            next[popupKey(p)] = PopupSeenEntry(slot = slot, count = (next[popupKey(p)]?.count ?: 0) + 1, at = now)
        }
        return next
    }
}

/** What a link in a popup may open: a page or a mail. Never another app's own scheme. */
internal fun opensOutside(scheme: String?): Boolean = scheme?.lowercase() in setOf("http", "https", "mailto", "tel")
