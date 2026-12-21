package dev.buildbuddy.companion

import dev.buildbuddy.companion.win32.Win32
import dev.buildbuddy.pet.PetBox
import dev.buildbuddy.pet.PetCanvas
import dev.buildbuddy.render.java2d.Java2DPetCanvas
import java.awt.Color
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.Window
import javax.swing.JComponent
import javax.swing.JWindow

/**
 * A borderless, see-through, always-on-top window that shows one layer of the scene (the home, or
 * the roaming pet) and is only as big as what that layer draws.
 *
 * Keeping it small is the whole performance story: a translucent window repaints every pixel it
 * has on every frame, so one window over the whole screen would cost far more than the pet does.
 */
class LayerWindow(
    private val mapping: () -> ScreenMapping,
    private val paintLayer: (PetCanvas) -> Unit,
) {
    val window: Window = JWindow().apply {
        type = Window.Type.UTILITY
        background = Color(0, 0, 0, 0)
        isAlwaysOnTop = true
        focusableWindowState = false
    }

    /** The world rectangle this window currently shows. */
    private var shown: PetBox? = null
    private var clickThrough: Boolean? = null

    private val content = object : JComponent() {
        override fun paintComponent(graphics: Graphics) {
            val area = shown ?: return
            val g = graphics.create() as Graphics2D
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
                g.translate(-area.left, -area.top)
                paintLayer(Java2DPetCanvas(g, area.right, area.bottom))
            } catch (_: Throwable) {
                // A drawing bug must never take the companion down.
            } finally {
                g.dispose()
            }
        }
    }

    init {
        (window as JWindow).contentPane = content
    }

    val component: JComponent get() = content

    /**
     * Moves and sizes the window to show [area] of the world, or hides it when there is none.
     * [paint] false moves it without repainting, for a layer whose look has not changed.
     */
    fun show(area: PetBox?, paint: Boolean = true) {
        if (area == null) {
            if (window.isVisible) window.isVisible = false
            shown = null
            return
        }
        val m = mapping()
        val x = kotlin.math.floor(m.screenX(area.left)).toInt()
        val y = kotlin.math.floor(m.screenY(area.top)).toInt()
        val b = window.bounds
        // Resizing a layered window reallocates its pixels; moving it does not. So the size
        // grows in steps and shrinks only when well past what is needed.
        val w = settle(b.width, kotlin.math.ceil(area.width).toInt() + 1)
        val h = settle(b.height, kotlin.math.ceil(area.height).toInt() + 1)
        val left = m.worldX(x.toDouble())
        val top = m.worldY(y.toDouble())
        val moved = shown?.let { it.left != left || it.top != top } ?: true
        shown = PetBox(left, top, left + w, top + h)
        if (b.x != x || b.y != y || b.width != w || b.height != h) window.setBounds(x, y, w, h)
        if (!window.isVisible) {
            window.isVisible = true
            Win32.makeOverlay(window)
            clickThrough = null
        }
        if (paint || moved) content.repaint()
    }

    private fun settle(current: Int, needed: Int): Int = when {
        current < needed -> (needed + STEP - 1) / STEP * STEP
        current > needed + 2 * STEP -> (needed + STEP - 1) / STEP * STEP
        else -> current
    }

    /** True: clicks go to whatever is underneath. Only changes Win32 state when it differs. */
    fun clickThrough(through: Boolean) {
        if (clickThrough == through || !window.isVisible) return
        clickThrough = through
        Win32.setClickThrough(window, through)
    }

    fun dispose() = window.dispose()

    private companion object {
        const val STEP = 48
    }
}
