package dev.buildbuddy.model

/** How a build ended. */
enum class BuildOutcome { SUCCESS, FAILURE }

/** Where the build was started from. */
enum class InvokedFrom { IDE, CLI }

/** The slowest task of a build: its path and how long it took. */
data class SlowestTask(val path: String, val durationMs: Long)

/**
 * One recorded root build. This is the single source of truth every feature except
 * What's New is computed from.
 *
 * Deliberately records no file paths and no failure messages: a project is identified by
 * [projectKey] (a hash) and a failure only by its exception class name, because messages
 * routinely contain secrets and absolute paths.
 */
data class BuildRecord(
    /** Schema version of this record. */
    val v: Int = SCHEMA_VERSION,
    /** Random UUID for this build. */
    val id: String,
    val startedAt: Long,
    val finishedAt: Long,
    val durationMs: Long,
    /** IANA zone id the build ran in, so late-night stats stay meaningful across travel. */
    val zone: String,
    val outcome: BuildOutcome,
    /** SHA-256 of the root project directory, so per-project stats work without storing paths. */
    val projectKey: String,
    /** Root project name, for display only. */
    val projectName: String,
    val requestedTasks: List<String> = emptyList(),
    val tasksExecuted: Int = 0,
    val tasksUpToDate: Int = 0,
    val tasksFromCache: Int = 0,
    val slowestTask: SlowestTask? = null,
    val failedTaskPath: String? = null,
    /** Exception class name only, never the message. */
    val failureType: String? = null,
    val invokedFrom: InvokedFrom = InvokedFrom.CLI,
    val gradleVersion: String = "",
    /** Android Gradle Plugin version, or null for non-Android builds. */
    val agpVersion: String? = null,
) {
    val succeeded: Boolean get() = outcome == BuildOutcome.SUCCESS
    val totalTasks: Int get() = tasksExecuted + tasksUpToDate + tasksFromCache

    /** True when real work happened, so no-op builds can be excluded from "fastest build". */
    val didRealWork: Boolean get() = tasksExecuted > 0

    companion object {
        const val SCHEMA_VERSION = 1
    }
}
