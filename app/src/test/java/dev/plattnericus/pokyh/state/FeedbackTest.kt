package dev.plattnericus.pokyh.state

import dev.plattnericus.pokyh.core.i18n.I18n
import dev.plattnericus.pokyh.data.model.AppError
import java.io.IOException
import java.util.concurrent.CancellationException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** What says how something went, and when it keeps quiet. */
class FeedbackTest {
    private val t get() = I18n.s.feedback
    private val note get() = Feedback.note.value

    @Before
    fun open() = Feedback.follow(locked = false, offline = false)

    @After
    fun close() {
        note?.let(Feedback::leave)
        Feedback.follow(locked = true, offline = false)
    }

    @Test
    fun `a short done leaves sooner than a reason`() {
        Feedback.done { it.saved }
        assertEquals(2200L, note!!.staysMs)
        Feedback.failed(AppError("Der Server sagt nein")) { it.notSaved }
        assertEquals("Der Server sagt nein", note!!.detail)
        assertEquals(4000L, note!!.staysMs)
    }

    @Test
    fun `an error only the app's makers understand is not shown`() {
        Feedback.failed(IllegalStateException("null cannot be cast")) { it.notSaved }
        assertNull(note!!.detail)
        Feedback.failed(IOException("Unable to resolve host")) { it.notSaved }
        assertEquals(I18n.s.common.noConnection, note!!.detail)
        Feedback.failed(AppError.sessionExpired) { it.notSaved }
        assertEquals(I18n.s.common.sessionExpired, note!!.detail)
    }

    @Test
    fun `leaving the page is no failure`() {
        Feedback.failed(CancellationException()) { it.notDeleted }
        assertNull(note)
    }

    @Test
    fun `nothing is said at the lock, and locking takes away what stands there`() {
        Feedback.done { it.todoAdded }
        assertNotNull(note)
        Feedback.follow(locked = true, offline = false)
        assertNull(note)
        Feedback.done { it.todoAdded }
        assertNull(note)
        Feedback.done(onLockScreen = true) { it.accountRemoved }
        assertEquals(t.accountRemoved, note!!.text)
        // Heard again while it is locked, it stays.
        Feedback.follow(locked = true, offline = true)
        assertNotNull(note)
    }

    @Test
    fun `an older note does not take the newer one with it`() {
        Feedback.done { it.saved }
        val first = note!!
        Feedback.done { it.deleted }
        Feedback.leave(first)
        assertEquals(t.deleted, note!!.text)
    }

    @Test
    fun `pulling a page down says when it is still the old one`() {
        Feedback.refreshed(Feedback.standInCopies)
        assertNull(note)
        val before = Feedback.standInCopies
        Feedback.storedCopyStoodIn()
        Feedback.refreshed(before)
        assertEquals(t.notRefreshed, note!!.text)
        assertEquals(t.lastState, note!!.detail)
        Feedback.follow(locked = false, offline = true)
        Feedback.refreshed(Feedback.standInCopies)
        assertEquals(Feedback.Kind.Info, note!!.kind)
        assertEquals(t.offlineState, note!!.text)
    }
}
