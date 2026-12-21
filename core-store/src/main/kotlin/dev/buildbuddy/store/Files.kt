package dev.buildbuddy.store

import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/**
 * A cross-process lock around `~/.buildbuddy/`.
 *
 * Several Gradle builds can finish at the same moment, so the append to the log and the
 * read-modify-write of `state.json` both happen while this lock is held. Within one JVM an
 * `OverlappingFileLockException` is possible, so the JVM-wide monitor is taken first.
 */
object BuddyLock {
    private val inProcess = Any()
    private const val LOCK_FILE = ".buddy.lock"

    /**
     * Runs [block] holding the exclusive lock. If the lock cannot be taken at all (a read-only
     * home, an exotic filesystem), [block] still runs: losing a record is better than failing
     * a build.
     */
    fun <T> exclusive(paths: BuddyPaths, block: () -> T): T = synchronized(inProcess) {
        val lockPath = paths.home.resolve(LOCK_FILE)
        var channel: FileChannel? = null
        var lock: FileLock? = null
        try {
            Files.createDirectories(paths.home)
            channel = FileChannel.open(
                lockPath,
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE,
            )
            lock = try {
                channel.lock()
            } catch (_: OverlappingFileLockException) {
                null
            }
            block()
        } catch (_: IOException) {
            block()
        } finally {
            try {
                lock?.release()
            } catch (_: IOException) {
                // The lock is gone either way.
            }
            try {
                channel?.close()
            } catch (_: IOException) {
                // Nothing useful to do.
            }
        }
    }
}

/** Small file helpers shared by the stores. */
object AtomicFiles {

    /**
     * Writes [text] by way of a temp file in the same directory and an atomic rename, so a
     * reader never sees a half-written file.
     */
    fun write(path: Path, text: String) {
        val parent = path.parent
        Files.createDirectories(parent)
        val temp = Files.createTempFile(parent, path.fileName.toString(), ".tmp")
        try {
            Files.write(
                temp,
                text.toByteArray(Charsets.UTF_8),
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE,
            )
            try {
                Files.move(
                    temp,
                    path,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            try {
                Files.deleteIfExists(temp)
            } catch (_: IOException) {
                // Already moved, which is the happy path.
            }
        }
    }

    /** Reads a whole file, or null when it is missing or unreadable. */
    fun readOrNull(path: Path): String? = try {
        if (Files.isRegularFile(path)) String(Files.readAllBytes(path), Charsets.UTF_8) else null
    } catch (_: IOException) {
        null
    }

    /** Appends one line, creating the file if needed. */
    fun appendLine(path: Path, line: String) {
        Files.createDirectories(path.parent)
        Files.write(
            path,
            (line + "\n").toByteArray(Charsets.UTF_8),
            StandardOpenOption.CREATE,
            StandardOpenOption.WRITE,
            StandardOpenOption.APPEND,
        )
    }
}
