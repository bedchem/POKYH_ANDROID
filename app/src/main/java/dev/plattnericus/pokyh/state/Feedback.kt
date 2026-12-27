package dev.plattnericus.pokyh.state

import android.os.Build
import dev.plattnericus.pokyh.core.i18n.FeedbackStrings
import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.data.model.AppError
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Says how something went, in a small note above the tab bar that leaves by itself: added, saved,
 * sent, or not and why. For whatever changes something and has no place of its own to say so. Drawn by
 * [dev.plattnericus.pokyh.ui.components.FeedbackHost], over the sheets.
 */
object Feedback {
    enum class Kind { Done, Failed, Info }

    data class Note(val id: Long, val kind: Kind, val text: String, val detail: String? = null) {
        /** A short "done" is read at a glance, a reason isn't. */
        val staysMs: Long get() = if (kind == Kind.Done && detail == null) 2200 else 4000
    }

    private val _note = MutableStateFlow<Note?>(null)
    val note: StateFlow<Note?> = _note.asStateFlow()
    private val count = AtomicLong()

    /** Nobody is signed in on screen (the lock, the login): a note can name a to-do or a person. */
    @Volatile
    var isLocked = true
        private set

    @Volatile
    private var isOffline = false

    fun done(onLockScreen: Boolean = false, text: (FeedbackStrings) -> String) = show(Kind.Done, onLockScreen, text)

    /** [error]: why it didn't work, where that says something. */
    fun failed(error: Throwable? = null, text: (FeedbackStrings) -> String) {
        // Only taken back (the page was left), nothing went wrong.
        if (error is CancellationException) return
        show(Kind.Failed, text = text, detail = error?.said())
    }

    fun info(detail: ((FeedbackStrings) -> String)? = null, text: (FeedbackStrings) -> String) =
        show(Kind.Info, text = text, detail = detail?.invoke(I18n.s.feedback))

    /** From Android 13 on the phone shows by itself what was copied. */
    fun copied() {
        if (Build.VERSION.SDK_INT < 33) done { it.copied }
    }

    private fun show(kind: Kind, onLockScreen: Boolean = false, text: (FeedbackStrings) -> String, detail: String? = null) {
        if (isLocked && !onLockScreen) return
        _note.value = Note(count.incrementAndGet(), kind, text(I18n.s.feedback), detail)
    }

    /** [note] has stood long enough; a newer one stays. */
    fun leave(note: Note) = _note.update { if (it?.id == note.id) null else it }

    /** Told by [AppState]. Locking takes away what stands there. */
    fun follow(locked: Boolean, offline: Boolean) {
        val closes = locked && !isLocked
        isLocked = locked
        isOffline = offline
        if (closes) _note.value = null
    }

    private val standIns = AtomicInteger()

    /**
     * How often a stored copy stood in for an answer that didn't come. The page gets it like a fresh
     * one, so it can't tell by itself.
     */
    val standInCopies: Int get() = standIns.get()

    fun storedCopyStoodIn() {
        standIns.incrementAndGet()
    }

    /**
     * After pulling a page down: says when it is still the old one. A list that just snaps back looks
     * up to date. [before]: [standInCopies] as it was when the pull began.
     */
    fun refreshed(before: Int) {
        when {
            isOffline -> info(detail = { it.lastState }) { it.offlineState }
            standInCopies != before -> show(Kind.Failed, text = { it.notRefreshed }, detail = I18n.s.feedback.lastState)
        }
    }

    /** What an error says to whoever reads it; nothing where it speaks only to the one who wrote the app. */
    private fun Throwable.said(): String? = when {
        this is AppError -> if (isSessionExpired) I18n.s.common.sessionExpired else message?.takeIf { it.isNotBlank() }
        this is IOException -> I18n.s.common.noConnection
        else -> null
    }
}
