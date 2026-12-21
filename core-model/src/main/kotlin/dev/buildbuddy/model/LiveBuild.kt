package dev.buildbuddy.model

/**
 * A build in progress. Written by the Gradle plugin when a build starts and removed when it
 * ends; this is how the pet knows a terminal build is running long.
 */
data class LiveBuild(
    val id: String,
    val projectKey: String,
    val projectName: String,
    val startedAt: Long,
    /** 2x the project's median duration, or 60s when there is no history. */
    val expectedMs: Long,
) {
    fun isStale(now: Long): Boolean = now - startedAt > STALE_AFTER_MS
    fun isOverdue(now: Long): Boolean = now - startedAt > expectedMs

    companion object {
        const val STALE_AFTER_MS = 6L * 60 * 60 * 1000
        const val DEFAULT_EXPECTED_MS = 60_000L
    }
}
