package dev.buildbuddy.pet

import kotlin.math.PI
import kotlin.math.hypot
import kotlin.random.Random

/** The small maths vocabulary the prototype uses everywhere. */
object PetMath {

    const val TAU = PI * 2

    fun clamp(value: Double, min: Double, max: Double): Double =
        if (value < min) min else if (value > max) max else value

    /** Wraps an angle into -PI..PI, so turning always takes the short way round. */
    fun wrapAngle(angle: Double): Double {
        var a = angle
        while (a > PI) a -= TAU
        while (a < -PI) a += TAU
        return a
    }

    fun distance(ax: Double, ay: Double, bx: Double, by: Double): Double = hypot(bx - ax, by - ay)

    /** Frame-rate independent easing toward a target, as `v += (target - v) * min(1, dt * k)`. */
    fun approach(current: Double, target: Double, dt: Double, rate: Double): Double =
        current + (target - current) * minOf(1.0, dt * rate)

    fun lerp(a: Double, b: Double, t: Double): Double = a + (b - a) * t
}

/**
 * The simulation's only source of chance, injected so a seeded run is reproducible and every
 * behaviour test is deterministic.
 */
class PetRandom(private val random: Random) {

    constructor(seed: Long) : this(Random(seed))

    fun between(min: Double, max: Double): Double =
        if (max <= min) min else min + random.nextDouble() * (max - min)

    fun next(): Double = random.nextDouble()

    fun chance(probability: Double): Boolean = random.nextDouble() < probability

    fun int(fromInclusive: Int, toExclusive: Int): Int =
        if (toExclusive <= fromInclusive) fromInclusive else random.nextInt(fromInclusive, toExclusive)

    fun <T> pick(items: List<T>): T = items[random.nextInt(items.size)]

    companion object {
        fun seeded(seed: Long) = PetRandom(seed)
        fun system() = PetRandom(Random.Default)
    }
}

/**
 * The simulation's clock. Hosts drive it with real time; tests step it by hand.
 */
fun interface PetClock {
    /** Milliseconds since the epoch. */
    fun nowMs(): Long

    companion object {
        fun system() = PetClock { System.currentTimeMillis() }

        /** A clock the test moves by hand. */
        class Fixed(var now: Long = 0L) : PetClock {
            override fun nowMs(): Long = now
            fun advance(ms: Long) { now += ms }
        }
    }
}
