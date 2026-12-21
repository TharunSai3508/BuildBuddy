package dev.buildbuddy.pet

import dev.buildbuddy.model.Achievement
import dev.buildbuddy.model.BuildEvent
import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.model.PetStage
import dev.buildbuddy.pet.behaviour.GoHomeReason
import dev.buildbuddy.pet.behaviour.PetDirector
import dev.buildbuddy.pet.behaviour.PetScene
import dev.buildbuddy.pet.behaviour.PetSimState
import dev.buildbuddy.pet.fx.SpeechBubble
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val STEP = 1.0 / 60

/** The prototype's page runtime: bubbles, pointer, build reactions and naps. */
class PetDirectorTest {

    private val clock = PetClock.Companion.Fixed(0)

    private fun director(species: PetSpecies = PetSpecies.CAT, stage: Int = 1): PetDirector {
        val scene = PetScene(PetWorld(width = 800.0, height = 300.0), species, PetRandom.seeded(5), clock)
        val d = PetDirector(scene, PetRandom.seeded(6), clock)
        d.sync(species, "Mochi", stage, failStreak = 0, mood = 65)
        return d
    }

    private fun PetDirector.run(seconds: Double) {
        repeat((seconds / STEP).toInt()) {
            clock.advance(17)
            step(STEP)
        }
    }

    private fun green(xp: Int = 10, prev: Int = 0) = BuildEvent(
        builds = 1, failed = false, failStreak = 0, previousFailStreak = prev,
        xpGained = xp, fasterThanUsual = xp == 15,
    )

    private fun red(streak: Int) = BuildEvent(
        builds = 1, failed = true, failStreak = streak, previousFailStreak = streak - 1,
        xpGained = 0, fasterThanUsual = false,
    )

    // ---- the bubble ----

    @Test
    fun `a bubble shows for 2_1 seconds and keeps at most two waiting`() {
        val b = SpeechBubble()
        b.say("one")
        b.say("two")
        b.say("three")
        b.say("four")
        assertEquals("one", b.text)
        b.update(2.2)
        assertEquals("three", b.text, "the oldest waiting line is dropped")
        b.update(2.2)
        assertEquals("four", b.text)
        b.update(2.2)
        assertNull(b.text)
    }

    // ---- build reactions ----

    @Test
    fun `a green build hops with hearts and says the gain`() {
        val d = director()
        d.run(1.0)
        d.onBuild(green())
        assertEquals("+10 xp!", d.bubble.recent.last())
        assertTrue(d.scene.sim.particles.any { it.kind.name == "HEART" })
    }

    @Test
    fun `failures escalate from broken to again to sick`() {
        val d = director()
        d.onBuild(red(1))
        assertEquals("Oh no! It broke.", d.bubble.recent.last())
        d.onBuild(red(2))
        assertEquals("Oh no, again… (2 in a row)", d.bubble.recent.last())
        d.sync(PetSpecies.CAT, "Mochi", 1, failStreak = 5, mood = 30)
        d.onBuild(red(5))
        assertEquals("I don’t feel so good…", d.bubble.recent.last())
    }

    @Test
    fun `a failure leaves the pet resting`() {
        val d = director()
        d.run(0.5)
        d.onBuild(red(1))
        assertEquals(PetSimState.PAUSE, d.scene.sim.state)
        assertEquals(dev.buildbuddy.pet.quadruped.QuadPose.REST, d.scene.sim.currentPose())
    }

    @Test
    fun `a fix is celebrated`() {
        val d = director()
        d.onBuild(green(prev = 3))
        assertEquals("You fixed it!", d.bubble.recent.last())
    }

    @Test
    fun `growth and unlocks are announced`() {
        val d = director()
        d.onBuild(
            green().copy(
                grewTo = PetStage.JUNIOR,
                unlocked = listOf(Achievement("night-owl", "Night Owl", "", "🦉")),
            ),
        )
        assertTrue("I grew into a Junior!" in d.bubble.recent, d.bubble.recent.toString())
        assertTrue("★ Night Owl!" in d.bubble.recent, d.bubble.recent.toString())
    }

    // ---- naps ----

    @Test
    fun `an overdue build sends the pet home and its end wakes it with a question`() {
        val d = director()
        d.run(1.0)
        d.builds(running = true, overdue = true)
        d.run(0.1)
        assertEquals(GoHomeReason.BUILD, d.scene.sim.why)
        d.run(20.0)
        assertTrue(d.scene.atHome())

        d.builds(running = false, overdue = false)
        d.onBuild(green())
        assertTrue("Huh? Is it done?" in d.bubble.recent, d.bubble.recent.toString())
        d.run(2.0)
        assertTrue("Finally! +10 xp" in d.bubble.recent, d.bubble.recent.toString())
        assertFalse(d.scene.atHome())
    }

    @Test
    fun `a slow build does not send the pet home when that is turned off`() {
        val d = director()
        d.napDuringSlowBuilds = false
        d.run(1.0)
        d.builds(running = true, overdue = true)
        d.run(5.0)
        assertFalse(d.scene.atHome())
    }

    @Test
    fun `homebody unlocks once, the first time the pet settles in`() {
        val d = director()
        var unlocks = 0
        d.onHomebody = { unlocks++ }
        d.scene.goHome(GoHomeReason.MANUAL)
        d.run(20.0)
        assertEquals(1, unlocks)
        assertTrue("★ Homebody!" in d.bubble.recent)
        d.scene.wake()
        d.run(3.0)
        d.scene.goHome(GoHomeReason.MANUAL)
        d.run(20.0)
        assertEquals(1, unlocks)
    }

    @Test
    fun `homebody is not repeated when it was already earned`() {
        val d = director()
        d.homebodyUnlocked = true
        var unlocks = 0
        d.onHomebody = { unlocks++ }
        d.scene.goHome(GoHomeReason.MANUAL)
        d.run(20.0)
        assertEquals(0, unlocks)
    }

    @Test
    fun `a dragon earns homebody when it coils up asleep at home`() {
        val d = director(PetSpecies.DRAGON, stage = 2)
        var unlocks = 0
        d.onHomebody = { unlocks++ }
        d.scene.goHome(GoHomeReason.MANUAL)
        d.run(20.0)
        assertEquals(1, unlocks)
    }

    @Test
    fun `reduced motion keeps the pet home but it still answers builds`() {
        val d = director()
        d.sync(PetSpecies.CAT, "Mochi", 1, 0, 65, reduceMotion = true)
        d.run(20.0)
        assertTrue(d.scene.atHome())
        d.onBuild(green())
        d.run(3.0)
        assertTrue(d.scene.atHome())
        assertTrue("+10 xp!" in d.bubble.recent)
    }

    // ---- pointer ----

    private fun PetDirector.petCentre(): Pair<Double, Double> {
        val b = scene.sim.boundingBox()
        return (b[0] + b[2] / 2) to (b[1] + b[3] / 2)
    }

    @Test
    fun `only the pet, its home and the bubble take the mouse`() {
        val d = director()
        d.run(0.5)
        val (px, py) = d.petCentre()
        assertTrue(d.hit(px, py))
        val hb = d.scene.box()
        assertTrue(d.hit(hb.x, hb.y - 5))
        assertFalse(d.hit(5.0, 5.0))

        d.bubble.say("Hi!")
        d.draw(RecordingCanvas(800.0, 300.0))
        val r = d.bubble.bounds!!
        assertTrue(d.hit(r[0] + 2, r[1] + 2))
    }

    @Test
    fun `dragging picks the pet up and a fast release throws it`() {
        val d = director()
        d.run(0.5)
        val (px, py) = d.petCentre()
        assertTrue(d.pointerDown(px, py, 0))
        d.pointerMove(px + 10, py - 10, 16)
        assertEquals(PetSimState.HELD, d.scene.sim.state)
        assertEquals(PetDirector.Cursor.GRABBING, d.cursor)
        d.pointerMove(px + 40, py - 60, 32)
        d.pointerMove(px + 80, py - 120, 48)
        d.pointerUp(64)
        assertEquals(PetSimState.FALL, d.scene.sim.state)
        assertTrue(d.scene.sim.vx in 1.0..1100.0, "vx=${d.scene.sim.vx}")
        assertTrue("Wheeeee!" in d.bubble.recent)
    }

    @Test
    fun `clicking the home sends the pet in and clicking again calls it out`() {
        val d = director()
        d.run(0.5)
        val hb = d.scene.box()
        d.pointerDown(hb.x, hb.y - 5, 0)
        d.pointerUp(10)
        assertEquals(GoHomeReason.MANUAL, d.scene.sim.why)
        d.run(20.0)
        assertTrue(d.scene.atHome())
        d.pointerDown(hb.x, hb.y - 5, 30_000)
        d.pointerUp(30_010)
        d.run(1.0)
        assertFalse(d.scene.atHome())
    }

    @Test
    fun `a press outside the pet is not taken`() {
        val d = director()
        assertFalse(d.pointerDown(5.0, 5.0, 0))
    }

    // ---- the Legend aura ----

    private fun auraFills(stage: Int): Int {
        val d = director(stage = stage)
        d.run(0.5)
        val gold = PetColor.rgba(255, 205, 70, 0.35)
        var count = 0
        val spy = object : PetCanvas by RecordingCanvas(800.0, 300.0) {
            override fun fillPaint(paint: PetPaint) {
                if (paint is PetPaint.Radial && paint.stops.first().color == gold) count++
            }
        }
        d.draw(spy)
        return count
    }

    @Test
    fun `only a Legend glows`() {
        assertEquals(1, auraFills(4))
        assertEquals(0, auraFills(3))
    }

    // ---- layers, for hosts that show home and pet in separate windows ----

    @Test
    fun `drawing the home then the pet is exactly drawing the scene`() {
        for (species in PetSpecies.values()) {
            val d = director(species, stage = 4)
            d.onBuild(green())
            for (moment in 0 until 4) {
                d.run(1.3)
                if (moment == 2) d.scene.goHome(GoHomeReason.MANUAL)
                val whole = RecordingCanvas(800.0, 300.0).also { d.draw(it) }
                val layered = RecordingCanvas(800.0, 300.0).also { d.drawHome(it); d.drawPet(it) }
                assertEquals(whole.ops, layered.ops, "$species at moment $moment")
            }
        }
    }

    @Test
    fun `the pet layer is small and moves with the pet, the home layer stays put`() {
        val d = director(PetSpecies.CAT, stage = 2)
        d.run(1.0)
        val measure = { text: String, size: Double, _: Boolean -> text.length * size * 0.55 }
        val home = BoundsCanvas(800.0, 300.0, measure).also { d.drawHome(it) }.bounds()!!
        val pet = BoundsCanvas(800.0, 300.0, measure).also { d.drawPet(it) }.bounds()!!
        assertTrue(home.left > 600, "the home sits in the bottom-right corner: $home")
        assertTrue(pet.width < 200 && pet.height < 200, "just the pet: $pet")
        assertTrue(pet.left <= d.scene.sim.x && d.scene.sim.x <= pet.right)

        d.run(3.0)
        val homeLater = BoundsCanvas(800.0, 300.0, measure).also { d.drawHome(it) }.bounds()!!
        assertEquals(home, homeLater)
    }
}
