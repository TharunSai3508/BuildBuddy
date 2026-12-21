package dev.buildbuddy.pet.behaviour

import dev.buildbuddy.pet.PetWorld
import kotlin.math.max
import kotlin.math.min

/**
 * The tops of the desktop's windows as places the pet can stand: the "whole screen" version of
 * the prototype's page panels.
 *
 * The host hands over the visible windows, front to back, in world coordinates a few times a
 * second through [update]. Each window's top edge counts only where no window in front of it
 * covers it, only away from the very top of the screen (no room for the pet above it) and from
 * the floor, and only where it is wide enough to stand on.
 *
 * All pieces of one window's edge share that window's key, so [refresh] can follow the piece the
 * pet stands on as the window moves, and report it gone (the pet falls) when the window closes,
 * is minimised or is covered where the pet stands.
 */
class DesktopPlatforms(private val world: PetWorld) : PlatformSource {

    /** A window's frame. [key] is the host's handle for it, stable while the window lives. */
    data class ScreenWindow(val key: Any, val left: Double, val top: Double, val right: Double, val bottom: Double)

    @Volatile
    private var current: List<Platform> = emptyList()

    /** Replaces the windows. [frontToBack] is in z-order, the topmost window first. */
    fun update(frontToBack: List<ScreenWindow>) {
        val result = ArrayList<Platform>()
        val floor = world.floorY
        frontToBack.forEachIndexed { index, w ->
            val y = w.top
            if (y < MIN_TOP || y > floor - FLOOR_GAP) return@forEachIndexed
            var pieces = listOf(max(0.0, w.left) to min(world.width, w.right))
            for (front in frontToBack.subList(0, index)) {
                if (front.top < y && front.bottom > y) pieces = pieces.flatMap { cut(it, front.left, front.right) }
            }
            pieces.filter { it.second - it.first >= MIN_WIDTH }
                .forEach { result.add(Platform(y, it.first, it.second, key = w.key)) }
        }
        current = result
    }

    override fun platforms(): List<Platform> = current

    override fun refresh(platform: Platform): Boolean {
        val best = current.filter { it.key == platform.key }
            .maxByOrNull { overlap(it, platform) }
            ?: return false
        if (overlap(best, platform) <= 0) return false
        platform.top = best.top
        platform.left = best.left
        platform.right = best.right
        return true
    }

    private fun overlap(a: Platform, b: Platform): Double = min(a.right, b.right) - max(a.left, b.left)

    /** [piece] minus the interval left..right. */
    private fun cut(piece: Pair<Double, Double>, left: Double, right: Double): List<Pair<Double, Double>> {
        val (a, b) = piece
        if (right <= a || left >= b) return listOf(piece)
        return buildList {
            if (left > a) add(a to left)
            if (right < b) add(right to b)
        }
    }

    companion object {
        /** Room above an edge for the pet to stand; a maximised window's top is never a platform. */
        const val MIN_TOP = 60.0

        /** Edges this close above the floor are a step, not a platform. */
        const val FLOOR_GAP = 60.0

        /** Narrower than this is not worth jumping to. */
        const val MIN_WIDTH = 80.0
    }
}
