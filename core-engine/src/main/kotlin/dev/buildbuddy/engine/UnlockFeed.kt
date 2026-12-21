package dev.buildbuddy.engine

import dev.buildbuddy.model.Achievement
import dev.buildbuddy.model.UnlockedAchievement

/**
 * Which unlocks a host has not announced yet.
 *
 * Unlocks come from two files: builds write theirs to `state.json`, the pet host writes Homebody
 * to `ui-state.json`. A host remembers the time of the newest unlock it has shown, so each badge
 * is announced exactly once, including ones earned from a terminal while the IDE was closed.
 */
object UnlockFeed {

    data class Entry(val achievement: Achievement, val unlockedAt: Long)

    fun since(
        lastShownAt: Long,
        fromBuilds: List<UnlockedAchievement>,
        fromUi: List<UnlockedAchievement>,
    ): List<Entry> = (fromBuilds + fromUi)
        .filter { it.unlockedAt > lastShownAt }
        .sortedBy { it.unlockedAt }
        .mapNotNull { unlock ->
            AchievementCatalogue.byId(unlock.id)?.let { Entry(it, unlock.unlockedAt) }
        }
}
