package dev.buildbuddy.engine

import dev.buildbuddy.model.BuildRecord
import dev.buildbuddy.model.HistorySummary
import dev.buildbuddy.model.ProjectStats
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Folds a finished build into the rolling [HistorySummary].
 *
 * Achievement rules read this summary rather than the log, which is what keeps the after-build
 * work constant-time no matter how many thousands of builds are on disk.
 */
object HistoryUpdater {

    fun apply(history: HistorySummary, record: BuildRecord, zone: ZoneId): HistorySummary {
        val local = localTime(record, zone)
        val day = local.toLocalDate().toEpochDay()

        val greenStreak = if (record.succeeded) history.currentGreenStreak + 1 else 0
        val ranClean = record.requestedTasks.any { it.substringAfterLast(':').equals("clean", true) }
        val isWeekend = local.dayOfWeek == DayOfWeek.SATURDAY || local.dayOfWeek == DayOfWeek.SUNDAY

        val existing = history.projects[record.projectKey]
        val stats = existing?.withBuild(record) ?: ProjectStats(
            projectKey = record.projectKey,
            projectName = record.projectName,
            lastBuiltAt = record.finishedAt,
            buildCount = 1,
            recentDurationsMs = listOf(record.durationMs),
        )

        val days = history.projectsByDay
            .plus(day to (history.projectsByDay[day].orEmpty() + record.projectKey))
            .entries
            .sortedByDescending { it.key }
            .take(HistorySummary.DAYS_KEPT)
            .associate { it.key to it.value }

        return history.copy(
            totalBuilds = history.totalBuilds + 1,
            totalFailures = history.totalFailures + if (record.succeeded) 0 else 1,
            cleanTaskRuns = history.cleanTaskRuns + if (ranClean) 1 else 0,
            weekendBuilds = history.weekendBuilds + if (isWeekend) 1 else 0,
            currentGreenStreak = greenStreak,
            bestGreenStreak = maxOf(history.bestGreenStreak, greenStreak),
            projectsByDay = days,
            projects = history.projects + (record.projectKey to stats),
        )
    }

    /** The build's start time in the zone it actually ran in, falling back to [zone]. */
    fun localTime(record: BuildRecord, zone: ZoneId): ZonedDateTime {
        val recordZone = runCatching { ZoneId.of(record.zone) }.getOrDefault(zone)
        return Instant.ofEpochMilli(record.startedAt).atZone(recordZone)
    }
}
