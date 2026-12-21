package dev.buildbuddy.gradle.collect

import dev.buildbuddy.model.LiveBuild
import dev.buildbuddy.model.SlowestTask
import dev.buildbuddy.store.BuddyPaths
import dev.buildbuddy.store.LiveStore
import dev.buildbuddy.store.StateStore
import org.gradle.api.provider.Property
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.tooling.events.FinishEvent
import org.gradle.tooling.events.OperationCompletionListener
import org.gradle.tooling.events.task.TaskFailureResult
import org.gradle.tooling.events.task.TaskFinishEvent
import org.gradle.tooling.events.task.TaskSuccessResult
import java.nio.file.Paths
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Counts tasks while the build runs and marks the build as live.
 *
 * It is created once per build (the first time Gradle needs the task-completion listener), which
 * is also the only moment we can reliably read the build's start time: with a configuration
 * cache hit the settings script is never evaluated again.
 *
 * Nothing here is allowed to fail a build, so every entry point swallows its errors.
 */
abstract class BuddyCollector :
    BuildService<BuddyCollector.Params>,
    OperationCompletionListener,
    AutoCloseable {

    interface Params : BuildServiceParameters {
        /** Absolute path of `~/.buildbuddy`, resolved at configuration time. */
        val homeDir: Property<String>
        val projectKey: Property<String>
        val projectName: Property<String>

        /**
         * When the settings script was evaluated. Accurate on a normal build, and stale on a
         * configuration cache hit, which is exactly what [startedAt] checks for.
         */
        val configuredAt: Property<Long>
    }

    /** Random id for this build; the live entry and the record share it. */
    val buildId: String = UUID.randomUUID().toString()

    private val createdAt: Long = System.currentTimeMillis()

    /**
     * When the build began.
     *
     * The service is created once execution starts, so on its own it would miss the
     * configuration phase. The settings script records its own timestamp instead; when that
     * value is older than any plausible configuration phase it came from a cached configuration,
     * where there was no configuration phase to miss, and this moment is the better answer.
     */
    val startedAt: Long = run {
        val configured = parameters.configuredAt.getOrElse(0L)
        val configurationTime = createdAt - configured
        if (configured > 0 && configurationTime in 0..MAX_CONFIGURATION_MS) configured else createdAt
    }

    private val executed = AtomicInteger()
    private val upToDate = AtomicInteger()
    private val fromCache = AtomicInteger()
    private val slowest = AtomicReference<SlowestTask?>(null)
    private val failedTask = AtomicReference<String?>(null)

    private val paths: BuddyPaths by lazy {
        BuddyPaths.at(Paths.get(parameters.homeDir.get()))
    }

    init {
        swallow { markLive() }
    }

    val tasksExecuted: Int get() = executed.get()
    val tasksUpToDate: Int get() = upToDate.get()
    val tasksFromCache: Int get() = fromCache.get()
    val slowestTask: SlowestTask? get() = slowest.get()
    val failedTaskPath: String? get() = failedTask.get()

    override fun onFinish(event: FinishEvent) {
        swallow {
            if (event !is TaskFinishEvent) return@swallow
            val path = event.descriptor.taskPath
            when (val result = event.result) {
                is TaskSuccessResult -> {
                    when {
                        result.isFromCache -> fromCache.incrementAndGet()
                        result.isUpToDate -> upToDate.incrementAndGet()
                        else -> executed.incrementAndGet()
                    }
                    noteDuration(path, result.endTime - result.startTime)
                }

                is TaskFailureResult -> {
                    executed.incrementAndGet()
                    failedTask.compareAndSet(null, path)
                    noteDuration(path, result.endTime - result.startTime)
                }

                else -> Unit // Skipped and no-source tasks are not interesting.
            }
        }
    }

    private fun noteDuration(path: String, durationMs: Long) {
        if (durationMs <= 0) return
        slowest.updateAndGet { current ->
            if (current == null || durationMs > current.durationMs) SlowestTask(path, durationMs)
            else current
        }
    }

    /**
     * Adds this build to `live.json` so the pet knows a build is running, even one started from
     * a terminal. The expected duration is twice the project's median, which is read here rather
     * than at configuration time so a cached configuration never serves a stale number.
     */
    private fun markLive() {
        val median = StateStore(paths).read().history
            .statsFor(parameters.projectKey.get())
            ?.medianDurationMs()
        val expected = median?.let { it * 2 } ?: LiveBuild.DEFAULT_EXPECTED_MS
        LiveStore(paths).add(
            LiveBuild(
                id = buildId,
                projectKey = parameters.projectKey.get(),
                projectName = parameters.projectName.get(),
                startedAt = startedAt,
                expectedMs = expected.coerceAtLeast(5_000L),
            )
        )
    }

    /** Removes the live entry. The Flow action normally does this first; this is the safety net. */
    fun clearLive() {
        swallow { LiveStore(paths).remove(buildId) }
    }

    override fun close() {
        clearLive()
    }

    private inline fun swallow(block: () -> Unit) {
        try {
            block()
        } catch (_: Throwable) {
            // BuildBuddy must never fail or slow a build. The plugin logs at info elsewhere.
        }
    }

    companion object {
        const val NAME = "buildBuddyCollector"

        /** Longer than this and the recorded configuration time must be from an earlier build. */
        const val MAX_CONFIGURATION_MS = 10 * 60 * 1000L
    }
}
