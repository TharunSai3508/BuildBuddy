package dev.buildbuddy.pet.behaviour

import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.pet.PetCanvas
import dev.buildbuddy.pet.PetClock
import dev.buildbuddy.pet.PetColor
import dev.buildbuddy.pet.PetMath
import dev.buildbuddy.pet.PetRandom
import dev.buildbuddy.pet.PetWorld
import dev.buildbuddy.pet.dragon.Dragon
import dev.buildbuddy.pet.dragon.DragonMood
import dev.buildbuddy.pet.dragon.DragonState
import dev.buildbuddy.pet.dragon.DragonStages
import dev.buildbuddy.pet.dragon.DragonStyle
import dev.buildbuddy.pet.dragon.ParticleKind
import dev.buildbuddy.pet.dragon.drawDragon
import dev.buildbuddy.pet.radial
import dev.buildbuddy.pet.home.HomeBolt
import dev.buildbuddy.pet.home.HomeGeometry
import dev.buildbuddy.pet.home.HomeOptions
import dev.buildbuddy.pet.home.HomeType
import dev.buildbuddy.pet.home.drawHomeAt
import kotlin.math.min

/**
 * One pet, its home and everything around them.
 *
 * The scene owns the simulation; a host drives it with [update] on a fixed step and [draw] when it
 * repaints, and tells it what the pet's stats are through [stageIndex], [failStreak] and [mood].
 * Nothing here touches a file, a thread or a UI toolkit.
 */
class PetScene(
    val world: PetWorld,
    species: PetSpecies,
    private val random: PetRandom = PetRandom.system(),
    private val clock: PetClock = PetClock.system(),
    private val platformSource: PlatformSource = PlatformSource { emptyList() },
) : HomeAnchor {

    var species: PetSpecies = species
        set(value) {
            field = value
            sim.species = value
            reset()
        }

    /** The pet's name, shown on the dog's kennel. */
    var petName: String? = null

    /** 0..4. */
    var stageIndex: Int = 0

    /** Consecutive failed builds; 5 or more makes the pet sick. */
    var failStreak: Int = 0

    /** 0..100. */
    var mood: Int = 65

    var reduceMotion: Boolean = false

    /** Seconds of inactivity before the pet puts itself to bed. */
    var idleSeconds: Double = 300.0

    /** True while a build is running, which keeps the pet from wandering off to nap. */
    var busy: Boolean = false

    var onSay: ((String) -> Unit)? = null
    var onEnteredHome: (() -> Unit)? = null

    val sim: PetSim = PetSim(world, species, this, platformSource, random)

    val dragon: Dragon = Dragon(
        world = world,
        style = DragonStyle.DEFAULT,
        segments = 24,
        random = random,
        reduceMotion = false,
    )

    private var dragonHome: Boolean = false
    private val homeBolt = HomeBolt(0.0, emptyList())
    private var boltNext: Double = 2.0
    private var lastActiveMs: Long = clock.nowMs()

    val isDragon: Boolean get() = species == PetSpecies.DRAGON

    val sick: Boolean get() = failStreak >= 5
    val sad: Boolean get() = !sick && (failStreak > 0 || mood < 40)

    init {
        sim.onSay = { onSay?.invoke(it) }
        sim.onEnteredHome = { onEnteredHome?.invoke() }
        dragon.targetN = 24
        reset()
    }

    /** Puts the pet back at its starting place, after a species or size change. */
    fun reset() {
        if (isDragon) {
            placeDragon()
        } else {
            sim.x = min(world.width * 0.3, box().x - box().width / 2 - 60)
            sim.y = world.floorY
            sim.setState(PetSimState.PAUSE, 1.0)
            dragonHome = false
        }
    }

    /**
     * The area the pet lives in changed size: the prototype's `resize()`. The home moves with the
     * bottom-right corner, a pet at home moves with it, and a pet outside lands back on the
     * floor, inside the edges.
     */
    fun resize(width: Double, height: Double) {
        world.width = width
        world.height = height
        if (isDragon) {
            if (dragonHome) coilAtHome()
            return
        }
        if (sim.state == PetSimState.HOME) {
            val p = spot()
            sim.x = p.x
            sim.y = p.y
        } else if (sim.state != PetSimState.FALL && sim.state != PetSimState.HELD) {
            sim.y = world.floorY
        }
        sim.x = sim.x.coerceIn(30.0, maxOf(30.0, world.width - 30))
    }

    /** Call whenever the user does something, so the idle nap timer restarts. */
    fun markActive() {
        lastActiveMs = clock.nowMs()
    }

    // ---- HomeAnchor ----

    private val homeType: HomeType
        get() = when (species) {
            PetSpecies.CAT -> HomeType.CAT
            PetSpecies.DOG -> HomeType.DOG
            PetSpecies.PANDA -> HomeType.PANDA
            PetSpecies.DRAGON -> HomeType.DRAGON
        }

    private val geometry: HomeGeometry get() = HomeGeometry.of(homeType)

    override fun box(): HomeBox {
        val k = PetProfile.of(species).homeK * world.scale
        val w = geometry.widthRatio * k
        return HomeBox(
            x = world.width - world.homeRightInset - w / 2,
            y = world.height - world.homeBottomInset,
            k = k,
            width = w,
        )
    }

    override fun spot(): HomeSpot {
        val hb = box()
        val g = geometry
        return HomeSpot(
            hb.x + g.spotX * hb.k,
            hb.y - g.spotY * hb.k,
            g.spotScale * hb.k * (0.8 + 0.25 * sim.grow),
        )
    }

    override fun door(): HomeDoor {
        val hb = box()
        val g = geometry
        return HomeDoor(hb.x + g.doorX * hb.k, hb.y - g.doorY * hb.k)
    }

    // ---- behaviour ----

    private fun placeDragon() {
        val hb = box()
        if (stageIndex == 0) {
            dragon.makeEgg(min(world.width * 0.4, hb.x - 120), world.floorY)
            return
        }
        dragon.egg = null
        dragon.n = DragonStages.segmentsFor(stageIndex)
        dragon.targetN = dragon.n
        dragon.place(min(world.width * 0.35, hb.x - 120), world.height * 0.4, 0.0)
        dragon.setState(DragonState.ROAM)
    }

    private fun coilAtHome() {
        val hb = box()
        val g = HomeGeometry.DRAGON
        dragon.forceSleep = true
        dragon.sleep(hb.x + g.spotX * hb.k, hb.y - g.spotY * hb.k, hb.k * 0.27)
    }

    /** True when the pet is tucked into its home. */
    fun atHome(): Boolean = if (isDragon) dragonHome && dragon.egg == null else sim.atHome()

    /** True when the pet is actually asleep, not just indoors. */
    fun asleep(): Boolean =
        if (isDragon) dragonHome && dragon.asleep else sim.asleep()

    fun goHome(reason: GoHomeReason, quiet: Boolean = false) {
        if (isDragon) {
            if (dragonHome || dragon.egg != null) return
            dragonHome = true
            coilAtHome()
            if (!quiet) {
                when (reason) {
                    GoHomeReason.IDLE -> onSay?.invoke("Nap time…")
                    GoHomeReason.BUILD -> onSay?.invoke("This one'll take a while. Wake me up?")
                    GoHomeReason.MANUAL -> onSay?.invoke("Going home!")
                }
            }
            return
        }
        sim.goHome(reason, quiet)
    }

    fun wake(message: String? = null, then: (() -> Unit)? = null) {
        if (!atHome()) {
            then?.invoke()
            return
        }
        markActive()
        if (isDragon) {
            dragonHome = false
            dragon.forceSleep = false
            if (dragon.state == DragonState.SLEEP) {
                dragon.setState(DragonState.ROAM)
            }
            onSay?.invoke(message ?: PetProfile.DRAGON.wakeText)
            then?.invoke()
            return
        }
        sim.wake(message, then)
    }

    /** The happy reaction after a green build. */
    fun celebrate(seconds: Double = 3.0) {
        markActive()
        if (isDragon) {
            dragon.celebrate(seconds)
        } else {
            sim.beHappy(seconds * 0.6)
            sim.hop(520.0)
            sim.burst(PetParticleKind.HEART, 4)
        }
    }

    /** The reaction after a failed build. */
    fun commiserate() {
        markActive()
        if (!isDragon) sim.burst(PetParticleKind.TEAR, 4)
    }

    fun update(dt: Double) {
        sim.stageIndex = stageIndex
        sim.sick = sick
        sim.sad = sad
        sim.reduceMotion = reduceMotion
        dragon.reduceMotion = reduceMotion
        sim.happyMood = mood >= 75

        world.r = world.dragonBaseR * (0.85 + 0.25 * sim.grow)
        if (dragon.egg == null) dragon.targetN = DragonStages.segmentsFor(stageIndex)
        dragon.legend = stageIndex == 4

        // lightning under the dragon's cloud home
        homeBolt.life -= dt
        boltNext -= dt
        if (boltNext <= 0 && isDragon && !reduceMotion) {
            boltNext = random.between(2.5, 6.0)
            homeBolt.life = 0.18
            val x0 = random.between(-0.2, 0.2)
            val pts = ArrayList<DoubleArray>()
            pts.add(doubleArrayOf(x0, -0.06))
            for (i in 1..4) {
                pts.add(doubleArrayOf(x0 + random.between(-0.06, 0.06), -0.06 + i * 0.07))
            }
            homeBolt.points = pts
        }

        val idleFor = (clock.nowMs() - lastActiveMs) / 1000.0
        if (!busy && !atHome() && sim.state != PetSimState.HELD &&
            dragon.state != DragonState.DRAG && sim.state != PetSimState.GO_HOME &&
            idleFor > idleSeconds
        ) {
            goHome(GoHomeReason.IDLE)
        }

        if (isDragon) {
            dragon.mood = when {
                sick -> DragonMood.SICK
                sad -> DragonMood.SAD
                else -> DragonMood.HAPPY
            }
            dragon.update(dt)
            if (dragonHome && dragon.state != DragonState.SLEEP &&
                dragon.state != DragonState.DRAG
            ) {
                coilAtHome()
            }
            return
        }

        sim.update(dt)

        // a Legend pet sparkles
        if (stageIndex == 4 && !reduceMotion && random.chance(dt * 2.5)) {
            val a = sim.anchorPoint()
            sim.particles.add(
                PetParticle(
                    PetParticleKind.STAR,
                    a.x + random.between(-30.0, 30.0) * world.scale,
                    a.y + random.between(0.0, 40.0) * world.scale,
                    0.0,
                    -20.0,
                    life = 0.9,
                    max = 0.9,
                ),
            )
        }
    }

    /**
     * Paints the home and the pet. The pet is drawn from inside the home so the home's front wall
     * can cover it, exactly as the prototype does.
     */
    fun draw(canvas: PetCanvas) {
        drawHome(canvas)
        drawPet(canvas)
    }

    /**
     * The home, with the pet inside it while it is at home. The first half of [draw], for hosts
     * that show the home and the roaming pet in separate windows.
     */
    fun drawHome(canvas: PetCanvas) {
        val hb = box()
        val options = HomeOptions(
            lit = atHome(),
            name = petName ?: PetProfile.of(species).defaultName,
            t = sim.anim,
            bolt = if (isDragon) homeBolt else null,
            drawPet = if (!isDragon && atHome()) {
                { sim.draw(canvas) }
            } else {
                null
            },
        )
        canvas.drawHomeAt(homeType, hb.x, hb.y, hb.k, options)
    }

    /** Everything that moves: the pet when it is out, the dragon, the aura and particles. */
    fun drawPet(canvas: PetCanvas) {
        // A Legend glows: a soft golden disc behind the pet, as in the prototype's draw().
        if (!isDragon && stageIndex == 4 && sim.state != PetSimState.HOME) {
            val a = sim.anchorPoint()
            val cy = (a.y + sim.y) / 2
            val r = sim.unit() * 1.1
            canvas.fillPaint(radial(sim.x, cy, r, 0.0 to AURA, 1.0 to AURA.withAlpha(0.0)))
            canvas.fill(canvas.newPath().apply { arc(sim.x, cy, r, 0.0, PetMath.TAU) })
        }

        if (isDragon) {
            canvas.drawDragon(dragon)
            return
        }
        if (!atHome()) sim.draw(canvas)
        sim.drawParticles(canvas)
    }

    /** Where a speech bubble should point. */
    fun anchorPoint(): LookTarget {
        if (isDragon) {
            val a = dragon.anchorPoint()
            return LookTarget(a.x, a.y)
        }
        return sim.anchorPoint()
    }

    /** True when (x, y) is on the pet. */
    fun hitPet(x: Double, y: Double): Boolean =
        if (isDragon) dragon.hit(x, y) >= 0 else sim.hit(x, y)

    /** True when (x, y) is on the home. */
    fun hitHome(x: Double, y: Double): Boolean {
        val hb = box()
        return x >= hb.x - hb.width * 0.45 && x <= hb.x + hb.width * 0.45 &&
            y >= hb.y - hb.k * 0.85 && y <= hb.y
    }

    /** The user picked the pet up. */
    fun startDrag(x: Double, y: Double) {
        markActive()
        if (isDragon) {
            val k = dragon.hit(x, y)
            if (k >= 0) dragon.startDrag(k)
            return
        }
        sim.startHeld()
    }

    fun dragTo(x: Double, y: Double) {
        if (isDragon) {
            dragon.dragX = x
            dragon.dragY = y
            return
        }
        sim.x = x
        sim.y = y
    }

    fun endDrag(vx: Double, vy: Double) {
        markActive()
        if (isDragon) {
            dragon.release(vx, vy)
            return
        }
        sim.releaseHeld(vx, vy)
    }

    /** Hatches the dragon egg, once the pet reaches the Hatchling stage. */
    fun hatch() {
        if (isDragon && dragon.egg != null) {
            dragon.hatch(DragonStages.segmentsFor(max(1, stageIndex)))
        }
    }

    /** A puff of sparks for a milestone. */
    fun sparkle(count: Int = 14) {
        if (isDragon) {
            dragon.burst(ParticleKind.SPARK, count)
        } else {
            sim.burst(PetParticleKind.STAR, count)
        }
    }

    private fun max(a: Int, b: Int) = if (a > b) a else b

    private companion object {
        val AURA: PetColor = PetColor.rgba(255, 205, 70, 0.35)
    }
}
