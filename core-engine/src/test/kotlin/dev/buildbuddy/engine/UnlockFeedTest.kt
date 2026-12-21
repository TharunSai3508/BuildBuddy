package dev.buildbuddy.engine

import dev.buildbuddy.model.UnlockedAchievement
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class UnlockFeedTest {

    private fun u(id: String, at: Long) = UnlockedAchievement(id, at)

    @Test
    fun `only unlocks newer than the last one shown, oldest first, from both files`() {
        val feed = UnlockFeed.since(
            lastShownAt = 100,
            fromBuilds = listOf(u("hello-gradle", 50), u("night-owl", 300)),
            fromUi = listOf(u("homebody", 200)),
        )
        assertEquals(listOf("homebody", "night-owl"), feed.map { it.achievement.id })
        assertEquals(300, feed.last().unlockedAt)
    }

    @Test
    fun `nothing new means nothing to show`() {
        assertEquals(emptyList<UnlockFeed.Entry>(), UnlockFeed.since(500, listOf(u("night-owl", 300)), emptyList()))
    }

    @Test
    fun `an unknown id from a newer plugin is skipped`() {
        assertEquals(emptyList<UnlockFeed.Entry>(), UnlockFeed.since(0, listOf(u("from-the-future", 10)), emptyList()))
    }
}
