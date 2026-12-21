package dev.buildbuddy.studio.companion

import dev.buildbuddy.model.BuddyConfig
import dev.buildbuddy.model.PetHost
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/** When to run the desktop companion, and the command line that runs it. */
object CompanionCommand {

    const val MAIN_CLASS = "dev.buildbuddy.companion.MainKt"

    /** Plugin layout: `<plugin>/lib/studio-plugin.jar` and `<plugin>/companion/`. */
    fun companionDir(ownJar: Path): Path? {
        if (!ownJar.fileName.toString().endsWith(".jar")) return null
        val lib = ownJar.parent ?: return null
        return lib.parent?.resolve("companion")
    }

    fun wanted(config: BuddyConfig, windows: Boolean): Boolean =
        windows && config.enabled && config.petLives == PetHost.DESKTOP

    /**
     * The bundled companion on the IDE's own runtime, which always has AWT. `javaw` so no console
     * window opens. The quick JIT only: the pet's drawing code is a few huge methods that the
     * optimising compiler keeps recompiling for minutes, costing more than it saves.
     */
    fun build(javaHome: Path, companionDir: Path): List<String>? {
        val java = listOf("bin/javaw.exe", "bin/java.exe", "bin/java")
            .map(javaHome::resolve)
            .firstOrNull(Files::isRegularFile) ?: return null
        val hasJars = Files.isDirectory(companionDir) &&
            Files.list(companionDir).use { files -> files.anyMatch { it.toString().endsWith(".jar") } }
        if (!hasJars) return null
        return listOf(
            java.toString(),
            "-XX:TieredStopAtLevel=1",
            "-Xmx96m",
            "-Xss512k",
            "-XX:+UseSerialGC",
            "-cp",
            companionDir.toString() + File.separator + "*",
            MAIN_CLASS,
        )
    }
}
