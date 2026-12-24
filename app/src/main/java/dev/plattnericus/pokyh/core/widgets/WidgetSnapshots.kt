package dev.plattnericus.pokyh.core.widgets

import kotlinx.serialization.Serializable

/**
 * Compact, disk-cacheable slices of app data for the home-screen widgets — Android port of iOS'
 * `SharedStore`/`WidgetBridge` snapshot structs (SharedKit.swift). iOS needs these because a
 * widget extension runs in a separate sandboxed process reachable only via an App-Group file;
 * an Android widget's `GlanceAppWidgetReceiver` runs in this app's OWN process, so the snapshot
 * here is purely about keeping the widget's data read cheap and network-free — not process
 * isolation — read straight back out of [dev.plattnericus.pokyh.data.storage.DiskCache].
 */

@Serializable
data class LessonSnapshot(
    val id: Int,
    val subject: String,
    val room: String,
    val teacher: String,
    val startEpochMs: Long,
    val endEpochMs: Long,
    val isCancelled: Boolean,
    val isExam: Boolean,
    /** "Mathematik"; empty in what was stored before there was one. */
    val longName: String = "",
)

@Serializable
data class TimetableSnapshot(
    val generatedAtEpochMs: Long = 0L,
    /** Whose it is: a tap opens this account, and removing it empties the widget. */
    val owner: String = "",
    val lessons: List<LessonSnapshot> = emptyList(),
) {
    companion object {
        val EMPTY = TimetableSnapshot()
    }
}

@Serializable
data class GradeItemSnapshot(
    val id: Long,
    val subject: String,
    val value: Double,
    val dateNum: Int,
)

@Serializable
data class GradesSnapshot(
    val generatedAtEpochMs: Long = 0L,
    val owner: String = "",
    val average: Double = 0.0,
    val positive: Int = 0,
    val negative: Int = 0,
    val recent: List<GradeItemSnapshot> = emptyList(),
) {
    val hasData: Boolean get() = recent.isNotEmpty()

    companion object {
        val EMPTY = GradesSnapshot()
    }
}

@Serializable
data class MessageSnapshot(val id: Int, val sender: String, val subject: String, val read: Boolean)

@Serializable
data class MessagesSnapshot(
    val generatedAtEpochMs: Long = 0L,
    val owner: String = "",
    val unread: Int = 0,
    val recent: List<MessageSnapshot> = emptyList(),
)

@Serializable
data class TodoSnapshot(val id: String, val title: String, val dueEpochMs: Long? = null, val done: Boolean = false)

@Serializable
data class TodosSnapshot(
    val generatedAtEpochMs: Long = 0L,
    val owner: String = "",
    val todos: List<TodoSnapshot> = emptyList(),
    /** Ticked off in the widget; the server may not know yet. */
    val ticked: Set<String> = emptySet(),
)

/** One day of the Mensa's menu; [date] as yyyy-MM-dd. */
@Serializable
data class MenuDaySnapshot(
    val date: String,
    val dishes: List<String>,
    /** The dish with a photo, and where that is. */
    val lead: String? = null,
    val photo: String? = null,
)

/** The menu belongs to the school, not to a person. */
@Serializable
data class MenuSnapshot(val generatedAtEpochMs: Long = 0L, val owner: String = "", val days: List<MenuDaySnapshot> = emptyList())
