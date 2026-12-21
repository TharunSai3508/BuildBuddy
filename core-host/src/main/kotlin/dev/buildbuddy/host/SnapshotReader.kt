package dev.buildbuddy.host

import dev.buildbuddy.model.BuddyConfig
import dev.buildbuddy.model.BuddyState
import dev.buildbuddy.model.UiState
import dev.buildbuddy.store.BuddyPaths
import dev.buildbuddy.store.ConfigStore
import dev.buildbuddy.store.LiveStore
import dev.buildbuddy.store.StateStore
import dev.buildbuddy.store.UiStateStore
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Future
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * Reads `state.json`, `live.json`, `config.json` and `ui-state.json` into a [BuddySnapshot], and says when
 * nothing changed since the last read so listeners are not woken for nothing.
 *
 * Change is judged by file content, not timestamps: the files are a few kilobytes, and a
 * timestamp's resolution (two seconds on FAT, coarse on some network drives) can hide a rewrite
 * that landed within the same tick.
 *
 * Holds no IntelliJ types, so it is tested against a temp home without starting an IDE.
 */
class SnapshotReader(
    private val paths: BuddyPaths,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val state = StateStore(paths)
    private val live = LiveStore(paths)
    private val config = ConfigStore(paths)
    private val ui = UiStateStore(paths)

    private var lastContent: List<String?>? = null

    /** Null when the files are exactly as they were at the last read, unless [force]. */
    @Synchronized
    fun readIfChanged(force: Boolean = false): BuddySnapshot? {
        val content = listOf(paths.stateFile, paths.liveFile, paths.configFile, paths.uiStateFile).map(::text)
        if (!force && content == lastContent) return null
        lastContent = content
        val now = clock()
        return BuddySnapshot(
            state = attempt(BuddyState()) { state.read() },
            live = attempt(emptyList()) { live.read(now) },
            config = attempt(BuddyConfig.DEFAULT) { config.read() },
            ui = attempt(UiState()) { ui.read() },
            readAtMs = now,
        )
    }

    private fun text(file: Path): String? = try {
        if (Files.isRegularFile(file)) Files.readString(file) else null
    } catch (_: Exception) {
        null
    }

    private fun <T> attempt(fallback: T, block: () -> T): T = try {
        block()
    } catch (_: Exception) {
        fallback
    }
}

/**
 * Collapses a burst of requests into one run of [action], [delayMs] after the last request.
 *
 * Gradle rewrites `live.json` and `state.json` back to back at the end of a build, and a file
 * watcher reports each write (sometimes twice), so without this the pet would be told about one
 * build three or four times.
 */
class Debouncer(
    private val executor: ScheduledExecutorService,
    private val delayMs: Long,
    private val action: () -> Unit,
) {
    private var pending: Future<*>? = null

    @Synchronized
    fun request() {
        pending?.cancel(false)
        pending = executor.schedule(::run, delayMs, TimeUnit.MILLISECONDS)
    }

    private fun run() {
        try {
            action()
        } catch (_: Throwable) {
            // A failed read is retried by the next event; it must never kill the executor.
        }
    }
}
