package dev.buildbuddy.engine

import dev.buildbuddy.model.BuddyState
import dev.buildbuddy.model.HistorySummary
import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.model.PetStage
import dev.buildbuddy.model.PetState
import dev.buildbuddy.model.UnlockedAchievement
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The IDE sees two `state.json`s, before and after; this is what happened in between. */
class BuildEventsTest {

    private fun state(
        builds: Int,
        xp: Int = 0,
        failStreak: Int = 0,
        species: PetSpecies = PetSpecies.CAT,
        unlocked: List<String> = emptyList(),
    ) = BuddyState(
        pet = PetState(species = species, xp = xp, failStreak = failStreak),
        unlocked = unlocked.map { UnlockedAchievement(it, 1L) },
        history = HistorySummary(totalBuilds = builds),
    )

    @Test
    fun `no new build means no event`() {
        assertNull(BuildEvents.between(state(3, xp = 30), state(3, xp = 30)))
    }

    @Test
    fun `a rewrite that loses builds is not a build`() {
        assertNull(BuildEvents.between(state(5), state(0)))
    }

    @Test
    fun `a plain green build`() {
        val event = BuildEvents.between(state(1, xp = 10), state(2, xp = 20))!!
        assertFalse(event.failed)
        assertFalse(event.fixed)
        assertEquals(10, event.xpGained)
        assertFalse(event.fasterThanUsual)
        assertEquals("+10 xp", event.gainText)
    }

    @Test
    fun `a faster green build is recognised by its bonus`() {
        val event = BuildEvents.between(state(1, xp = 10), state(2, xp = 25))!!
        assertTrue(event.fasterThanUsual)
        assertEquals("+15 xp, faster than usual", event.gainText)
    }

    @Test
    fun `two builds landing together are one event without a faster claim`() {
        val event = BuildEvents.between(state(1, xp = 10), state(3, xp = 25))!!
        assertEquals(2, event.builds)
        assertFalse(event.fasterThanUsual)
        assertEquals("+15 xp", event.gainText)
    }

    @Test
    fun `a failure carries the streak`() {
        val event = BuildEvents.between(state(4, failStreak = 1), state(5, failStreak = 2))!!
        assertTrue(event.failed)
        assertEquals(2, event.failStreak)
        assertFalse(event.sick)
    }

    @Test
    fun `the fifth failure makes the pet sick`() {
        assertTrue(BuildEvents.between(state(4, failStreak = 4), state(5, failStreak = 5))!!.sick)
    }

    @Test
    fun `a green build after failures is a fix`() {
        val event = BuildEvents.between(state(4, failStreak = 3), state(5, xp = 10))!!
        assertTrue(event.fixed)
        assertEquals(3, event.previousFailStreak)
    }

    @Test
    fun `crossing a stage threshold is growth`() {
        val event = BuildEvents.between(state(4, xp = 45), state(5, xp = 55))!!
        assertEquals(PetStage.BABY, event.grewTo)
        assertFalse(event.hatched)
    }

    @Test
    fun `a dragon's first stage up is a hatching`() {
        val event = BuildEvents.between(
            state(4, xp = 45, species = PetSpecies.DRAGON),
            state(5, xp = 55, species = PetSpecies.DRAGON),
        )!!
        assertTrue(event.hatched)
    }

    @Test
    fun `new unlocks are listed with their catalogue entries, old ones are not`() {
        val event = BuildEvents.between(
            state(0, unlocked = listOf("hello-gradle")),
            state(1, xp = 10, unlocked = listOf("hello-gradle", "night-owl")),
        )!!
        assertEquals(listOf("night-owl"), event.unlocked.map { it.id })
        assertEquals("Night Owl", event.unlocked.single().title)
    }
}
