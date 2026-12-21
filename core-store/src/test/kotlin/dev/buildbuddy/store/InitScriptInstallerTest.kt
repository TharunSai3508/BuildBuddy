package dev.buildbuddy.store

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class InitScriptInstallerTest {

    @TempDir
    lateinit var root: Path

    private fun installer(): InitScriptInstaller =
        InitScriptInstaller(BuddyPaths.at(root.resolve("buddy")), root.resolve("gradle"))

    private fun jar(text: String = "a jar"): () -> InputStream? =
        { ByteArrayInputStream(text.toByteArray()) }

    @Test
    fun `the first install writes the jar and the init script`() {
        val installer = installer()
        val result = installer.install("1.0.0", jar())

        assertEquals(InstallOutcome.INSTALLED, result.outcome)
        assertTrue(Files.isRegularFile(result.jar!!), "the jar should be copied")
        val script = Files.readString(result.script!!)
        assertTrue(InitScriptTemplate.isOurs(script))
        assertTrue(
            script.contains(result.jar!!.toString().replace('\\', '/')),
            "the script should point at the copied jar",
        )
        assertTrue(installer.isInstalled())
    }

    @Test
    fun `starting again with the same version changes nothing`() {
        val installer = installer()
        installer.install("1.0.0", jar())
        val before = Files.getLastModifiedTime(installer.initScript)

        val again = installer.install("1.0.0") { error("the jar should not be opened again") }

        assertEquals(InstallOutcome.UP_TO_DATE, again.outcome)
        assertEquals(before, Files.getLastModifiedTime(installer.initScript))
    }

    @Test
    fun `a new version replaces the old jar and rewrites the script`() {
        val installer = installer()
        installer.install("1.0.0", jar("old"))

        val updated = installer.install("1.1.0", jar("new"))

        assertEquals(InstallOutcome.UPDATED, updated.outcome)
        assertEquals(
            listOf("buildbuddy-gradle-1.1.0.jar"),
            installer.installedJars().map { it.fileName.toString() },
            "the old jar should be cleaned up",
        )
        assertTrue(Files.readString(installer.initScript).contains("buildbuddy-gradle-1.1.0.jar"))
    }

    @Test
    fun `somebody else's buildbuddy script is left alone`() {
        val installer = installer()
        Files.createDirectories(installer.initScript.parent)
        Files.writeString(installer.initScript, "// my own script\n")

        val result = installer.install("1.0.0", jar())

        assertEquals(InstallOutcome.FOREIGN_SCRIPT, result.outcome)
        assertEquals("// my own script\n", Files.readString(installer.initScript))
        assertFalse(installer.isInstalled())
    }

    @Test
    fun `installs racing each other all succeed`() {
        // Several projects opening at once, or two IDEs starting together, each run install.
        val installer = installer()
        val threads = 8
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(threads)
        val results = (1..threads).map {
            pool.submit<InstallResult> {
                start.await()
                installer.install("1.0.0", jar("the jar"))
            }
        }
        start.countDown()
        val outcomes = results.map { it.get(30, TimeUnit.SECONDS).outcome }
        pool.shutdown()

        assertFalse(InstallOutcome.FAILED in outcomes, "no install should fail: $outcomes")
        assertEquals(1, outcomes.count { it == InstallOutcome.INSTALLED }, "$outcomes")
        assertEquals("the jar", Files.readString(installer.installedJars().single()))
        assertNoTempFiles()
    }

    @Test
    fun `a jar that appeared and is held open meanwhile is kept, not an error`() {
        // Another process put the same jar in place while we copied ours, and still has it open
        // (on Windows a virus scanner does this to every new jar). Replacing it would fail.
        val installer = installer()
        val target = BuddyPaths.at(root.resolve("buddy")).gradlePluginJar("1.0.0")
        var holder: java.io.FileInputStream? = null
        try {
            val result = installer.install("1.0.0") {
                Files.createDirectories(target.parent)
                Files.writeString(target, "the jar")
                holder = java.io.FileInputStream(target.toFile())
                ByteArrayInputStream("the jar".toByteArray())
            }

            assertTrue(result.outcome != InstallOutcome.FAILED, "${result.outcome}: ${result.error}")
            assertTrue(installer.isInstalled())
        } finally {
            holder?.close()
        }
        assertEquals("the jar", Files.readString(target))
        assertNoTempFiles()
    }

    private fun assertNoTempFiles() {
        val lib = BuddyPaths.at(root.resolve("buddy")).libDir
        Files.list(lib).use { files ->
            val tmp = files.filter { it.fileName.toString().endsWith(".tmp") }.toList()
            assertTrue(tmp.isEmpty(), "temp files left behind: $tmp")
        }
    }

    @Test
    fun `a missing bundled jar fails without writing a script`() {
        val installer = installer()

        val result = installer.install("1.0.0") { null }

        assertEquals(InstallOutcome.FAILED, result.outcome)
        assertFalse(Files.exists(installer.initScript))
    }

    @Test
    fun `uninstalling removes our script and leaves build data alone`() {
        val installer = installer()
        installer.install("1.0.0", jar())
        val paths = BuddyPaths.at(root.resolve("buddy"))
        AtomicFiles.write(paths.stateFile, "{}")

        assertTrue(installer.uninstall(removeJars = true))

        assertFalse(Files.exists(installer.initScript))
        assertTrue(installer.installedJars().isEmpty())
        assertTrue(Files.isRegularFile(paths.stateFile), "build data is the user's, not ours")
        assertFalse(installer.isInstalled())
    }

    @Test
    fun `uninstalling never deletes a script that is not ours`() {
        val installer = installer()
        Files.createDirectories(installer.initScript.parent)
        Files.writeString(installer.initScript, "// not ours\n")

        assertFalse(installer.uninstall(), "it should report that something was left behind")
        assertTrue(Files.exists(installer.initScript))
    }

    @Test
    fun `the Gradle home comes from the property, then the environment, then the user home`() {
        val fromProperty = InitScriptInstaller.detectGradleUserHome(
            env = { "C:/from-env" },
            property = { if (it == "gradle.user.home") "C:/from-property" else null },
            userHome = "C:/users/someone",
        )
        assertTrue(fromProperty.toString().replace('\\', '/').endsWith("from-property"))

        val fromEnv = InitScriptInstaller.detectGradleUserHome(
            env = { if (it == "GRADLE_USER_HOME") "C:/from-env" else null },
            property = { null },
            userHome = "C:/users/someone",
        )
        assertTrue(fromEnv.toString().replace('\\', '/').endsWith("from-env"))

        val fallback = InitScriptInstaller.detectGradleUserHome(
            env = { null },
            property = { null },
            userHome = root.toString(),
        )
        assertEquals(root.resolve(".gradle"), fallback)
    }

    @Test
    fun `a path with spaces survives the round trip`() {
        val home = root.resolve("My Projects").resolve("gradle home")
        val installer = InitScriptInstaller(BuddyPaths.at(root.resolve("Build Buddy")), home)

        val result = installer.install("1.0.0", jar())

        assertEquals(InstallOutcome.INSTALLED, result.outcome)
        val script = Files.readString(result.script!!)
        assertTrue(script.contains("Build Buddy"), script)
        assertTrue(installer.isInstalled())
    }
}
