package dev.buildbuddy.store

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId

/**
 * Every file BuildBuddy owns, in one place.
 *
 * The home directory is `~/.buildbuddy` unless `BUILDBUDDY_HOME` says otherwise. Tests always
 * set that variable, so they never touch the real one.
 */
class BuddyPaths(val home: Path) {

    val libDir: Path get() = home.resolve("lib")
    val wrappedDir: Path get() = home.resolve("wrapped")

    val stateFile: Path get() = home.resolve("state.json")
    val configFile: Path get() = home.resolve("config.json")
    val liveFile: Path get() = home.resolve("live.json")
    val uiStateFile: Path get() = home.resolve("ui-state.json")
    val companionLockFile: Path get() = home.resolve("companion.lock")

    /** One log file per year keeps individual files small. */
    fun buildLog(year: Int): Path = home.resolve("builds-$year.jsonl")

    fun buildLogFor(epochMs: Long, zone: ZoneId): Path =
        buildLog(Instant.ofEpochMilli(epochMs).atZone(zone).year)

    /** Every build log on disk, oldest year first. */
    fun allBuildLogs(): List<Path> {
        if (!Files.isDirectory(home)) return emptyList()
        return Files.list(home).use { stream ->
            stream.filter { LOG_NAME.matches(it.fileName.toString()) }
                .sorted(compareBy { it.fileName.toString() })
                .toList()
        }
    }

    fun gradlePluginJar(version: String): Path = libDir.resolve("buildbuddy-gradle-$version.jar")

    fun wrappedCard(periodKey: String): Path = wrappedDir.resolve("$periodKey.html")

    fun ensureHome(): Path {
        Files.createDirectories(home)
        return home
    }

    companion object {
        const val ENV_HOME = "BUILDBUDDY_HOME"
        private val LOG_NAME = Regex("""builds-\d{4}\.jsonl""")

        /** The real locations, honouring `BUILDBUDDY_HOME`. */
        fun detect(
            env: (String) -> String? = System::getenv,
            userHome: String = System.getProperty("user.home"),
        ): BuddyPaths {
            val override = env(ENV_HOME)?.trim().orEmpty()
            val home =
                if (override.isNotEmpty()) Paths.get(override)
                else Paths.get(userHome).resolve(".buildbuddy")
            return BuddyPaths(home.toAbsolutePath().normalize())
        }

        fun at(home: Path): BuddyPaths = BuddyPaths(home.toAbsolutePath().normalize())

        /**
         * Identifies a project without storing its path: a SHA-256 of the normalised absolute
         * path, truncated to 16 hex characters (plenty against collisions here).
         */
        fun projectKey(rootDir: Path): String = projectKey(
            rootDir.toAbsolutePath().normalize().toString().replace('\\', '/').lowercase()
        )

        fun projectKey(normalisedPath: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(normalisedPath.toByteArray(Charsets.UTF_8))
            return digest.take(8).joinToString("") { "%02x".format(it) }
        }
    }
}
