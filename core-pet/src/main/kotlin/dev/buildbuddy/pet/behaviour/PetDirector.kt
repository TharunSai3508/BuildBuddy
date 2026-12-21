package dev.buildbuddy.pet.behaviour

import dev.buildbuddy.model.BuildEvent
import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.model.PetStage
import dev.buildbuddy.pet.PetCanvas
import dev.buildbuddy.pet.PetClock
import dev.buildbuddy.pet.PetMath.clamp
import dev.buildbuddy.pet.PetRandom
import dev.buildbuddy.pet.dragon.DragonState
import dev.buildbuddy.pet.dragon.DragonStages
import dev.buildbuddy.pet.dragon.ParticleKind
import dev.buildbuddy.pet.fx.SpeechBubble
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * Everything the prototype's page runtime does around a [PetScene]: the speech bubble, the
 * pointer (click, drag and throw), the reaction to a finished build, naps during slow builds,
 * reduced motion and the Homebody unlock.
 *
 * A host feeds it what it knows — the pet's stats with [sync], running builds with [builds],
 * finished builds with [onBuild], the mouse with the pointer calls — steps it on a fixed clock
 * with [step] and paints it with [draw]. It decides nothing about files, threads or toolkits, so
 * the IDE overlay and the desktop companion behave identically.
 */
class PetDirector(
    val scene: PetScene,
    private val random: PetRandom = PetRandom.system(),
    private val clock: PetClock = PetClock.system(),
) {
    enum class Cursor { DEFAULT, POINTER, GRABBING }

    val bubble = SpeechBubble()

    /** Whether a build that runs past its expected time sends the pet home. */
    var napDuringSlowBuilds: Boolean = true

    /** Set by the host from `ui-state.json`, so Homebody is only ever earned once. */
    var homebodyUnlocked: Boolean = false

    /** Called once, when the pet first settles in its home. The host stores and announces it. */
    var onHomebody: (() -> Unit)? = null

    var cursor: Cursor = Cursor.DEFAULT
        private set

    private var synced = false

    /** The pet went home because a build was slow, so its end is greeted with a question. */
    private var nappingForSlowBuild = false

    private val timers = ArrayList<Pair<Double, () -> Unit>>()

    init {
        scene.onSay = { bubble.say(it) }
        scene.onEnteredHome = { unlockHomebody() }
        scene.dragon.onHatch = { bubble.say("Hi! I’m ${name()}!") }
    }

    private fun name(): String = scene.petName ?: PetProfile.of(scene.species).defaultName

    // ---- what the host knows ----

    /**
     * The pet's stats and settings. Call on every new snapshot; changing species puts the pet
     * back at its starting place, anything else is applied in place.
     */
    fun sync(
        species: PetSpecies,
        name: String?,
        stageIndex: Int,
        failStreak: Int,
        mood: Int,
        reduceMotion: Boolean = scene.reduceMotion,
        napAfterSeconds: Double = scene.idleSeconds,
    ) {
        scene.stageIndex = stageIndex
        scene.failStreak = failStreak
        scene.mood = mood
        scene.petName = name?.takeIf { it.isNotBlank() }
        scene.reduceMotion = reduceMotion
        scene.idleSeconds = napAfterSeconds
        if (scene.species != species) {
            // Setting the species resets the scene, egg or grown dragon to match the stage.
            bubble.clear()
            scene.species = species
        } else if (!synced) {
            // The first read places the pet for the saved stage. Later stage changes arrive as
            // build events, which grow or hatch the pet on screen instead of jumping.
            scene.reset()
        }
        synced = true
    }

    /**
     * What `live.json` says. A running build keeps the pet from napping on a whim; an overdue one
     * sends it home, if the user wants that.
     */
    fun builds(running: Boolean, overdue: Boolean) {
        scene.busy = running
        if (overdue && napDuringSlowBuilds && !nappingForSlowBuild && !scene.atHome()) {
            nappingForSlowBuild = true
            scene.goHome(GoHomeReason.BUILD)
        }
    }

    /** A build finished. The prototype's `runBuild` tail and `reactTo`. */
    fun onBuild(event: BuildEvent) {
        scene.markActive()
        val slow = nappingForSlowBuild
        nappingForSlowBuild = false
        val react = { reactTo(event, slow) }
        when {
            // Reduced motion keeps the pet indoors; it still answers from there.
            scene.reduceMotion -> react()
            scene.atHome() -> scene.wake(if (slow) "Huh? Is it done?" else null, react)
            else -> {
                scene.sim.stopGoingHome()
                react()
            }
        }
    }

    private fun reactTo(e: BuildEvent, slow: Boolean) {
        val fixed = e.previousFailStreak > 0
        val calm = scene.reduceMotion
        val successLine = if (fixed) "You fixed it!" else if (slow) "Finally! ${e.gainText}" else "${e.gainText}!"
        val failLine = when {
            e.sick -> "I don’t feel so good…"
            e.failStreak > 1 -> "Oh no, again… (${e.failStreak} in a row)"
            else -> "Oh no! It broke."
        }
        val dragon = scene.dragon
        if (scene.isDragon) {
            when {
                dragon.egg != null && e.failed -> say("The egg shivers.")
                e.failed -> {
                    if (e.sick) dragon.smoke() else dragon.tear()
                    say(failLine)
                    if (!calm) dragon.resume()
                }
                dragon.egg != null -> if (e.grewTo == null) say("The egg wobbles…")
                else -> {
                    if (!calm && dragon.state != DragonState.DRAG) dragon.celebrate(if (fixed) 5.0 else 3.0)
                    if (fixed) fireworks()
                    say(successLine)
                }
            }
        } else if (e.failed) {
            scene.sim.burst(PetParticleKind.TEAR, 3)
            if (!calm) scene.sim.restAfterFailure()
            say(failLine)
        } else {
            if (!calm) scene.sim.hop(if (fixed) 460.0 else 340.0)
            scene.sim.beHappy(1.6)
            scene.sim.burst(PetParticleKind.HEART, if (fixed) 6 else 3)
            say(successLine)
        }
        val grewTo = e.grewTo
        if (!e.failed && grewTo != null) grew(grewTo)
        e.unlocked.forEach { say("★ ${it.title}!") }
        if (e.unlocked.isNotEmpty()) {
            if (scene.isDragon) dragon.burst(ParticleKind.SPARK, 8) else scene.sim.burst(PetParticleKind.STAR, 8)
        }
    }

    /** The prototype's `grewFx`. */
    private fun grew(stage: PetStage) {
        val dragon = scene.dragon
        if (scene.isDragon && dragon.egg != null) {
            dragon.hatch(DragonStages.segmentsFor(1))
            return
        }
        say(if (stage == PetStage.LEGEND) "I’m a Legend now!" else "I grew into a ${stage.displayName(scene.species)}!")
        if (scene.isDragon) {
            dragon.burst(ParticleKind.SPARK, 24)
        } else {
            scene.sim.burst(PetParticleKind.STAR, 14)
            scene.sim.beHappy(1.6)
        }
    }

    /** Five bursts of sparks across the sky, 0.22 s apart. */
    private fun fireworks() {
        for (i in 0 until 5) {
            after(i * 0.22) {
                scene.dragon.burst(
                    ParticleKind.SPARK, 12,
                    random.between(scene.world.width * 0.15, scene.world.width * 0.85),
                    random.between(scene.world.height * 0.15, scene.world.height * 0.5),
                )
            }
        }
    }

    private fun say(line: String) = bubble.say(line)

    private fun after(seconds: Double, action: () -> Unit) {
        timers.add(seconds to action)
    }

    private fun unlockHomebody() {
        if (homebodyUnlocked) return
        homebodyUnlocked = true
        say("★ Homebody!")
        onHomebody?.invoke()
    }

    // ---- the clock ----

    /** One fixed simulation step. */
    fun step(dt: Double) {
        if (timers.isNotEmpty()) {
            val due = ArrayList<() -> Unit>()
            val iterator = timers.listIterator()
            while (iterator.hasNext()) {
                val (left, action) = iterator.next()
                if (left - dt <= 0) {
                    iterator.remove()
                    due.add(action)
                } else {
                    iterator.set(left - dt to action)
                }
            }
            due.forEach { it() }
        }
        if (scene.reduceMotion && !scene.atHome() && !held()) {
            scene.goHome(GoHomeReason.IDLE, quiet = true)
        }
        scene.update(dt)
        // The prototype only unlocks Homebody as a quadruped walks in; the dragon coils up
        // instead, so it earns the badge the first time it falls asleep in its pagoda.
        if (scene.isDragon && scene.asleep()) unlockHomebody()
        bubble.update(dt)
    }

    fun draw(canvas: PetCanvas) {
        drawHome(canvas)
        drawPet(canvas)
    }

    /** The home layer: see [PetScene.drawHome]. */
    fun drawHome(canvas: PetCanvas) = scene.drawHome(canvas)

    /** The pet layer, with its speech bubble. Drawn over [drawHome]. */
    fun drawPet(canvas: PetCanvas) {
        scene.drawPet(canvas)
        val a = scene.anchorPoint()
        bubble.draw(canvas, a.x, a.y, scene.world.width)
    }

    // ---- the pointer ----

    private class Press(val x: Double, val y: Double, val onPet: Boolean, val onHome: Boolean)

    private var press: Press? = null
    private var dragging = false
    private val samples = ArrayDeque<DoubleArray>()

    private fun held(): Boolean =
        scene.sim.state == PetSimState.HELD || scene.dragon.state == DragonState.DRAG

    /** True over the pet, its home or the bubble: the only places the overlay takes the mouse. */
    fun hit(x: Double, y: Double): Boolean =
        dragging || scene.hitPet(x, y) || scene.hitHome(x, y) || bubble.hit(x, y)

    /** A button went down. Returns true when the press is ours. */
    fun pointerDown(x: Double, y: Double, timeMs: Long): Boolean {
        val onPet = scene.hitPet(x, y)
        val onHome = scene.hitHome(x, y)
        if (!onPet && !onHome) return false
        press = Press(x, y, onPet, onHome)
        return true
    }

    fun pointerMove(x: Double, y: Double, timeMs: Long) {
        scene.sim.lookAt = LookTarget(x, y)
        val p = press
        val indoors = scene.sim.state == PetSimState.HOME || scene.sim.state == PetSimState.ENTER
        if (p != null && !dragging && p.onPet && !scene.asleep() && !indoors &&
            hypot(x - p.x, y - p.y) > 5
        ) {
            dragging = true
            samples.clear()
            scene.startDrag(p.x, p.y)
            if (scene.isDragon) {
                say(if (scene.dragon.hit(p.x, p.y) == 0) "Hey! My whiskers!" else "Let go of my tail!")
            } else {
                scene.sim.rot = 0.0
                say(random.pick(listOf("Hey! Put me down!", "Whoa!", "Where are we going?")))
            }
            cursor = Cursor.GRABBING
        }
        if (dragging) {
            if (scene.isDragon) {
                scene.dragTo(x, y)
            } else {
                val prevX = scene.sim.x
                val w = scene.world
                scene.dragTo(clamp(x, 20.0, w.width - 20), clamp(y, 0.0, w.height - 20))
                scene.sim.rot = clamp(scene.sim.rot * 0.85 - (scene.sim.x - prevX) * 0.012, -0.6, 0.6)
            }
            samples.addLast(doubleArrayOf(x, y, timeMs.toDouble()))
            while (samples.size > 6) samples.removeFirst()
        } else if (p == null) {
            cursor = if (scene.hitPet(x, y) || scene.hitHome(x, y)) Cursor.POINTER else Cursor.DEFAULT
        }
    }

    /** The mouse left the overlay: stop following it with the eyes. */
    fun pointerExit() {
        if (!dragging) {
            scene.sim.lookAt = null
            cursor = Cursor.DEFAULT
        }
    }

    fun pointerUp(timeMs: Long) {
        val p = press ?: return
        press = null
        scene.markActive()
        if (dragging) {
            dragging = false
            cursor = Cursor.DEFAULT
            var vx = 0.0
            var vy = 0.0
            val a = samples.firstOrNull()
            val b = samples.lastOrNull()
            if (a != null && b != null && b[2] > a[2]) {
                val dt = max(0.016, (b[2] - a[2]) / 1000)
                vx = clamp((b[0] - a[0]) / dt, -1100.0, 1100.0)
                vy = clamp((b[1] - a[1]) / dt, -1100.0, 1100.0)
            }
            scene.endDrag(vx, vy)
            if (abs(vx) + abs(vy) > 700) say("Wheeeee!")
            return
        }
        when {
            scene.atHome() && (p.onPet || p.onHome) -> scene.wake()
            p.onHome -> scene.goHome(GoHomeReason.MANUAL)
            p.onPet -> if (scene.isDragon) {
                scene.dragon.celebrate(2.0)
                say("Grrr… ♥")
            } else {
                scene.sim.hop(300.0)
                scene.sim.beHappy(1.2)
                scene.sim.burst(PetParticleKind.HEART, 2)
                say(random.pick(listOf("Hi!", "♥", "Pet me more!")))
            }
        }
    }
}
