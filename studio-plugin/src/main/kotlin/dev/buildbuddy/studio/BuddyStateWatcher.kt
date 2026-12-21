package dev.buildbuddy.studio

import dev.buildbuddy.host.BuddySnapshot
import dev.buildbuddy.host.SnapshotReader
import dev.buildbuddy.host.Debouncer
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.logger
import com.intellij.util.concurrency.AppExecutorUtil
import java.nio.file.ClosedWatchServiceException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardWatchEventKinds
import java.nio.file.WatchService

/**
 * Keeps the IDE's view of `~/.buildbuddy` current and tells everyone on [BuddyStateListener.TOPIC].
 *
 * Every build, from the IDE or a terminal, ends with the Gradle plugin rewriting `state.json`
 * and `live.json`, so one `WatchService` on the home folder sees them all. A change only
 * *requests* a read; the [Debouncer] turns a burst into one read on a pooled thread, and
 * [SnapshotReader] drops reads that found nothing new. Nothing here runs on the EDT.
 */
@Service(Service.Level.APP)
class BuddyStateWatcher : Disposable {

    private val executor = AppExecutorUtil.createBoundedScheduledExecutorService("BuildBuddy state", 1)
    private val reader = SnapshotReader(BuddyFiles.getInstance().paths)
    private val debouncer = Debouncer(executor, DEBOUNCE_MS) { refresh(force = false) }

    @Volatile
    private var watchService: WatchService? = null

    @Volatile
    private var started = false

    /** The most recent snapshot, for a listener that subscribes after the last change. */
    @Volatile
    var latest: BuddySnapshot? = null
        private set

    /** Starts watching. Safe to call from every project's start-up; only the first call counts. */
    fun start() {
        synchronized(this) {
            if (started) return
            started = true
        }
        executor.execute { refresh(force = true) }
        startFileWatcher()
    }

    /** Something may have changed: re-read soon. */
    fun requestRefresh() {
        debouncer.request()
    }

    private fun refresh(force: Boolean) {
        val snapshot = reader.readIfChanged(force) ?: return
        latest = snapshot
        ApplicationManager.getApplication().messageBus
            .syncPublisher(BuddyStateListener.TOPIC)
            .stateChanged(snapshot)
    }

    private fun startFileWatcher() {
        val home = BuddyFiles.getInstance().paths.home
        try {
            Files.createDirectories(home)
            val service = FileSystems.getDefault().newWatchService()
            home.register(
                service,
                StandardWatchEventKinds.ENTRY_CREATE,
                StandardWatchEventKinds.ENTRY_MODIFY,
                StandardWatchEventKinds.ENTRY_DELETE,
            )
            watchService = service
            val thread = Thread({ watchLoop(service) }, "BuildBuddy file watcher")
            thread.isDaemon = true
            thread.start()
        } catch (e: Exception) {
            // Without a watcher the pet still shows the state from start-up, and settings changes
            // still arrive through BuddySettingsListener.
            LOG.info("BuildBuddy cannot watch $home: ${e.javaClass.simpleName}")
        }
    }

    private fun watchLoop(service: WatchService) {
        try {
            while (true) {
                val key = service.take()
                val relevant = key.pollEvents().any { event ->
                    (event.context() as? Path)?.fileName?.toString() in WATCHED
                }
                key.reset()
                if (relevant) debouncer.request()
            }
        } catch (_: ClosedWatchServiceException) {
            // Disposed.
        } catch (_: InterruptedException) {
            // Disposed.
        } catch (e: Exception) {
            LOG.info("BuildBuddy file watcher stopped: ${e.javaClass.simpleName}")
        }
    }

    override fun dispose() {
        try {
            watchService?.close()
        } catch (_: Exception) {
            // Closing is best effort.
        }
        executor.shutdownNow()
    }

    companion object {
        private val LOG = logger<BuddyStateWatcher>()
        private const val DEBOUNCE_MS = 250L
        private val WATCHED = setOf("state.json", "live.json", "config.json", "ui-state.json")

        fun getInstance(): BuddyStateWatcher = service()
    }
}
