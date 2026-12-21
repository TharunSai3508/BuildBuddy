package dev.buildbuddy.engine

import dev.buildbuddy.model.BuildHighlight
import dev.buildbuddy.model.BuildPersonality
import dev.buildbuddy.model.BuildRecord
import dev.buildbuddy.model.NamedCount
import dev.buildbuddy.model.NamedDuration
import dev.buildbuddy.model.WrappedPeriod
import dev.buildbuddy.model.WrappedReport
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale

/**
 * Turns a pile of build records into the Wrapped story.
 *
 * A pure function with the zone passed in, so the whole feature is testable from a hand-written
 * list of records.
 */
object WrappedAggregator {

    fun aggregate(
        records: List<BuildRecord>,
        period: WrappedPeriod,
        zone: ZoneId,
    ): WrappedReport {
        val inPeriod = records.filter { inPeriod(it, period, zone) }.sortedBy { it.startedAt }

        if (inPeriod.size < WrappedReport.MIN_BUILDS) {
            return WrappedReport(
                period = period,
                zone = zone.id,
                totalBuilds = inPeriod.size,
                successes = inPeriod.count { it.succeeded },
                failures = inPeriod.count { !it.succeeded },
                totalWaitMs = inPeriod.sumOf { it.durationMs },
                enoughData = false,
            )
        }

        val successes = inPeriod.count { it.succeeded }
        val longest = inPeriod.maxByOrNull { it.durationMs }
        val fastest = inPeriod.filter { it.succeeded && it.didRealWork }.minByOrNull { it.durationMs }

        val hourCounts = inPeriod.groupingBy { local(it, zone).hour }.eachCount()
        val weekdayCounts = inPeriod.groupingBy { local(it, zone).dayOfWeek }.eachCount()

        val failedTasks = inPeriod.mapNotNull { it.failedTaskPath }.groupingBy { it }.eachCount()
        val mostFailed = failedTasks.maxByOrNull { it.value }?.let { NamedCount(it.key, it.value) }

        val topProjects = inPeriod
            .groupBy { it.projectName.ifBlank { "(unnamed)" } }
            .map { (name, builds) -> NamedDuration(name, builds.sumOf { it.durationMs }) }
            .sortedByDescending { it.durationMs }
            .take(3)

        return WrappedReport(
            period = period,
            zone = zone.id,
            totalBuilds = inPeriod.size,
            successes = successes,
            failures = inPeriod.size - successes,
            totalWaitMs = inPeriod.sumOf { it.durationMs },
            enoughData = true,
            longestBuild = longest?.let { highlight(it, zone) },
            fastestBuild = fastest?.let { highlight(it, zone) },
            favouriteHour = hourCounts.maxByOrNull { it.value }?.key,
            favouriteWeekday = weekdayCounts.maxByOrNull { it.value }?.key
                ?.getDisplayName(TextStyle.FULL, Locale.ENGLISH),
            mostFailedTask = mostFailed,
            bestGreenStreak = bestGreenStreak(inPeriod),
            tasksFromCache = inPeriod.sumOf { it.tasksFromCache },
            tasksTotal = inPeriod.sumOf { it.totalTasks },
            topProjects = topProjects,
            personality = personality(inPeriod, zone),
        )
    }

    fun inPeriod(record: BuildRecord, period: WrappedPeriod, zone: ZoneId): Boolean {
        val time = local(record, zone)
        if (time.year != period.year) return false
        return period.month == null || time.monthValue == period.month
    }

    private fun local(record: BuildRecord, zone: ZoneId): ZonedDateTime {
        val recordZone = runCatching { ZoneId.of(record.zone) }.getOrDefault(zone)
        return Instant.ofEpochMilli(record.startedAt).atZone(recordZone)
    }

    private fun highlight(record: BuildRecord, zone: ZoneId): BuildHighlight {
        val time = local(record, zone)
        return BuildHighlight(
            durationMs = record.durationMs,
            at = record.startedAt,
            weekday = time.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH),
            timeOfDay = "%02d:%02d".format(time.hour, time.minute),
            projectName = record.projectName,
            tasks = record.requestedTasks.joinToString(" ").ifBlank { "(default tasks)" },
        )
    }

    private fun bestGreenStreak(records: List<BuildRecord>): Int {
        var best = 0
        var current = 0
        for (record in records) {
            if (record.succeeded) {
                current++
                if (current > best) best = current
            } else {
                current = 0
            }
        }
        return best
    }

    /**
     * One title, picked by the first rule that fits. Ordered most-specific first so the result
     * is deterministic.
     */
    private fun personality(records: List<BuildRecord>, zone: ZoneId): BuildPersonality {
        val total = records.size
        val lateNight = records.count { local(it, zone).hour >= 22 || local(it, zone).hour < 4 }
        val durations = records.map { it.durationMs }.sorted()
        val median = durations[durations.size / 2]

        var retriesAfterFailure = 0
        records.zipWithNext { previous, next ->
            if (!previous.succeeded && next.startedAt - previous.finishedAt < 2 * 60 * 1000) {
                retriesAfterFailure++
            }
        }
        val failures = records.count { !it.succeeded }

        return when {
            lateNight * 100 >= total * 30 -> BuildPersonality(
                "The Night Owl",
                "More than a third of your builds happened when sensible people were asleep.",
            )
            failures > 0 && retriesAfterFailure * 100 >= failures * 70 -> BuildPersonality(
                "The Optimist",
                "Red build? You hit run again within two minutes. Every time.",
            )
            median < 15_000 -> BuildPersonality(
                "The Speedrunner",
                "Your median build is under fifteen seconds. Frame-perfect.",
            )
            records.sumOf { it.durationMs } > 10L * 60 * 60 * 1000 -> BuildPersonality(
                "The Marathoner",
                "You spent more than ten hours watching Gradle think.",
            )
            else -> BuildPersonality(
                "The Steady Hand",
                "No drama, no all-nighters. Just builds that work.",
            )
        }
    }
}
