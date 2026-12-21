package dev.buildbuddy.pet.behaviour

import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.pet.quadruped.QuadPose

/** A surface the pet can stand on: the floor, or a panel the host told us about. */
class Platform(
    var top: Double,
    var left: Double,
    var right: Double,
    val floor: Boolean = false,
    /** The host's handle for this platform, so it can refresh or retire it. */
    val key: Any? = null,
)

/**
 * Where the pet may stand besides the floor.
 *
 * The IDE overlay offers the top edges of the tool windows it covers; the desktop companion offers
 * window titlebars. Returning an empty list keeps the pet on the floor.
 */
fun interface PlatformSource {
    fun platforms(): List<Platform>

    /**
     * Updates [platform] in place and says whether it is still usable. The default assumes
     * platforms never move.
     */
    fun refresh(platform: Platform): Boolean = true
}

/** The point the pet rests on inside its home, and how big it is there. */
class HomeSpot(val x: Double, val y: Double, val size: Double)

/** Where the home's door is. */
class HomeDoor(val x: Double, val y: Double)

/** The home's position and size, so the pet knows what to walk around. */
class HomeBox(val x: Double, val y: Double, val k: Double, val width: Double)

/** Everything the simulation needs to know about the home without drawing it. */
interface HomeAnchor {
    fun box(): HomeBox
    fun spot(): HomeSpot
    fun door(): HomeDoor
}

/**
 * The per-species constants the behaviour reads, ported from the prototype's `PETS` table.
 *
 * [u] is the drawing unit at scale 1, [speed] pixels per second, [homeK] the home's height and
 * [sequence] the poses the pet cycles through once it is home.
 */
data class PetProfile(
    val label: String,
    val defaultName: String,
    val homeLabel: String,
    val u: Double,
    val speed: Double,
    val homeK: Double,
    val sequence: List<QuadPose>,
    val lazyText: String,
    val wakeText: String,
) {
    companion object {
        val CAT = PetProfile(
            label = "Cat",
            defaultName = "Mochi",
            homeLabel = "Cardboard box",
            u = 64.0,
            speed = 56.0,
            homeK = 134.0,
            sequence = listOf(QuadPose.REST, QuadPose.SLEEP),
            lazyText = "Climbs into the box, loafs on the cushion, then curls up.",
            wakeText = "*stretches*",
        )
        val DOG = PetProfile(
            label = "Dog",
            defaultName = "Biscuit",
            homeLabel = "Wooden kennel",
            u = 64.0,
            speed = 68.0,
            homeK = 140.0,
            sequence = listOf(QuadPose.REST, QuadPose.SLEEP),
            lazyText = "Flops down by the kennel, chin on paws, then dozes off.",
            wakeText = "*shakes off*",
        )
        val PANDA = PetProfile(
            label = "Panda",
            defaultName = "Bao",
            homeLabel = "Bamboo hut",
            u = 60.0,
            speed = 38.0,
            homeK = 146.0,
            sequence = listOf(QuadPose.SIT, QuadPose.REST, QuadPose.SLEEP),
            lazyText = "Munches bamboo, rolls onto its back, then naps.",
            wakeText = "*yawns*",
        )
        val DRAGON = PetProfile(
            label = "Storm dragon",
            defaultName = "Lei",
            homeLabel = "Pagoda on a storm cloud",
            u = 0.0,
            speed = 0.0,
            homeK = 150.0,
            sequence = listOf(QuadPose.SLEEP),
            lazyText = "Coils around the shrine and sleeps, crackling softly.",
            wakeText = "*crackle*",
        )

        fun of(species: PetSpecies): PetProfile = when (species) {
            PetSpecies.CAT -> CAT
            PetSpecies.DOG -> DOG
            PetSpecies.PANDA -> PANDA
            PetSpecies.DRAGON -> DRAGON
        }
    }
}

/** Why the pet is heading home. Each one gets its own line and walking speed. */
enum class GoHomeReason { IDLE, BUILD, MANUAL }

/** The quadruped's behaviour states. */
enum class PetSimState { PAUSE, WANDER, GO_HOME, ENTER, HOME, EXIT, FALL, LAND, HELD }

/** One of the quadruped's effect particles. */
class PetParticle(
    val kind: PetParticleKind,
    var x: Double,
    var y: Double,
    var vx: Double = 0.0,
    var vy: Double = 0.0,
    val gravity: Double = 0.0,
    var life: Double,
    val max: Double,
)

enum class PetParticleKind { HEART, STAR, TEAR, Z, PUFF }
