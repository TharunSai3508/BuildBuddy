package dev.buildbuddy.pet

import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.pet.behaviour.GoHomeReason
import dev.buildbuddy.pet.behaviour.PetScene
import dev.buildbuddy.pet.behaviour.PetSimState
import dev.buildbuddy.pet.behaviour.Platform
import dev.buildbuddy.pet.behaviour.PlatformSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/** The behaviour runs on a fixed step, so the tests do too. */
private const val STEP = 1.0 / 60

class PetSimTest {

    private fun world() = PetWorld(width = 800.0, height = 480.0)

    private fun scene(
        species: PetSpecies = PetSpecies.CAT,
        seed: Long = 11,
        clock: PetClock.Companion.Fixed = PetClock.Companion.Fixed(0),
        platforms: PlatformSource = PlatformSource { emptyList() },
    ) = PetScene(world(), species, PetRandom.seeded(seed), clock, platforms)

    @Test
    fun `the same seed gives the same run`() {
        fun run(): List<Double> {
            val s = scene(seed = 99)
            s.busy = true
            val trace = ArrayList<Double>()
            repeat(1200) {
                s.update(STEP)
                if (it % 60 == 0) trace.add(Math.round(s.sim.x * 1000) / 1000.0)
            }
            return trace
        }
        assertEquals(run(), run())
    }

    @Test
    fun `an idle pet takes itself home and settles`() {
        val clock = PetClock.Companion.Fixed(0)
        val s = scene(clock = clock)
        s.idleSeconds = 5.0
        var entered = 0
        s.onEnteredHome = { entered++ }

        // past the idle threshold
        clock.advance(6_000)
        repeat(3_000) { s.update(STEP) }

        assertTrue(s.atHome(), "the pet should be home, but is ${s.sim.state}")
        assertEquals(1, entered, "entering the home should fire exactly once")
        repeat(600) { s.update(STEP) }
        assertTrue(s.asleep(), "the cat should reach its sleeping pose")
    }

    @Test
    fun `a busy build keeps the pet out of bed`() {
        val clock = PetClock.Companion.Fixed(0)
        val s = scene(clock = clock)
        s.idleSeconds = 1.0
        s.busy = true
        clock.advance(60_000)
        repeat(600) { s.update(STEP) }
        assertFalse(s.atHome())
    }

    @Test
    fun `waking brings the pet back outside`() {
        val clock = PetClock.Companion.Fixed(0)
        val s = scene(clock = clock)
        s.idleSeconds = 1.0
        clock.advance(2_000)
        repeat(3_000) { s.update(STEP) }
        assertTrue(s.atHome())

        var woke = false
        s.wake(then = { woke = true })
        repeat(300) { s.update(STEP) }
        assertFalse(s.atHome(), "the pet should have left its home")
        assertTrue(woke, "the callback should run once the pet is out")
    }

    @Test
    fun `a thrown pet falls back to the floor`() {
        val s = scene()
        s.busy = true
        repeat(60) { s.update(STEP) }
        s.startDrag(400.0, 100.0)
        s.dragTo(400.0, 100.0)
        s.endDrag(120.0, -200.0)
        assertEquals(PetSimState.FALL, s.sim.state)
        repeat(600) { s.update(STEP) }
        assertEquals(
            s.world.floorY,
            s.sim.y,
            0.5,
            "the pet should come to rest on the floor",
        )
    }

    @Test
    fun `the pet can land on a platform the host offers`() {
        val shelf = Platform(top = 260.0, left = 200.0, right = 600.0, key = "shelf")
        val s = scene(platforms = PlatformSource { listOf(shelf) })
        s.busy = true
        repeat(60) { s.update(STEP) }
        s.sim.x = 400.0
        s.sim.y = 100.0
        s.startDrag(400.0, 100.0)
        s.endDrag(0.0, 20.0)
        // Stop at the landing: left alone the pet would wander on and hop down again.
        var steps = 0
        while (s.sim.state == PetSimState.FALL && steps++ < 600) s.update(STEP)
        assertEquals(PetSimState.LAND, s.sim.state, "the pet should have landed")
        assertEquals(shelf.top, s.sim.y, 0.5, "the pet should have landed on the shelf")
    }

    @Test
    fun `a sick pet moves more slowly than a well one`() {
        fun distance(failStreak: Int): Double {
            val s = scene(seed = 5)
            s.busy = true
            s.failStreak = failStreak
            s.update(STEP)
            s.sim.setState(PetSimState.WANDER, 60.0)
            val start = s.sim.x
            var travelled = 0.0
            var previous = start
            repeat(600) {
                s.update(STEP)
                travelled += abs(s.sim.x - previous)
                previous = s.sim.x
            }
            return travelled
        }
        assertTrue(
            distance(6) < distance(0),
            "a sick pet should cover less ground than a healthy one",
        )
    }

    @Test
    fun `mood and fail streak decide how the pet feels`() {
        val s = scene()
        s.failStreak = 0
        s.mood = 70
        assertFalse(s.sick)
        assertFalse(s.sad)
        s.failStreak = 1
        assertTrue(s.sad)
        assertFalse(s.sick)
        s.failStreak = 5
        assertTrue(s.sick)
        assertFalse(s.sad, "a sick pet is not also counted as sad")
        s.failStreak = 0
        s.mood = 20
        assertTrue(s.sad)
    }

    @Test
    fun `a long run never throws, for any species and any stage`() {
        PetSpecies.values().forEach { species ->
            val clock = PetClock.Companion.Fixed(0)
            val s = scene(species = species, seed = 3, clock = clock)
            s.idleSeconds = 4.0
            repeat(5) { stage ->
                s.stageIndex = stage
                repeat(1_200) {
                    s.update(STEP)
                    clock.advance(16)
                }
                val canvas = RecordingCanvas(800.0, 480.0)
                s.draw(canvas)
                assertTrue(canvas.ops.isNotEmpty(), "$species drew nothing at stage $stage")
            }
        }
    }

    @Test
    fun `going home by hand says so and heads for the door`() {
        val s = scene()
        s.busy = true
        val said = ArrayList<String>()
        s.onSay = { said.add(it) }
        repeat(60) { s.update(STEP) }
        s.goHome(GoHomeReason.MANUAL)
        assertTrue(said.any { it.contains("Going home") }, "said: $said")
        repeat(3_000) { s.update(STEP) }
        assertTrue(s.atHome())
    }

    @Test
    fun `a narrower window keeps the pet on the floor and inside the edges`() {
        val s = scene()
        s.sim.x = 700.0
        repeat(30) { s.update(STEP) }
        s.resize(400.0, 200.0)
        assertTrue(s.sim.x in 30.0..370.0, "x=${s.sim.x}")
        assertEquals(s.world.floorY, s.sim.y)
    }

    @Test
    fun `a pet at home stays on its spot when the window resizes`() {
        val clock = PetClock.Companion.Fixed(0)
        val s = scene(clock = clock)
        s.goHome(GoHomeReason.MANUAL)
        repeat(1_200) { s.update(STEP) }
        assertEquals(PetSimState.HOME, s.sim.state)
        s.resize(500.0, 260.0)
        assertEquals(s.spot().x, s.sim.x, 1e-9)
        assertEquals(s.spot().y, s.sim.y, 1e-9)
    }
}
