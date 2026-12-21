package dev.buildbuddy.render

import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.model.PetState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PetStatusTextTest {

    private val now = 1_800_000_000_000L

    @Test
    fun `the prototype's mood lines`() {
        assertEquals("Mochi is happy", PetStatusText.moodLine(PetState(species = PetSpecies.CAT, mood = 60, lastBuildAt = now), "Mochi", now))
        assertEquals("Mochi is very happy", PetStatusText.moodLine(PetState(mood = 80, lastBuildAt = now), "Mochi", now))
        assertEquals("Mochi is a bit down", PetStatusText.moodLine(PetState(mood = 60, failStreak = 1, lastBuildAt = now), "Mochi", now))
        assertEquals("Mochi doesn’t feel so good", PetStatusText.moodLine(PetState(failStreak = 5, lastBuildAt = now), "Mochi", now))
    }

    @Test
    fun `a week without builds is lonely`() {
        val pet = PetState(mood = 60, lastBuildAt = now - PetState.LONELY_AFTER_MS)
        assertEquals("Mochi misses you", PetStatusText.moodLine(pet, "Mochi", now))
    }

    @Test
    fun `the tooltip names the pet, its stage and its mood`() {
        val pet = PetState(species = PetSpecies.DRAGON, xp = 0, mood = 60, lastBuildAt = now)
        assertEquals("Lei · Egg · Lei is happy", PetStatusText.tooltip(pet, "Lei", now))
    }
}
