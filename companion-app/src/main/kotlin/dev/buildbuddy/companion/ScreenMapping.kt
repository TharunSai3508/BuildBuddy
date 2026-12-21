package dev.buildbuddy.companion

import dev.buildbuddy.pet.behaviour.DesktopPlatforms.ScreenWindow

/**
 * Between three coordinate systems: Win32's physical pixels, Java's scaled screen units, and the
 * pet's world, whose origin is the top-left of the primary monitor's work area.
 *
 * The pet lives on the primary monitor, whose physical and scaled origins are both (0, 0), so a
 * single [scale] converts between the first two.
 */
data class ScreenMapping(val scale: Double, val workX: Double, val workY: Double) {

    fun toWorld(key: Any, left: Int, top: Int, right: Int, bottom: Int): ScreenWindow = ScreenWindow(
        key,
        left / scale - workX,
        top / scale - workY,
        right / scale - workX,
        bottom / scale - workY,
    )

    fun screenX(worldX: Double): Double = worldX + workX
    fun screenY(worldY: Double): Double = worldY + workY
    fun worldX(screenX: Double): Double = screenX - workX
    fun worldY(screenY: Double): Double = screenY - workY
}
