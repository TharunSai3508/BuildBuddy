package dev.buildbuddy.pet.behaviour

import dev.buildbuddy.pet.dragon.DragonState
import kotlin.math.abs

/**
 * Decides which simulation frames a host repaints. The simulation always steps at 60 Hz; only
 * drawing slows down, because drawing is nearly all of the pet's CPU.
 *
 * - [Pace.LIVE], every frame, while the pet is in your hand or flying from a throw: anything
 *   less would feel laggy under the mouse.
 * - [Pace.MOVING], 30 a second, while it walks, flies, talks or sparkles.
 * - [Pace.STILL], 10 a second, while it sits, sleeps or idles: breathing and blinking stay smooth
 *   enough, at a sixth of the cost.
 */
class PaintPacer(
    /** Frames between paints while moving: 2 is 30 a second. */
    private val movingEvery: Int = 2,
) {

    enum class Pace { LIVE, MOVING, STILL }

    private fun every(pace: Pace): Int = when (pace) {
        Pace.LIVE -> 1
        Pace.MOVING -> movingEvery
        Pace.STILL -> 6
    }

    private var frame = 0L
    private var lastPaint = Long.MIN_VALUE / 2
    private var lastX = Double.NaN
    private var lastY = Double.NaN

    /** Call once per simulation frame; true when this one should be painted. */
    fun shouldPaint(director: PetDirector): Boolean {
        frame++
        val pace = pace(director)
        if (frame - lastPaint < every(pace)) return false
        lastPaint = frame
        val a = director.scene.anchorPoint()
        lastX = a.x
        lastY = a.y
        return true
    }

    fun pace(director: PetDirector): Pace {
        val scene = director.scene
        if (director.cursor == PetDirector.Cursor.GRABBING) return Pace.LIVE
        if (scene.isDragon) {
            when (scene.dragon.state) {
                DragonState.DRAG, DragonState.THROWN -> return Pace.LIVE
                DragonState.SLEEP -> Unit
                else -> return Pace.MOVING
            }
        } else {
            when (scene.sim.state) {
                PetSimState.HELD, PetSimState.FALL -> return Pace.LIVE
                else -> Unit
            }
        }
        val a = scene.anchorPoint()
        val moved = lastX.isNaN() || abs(a.x - lastX) > MOVE_PX || abs(a.y - lastY) > MOVE_PX
        val lively = director.bubble.text != null ||
            scene.sim.particles.isNotEmpty() || scene.dragon.particles.isNotEmpty()
        return if (moved || lively) Pace.MOVING else Pace.STILL
    }

    private companion object {
        /** Less than this between paints is breathing, not moving. */
        const val MOVE_PX = 0.75
    }
}
