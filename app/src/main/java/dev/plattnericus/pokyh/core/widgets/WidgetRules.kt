package dev.plattnericus.pokyh.core.widgets

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** What the widgets show of their snapshots at a moment. Without Android, so tests can read it. */
object WidgetRules {
    /** After lunch the next menu is the one worth a glance (as on iOS). */
    const val LUNCH_OVER = 14

    fun dayOf(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate = timeOf(epochMs, zone).toLocalDate()

    fun timeOf(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDateTime = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDateTime()

    fun sameDay(a: Long, b: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean = dayOf(a, zone) == dayOf(b, zone)

    /** Today's lessons that aren't over. */
    fun lessonsToday(snapshot: TimetableSnapshot, now: Long, zone: ZoneId = ZoneId.systemDefault()): List<LessonSnapshot> =
        snapshot.lessons.filter { it.endEpochMs > now && dayOf(it.startEpochMs, zone) == dayOf(now, zone) }.sortedBy { it.startEpochMs }

    /** The running lesson, or the next one of the day; cancelled ones don't count. */
    fun lessonNow(snapshot: TimetableSnapshot, now: Long, zone: ZoneId = ZoneId.systemDefault()): LessonSnapshot? =
        lessonsToday(snapshot, now, zone).firstOrNull { !it.isCancelled }

    /** The running lesson, or the next one on whatever day; cancelled ones don't count. */
    fun nextUp(snapshot: TimetableSnapshot, now: Long): LessonSnapshot? =
        snapshot.lessons.filter { it.endEpochMs > now && !it.isCancelled }.minByOrNull { it.startEpochMs }

    /** What follows [lesson] on its day, cancelled ones too. */
    fun after(snapshot: TimetableSnapshot, lesson: LessonSnapshot, zone: ZoneId = ZoneId.systemDefault()): List<LessonSnapshot> =
        snapshot.lessons.filter { it.startEpochMs >= lesson.endEpochMs && sameDay(it.startEpochMs, lesson.startEpochMs, zone) }.sortedBy { it.startEpochMs }

    class SchoolDay(val date: LocalDate, val lessons: List<LessonSnapshot>)

    /** What is left of today; once nothing is, the next day with lessons. */
    fun schoolDay(snapshot: TimetableSnapshot, now: Long, zone: ZoneId = ZoneId.systemDefault()): SchoolDay? =
        snapshot.lessons.filter { it.endEpochMs > now }.groupBy { dayOf(it.startEpochMs, zone) }
            .filterValues { day -> day.any { !it.isCancelled } }.minByOrNull { it.key }
            ?.let { (date, lessons) -> SchoolDay(date, lessons.sortedBy { it.startEpochMs }) }

    /** When what the widgets say stops being true: a lesson starts or ends, lunch is over, the day is. */
    fun nextChange(snapshot: TimetableSnapshot, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val today = dayOf(now, zone)
        val fixed = listOf(today.atTime(LocalTime.of(LUNCH_OVER, 0)), today.plusDays(1).atStartOfDay()).map { it.atZone(zone).toInstant().toEpochMilli() }
        return (fixed + snapshot.lessons.flatMap { listOf(it.startEpochMs, it.endEpochMs) }).filter { it > now }.min()
    }

    /** Open to-dos, due first; the ones without a time after them. */
    fun openTodos(snapshot: TodosSnapshot): List<TodoSnapshot> =
        snapshot.todos.filterNot { it.done || it.id in snapshot.ticked }.sortedBy { it.dueEpochMs ?: Long.MAX_VALUE }

    /** Today's menu until lunch is over, then the next day's. */
    fun meal(snapshot: MenuSnapshot, now: LocalDateTime): MenuDaySnapshot? {
        val from = if (now.hour >= LUNCH_OVER) now.toLocalDate().plusDays(1) else now.toLocalDate()
        return snapshot.days.filter { it.dishes.isNotEmpty() && it.date >= from.toString() }.minByOrNull { it.date }
    }

    /** The dish to show large: the one with the photo. */
    fun lead(day: MenuDaySnapshot): MenuDishSnapshot = day.dishes.firstOrNull { it.photo != null } ?: day.dishes.first()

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
