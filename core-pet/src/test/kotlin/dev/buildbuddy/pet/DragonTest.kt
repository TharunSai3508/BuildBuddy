package dev.buildbuddy.pet

import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.pet.behaviour.GoHomeReason
import dev.buildbuddy.pet.behaviour.PetScene
import dev.buildbuddy.pet.dragon.Dragon
import dev.buildbuddy.pet.dragon.DragonStages
import dev.buildbuddy.pet.dragon.DragonState
import dev.buildbuddy.pet.dragon.DragonStyle
import dev.buildbuddy.pet.dragon.ParticleKind
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val STEP = 1.0 / 60

class DragonTest {

    private fun dragon(
        segments: Int = 16,
        seed: Long = 1,
        style: DragonStyle = DragonStyle.STORM,
    ): Dragon {
        val world = PetWorld(width = 700.0, height = 460.0, r = 13.0, sp = 6.2)
        return Dragon(world, style, segments, PetRandom.seeded(seed), reduceMotion = true)
    }

    @Test
    fun `the body grows one segment at a time up to the stage length`() {
        val d = dragon(segments = 16)
        d.place(300.0, 200.0, 0.0)
        d.targetN = DragonStages.segmentsFor(4)
        assertEquals(16, d.points.size - 1)
        repeat(600) { d.update(STEP) }
        assertEquals(42, d.points.size - 1, "a Legend dragon has 42 segments")
    }

    @Test
    fun `the body shrinks when the stage drops`() {
        val d = dragon(segments = 32)
        d.place(300.0, 200.0, 0.0)
        d.targetN = 16
        repeat(10) { d.update(STEP) }
        assertEquals(16, d.points.size - 1)
    }

    @Test
    fun `segments stay a fixed distance apart`() {
        val d = dragon(segments = 24)
        d.place(300.0, 200.0, 0.0)
        repeat(600) { d.update(STEP) }
        for (i in 1 until d.points.size) {
            val a = d.points[i - 1]
            val b = d.points[i]
            val gap = kotlin.math.hypot(b.x - a.x, b.y - a.y)
            assertEquals(d.world.sp, gap, 1e-6, "segment $i drifted")
        }
    }

    @Test
    fun `the head stays inside the world`() {
        val d = dragon(segments = 24, seed = 4)
        d.place(50.0, 50.0, 0.0)
        repeat(3_000) { d.update(STEP) }
        val h = d.head!!
        assertTrue(h.x >= 0 && h.x <= d.world.width, "x drifted to ${h.x}")
        assertTrue(h.y >= 0 && h.y <= d.world.height, "y drifted to ${h.y}")
    }

    @Test
    fun `the egg hatches into a dragon and throws shell`() {
        val d = dragon(segments = 16)
        d.makeEgg(300.0, 400.0)
        assertNotNull(d.egg)
        var hatched = false
        d.onHatch = { hatched = true }
        d.hatch(24)
        // The shell only flies for about a second, so look the moment the egg goes.
        var steps = 0
        while (d.egg != null && steps++ < 600) d.update(STEP)
        assertTrue(hatched, "the hatch callback should fire")
        assertNull(d.egg)
        assertTrue(d.points.isNotEmpty(), "a dragon should have appeared")
        assertTrue(
            d.particles.any { it.kind == ParticleKind.SHELL },
            "hatching should scatter shell",
        )
        repeat(1_200) { d.update(STEP) }
        assertEquals(24, d.points.size - 1, "it should grow to the stage it hatched at")
    }

    @Test
    fun `an egg that is not hatching falls to the ground and stays there`() {
        val d = dragon()
        d.makeEgg(300.0, 100.0)
        repeat(300) { d.update(STEP) }
        assertEquals(d.world.height - 2, d.egg!!.y, 0.001)
    }

    @Test
    fun `sleeping coils up and then holds still`() {
        val d = dragon(segments = 24, seed = 8)
        d.place(300.0, 200.0, 0.0)
        d.forceSleep = true
        d.sleep(500.0, 380.0, 60.0)
        repeat(4_000) { d.update(STEP) }
        assertEquals(DragonState.SLEEP, d.state)
        assertTrue(d.asleep, "it should have stopped moving")
        assertEquals(0.0, d.speed, 1e-9)
    }

    @Test
    fun `chasing the pearl ends in a burst and a return to roaming`() {
        val d = dragon(segments = 24, seed = 2)
        d.place(300.0, 200.0, 0.0)
        d.celebrate(1.0)
        assertEquals(DragonState.CHASE, d.state)
        var steps = 0
        while (d.state == DragonState.CHASE && steps++ < 600) d.update(STEP)
        assertEquals(DragonState.ROAM, d.state)
        // The sparks are thrown as the chase ends and fade within about a second.
        assertTrue(
            d.particles.any { it.kind == ParticleKind.SPARK },
            "catching the pearl should throw sparks",
        )
    }

    @Test
    fun `a sick dragon sneezes smoke`() {
        val d = dragon(segments = 24, seed = 6)
        d.place(300.0, 200.0, 0.0)
        d.setState(DragonState.SICK, 999.0)
        repeat(900) { d.update(STEP) }
        assertTrue(
            d.particles.any { it.kind == ParticleKind.SMOKE } || d.jerk > 0,
            "a sick dragon should sneeze",
        )
    }

    @Test
    fun `the same seed gives the same flight`() {
        fun run(): List<Double> {
            val d = dragon(segments = 24, seed = 77)
            d.place(300.0, 200.0, 0.0)
            val trace = ArrayList<Double>()
            repeat(1_200) {
                d.update(STEP)
                if (it % 60 == 0) trace.add(Math.round(d.head!!.x * 1000) / 1000.0)
            }
            return trace
        }
        assertEquals(run(), run())
    }

    @Test
    fun `a sick palette tints the body but leaves the glow alone`() {
        val d = dragon()
        val well = d.palette()
        d.mood = dev.buildbuddy.pet.dragon.DragonMood.SICK
        val ill = d.palette()
        assertTrue(ill.body != well.body, "a sick dragon should look washed out")
        assertEquals(well.glow, ill.glow, "the glow is an rgba literal the prototype never tints")
    }

    @Test
    fun `the dragon scene sends the dragon home to coil round the shrine`() {
        val world = PetWorld(width = 800.0, height = 480.0)
        val clock = PetClock.Companion.Fixed(0)
        val scene = PetScene(world, PetSpecies.DRAGON, PetRandom.seeded(13), clock)
        scene.stageIndex = 2
        scene.reset() // a host sets the stage from the store, then places the pet
        repeat(60) { scene.update(STEP) }
        scene.goHome(GoHomeReason.MANUAL)
        repeat(6_000) { scene.update(STEP) }
        assertTrue(scene.atHome())
        assertEquals(DragonState.SLEEP, scene.dragon.state)
    }

    @Test
    fun `an egg stage dragon starts as an egg`() {
        val world = PetWorld(width = 800.0, height = 480.0)
        val scene = PetScene(world, PetSpecies.DRAGON, PetRandom.seeded(13))
        scene.stageIndex = 0
        scene.reset()
        assertNotNull(scene.dragon.egg)
        scene.stageIndex = 1
        scene.hatch()
        repeat(300) { scene.update(STEP) }
        assertNull(scene.dragon.egg, "it should have hatched")
    }
}
