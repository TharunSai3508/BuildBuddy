package dev.buildbuddy.pet

import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.pet.behaviour.GoHomeReason
import dev.buildbuddy.pet.behaviour.PaintPacer
import dev.buildbuddy.pet.behaviour.PetDirector
import dev.buildbuddy.pet.behaviour.PetScene
import dev.buildbuddy.pet.behaviour.PetSimState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PaintPacerTest {

    private val clock = PetClock.Companion.Fixed(0)

    private fun director(species: PetSpecies = PetSpecies.CAT): PetDirector {
        val scene = PetScene(PetWorld(width = 1200.0, height = 400.0), species, PetRandom.seeded(3), clock)
        return PetDirector(scene, PetRandom.seeded(4), clock).apply { sync(species, "Mochi", 2, 0, 65) }
    }

    /** How many of [frames] simulation frames get painted. */
    private fun painted(d: PetDirector, pacer: PaintPacer, frames: Int, each: () -> Unit = {}): Int {
        var count = 0
        repeat(frames) {
            clock.advance(17)
            d.step(1.0 / 60)
            each()
            if (pacer.shouldPaint(d)) count++
        }
        return count
    }

    @Test
    fun `the first frame is always painted`() {
        assertTrue(PaintPacer().shouldPaint(director()))
    }

    @Test
    fun `asleep at home it paints ten times a second`() {
        val d = director()
        d.scene.goHome(GoHomeReason.MANUAL, quiet = true)
        var frames = 0
        while (d.scene.sim.state != PetSimState.HOME && frames++ < 60 * 60) { clock.advance(17); d.step(1.0 / 60) }
        repeat(120) { clock.advance(17); d.step(1.0 / 60) } // settle in
        assertEquals(PetSimState.HOME, d.scene.sim.state)
        d.bubble.update(10.0)
        val pacer = PaintPacer()
        assertEquals(10, painted(d, pacer, 60), "one second at 60 Hz")
    }

    @Test
    fun `walking it paints thirty times a second`() {
        val d = director()
        val pacer = PaintPacer()
        var walking = 0
        var paints = 0
        repeat(600) {
            clock.advance(17)
            d.step(1.0 / 60)
            val moving = d.scene.sim.state == PetSimState.WANDER
            val p = pacer.shouldPaint(d)
            if (moving) { walking++; if (p) paints++ }
        }
        assertTrue(walking > 60, "the cat should wander in ten seconds")
        assertTrue(paints in walking / 2 - 3..walking / 2 + 3, "$paints of $walking walking frames")
    }

    @Test
    fun `held in the hand it paints every frame`() {
        val d = director()
        d.scene.startDrag(d.scene.sim.x, d.scene.sim.y)
        val pacer = PaintPacer()
        assertEquals(60, painted(d, pacer, 60) { d.scene.dragTo(d.scene.sim.x, d.scene.sim.y) })
    }

    @Test
    fun `a roaming dragon never drops below thirty`() {
        val d = director(PetSpecies.DRAGON)
        d.sync(PetSpecies.DRAGON, "Lei", 2, 0, 65)
        val pacer = PaintPacer()
        assertTrue(painted(d, pacer, 120) >= 59)
    }
}
