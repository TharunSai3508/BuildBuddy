package dev.buildbuddy.model

import java.time.ZoneId
import java.time.ZonedDateTime

/** Hand-made records, so every store and engine test reads like a sentence. */
object TestRecords {

    val ZONE: ZoneId = ZoneId.of("Europe/Berlin")

    fun at(
        year: Int,
        month: Int,
        day: Int,
        hour: Int = 10,
        minute: Int = 0,
        zone: ZoneId = ZONE,
    ): Long = ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    fun record(
        id: String = "id-1",
        startedAt: Long = at(2026, 4, 1),
        durationMs: Long = 30_000,
        outcome: BuildOutcome = BuildOutcome.SUCCESS,
        projectKey: String = "proj",
        projectName: String = "demo",
        requestedTasks: List<String> = listOf(":app:assembleDebug"),
        tasksExecuted: Int = 12,
        tasksUpToDate: Int = 3,
        tasksFromCache: Int = 5,
        slowestTask: SlowestTask? = SlowestTask(":app:compileDebugKotlin", 12_000),
        failedTaskPath: String? = null,
        failureType: String? = null,
        invokedFrom: InvokedFrom = InvokedFrom.CLI,
        zone: ZoneId = ZONE,
    ) = BuildRecord(
        id = id,
        startedAt = startedAt,
        finishedAt = startedAt + durationMs,
        durationMs = durationMs,
        zone = zone.id,
        outcome = outcome,
        projectKey = projectKey,
        projectName = projectName,
        requestedTasks = requestedTasks,
        tasksExecuted = tasksExecuted,
        tasksUpToDate = tasksUpToDate,
        tasksFromCache = tasksFromCache,
        slowestTask = slowestTask,
        failedTaskPath = failedTaskPath,
        failureType = failureType,
        invokedFrom = invokedFrom,
        gradleVersion = "8.13",
        agpVersion = "8.7.3",
    )

    fun failed(
        id: String = "id-fail",
        startedAt: Long = at(2026, 4, 1),
        durationMs: Long = 15_000,
        projectKey: String = "proj",
        zone: ZoneId = ZONE,
    ) = record(
        id = id,
        startedAt = startedAt,
        durationMs = durationMs,
        outcome = BuildOutcome.FAILURE,
        projectKey = projectKey,
        zone = zone,
        failedTaskPath = ":app:compileDebugKotlin",
        failureType = "org.gradle.api.tasks.TaskExecutionException",
    )
}
