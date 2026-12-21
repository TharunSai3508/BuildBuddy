package dev.buildbuddy.companion

import dev.buildbuddy.host.BuddySnapshot
import dev.buildbuddy.host.Debouncer
import dev.buildbuddy.host.SnapshotReader
import dev.buildbuddy.store.BuddyPaths
import java.nio.file.ClosedWatchServiceException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.StandardWatchEventKinds
import java.nio.file.WatchService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Watches `~/.buildbuddy` and hands every changed snapshot to [onSnapshot], off the UI thread.
 * The same reader and debounce as the IDE; the companion only ever reads these files.
 */
class StateFeed(private val paths: BuddyPaths, private val onSnapshot: (BuddySnapshot) -> Unit) {

    private val executor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "BuildBuddy companion reader").apply { isDaemon = true }
    }
    private val reader = SnapshotReader(paths)
    private val debouncer = Debouncer(executor, DEBOUNCE_MS) { read(force = false) }
    private var watcher: WatchService? = null

    fun start() {
        Files.createDirectories(paths.home)
        executor.execute { read(force = true) }
        val service = FileSystems.getDefault().newWatchService()
        paths.home.register(
            service,
            StandardWatchEventKinds.ENTRY_CREATE,
            StandardWatchEventKinds.ENTRY_MODIFY,
            StandardWatchEventKinds.ENTRY_DELETE,
        )
        watcher = service
        Thread({ loop(service) }, "BuildBuddy companion watcher").apply { isDaemon = true }.start()
        // Running builds become overdue with time, not with file changes; and a missed watch
        // event must not leave the pet stale for long.
        executor.scheduleWithFixedDelay({ read(force = false) }, POLL_S, POLL_S, TimeUnit.SECONDS)
    }

    private fun loop(service: WatchService) {
        try {
            while (true) {
                val key = service.take()
                val relevant = key.pollEvents().any { event ->
                    (event.context() as? java.nio.file.Path)?.fileName?.toString() in FILES
                }
                key.reset()
                if (relevant) debouncer.request()
            }
        } catch (_: ClosedWatchServiceException) {
        } catch (_: InterruptedException) {
        }
    }

    private fun read(force: Boolean) {
        try {
            reader.readIfChanged(force)?.let(onSnapshot)
        } catch (_: Throwable) {
            // Half-written files are retried on the next change.
        }
    }

    fun stop() {
        try {
            watcher?.close()
        } catch (_: Exception) {
        }
        executor.shutdownNow()
    }

    private companion object {
        const val DEBOUNCE_MS = 250L
        const val POLL_S = 5L
        val FILES = setOf("state.json", "live.json", "config.json", "ui-state.json")
    }
}
