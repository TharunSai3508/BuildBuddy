package dev.buildbuddy.engine

import dev.buildbuddy.model.UnlockedAchievement
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AchievementGalleryTest {

    private fun tiles(build: List<String> = emptyList(), ui: List<String> = emptyList()) =
        AchievementGallery.tiles(
            build.map { UnlockedAchievement(it, 1_000) },
            ui.map { UnlockedAchievement(it, 2_000) },
        )

    @Test
    fun `every badge in the catalogue has a tile, in catalogue order`() {
        assertEquals(AchievementCatalogue.all.map { it.id }, tiles().map { it.id })
    }

    @Test
    fun `a locked visible badge shows its name greyed out`() {
        val owl = tiles().first { it.id == "night-owl" }
        assertFalse(owl.unlocked)
        assertEquals("Night Owl", owl.title)
        assertNull(owl.unlockedAt)
    }

    @Test
    fun `a locked hidden badge is a mystery`() {
        val clean = tiles().first { it.id == "clean-freak" }
        assertEquals("???", clean.title)
        assertEquals("???", clean.description)
        assertEquals("❔", clean.icon)
    }

    @Test
    fun `an unlocked hidden badge is revealed with its date`() {
        val clean = tiles(build = listOf("clean-freak")).first { it.id == "clean-freak" }
        assertTrue(clean.unlocked)
        assertEquals("Clean Freak", clean.title)
        assertEquals(1_000L, clean.unlockedAt)
    }

    @Test
    fun `homebody counts from ui-state`() {
        assertTrue(tiles(ui = listOf("homebody")).first { it.id == "homebody" }.unlocked)
    }

    @Test
    fun `the count says how many of how many`() {
        assertEquals("2 of ${AchievementCatalogue.all.size} unlocked", AchievementGallery.summary(tiles(listOf("night-owl"), listOf("homebody"))))
    }
}
