package dev.buildbuddy.render

import dev.buildbuddy.engine.BuildProcessor
import dev.buildbuddy.engine.WrappedAggregator
import dev.buildbuddy.model.BuddyState
import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.model.PetState
import dev.buildbuddy.model.TestRecords
import dev.buildbuddy.model.WrappedPeriod
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ConsoleRendererTest {

    private val zone = TestRecords.ZONE

    private fun render(state: BuddyState, record: dev.buildbuddy.model.BuildRecord) =
        ConsoleRenderer.render(BuildProcessor.process(state, record, zone))

    @Test
    fun `a green build prints one mood line with the xp gained`() {
        val state = BuddyState(
            pet = PetState(species = PetSpecies.CAT, xp = 100),
            history = dev.buildbuddy.model.HistorySummary(totalBuilds = 40),
        )

        val lines = render(state, TestRecords.record())

        assertEquals("◆ Mochi is happy  (+10 xp)", lines.first())
    }

    @Test
    fun `a red build says the pet is sad`() {
        val state = BuddyState(
            pet = PetState(species = PetSpecies.DOG),
            history = dev.buildbuddy.model.HistorySummary(totalBuilds = 40),
        )

        val lines = render(state, TestRecords.failed())

        assertTrue(lines.first().contains("Biscuit is sad"))
    }

    @Test
    fun `a streak is shown on the mood line`() {
        val state = BuddyState(
            pet = PetState(species = PetSpecies.DOG, failStreak = 2),
            history = dev.buildbuddy.model.HistorySummary(totalBuilds = 40),
        )

        assertTrue(render(state, TestRecords.failed()).first().contains("(3 in a row)"))
    }

    @Test
    fun `growing prints its own line`() {
        val state = BuddyState(
            pet = PetState(species = PetSpecies.PANDA, xp = 45),
            history = dev.buildbuddy.model.HistorySummary(totalBuilds = 40),
        )

        val lines = render(state, TestRecords.record())

        assertEquals("✦ Bao grew into a Baby!", lines[1])
    }

    @Test
    fun `the dragon hatches instead of growing`() {
        val state = BuddyState(
            pet = PetState(species = PetSpecies.DRAGON, xp = 45),
            history = dev.buildbuddy.model.HistorySummary(totalBuilds = 40),
        )

        assertTrue(render(state, TestRecords.record())[1].contains("hatched from the dragon egg"))
    }

    @Test
    fun `each new badge gets a banner`() {
        val lines = render(BuddyState(), TestRecords.record())

        assertTrue(lines.any { it.contains("Achievement unlocked: Hello, Gradle") })
    }

    @Test
    fun `output stays short`() {
        val lines = render(BuddyState(), TestRecords.record())
        assertTrue(lines.size <= 4, "BuildBuddy printed ${lines.size} lines")
    }
}

class FormatTest {

    @Test
    fun `durations read naturally`() {
        assertEquals("840ms", Format.duration(840))
        assertEquals("9s", Format.duration(9_400))
        assertEquals("3m 12s", Format.duration(192_000))
        assertEquals("1h 24m", Format.duration(5_040_000))
    }

    @Test
    fun `hours switch to minutes for short periods`() {
        assertEquals("12 hours", Format.hours(12 * 3_600_000L))
        assertEquals("2.5 hours", Format.hours((2.5 * 3_600_000).toLong()))
        assertEquals("30 minutes", Format.hours(30 * 60_000L))
    }

    @Test
    fun `the fun unit scales with the number`() {
        assertTrue(Format.funUnit(3 * 3_600_000L).contains("coffee"))
        assertTrue(Format.funUnit(40 * 3_600_000L).contains("days"))
    }

    @Test
    fun `html escaping covers the dangerous characters`() {
        assertEquals(
            "&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt; &amp; &quot;more&quot;",
            Format.escapeHtml("""<script>alert('x')</script> & "more""""),
        )
    }

    @Test
    fun `plurals`() {
        assertEquals("1 build", Format.plural(1, "build"))
        assertEquals("3 builds", Format.plural(3, "build"))
        assertEquals("2 failures", Format.plural(2, "failure"))
    }
}

class WrappedHtmlRendererTest {

    private val zone = TestRecords.ZONE
    private val april = WrappedPeriod(2026, 4)

    private fun month() = (1..12).map {
        TestRecords.record(id = "r$it", startedAt = TestRecords.at(2026, 4, it, hour = 14))
    }

    @Test
    fun `the card is self contained`() {
        val html = WrappedHtmlRenderer.render(WrappedAggregator.aggregate(month(), april, zone))

        assertTrue(html.startsWith("<!doctype html>"))
        assertFalse(html.contains("http://"), "the card must not reference the network")
        assertFalse(html.contains("https://"), "the card must not reference the network")
        assertFalse(html.contains("<script"), "the card needs no scripts")
        assertTrue(html.contains("${WrappedHtmlRenderer.CARD_WIDTH}px"))
        assertTrue(html.contains("${WrappedHtmlRenderer.CARD_HEIGHT}px"))
    }

    @Test
    fun `the card shows the headline numbers`() {
        val report = WrappedAggregator.aggregate(month(), april, zone)
        val html = WrappedHtmlRenderer.render(report)

        assertTrue(html.contains("April 2026"))
        assertTrue(html.contains("Gradle Wrapped"))
        assertTrue(html.contains(report.totalBuilds.toString()))
        assertTrue(html.contains(report.personality!!.title))
    }

    @Test
    fun `a thin month gets the friendly card`() {
        val report = WrappedAggregator.aggregate(listOf(TestRecords.record()), april, zone)
        val html = WrappedHtmlRenderer.render(report)

        assertTrue(html.contains("Not enough builds yet"))
        assertFalse(html.contains("Where the time went"))
    }

    @Test
    fun `project names are escaped`() {
        val nasty = TestRecords.record(
            id = "x",
            projectName = """<img src=x onerror="alert(1)">""",
            startedAt = TestRecords.at(2026, 4, 20),
        )
        val html = WrappedHtmlRenderer.render(
            WrappedAggregator.aggregate(month() + nasty, april, zone)
        )

        assertFalse(html.contains("<img src=x"))
        assertTrue(html.contains("&lt;img src=x"))
    }
}
