package dev.plattnericus.pokyh.core.calm

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstPageTest {
    @Test fun `not before the page is there`() {
        val page = FirstPage()
        assertFalse(page.whole)
        page.isThere()
        assertTrue(page.whole)
    }

    @Test fun `whole once everyone who asked says so`() {
        val page = FirstPage()
        var grades = false
        var photo = false
        page.ask { grades }
        page.ask { photo }
        page.isThere()
        assertFalse(page.whole)
        grades = true
        assertFalse(page.whole)
        photo = true
        assertTrue(page.whole)
    }

    @Test fun `what left the page holds nothing`() {
        val page = FirstPage()
        val never = { false }
        page.ask(never)
        page.isThere()
        assertFalse(page.whole)
        page.forget(never)
        assertTrue(page.whole)
    }
}
