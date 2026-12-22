package dev.plattnericus.pokyh.core.widgets

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** What the widgets show of their snapshots at a moment. Without Android, so tests can read it. */
object WidgetRules {
    /** After lunch the next menu is the one worth a glance (as on iOS). */
    const val LUNCH_OVER = 14

    private fun dayOf(epochMs: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()

    /** Today's lessons that aren't over. */
    fun lessonsToday(snapshot: TimetableSnapshot, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<LessonSnapshot> =
        snapshot.lessons.filter { it.endEpochMs > now && dayOf(it.startEpochMs, zone) == dayOf(now, zone) }.sortedBy { it.startEpochMs }

    /** The running lesson, or the next one of the day; cancelled ones don't count. */
    fun lessonNow(snapshot: TimetableSnapshot, now: Long, zone: ZoneId = ZoneId.systemDefault()): LessonSnapshot? =
        lessonsToday(snapshot, now, zone).firstOrNull { !it.isCancelled }

    /** Open to-dos, due first; the ones without a time after them. */
    fun openTodos(snapshot: TodosSnapshot): List<TodoSnapshot> =
        snapshot.todos.filterNot { it.done || it.id in snapshot.ticked }.sortedBy { it.dueEpochMs ?: Long.MAX_VALUE }

    /** Today's menu until lunch is over, then the next day's. */
    fun meal(snapshot: MenuSnapshot, now: LocalDateTime): MenuDaySnapshot? {
        val from = if (now.hour >= LUNCH_OVER) now.toLocalDate().plusDays(1) else now.toLocalDate()
        return snapshot.days.filter { it.dishes.isNotEmpty() && it.date >= from.toString() }.minByOrNull { it.date }
    }

    /**
     * The list as the server has it, with what was ticked off in the widget meanwhile: a tick
     * stays until the server knows it, or the to-do is gone.
     */
    fun withTicks(listed: List<TodoSnapshot>, before: TodosSnapshot, owner: String, now: Long): TodosSnapshot {
        val open = listed.filterNot { it.done }.mapTo(HashSet()) { it.id }
        val ticked = if (before.owner.equals(owner, ignoreCase = true)) before.ticked.filterTo(HashSet()) { it in open } else emptySet()
        return TodosSnapshot(now, owner, listed, ticked)
    }
}
