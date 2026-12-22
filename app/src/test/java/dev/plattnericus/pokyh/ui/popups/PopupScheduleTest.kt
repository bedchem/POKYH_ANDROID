package dev.plattnericus.pokyh.ui.popups

import dev.plattnericus.pokyh.core.i18n.Lang
import dev.plattnericus.pokyh.data.model.ApiPopup
import dev.plattnericus.pokyh.data.model.ApiPopupText
import dev.plattnericus.pokyh.data.model.ApiPopupsResponse
import java.time.Instant
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same cases as the website (tests/popup-schedule.test.mjs) and iOS (PopupScheduleTests.swift). */
class PopupScheduleTest {
    private fun at(iso: String) = Instant.parse(iso).toEpochMilli()
    private val now = at("2026-11-02T08:00:00Z")
    private val day = 86_400_000L

    private val once = ApiPopup(id = "o", revision = 1, title = "Einmal", html = "<p>y</p>", showCount = 1)
    private val weekly = ApiPopup(
        id = "w", revision = 1, title = "Woche", html = "", showCount = 7,
        startsAt = "2026-11-01T00:00:00.000Z", endsAt = "2026-11-08T00:00:00.000Z", slotMs = day,
    )

    private fun outage(title: String = "x") = ApiPopup(
        id = "auto", revision = 1, title = "all", html = "<p>all</p>", showCount = 1, endsAt = "2026-11-02T09:00:00.000Z",
        texts = mapOf("de" to ApiPopupText(title, "de"), "en" to ApiPopupText("en", "en")), automatic = true,
    )

    @Test
    fun `each reader gets their language`() {
        val json = """{"now":"x","popups":[
            {"id":"a","revision":1,"title":"all","html":"h","showCount":1,"automatic":true,"texts":{"de":{"title":"D","html":"d"},"it":{"title":"I","html":"i"},"en":{"title":"E","html":"e"}}},
            {"id":"b","revision":1,"title":"T","html":"t","showCount":1,"texts":null}]}"""
        val (auto, plain) = Json { ignoreUnknownKeys = true }.decodeFromString<ApiPopupsResponse>(json).popups
        assertEquals(listOf("D", "I", "E"), Lang.entries.map { auto.textIn(it).title })
        assertEquals(ApiPopupText("T", "t"), plain.textIn(Lang.It))
        assertFalse(plain.automatic)
        assertEquals("en", outage().textIn(Lang.It).title)
    }

    @Test
    fun `the server's own follow it, an admin's stays`() {
        var stack = PopupStack().refreshed(listOf(once, outage()), listOf(once, outage()), now)
        assertEquals(listOf("o", "auto"), stack.popups.map { it.id })
        assertTrue(stack.hasAutomatic)
        stack = stack.copy(viewed = setOf("auto:1")).refreshed(listOf(once, outage("neu")), emptyList(), now)
        assertEquals("neu", stack.popups[1].textIn(Lang.De).title)
        assertTrue("auto:1" in stack.viewed)
        assertEquals("no answer changes nothing", stack, stack.refreshed(null, emptyList(), now))
        assertEquals(listOf("o"), stack.refreshed(null, emptyList(), at("2026-11-02T09:00:00Z")).popups.map { it.id })
        assertEquals(listOf("o"), stack.refreshed(emptyList(), emptyList(), now).popups.map { it.id })
    }

    @Test
    fun `the one in front stays in front`() {
        val stack = PopupStack(listOf(outage(), once, weekly), index = 1, viewed = setOf("auto:1", "o:1"))
        val next = stack.refreshed(listOf(once, weekly), emptyList(), now)
        assertEquals(once, next.current)
        assertEquals(0, next.index)
        assertEquals(once, PopupStack(listOf(once, outage()), index = 1).refreshed(emptyList(), emptyList(), now).current)
        val none = PopupStack(listOf(outage())).refreshed(emptyList(), emptyList(), now)
        assertNull(none.current)
        assertFalse(none.locked)
    }

    @Test
    fun `shown at most once per slot, never after the end`() {
        var seen = PopupSchedule.withSeen(emptyMap(), listOf(once, weekly), now)
        assertFalse(PopupSchedule.isDue(once, seen, now + 30 * day))
        assertFalse(PopupSchedule.isDue(weekly, seen, now + 3_600_000))
        assertTrue(PopupSchedule.isDue(weekly, seen, now + day))
        assertEquals("marking twice costs nothing", seen, PopupSchedule.withSeen(seen, listOf(once, weekly), now + 1000))
        seen = PopupSchedule.withSeen(seen, listOf(weekly), now + day)
        assertEquals(2, seen.getValue("w:1").count)
        assertFalse(PopupSchedule.isDue(weekly, emptyMap(), at("2026-11-08T00:00:00Z")))
        assertFalse(PopupSchedule.isDue(weekly, emptyMap(), at("2026-10-31T23:00:00Z")))
    }

    @Test
    fun `links open pages, never another app's scheme`() {
        assertTrue(listOf("https", "HTTP", "mailto").all(::opensOutside))
        assertTrue(listOf("intent", "javascript", "file", "content", "pokyh-login", null).none(::opensOutside))
    }
}
