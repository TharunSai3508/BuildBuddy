package dev.buildbuddy.gradle.collect

import dev.buildbuddy.engine.BuildProcessResult
import dev.buildbuddy.engine.BuildProcessor
import dev.buildbuddy.model.BuildOutcome
import dev.buildbuddy.model.BuildRecord
import dev.buildbuddy.model.InvokedFrom
import dev.buildbuddy.render.ConsoleGlyphs
import dev.buildbuddy.render.ConsoleRenderer
import dev.buildbuddy.store.BuddyPaths
import dev.buildbuddy.store.BuildLogStore
import dev.buildbuddy.store.ConfigStore
import dev.buildbuddy.store.StateStore
import org.gradle.api.flow.FlowAction
import org.gradle.api.flow.FlowParameters
import org.gradle.api.logging.Logging
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.services.ServiceReference
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Optional
import org.gradle.api.flow.BuildWorkResult
import java.nio.charset.Charset
import java.nio.file.Paths
import java.time.ZoneId

/**
 * Runs once at the end of every build, success or failure.
 *
 * This is where the record is built and appended, the pet and achievement engines run, and the
 * one-line mood is printed. The Flow API is used precisely because it fires on failed builds and
 * survives the configuration cache.
 */
abstract class RecordBuildAction : FlowAction<RecordBuildAction.Params> {

    interface Params : FlowParameters {
        @get:Input
        val buildResult: Property<BuildWorkResult>

        @get:ServiceReference(BuddyCollector.NAME)
        val collector: Property<BuddyCollector>

        @get:Input
        val homeDir: Property<String>

        @get:Input
        val projectKey: Property<String>

        @get:Input
        val projectName: Property<String>

        @get:Input
        val requestedTasks: ListProperty<String>

        @get:Input
        val gradleVersion: Property<String>

        @get:Input
        val invokedFromIde: Property<Boolean>

        /** Absent for builds without AGP. */
        @get:Input
        @get:Optional
        val agpVersion: Property<String>
    }

    override fun execute(parameters: Params) {
        try {
            record(parameters)
        } catch (t: Throwable) {
            LOG.info("BuildBuddy could not record this build: ${t.javaClass.simpleName}")
        }
    }

    private fun record(parameters: Params) {
        val collector = parameters.collector.orNull ?: return
        val paths = BuddyPaths.at(Paths.get(parameters.homeDir.get()))
        val config = ConfigStore(paths).read()
        if (!config.enabled) {
            collector.clearLive()
            return
        }

        val failure = parameters.buildResult.get().failure.orElse(null)
        val finishedAt = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()

        val record = BuildRecord(
            id = collector.buildId,
            startedAt = collector.startedAt,
            finishedAt = finishedAt,
            durationMs = (finishedAt - collector.startedAt).coerceAtLeast(0),
            zone = zone.id,
            outcome = if (failure == null) BuildOutcome.SUCCESS else BuildOutcome.FAILURE,
            projectKey = parameters.projectKey.get(),
            projectName = parameters.projectName.get(),
            requestedTasks = parameters.requestedTasks.get(),
            tasksExecuted = collector.tasksExecuted,
            tasksUpToDate = collector.tasksUpToDate,
            tasksFromCache = collector.tasksFromCache,
            slowestTask = collector.slowestTask,
            failedTaskPath = collector.failedTaskPath,
            // The class name only: failure messages routinely carry paths and secrets.
            failureType = failure?.let { rootCause(it).javaClass.name },
            invokedFrom = if (parameters.invokedFromIde.get()) InvokedFrom.IDE else InvokedFrom.CLI,
            gradleVersion = parameters.gradleVersion.get(),
            agpVersion = parameters.agpVersion.orNull,
        )

        BuildLogStore(paths).append(record, zone)

        // The engines run inside the locked read-modify-write, so what we print is exactly what
        // was saved even when two builds finish at the same moment.
        var processed: BuildProcessResult? = null
        StateStore(paths).update { before ->
            val result = BuildProcessor.process(before, record, zone)
            processed = result
            result.state
        }

        collector.clearLive()

        val outcome = processed ?: return
        if (config.consoleOutput) {
            val glyphs = ConsoleGlyphs.forCharset(Charset.defaultCharset())
            ConsoleRenderer.render(outcome, glyphs).forEach { LOG.lifecycle(it) }
        }
    }

    private fun rootCause(throwable: Throwable): Throwable {
        var current = throwable
        val seen = HashSet<Throwable>()
        while (current.cause != null && seen.add(current)) {
            current = current.cause!!
        }
        return current
    }

    companion object {
        private val LOG = Logging.getLogger(RecordBuildAction::class.java)
    }
}
