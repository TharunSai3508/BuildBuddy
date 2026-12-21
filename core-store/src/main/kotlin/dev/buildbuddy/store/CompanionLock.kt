package dev.buildbuddy.store

import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/**
 * One companion per user: an exclusive lock on `~/.buildbuddy/companion.lock`, held for the life
 * of the process. The OS releases it however the process ends, so a crash never leaves a stale
 * lock. The IDE uses [isHeld] to ask whether one is running before it starts another.
 */
class CompanionLock private constructor(private val channel: FileChannel, private val lock: FileLock) {

    fun release() {
        try {
            lock.release()
            channel.close()
        } catch (_: Exception) {
        }
    }

    companion object {
        /** The lock, or null when another companion already holds it. */
        fun acquire(lockFile: Path): CompanionLock? {
            Files.createDirectories(lockFile.parent)
            val channel = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE)
            val lock = try {
                channel.tryLock()
            } catch (_: OverlappingFileLockException) {
                null
            }
            if (lock == null) {
                channel.close()
                return null
            }
            return CompanionLock(channel, lock)
        }

        fun isHeld(lockFile: Path): Boolean {
            val held = acquire(lockFile) ?: return true
            held.release()
            return false
        }
    }
}
