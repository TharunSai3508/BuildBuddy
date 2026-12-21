package dev.buildbuddy.studio.wrapped

import dev.buildbuddy.model.TestRecords
import dev.buildbuddy.model.WrappedPeriod
import dev.buildbuddy.store.BuddyPaths
import dev.buildbuddy.store.BuildLogStore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.ZoneId
import java.time.ZonedDateTime

/** Against a temp BUILDBUDDY_HOME only. */
class WrappedCardsTest {

    @TempDir
    lateinit var home: Path

    private val zone = ZoneId.of("UTC")

    @Test
    fun `a month with builds gives the full card for that month`() {
        val paths = BuddyPaths.at(home)
        val log = BuildLogStore(paths)
        val start = ZonedDateTime.of(2026, 11, 3, 10, 0, 0, 0, zone).toInstant().toEpochMilli()
        repeat(12) { i ->
            val at = start + i * 3_600_000L
            log.append(TestRecords.record(id = "b$i", startedAt = at, durationMs = 30_000), zone)
        }

        val card = WrappedCards(paths, zone).card(WrappedPeriod(2026, 11))

        assertEquals(12, card.report.totalBuilds)
        assertTrue(card.report.enoughData)
        assertTrue(card.html.startsWith("<!doctype html>", ignoreCase = true), card.html.take(40))
    }

    @Test
    fun `an empty log gives the friendly thin card and writes nothing`() {
        val paths = BuddyPaths.at(home)
        val card = WrappedCards(paths, zone).card(WrappedPeriod(2026, 11))
        assertFalse(card.report.enoughData)
        assertFalse(Files.exists(paths.wrappedDir), "the IDE must not write the Gradle task's folder")
    }
}
