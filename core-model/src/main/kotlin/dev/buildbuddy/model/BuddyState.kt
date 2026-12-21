package dev.buildbuddy.model

/**
 * What we remember about a single project, so after-build work stays fast no matter how
 * large the log grows.
 */
data class ProjectStats(
    val projectKey: String,
    val projectName: String,
    val lastBuiltAt: Long,
    val buildCount: Int,
    /** Up to [DURATION_SAMPLE] recent durations, newest last. Used for the median. */
    val recentDurationsMs: List<Long> = emptyList(),
) {
    fun medianDurationMs(): Long? {
        if (recentDurationsMs.isEmpty()) return null
        val sorted = recentDurationsMs.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
    }

    fun withBuild(record: BuildRecord): ProjectStats = copy(
        projectName = record.projectName,
        lastBuiltAt = record.finishedAt,
        buildCount = buildCount + 1,
        recentDurationsMs = (recentDurationsMs + record.durationMs).takeLast(DURATION_SAMPLE),
    )

    companion object {
        const val DURATION_SAMPLE = 50
    }
}

/**
 * A lightweight rolling summary of the whole log, kept in `state.json`. Achievement rules read
 * this instead of the full log, so the after-build work stays O(1).
 */
data class HistorySummary(
    val totalBuilds: Int = 0,
    val totalFailures: Int = 0,
    val cleanTaskRuns: Int = 0,
    val weekendBuilds: Int = 0,
    val bestGreenStreak: Int = 0,
    val currentGreenStreak: Int = 0,
    /** Local epoch day -> distinct project keys built that day, for Polyglot Day. */
    val projectsByDay: Map<Long, Set<String>> = emptyMap(),
    val projects: Map<String, ProjectStats> = emptyMap(),
) {
    fun statsFor(projectKey: String): ProjectStats? = projects[projectKey]

    companion object {
        /** Keep day buckets small; only recent days can still unlock Polyglot Day. */
        const val DAYS_KEPT = 7
    }
}

/**
 * Everything the Gradle plugin persists in `state.json`.
 */
data class BuddyState(
    val v: Int = SCHEMA_VERSION,
    val pet: PetState = PetState(),
    val unlocked: List<UnlockedAchievement> = emptyList(),
    val history: HistorySummary = HistorySummary(),
) {
    fun isUnlocked(id: String): Boolean = unlocked.any { it.id == id }

    companion object {
        const val SCHEMA_VERSION = 1
    }
}

/**
 * State owned by whichever host is drawing the pet. Never written by Gradle.
 */
data class UiState(
    val v: Int = 1,
    val petX: Double = 0.0,
    val petY: Double = 0.0,
    val atHome: Boolean = false,
    /** UI-only unlocks, e.g. Homebody. */
    val unlocked: List<UnlockedAchievement> = emptyList(),
) {
    fun isUnlocked(id: String): Boolean = unlocked.any { it.id == id }
}
