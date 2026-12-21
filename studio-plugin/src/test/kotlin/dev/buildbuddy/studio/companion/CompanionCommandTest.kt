package dev.buildbuddy.studio.companion

import dev.buildbuddy.model.BuddyConfig
import dev.buildbuddy.model.PetHost
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class CompanionCommandTest {

    @TempDir
    lateinit var root: Path

    @Test
    fun `wanted only when on, on the desktop, and on Windows`() {
        val desktop = BuddyConfig(petLives = PetHost.DESKTOP)
        assertTrue(CompanionCommand.wanted(desktop, windows = true))
        assertFalse(CompanionCommand.wanted(desktop, windows = false))
        assertFalse(CompanionCommand.wanted(BuddyConfig(), windows = true))
        assertFalse(CompanionCommand.wanted(desktop.copy(enabled = false), windows = true))
    }

    @Test
    fun `runs the bundled jars on the IDE's own Java, windowless and lean`() {
        val javaHome = root.resolve("jbr").also { Files.createDirectories(it.resolve("bin")) }
        Files.createFile(javaHome.resolve("bin/javaw.exe"))
        val dir = root.resolve("plugin dir/companion").also { Files.createDirectories(it) }
        Files.createFile(dir.resolve("companion-app.jar"))

        val command = CompanionCommand.build(javaHome, dir)!!

        assertEquals(javaHome.resolve("bin/javaw.exe").toString(), command.first())
        assertTrue("-XX:TieredStopAtLevel=1" in command, "the quick JIT: see decisions.md")
        val cp = command[command.indexOf("-cp") + 1]
        assertEquals(dir.toString() + java.io.File.separator + "*", cp)
        assertEquals(CompanionCommand.MAIN_CLASS, command.last())
    }

    @Test
    fun `nothing to run without Java or without the jars`() {
        val dir = root.resolve("companion").also { Files.createDirectories(it) }
        assertNull(CompanionCommand.build(root.resolve("no-java"), dir))
        val javaHome = root.resolve("jbr").also { Files.createDirectories(it.resolve("bin")) }
        Files.createFile(javaHome.resolve("bin/javaw.exe"))
        assertNull(CompanionCommand.build(javaHome, dir), "an empty companion folder")
    }

    @Test
    fun `the companion folder sits next to the lib folder our jar is in`() {
        val jar = root.resolve("plugins/studio-plugin/lib/studio-plugin-0.1.0.jar")
        assertEquals(root.resolve("plugins/studio-plugin/companion"), CompanionCommand.companionDir(jar))
        assertNull(CompanionCommand.companionDir(root.resolve("classes")), "not running from a jar")
    }
}
