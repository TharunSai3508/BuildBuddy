package dev.buildbuddy.host

import dev.buildbuddy.model.BuddyConfig
import dev.buildbuddy.model.BuddyState
import dev.buildbuddy.model.LiveBuild
import dev.buildbuddy.model.UiState

/** What the pet needs to know, as of the last read. */
data class BuddySnapshot(
    val state: BuddyState,
    val live: List<LiveBuild>,
    val config: BuddyConfig,
    val readAtMs: Long,
    /** What the pet host itself saved: Homebody and the like. */
    val ui: UiState = UiState(),
) {
    /** A build is running and has already taken longer than it usually does. */
    fun hasOverdueBuild(now: Long = System.currentTimeMillis()): Boolean =
        live.any { !it.isStale(now) && it.isOverdue(now) }

    fun hasRunningBuild(now: Long = System.currentTimeMillis()): Boolean =
        live.any { !it.isStale(now) }
}
