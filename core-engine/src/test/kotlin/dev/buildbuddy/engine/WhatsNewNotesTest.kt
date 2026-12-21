package dev.buildbuddy.engine

import dev.buildbuddy.engine.WhatsNewNotes.Source
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WhatsNewNotesTest {

    @Test
    fun `the curated file wins, one bullet per line`() {
        val curated = """
            # What's new
            - Dark mode for settings
            * Fixed crash on login

              -   Faster sync  
            Plain line counts too
        """.trimIndent()

        val notes = WhatsNewNotes.collect(curated, listOf("feat: ignored"))

        assertEquals(Source.CURATED, notes.source)
        assertEquals(
            listOf("Dark mode for settings", "Fixed crash on login", "Faster sync", "Plain line counts too"),
            notes.items,
        )
    }

    @Test
    fun `markdown headings, comments and blank bullets are not notes`() {
        val notes = WhatsNewNotes.collect("## Heading\n<!-- internal -->\n-\n- Real one", null)
        assertEquals(listOf("Real one"), notes.items)
    }

    @Test
    fun `an empty curated file falls back to commits`() {
        val notes = WhatsNewNotes.collect("\n# nothing yet\n", listOf("feat: Search"))
        assertEquals(Source.COMMITS, notes.source)
        assertEquals(listOf("Search"), notes.items)
    }

    @Test
    fun `only feat and fix commits, prefix and scope stripped, first letter raised`() {
        val notes = WhatsNewNotes.collect(
            null,
            listOf(
                "feat: dark mode for settings",
                "chore: bump deps",
                "fix(login): crash on rotate",
                "feat!: new onboarding",
                "Merge branch 'main'",
                "refactor: tidy",
                "FIX: Upper-case prefix",
                "featurette: not a feat",
            ),
        )
        assertEquals(
            listOf("Dark mode for settings", "Crash on rotate", "New onboarding", "Upper-case prefix"),
            notes.items,
        )
    }

    @Test
    fun `at most eight commits, newest first as git gives them, duplicates once`() {
        val commits = (1..12).map { "fix: bug $it" } + "fix: bug 1"
        val notes = WhatsNewNotes.collect(null, listOf("fix: bug 1") + commits)
        assertEquals((1..8).map { "Bug $it" }, notes.items)
    }

    @Test
    fun `nothing anywhere means no notes and a reason`() {
        val none = WhatsNewNotes.collect(null, null)
        assertEquals(Source.NONE, none.source)
        assertTrue(none.items.isEmpty())
        assertTrue(none.reason.contains("whatsnew.md"), none.reason)

        val onlyChores = WhatsNewNotes.collect(null, listOf("chore: x"))
        assertEquals(Source.NONE, onlyChores.source)
    }

    @Test
    fun `very long notes are trimmed so the dialog stays readable`() {
        val notes = WhatsNewNotes.collect("- " + "a".repeat(500), null)
        assertEquals(WhatsNewNotes.MAX_LENGTH, notes.items.single().length)
        assertTrue(notes.items.single().endsWith("…"))
    }
}
