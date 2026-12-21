package dev.buildbuddy.studio.pet

import dev.buildbuddy.host.PetSession
import dev.buildbuddy.pet.behaviour.PaintPacer
import dev.buildbuddy.pet.behaviour.PetDirector
import dev.buildbuddy.render.java2d.Java2DPetCanvas
import java.awt.AWTEvent
import java.awt.Cursor
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.Toolkit
import java.awt.event.AWTEventListener
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.JComponent
import javax.swing.SwingUtilities
import javax.swing.Timer
import kotlin.math.min

/**
 * The transparent layer the pet lives on, laid over a tool window's content.
 *
 * It never gets in the way: it takes no focus, and [contains] is true only over the pet, its home
 * or its bubble, so Swing hands every other click, scroll and drag to the terminal underneath.
 *
 * The simulation runs on a fixed 60 Hz step, separate from painting. The timer runs only while
 * [start]ed; the owner stops it whenever the layer is hidden or its window loses focus.
 */
class PetLayer(val session: PetSession) : JComponent() {

    private val director: PetDirector get() = session.director

    private val timer = Timer(FRAME_MS) { frame() }
    private val pacer = PaintPacer()
    private var lastNanos = 0L
    private var pending = 0.0

    /** Eyes follow the mouse anywhere over the window, not only over the pet. */
    private val motion = AWTEventListener { event ->
        val e = event as? MouseEvent ?: return@AWTEventListener
        if (e.id != MouseEvent.MOUSE_MOVED || !isShowing) return@AWTEventListener
        val p = SwingUtilities.convertPoint(e.component, e.point, this)
        if (p.x in 0..width && p.y in 0..height) {
            director.pointerMove(p.x.toDouble(), p.y.toDouble(), e.`when`)
        } else {
            director.pointerExit()
        }
        updateCursor()
    }

    init {
        isOpaque = false
        isFocusable = false
        timer.isCoalesce = true
        val mouse = object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) {
                if (!SwingUtilities.isLeftMouseButton(e)) return
                if (director.pointerDown(e.x.toDouble(), e.y.toDouble(), e.`when`)) e.consume()
            }

            override fun mouseDragged(e: MouseEvent) {
                director.pointerMove(e.x.toDouble(), e.y.toDouble(), e.`when`)
                updateCursor()
            }

            override fun mouseMoved(e: MouseEvent) {
                director.pointerMove(e.x.toDouble(), e.y.toDouble(), e.`when`)
                updateCursor()
            }

            override fun mouseReleased(e: MouseEvent) {
                director.pointerUp(e.`when`)
                updateCursor()
            }
        }
        addMouseListener(mouse)
        addMouseMotionListener(mouse)
    }

    override fun contains(x: Int, y: Int): Boolean =
        isVisible && director.hit(x.toDouble(), y.toDouble())

    val running: Boolean get() = timer.isRunning

    fun start() {
        if (timer.isRunning) return
        lastNanos = System.nanoTime()
        pending = 0.0
        Toolkit.getDefaultToolkit().addAWTEventListener(motion, AWTEvent.MOUSE_MOTION_EVENT_MASK)
        timer.start()
    }

    fun stop() {
        if (!timer.isRunning) return
        timer.stop()
        Toolkit.getDefaultToolkit().removeAWTEventListener(motion)
        director.pointerExit()
        updateCursor()
    }

    private fun frame() {
        val now = System.nanoTime()
        // A long gap (a breakpoint, a sleeping laptop) must not fast-forward the pet.
        val elapsed = min(MAX_CATCH_UP, (now - lastNanos) / 1e9)
        lastNanos = now
        advance(elapsed)
        // The simulation steps every frame; painting follows the pet's pace (see PaintPacer).
        if (pacer.shouldPaint(director)) repaint()
    }

    /** Runs the simulation forward by [seconds] in fixed steps. */
    fun advance(seconds: Double) {
        fitWorld()
        session.tick()
        pending += seconds
        while (pending >= STEP) {
            director.step(STEP)
            pending -= STEP
        }
    }

    private fun fitWorld() {
        val world = director.scene.world
        val w = width.toDouble()
        val h = height.toDouble()
        if (w > 0 && h > 0 && (w != world.width || h != world.height)) {
            director.scene.resize(w, h)
        }
    }

    override fun paintComponent(graphics: Graphics) {
        if (width <= 0 || height <= 0) return
        fitWorld()
        val g = graphics.create() as Graphics2D
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            director.draw(Java2DPetCanvas(g, width.toDouble(), height.toDouble()))
        } catch (_: Throwable) {
            // A drawing bug must never break painting of the tool window underneath.
        } finally {
            g.dispose()
        }
    }

    private fun updateCursor() {
        cursor = when (director.cursor) {
            PetDirector.Cursor.POINTER -> Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            PetDirector.Cursor.GRABBING -> Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR)
            PetDirector.Cursor.DEFAULT -> null
        }
    }

    private companion object {
        const val STEP = 1.0 / 60
        const val FRAME_MS = 16
        const val MAX_CATCH_UP = 0.25
    }
}
