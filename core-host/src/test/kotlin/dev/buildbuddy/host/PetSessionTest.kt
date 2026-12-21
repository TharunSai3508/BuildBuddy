package dev.buildbuddy.host

import dev.buildbuddy.model.BuddyConfig
import dev.buildbuddy.model.BuddyState
import dev.buildbuddy.model.HistorySummary
import dev.buildbuddy.model.LiveBuild
import dev.buildbuddy.model.PetHost
import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.model.PetState
import dev.buildbuddy.model.UiState
import dev.buildbuddy.model.UnlockedAchievement
import dev.buildbuddy.pet.PetClock
import dev.buildbuddy.pet.PetRandom
import dev.buildbuddy.pet.PetWorld
import dev.buildbuddy.pet.behaviour.GoHomeReason
import dev.buildbuddy.pet.behaviour.PetDirector
import dev.buildbuddy.pet.behaviour.PetScene
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PetSessionTest {

    private val now = 1_800_000_000_000L
    private val clock = PetClock.Companion.Fixed(now)

    private fun session(host: PetHost = PetHost.IDE): PetSession {
        val scene = PetScene(PetWorld(800.0, 300.0), PetSpecies.DRAGON, PetRandom.seeded(1), clock)
        return PetSession(PetDirector(scene, PetRandom.seeded(2), clock), host) { clock.nowMs() }
    }

    private fun snapshot(
        builds: Int = 0,
        xp: Int = 0,
        failStreak: Int = 0,
        config: BuddyConfig = BuddyConfig(species = PetSpecies.CAT, petName = "Mochi"),
        live: List<LiveBuild> = emptyList(),
        ui: UiState = UiState(),
    ) = BuddySnapshot(
        state = BuddyState(
            pet = PetState(species = config.species, xp = xp, failStreak = failStreak, lastBuildAt = now),
            history = HistorySummary(totalBuilds = builds),
        ),
        live = live,
        config = config,
        readAtMs = now,
        ui = ui,
    )

    @Test
    fun `the first snapshot sets the pet up without reacting to old builds`() {
        val s = session()
        s.apply(snapshot(builds = 40, xp = 400))
        assertEquals(PetSpecies.CAT, s.director.scene.species)
        assertEquals("Mochi", s.director.scene.petName)
        assertEquals(2, s.director.scene.stageIndex)
        assertTrue(s.director.bubble.recent.isEmpty())
    }

    @Test
    fun `a later snapshot with a new build makes the pet react`() {
        val s = session()
        s.apply(snapshot(builds = 1, xp = 10))
        s.apply(snapshot(builds = 2, xp = 20))
        assertEquals("+10 xp!", s.director.bubble.recent.last())
    }

    @Test
    fun `settings are applied`() {
        val s = session()
        s.apply(
            snapshot(
                config = BuddyConfig(
                    species = PetSpecies.DOG, petName = "Rex", napAfterSeconds = 60,
                    napDuringSlowBuilds = false, reducedMotion = true,
                ),
            ),
        )
        assertEquals(PetSpecies.DOG, s.director.scene.species)
        assertEquals(60.0, s.director.scene.idleSeconds)
        assertTrue(s.director.scene.reduceMotion)
        assertFalse(s.director.napDuringSlowBuilds)
    }

    @Test
    fun `the overlay only shows when BuildBuddy is on and the pet lives in the IDE`() {
        val s = session()
        s.apply(snapshot())
        assertTrue(s.visible)
        s.apply(snapshot(config = BuddyConfig(enabled = false)))
        assertFalse(s.visible)
        s.apply(snapshot(config = BuddyConfig(petLives = PetHost.DESKTOP)))
        assertFalse(s.visible)
    }

    @Test
    fun `an overdue build sends the pet home on the next tick`() {
        val s = session()
        val overdue = LiveBuild("b", "k", "app", now - 120_000, 60_000)
        s.apply(snapshot(live = listOf(overdue)))
        s.tick()
        assertEquals(GoHomeReason.BUILD, s.director.scene.sim.why)
    }

    @Test
    fun `homebody from ui-state is remembered`() {
        val s = session()
        s.apply(snapshot(ui = UiState(unlocked = listOf(UnlockedAchievement("homebody", 1)))))
        assertTrue(s.director.homebodyUnlocked)
    }

    @Test
    fun `the desktop companion shows the pet only when it lives on the desktop`() {
        val desktop = session(PetHost.DESKTOP)
        desktop.apply(snapshot())
        assertFalse(desktop.visible, "petLives is ide by default")
        desktop.apply(snapshot(config = BuddyConfig(species = PetSpecies.CAT, petName = "Mochi", petLives = PetHost.DESKTOP)))
        assertTrue(desktop.visible)
        desktop.apply(snapshot(config = BuddyConfig(enabled = false, petLives = PetHost.DESKTOP)))
        assertFalse(desktop.visible)
    }
}
