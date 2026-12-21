package dev.buildbuddy.store

import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardCopyOption

/** What [InitScriptInstaller.install] did, so the host can decide whether to say anything. */
enum class InstallOutcome {
    /** The jar and the script were already the right version. */
    UP_TO_DATE,

    /** BuildBuddy was not installed before this call. */
    INSTALLED,

    /** An older version was replaced. */
    UPDATED,

    /** Somebody else's `buildbuddy.gradle` is in the way, so nothing was touched. */
    FOREIGN_SCRIPT,

    /** The jar could not be copied or the script could not be written. */
    FAILED,
}

data class InstallResult(
    val outcome: InstallOutcome,
    val jar: Path? = null,
    val script: Path? = null,
    val error: String? = null,
) {
    val changedSomething: Boolean
        get() = outcome == InstallOutcome.INSTALLED || outcome == InstallOutcome.UPDATED
}

/**
 * Puts the Gradle plugin jar in `~/.buildbuddy/lib` and an init script in
 * `<gradleUserHome>/init.d`, so every build on the machine records itself.
 *
 * This is the one piece of BuildBuddy that writes outside its own home directory, so it is
 * careful about it: it only ever creates or removes a file called `buildbuddy.gradle`, it checks
 * the file is ours before replacing it, and [uninstall] puts the machine back as it found it.
 *
 * It lives in the data layer rather than in the IDE plugin so it can be tested without an IDE.
 */
class InitScriptInstaller(
    private val paths: BuddyPaths,
    private val gradleUserHome: Path,
) {

    val initScript: Path get() = gradleUserHome.resolve("init.d").resolve(InitScriptTemplate.FILE_NAME)

    fun installedJars(): List<Path> {
        if (!Files.isDirectory(paths.libDir)) return emptyList()
        return Files.list(paths.libDir).use { stream ->
            stream.filter { JAR_NAME.matches(it.fileName.toString()) }.sorted().toList()
        }
    }

    /**
     * Copies [jarSource] to `~/.buildbuddy/lib/buildbuddy-gradle-<version>.jar` and writes the
     * init script that points at it, unless both are already current.
     *
     * [jarSource] is opened only when a copy is actually needed, so the usual IDE start reads
     * nothing but two file stamps.
     */
    fun install(version: String, jarSource: () -> InputStream?): InstallResult =
        // Several projects opening at once, or two IDEs starting together, all install. The lock
        // makes them take turns, and each re-checks what the one before it left behind.
        BuddyLock.exclusive(paths) { installLocked(version, jarSource) }

    private fun installLocked(version: String, jarSource: () -> InputStream?): InstallResult {
        val target = paths.gradlePluginJar(version)
        val script = initScript
        val existing = AtomicFiles.readOrNull(script)
        if (existing != null && !InitScriptTemplate.isOurs(existing)) {
            return InstallResult(InstallOutcome.FOREIGN_SCRIPT, script = script)
        }

        val wanted = InitScriptTemplate.render(target)
        val jarPresent = Files.isRegularFile(target)
        if (jarPresent && existing == wanted) {
            return InstallResult(InstallOutcome.UP_TO_DATE, target, script)
        }

        return try {
            if (!jarPresent) {
                val stream = jarSource()
                    ?: return InstallResult(
                        InstallOutcome.FAILED,
                        error = "the bundled Gradle plugin jar is missing from the IDE plugin",
                    )
                Files.createDirectories(paths.libDir)
                stream.use { input ->
                    val temp = Files.createTempFile(paths.libDir, "buildbuddy-gradle", ".tmp")
                    try {
                        Files.copy(input, temp, StandardCopyOption.REPLACE_EXISTING)
                        moveIntoPlace(temp, target)
                    } finally {
                        Files.deleteIfExists(temp)
                    }
                }
            }
            Files.createDirectories(script.parent)
            AtomicFiles.write(script, wanted)
            removeOtherVersions(version)
            val first = existing == null && !jarPresent
            InstallResult(
                if (first) InstallOutcome.INSTALLED else InstallOutcome.UPDATED,
                target,
                script,
            )
        } catch (e: IOException) {
            InstallResult(InstallOutcome.FAILED, error = e.message ?: e.toString())
        } catch (e: SecurityException) {
            InstallResult(InstallOutcome.FAILED, error = e.message ?: e.toString())
        }
    }

    /**
     * Moves the freshly copied jar over [target]. On Windows that fails while anything has
     * [target] open: an older BuildBuddy installing without the lock, or a virus scanner looking
     * at the new jar. If what is already there is byte for byte our jar, that is just as good.
     */
    private fun moveIntoPlace(temp: Path, target: Path) {
        try {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: IOException) {
            val same = try {
                Files.isRegularFile(target) && Files.mismatch(temp, target) == -1L
            } catch (_: IOException) {
                false
            }
            if (!same) throw e
        }
    }

    /**
     * Removes the init script, and optionally the jars, leaving the user's build data alone.
     * Returns true when nothing of ours is left in the Gradle home.
     */
    fun uninstall(removeJars: Boolean = false): Boolean {
        var clean = true
        try {
            val script = initScript
            val content = AtomicFiles.readOrNull(script)
            if (content != null) {
                if (InitScriptTemplate.isOurs(content)) {
                    Files.deleteIfExists(script)
                } else {
                    clean = false
                }
            }
            if (removeJars) {
                installedJars().forEach { Files.deleteIfExists(it) }
            }
        } catch (_: IOException) {
            clean = false
        } catch (_: SecurityException) {
            clean = false
        }
        return clean
    }

    /** True when our init script is in place and points at a jar that exists. */
    fun isInstalled(): Boolean {
        val content = AtomicFiles.readOrNull(initScript) ?: return false
        if (!InitScriptTemplate.isOurs(content)) return false
        return installedJars().any { content.contains(it.toString().replace('\\', '/')) }
    }

    private fun removeOtherVersions(keep: String) {
        val keepName = paths.gradlePluginJar(keep).fileName.toString()
        installedJars().forEach { jar ->
            if (jar.fileName.toString() != keepName) {
                try {
                    Files.deleteIfExists(jar)
                } catch (_: IOException) {
                    // A jar held open by a running build; the next start will clear it.
                }
            }
        }
    }

    companion object {
        private val JAR_NAME = Regex("""buildbuddy-gradle-.+\.jar""")

        const val ENV_GRADLE_USER_HOME = "GRADLE_USER_HOME"

        /** `GRADLE_USER_HOME` if it is set, otherwise `~/.gradle`. */
        fun detectGradleUserHome(
            env: (String) -> String? = System::getenv,
            property: (String) -> String? = System::getProperty,
            userHome: String = System.getProperty("user.home"),
        ): Path {
            val fromProperty = property("gradle.user.home")?.trim().orEmpty()
            val fromEnv = env(ENV_GRADLE_USER_HOME)?.trim().orEmpty()
            val chosen = when {
                fromProperty.isNotEmpty() -> fromProperty
                fromEnv.isNotEmpty() -> fromEnv
                else -> Paths.get(userHome).resolve(".gradle").toString()
            }
            return Paths.get(chosen).toAbsolutePath().normalize()
        }
    }
}
