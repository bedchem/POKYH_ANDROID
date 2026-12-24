package dev.plattnericus.pokyh.core.checks

import dev.plattnericus.pokyh.core.notifications.NotificationKind
import dev.plattnericus.pokyh.data.model.AppError
import dev.plattnericus.pokyh.data.untis.TwoFactorRequiredException
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckPlanTest {
    private val rome = ZoneId.of("Europe/Rome")
    private fun at(text: String): Instant = java.time.LocalDateTime.parse(text).atZone(rome).toInstant()
    private fun ago(now: Instant, minutes: Long) = now.toEpochMilli() - minutes * 60_000

    @Test
    fun `nothing is looked at at night`() {
        assertTrue(CheckPlan.isNight(at("2026-12-22T22:30:00"), rome))
        assertTrue(CheckPlan.isNight(at("2026-12-22T05:59:00"), rome))
        assertFalse(CheckPlan.isNight(at("2026-12-22T06:00:00"), rome))
        assertFalse(CheckPlan.isNight(at("2026-12-22T22:29:00"), rome))
    }

    @Test
    fun `every part comes round at its own pace`() {
        val now = at("2026-12-22T10:00:00")
        val last = mapOf(CheckPart.Messages to ago(now, 15), CheckPart.Grades to ago(now, 60), CheckPart.Lessons to ago(now, 29))
        assertEquals(setOf(CheckPart.Messages, CheckPart.Lessons, CheckPart.News), CheckPlan.due(last.keys + CheckPart.News, last, now, zone = rome))
    }

    @Test
    fun `less often at the weekend, in summer and for the register`() {
        val saturday = at("2026-12-19T10:00:00")
        val summer = at("2026-07-15T10:00:00")
        val school = at("2026-12-22T10:00:00")
        fun due(now: Instant, minutes: Long, atLeast: Long = 0) =
            CheckPlan.due(setOf(CheckPart.Messages), mapOf(CheckPart.Messages to ago(now, minutes)), now, atLeast, rome).isNotEmpty()
        assertFalse(due(saturday, 20))
        assertTrue(due(saturday, 30))
        assertFalse(due(summer, 45))
        assertTrue(due(summer, 60))
        assertFalse(due(school, 30, CheckPlan.REGISTER_MINUTES))
        assertTrue(due(school, 60, CheckPlan.REGISTER_MINUTES))
    }

    @Test
    fun `what the server tells of is looked at only now and then`() {
        val now = at("2026-12-22T14:00:00")
        fun due(minutes: Long) = CheckPlan.due(
            setOf(CheckPart.Messages, CheckPart.News), mapOf(CheckPart.Messages to ago(now, minutes), CheckPart.News to ago(now, minutes)), now, zone = rome, pushed = setOf(CheckPart.Messages),
        )
        assertEquals(setOf(CheckPart.News), due(120))
        assertEquals(setOf(CheckPart.News, CheckPart.Messages), due(360))
    }

    @Test
    fun `a clock set back does not stop the checks`() {
        val now = at("2026-12-22T10:00:00")
        assertTrue(CheckPlan.due(setOf(CheckPart.Grades), mapOf(CheckPart.Grades to ago(now, -600)), now, zone = rome).isNotEmpty())
    }

    @Test
    fun `only what is switched on is asked for`() {
        assertEquals(CheckPart.entries.toSet(), CheckPart.behind { true })
        assertEquals(setOf(CheckPart.Social), CheckPart.behind { it == NotificationKind.Likes })
        assertTrue(CheckPart.behind { false }.isEmpty())
    }

    @Test
    fun `a refused password stops the checks until the person signs in`() {
        val refused = CheckState().after(CheckState.Outcome.Refused, emptySet(), 1_000)
        assertTrue(refused.isPaused(Long.MAX_VALUE))
        assertFalse(refused.copy(problem = null).isPaused(2_000))
    }

    @Test
    fun `a server that turns the sign-in down is left alone longer each time, never over a day`() {
        val hour = 3_600_000L
        val once = CheckState().after(CheckState.Outcome.Unavailable, emptySet(), 0)
        assertEquals(hour, once.pausedUntil)
        assertEquals(2 * hour, once.after(CheckState.Outcome.Unavailable, emptySet(), 0).pausedUntil)
        val often = (1..12).fold(CheckState()) { s, _ -> s.after(CheckState.Outcome.Unavailable, emptySet(), 0) }
        assertEquals(24 * hour, often.pausedUntil)
        val well = often.after(CheckState.Outcome.Looked, setOf(CheckPart.Messages), 5)
        assertNull(well.pausedUntil)
        assertEquals(0, well.failures)
        assertEquals(mapOf(CheckPart.Messages to 5L), well.answered)
    }

    @Test
    fun `without a connection nothing changes`() {
        val state = CheckState(answered = mapOf(CheckPart.Messages to 1L), failures = 2, pausedUntil = 9)
        assertEquals(state, state.after(CheckState.Outcome.Offline, emptySet(), 100))
    }

    @Test
    fun `what a failed sign-in means`() {
        assertEquals(CheckState.Outcome.Offline, AccountChecks.outcomeOf(IOException()))
        assertEquals(CheckState.Outcome.Offline, AccountChecks.outcomeOf(AppError("", isNetwork = true)))
        assertEquals(CheckState.Outcome.Refused, AccountChecks.outcomeOf(AppError("", refusal = AppError.Refusal.WrongCredentials)))
        assertEquals(CheckState.Outcome.NeedsCode, AccountChecks.outcomeOf(TwoFactorRequiredException(wrongCode = false)))
        assertEquals(CheckState.Outcome.Unavailable, AccountChecks.outcomeOf(AppError("", untisFault = true)))
    }
}
