package dev.buildbuddy.engine

import dev.buildbuddy.model.Achievement
import dev.buildbuddy.model.BuddyState
import dev.buildbuddy.model.BuildRecord
import dev.buildbuddy.model.HistorySummary
import dev.buildbuddy.model.UnlockedAchievement
import java.time.ZoneId

/** A badge that was just earned. */
data class Unlock(val achievement: Achievement, val at: Long)

/**
 * Evaluates the catalogue after a build.
 *
 * Only achievements that are still locked are tested, so the cost stays proportional to what is
 * left rather than to the size of the catalogue or the log.
 */
object AchievementEngine {

    fun evaluate(
        before: BuddyState,
        record: BuildRecord,
        history: HistorySummary,
        zone: ZoneId,
    ): List<Unlock> {
        val context = AchievementContext(record, before, history, zone)
        return AchievementCatalogue.rules
            .filterNot { before.isUnlocked(it.id) }
            .filter { rule ->
                // A broken rule must never break a build.
                runCatching { rule.isMet(context) }.getOrDefault(false)
            }
            .map { Unlock(it.achievement, record.finishedAt) }
    }

    fun merge(existing: List<UnlockedAchievement>, unlocks: List<Unlock>): List<UnlockedAchievement> {
        if (unlocks.isEmpty()) return existing
        val known = existing.mapTo(HashSet()) { it.id }
        return existing + unlocks
            .filter { known.add(it.achievement.id) }
            .map { UnlockedAchievement(it.achievement.id, it.at) }
    }
}
