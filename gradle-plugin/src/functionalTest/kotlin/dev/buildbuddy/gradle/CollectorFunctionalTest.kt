package dev.buildbuddy.gradle

import dev.buildbuddy.model.BuildOutcome
import dev.buildbuddy.model.InvokedFrom
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * The plan's "done when" for the collector: building a real project through the real init script
 * adds exactly one correct line to the log.
 */
class CollectorFunctionalTest {

    @Test
    fun `a successful build is recorded once`(@TempDir root: File) {
        val project = BuddyTestProject(root).plainJvmProject()

        project.run("work")

        val records = project.records()
        assertEquals(1, records.size)
        val record = records.single()
        assertEquals(BuildOutcome.SUCCESS, record.outcome)
        assertEquals("demo", record.projectName)
        assertEquals(listOf("work"), record.requestedTasks)
        assertTrue(record.tasksExecuted >= 1, "expected at least one executed task")
        assertTrue(record.durationMs >= 0)
        assertTrue(record.projectKey.isNotBlank())
        assertEquals(InvokedFrom.CLI, record.invokedFrom)
        assertNull(record.failureType)
    }

    @Test
    fun `a failed build is recorded with the task and the exception type only`(@TempDir root: File) {
        val project = BuddyTestProject(root).plainJvmProject()

        project.runAndFail("explode")

        val record = project.records().single()
        assertEquals(BuildOutcome.FAILURE, record.outcome)
        assertEquals(":explode", record.failedTaskPath)
        assertNotNull(record.failureType)
        // The message said "boom"; it must never reach the log.
        assertFalse(record.failureType!!.contains("boom"))
    }

    @Test
    fun `each build adds exactly one line`(@TempDir root: File) {
        val project = BuddyTestProject(root).plainJvmProject()

        project.run("work")
        project.run("work")
        project.runAndFail("explode")

        assertEquals(3, project.records().size)
        assertEquals(3, project.records().map { it.id }.toSet().size)
    }

    @Test
    fun `a build with buildSrc is still one record`(@TempDir root: File) {
        val project = BuddyTestProject(root).plainJvmProject()
        project.file("buildSrc/build.gradle", "plugins { id 'groovy' }")
        project.file("buildSrc/settings.gradle", "rootProject.name = 'buildSrc'")

        project.run("work")

        assertEquals(1, project.records().size)
        assertEquals("demo", project.records().single().projectName)
    }

    @Test
    fun `an included build is still one record`(@TempDir root: File) {
        val project = BuddyTestProject(root).plainJvmProject()
        project.file("lib/settings.gradle", "rootProject.name = 'lib'")
        project.file("lib/build.gradle", "plugins { id 'java-library' }")
        project.settings(
            """
            rootProject.name = 'demo'
            includeBuild 'lib'
            """.trimIndent()
        )

        project.run("work")

        assertEquals(1, project.records().size)
        assertEquals("demo", project.records().single().projectName)
    }

    @Test
    fun `the live entry appears during the build and is gone afterwards`(@TempDir root: File) {
        val project = BuddyTestProject(root).plainJvmProject()
        // The collector is created when the first task finishes, so `peek` looks at live.json
        // after `first` has gone through. That is how a real build sees it too.
        project.buildFile(
            """
            def projectDirectory = projectDir
            tasks.register('first') {
                doLast { logger.lifecycle('first') }
            }
            tasks.register('peek') {
                dependsOn 'first'
                doLast {
                    def live = new File(System.getenv('BUILDBUDDY_HOME'), 'live.json')
                    def target = new File(projectDirectory, 'live-during-build.json')
                    target.text = live.exists() ? live.text : 'MISSING'
                }
            }
            """.trimIndent()
        )

        project.run("peek")

        val during = project.projectDir.resolve("live-during-build.json").readText()
        assertTrue(during.contains("\"builds\""), "live.json was not written during the build: $during")
        assertTrue(during.contains("demo"), "live.json did not name the project: $during")
        assertTrue(project.liveBuilds().isEmpty(), "live entry was not cleared after the build")
    }

    @Test
    fun `the pet mood line is printed`(@TempDir root: File) {
        val project = BuddyTestProject(root).plainJvmProject()

        val result = project.run("work")

        // The leading glyph depends on the console charset, so assert on the words.
        assertTrue(result.output.contains("is happy"), "no pet line in:\n${result.output}")
        assertTrue(result.output.contains("+10 xp"), "no xp in:\n${result.output}")
    }

    @Test
    fun `state records the pet and the first achievement`(@TempDir root: File) {
        val project = BuddyTestProject(root).plainJvmProject()

        project.run("work")

        val state = project.state()
        assertEquals(1, state.history.totalBuilds)
        assertTrue(state.pet.xp > 0)
        assertTrue(state.isUnlocked("hello-gradle"))
    }

    @Test
    fun `the phoenix badge appears after five failures and a fix`(@TempDir root: File) {
        val project = BuddyTestProject(root).plainJvmProject()

        repeat(5) { project.runAndFail("explode") }
        val result = project.run("work")

        assertTrue(project.state().isUnlocked("phoenix"), "phoenix did not unlock")
        assertTrue(result.output.contains("Phoenix"), "no banner in:\n${result.output}")
    }
}

class KillSwitchFunctionalTest {

    @Test
    fun `CI writes nothing`(@TempDir root: File) {
        val project = BuddyTestProject(root).plainJvmProject()

        project.runWithEnv(mapOf("CI" to "true"), "work")

        assertTrue(project.records().isEmpty())
    }

    @Test
    fun `the kill switch environment variable writes nothing`(@TempDir root: File) {
        val project = BuddyTestProject(root).plainJvmProject()

        project.runWithEnv(mapOf("BUILDBUDDY_DISABLED" to "1"), "work")

        assertTrue(project.records().isEmpty())
    }

    @Test
    fun `the gradle property turns it off`(@TempDir root: File) {
        val project = BuddyTestProject(root).plainJvmProject()

        project.run("work", "-Pbuildbuddy.enabled=false")

        assertTrue(project.records().isEmpty())
    }
}

class ConfigurationCacheFunctionalTest {

    @Test
    fun `it works with the configuration cache, cold and on a hit`(@TempDir root: File) {
        val project = BuddyTestProject(root).plainJvmProject()

        val first = project.run("work", "--configuration-cache")
        assertTrue(
            first.output.contains("Configuration cache entry stored"),
            "no cache entry stored:\n${first.output}",
        )
        assertEquals(1, project.records().size)

        val second = project.run("work", "--configuration-cache")
        assertTrue(
            second.output.contains("Configuration cache entry reused"),
            "cache was not reused:\n${second.output}",
        )
        assertEquals(2, project.records().size, "the cached run did not record a build")

        val record = project.records().last()
        assertTrue(record.durationMs >= 0)
        assertEquals("demo", record.projectName)
    }

    @Test
    fun `a failing build on a cache hit is still recorded`(@TempDir root: File) {
        val project = BuddyTestProject(root).plainJvmProject()

        project.runAndFail("explode", "--configuration-cache")
        project.runAndFail("explode", "--configuration-cache")

        assertEquals(2, project.records().size)
        assertTrue(project.records().all { it.outcome == BuildOutcome.FAILURE })
    }
}
