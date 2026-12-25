package dev.plattnericus.pokyh.core.licenses

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LicensesTest {
    private val works = Licenses.art + Licenses.libraries

    @Test
    fun `every licence has its text, and no text is left over`() {
        val files = File("src/main/assets/licenses").list().orEmpty().toSet()
        assertEquals(files, works.map { it.file }.toSet())
        works.forEach { assertTrue(it.file, File("src/main/assets/licenses", it.file).readText().length > 500) }
    }

    @Test
    fun `every library of the catalogue is named`() {
        // Only needed to build or test, not in the app.
        val tools = setOf("junit", "org.json", "com.android.tools")
        val groups = Regex("group = \"([^\"]+)\"").findAll(File("../gradle/libs.versions.toml").readText()).map { it.groupValues[1] }.toSet()
        assertTrue(groups.isNotEmpty())
        val named = Licenses.libraries.flatMap { it.groups }
        val missing = groups.filter { g -> tools.none { g == it } && named.none { g == it || g.startsWith("$it.") } }
        assertEquals(emptyList<String>(), missing)
    }
}
