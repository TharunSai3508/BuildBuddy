package dev.buildbuddy.gradle

import dev.buildbuddy.model.TestRecords
import dev.buildbuddy.store.BuildLogStore
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.time.ZonedDateTime

class WrappedFunctionalTest {

    @Test
    fun `wrapped prints a summary and writes a card`(@TempDir root: File) {
        val project = BuddyTestProject(root).plainJvmProject()
        seedRealisticMonth(project)

        val period = currentPeriodKey()
        val result = project.run("buildbuddyWrapped")

        assertTrue(result.output.contains("Gradle Wrapped"), result.output)
        assertTrue(result.output.contains("You waited"), result.output)

        val card = project.paths.wrappedCard(period)
        assertTrue(Files.exists(card), "no card at $card")
        val html = Files.readString(card)
        assertTrue(html.startsWith("<!doctype html>"))
        assertFalse(html.contains("https://"))
    }

    @Test
    fun `a thin period gets the friendly card`(@TempDir root: File) {
        val project = BuddyTestProject(root).plainJvmProject()

        val result = project.run("buildbuddyWrapped")

        assertTrue(result.output.contains("keep building") || result.output.contains("so far"), result.output)
    }

    @Test
    fun `a bad period is a clear error`(@TempDir root: File) {
        val project = BuddyTestProject(root).plainJvmProject()

        val result = project.runAndFail("buildbuddyWrapped", "-Pperiod=last-month")

        assertTrue(result.output.contains("Use 2026 or 2026-04"), result.output)
    }

    @Test
    fun `a whole year can be asked for`(@TempDir root: File) {
        val project = BuddyTestProject(root).plainJvmProject()
        seedRealisticMonth(project)
        val year = ZonedDateTime.now().year

        project.run("buildbuddyWrapped", "-Pperiod=$year")

        assertTrue(Files.exists(project.paths.wrappedCard("$year")))
    }

    /** Twenty believable builds in the current month, written straight to the log. */
    private fun seedRealisticMonth(project: BuddyTestProject) {
        val store = BuildLogStore(project.paths)
        val now = ZonedDateTime.now()
        repeat(20) { index ->
            val day = (index % 25) + 1
            val started = TestRecords.at(
                now.year,
                now.monthValue,
                day,
                hour = 9 + (index % 10),
                zone = now.zone,
            )
            val record = if (index % 7 == 0) {
                TestRecords.failed(id = "seed-$index", startedAt = started)
            } else {
                TestRecords.record(
                    id = "seed-$index",
                    startedAt = started,
                    durationMs = 20_000L + index * 3_000,
                    zone = now.zone,
                )
            }
            store.append(record)
        }
    }

    private fun currentPeriodKey(): String {
        val now = ZonedDateTime.now()
        return "%04d-%02d".format(now.year, now.monthValue)
    }
}
