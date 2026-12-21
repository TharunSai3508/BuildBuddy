package dev.buildbuddy.gradle.wrapped

import dev.buildbuddy.engine.WrappedAggregator
import dev.buildbuddy.model.WrappedPeriod
import dev.buildbuddy.model.WrappedReport
import dev.buildbuddy.render.Format
import dev.buildbuddy.render.WrappedHtmlRenderer
import dev.buildbuddy.store.BuddyPaths
import dev.buildbuddy.store.BuildLogStore
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.nio.file.Paths
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * `./gradlew buildbuddyWrapped` - prints a short summary and writes the shareable HTML card.
 *
 * Defaults to the current month. `-Pperiod=2026` does a year, `-Pperiod=2026-04` a specific month.
 */
abstract class BuildBuddyWrappedTask : DefaultTask() {

    @get:Input
    abstract val homeDir: Property<String>

    /** Empty means "the current month", resolved when the task runs. */
    @get:Input
    abstract val periodText: Property<String>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val logFiles: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    init {
        // A report, not a build artifact: always regenerate so "today" means today.
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun generate() {
        val zone = ZoneId.systemDefault()
        val requested = periodText.get().trim()
        val period = when {
            requested.isEmpty() -> currentMonth(zone)
            else -> WrappedPeriod.parse(requested)
                ?: throw GradleException(
                    "BuildBuddy: could not read -Pperiod=$requested. Use 2026 or 2026-04."
                )
        }

        val paths = BuddyPaths.at(Paths.get(homeDir.get()))
        val records = BuildLogStore(paths).readForYear(period.year, zone)
        val report = WrappedAggregator.aggregate(records, period, zone)

        val html = WrappedHtmlRenderer.render(report)
        val target = paths.wrappedCard(period.key)
        java.nio.file.Files.createDirectories(target.parent)
        java.nio.file.Files.write(target, html.toByteArray(Charsets.UTF_8))

        summary(report).forEach { logger.lifecycle(it) }
        logger.lifecycle("  card: ${target.toAbsolutePath()}")
    }

    private fun currentMonth(zone: ZoneId): WrappedPeriod {
        val now = ZonedDateTime.now(zone)
        return WrappedPeriod(now.year, now.monthValue)
    }

    private fun summary(report: WrappedReport): List<String> = buildList {
        add("")
        add("Gradle Wrapped — ${report.period.label}")
        if (!report.enoughData) {
            add("  Only ${Format.plural(report.totalBuilds, "build")} so far.")
            add("  Wrapped needs ${WrappedReport.MIN_BUILDS}; keep building.")
            return@buildList
        }
        add("  ${report.totalBuilds} builds, ${report.successRate}% green")
        add("  You waited ${Format.hours(report.totalWaitMs)} ${Format.funUnit(report.totalWaitMs)}")
        report.longestBuild?.let {
            add("  Longest: ${Format.duration(it.durationMs)} on ${it.weekday} at ${it.timeOfDay}")
        }
        report.fastestBuild?.let { add("  Fastest real build: ${Format.duration(it.durationMs)}") }
        report.favouriteHour?.let { add("  Favourite hour: ${Format.hourLabel(it)}") }
        add("  Best green streak: ${report.bestGreenStreak}")
        if (report.tasksTotal > 0) {
            add("  Cache hero: ${report.cacheRate}% of ${report.tasksTotal} tasks")
        }
        report.topProjects.firstOrNull()?.let {
            add("  Top project: ${it.name} (${Format.duration(it.durationMs)})")
        }
        report.personality?.let { add("  You are: ${it.title}") }
    }
}
