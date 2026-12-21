package dev.buildbuddy.engine

import dev.buildbuddy.model.UnlockedAchievement

/**
 * What the achievements gallery shows for each badge: unlocked ones in full with their date,
 * locked ones greyed out, and locked hidden ones as "???" so the surprise survives.
 */
object AchievementGallery {

    data class Tile(
        val id: String,
        val title: String,
        val description: String,
        val icon: String,
        val unlocked: Boolean,
        val unlockedAt: Long?,
    )

    fun tiles(
        fromBuilds: List<UnlockedAchievement>,
        fromUi: List<UnlockedAchievement>,
    ): List<Tile> {
        val unlockedAt = (fromBuilds + fromUi).groupBy { it.id }.mapValues { (_, u) -> u.minOf { it.unlockedAt } }
        return AchievementCatalogue.all.map { a ->
            val at = unlockedAt[a.id]
            when {
                at != null -> Tile(a.id, a.title, a.description, a.icon, true, at)
                a.hidden -> Tile(a.id, MYSTERY, MYSTERY, MYSTERY_ICON, false, null)
                else -> Tile(a.id, a.title, a.description, a.icon, false, null)
            }
        }
    }

    fun summary(tiles: List<Tile>): String = "${tiles.count { it.unlocked }} of ${tiles.size} unlocked"

    private const val MYSTERY = "???"
    private const val MYSTERY_ICON = "❔"
}
