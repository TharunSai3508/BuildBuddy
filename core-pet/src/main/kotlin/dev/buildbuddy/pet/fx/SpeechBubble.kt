package dev.buildbuddy.pet.fx

import dev.buildbuddy.pet.PetCanvas
import dev.buildbuddy.pet.PetColor
import dev.buildbuddy.pet.PetMath.clamp
import dev.buildbuddy.pet.PetPaint
import dev.buildbuddy.pet.layer
import dev.buildbuddy.pet.shapes.roundRect
import kotlin.math.max
import kotlin.math.min

/**
 * The pet's speech bubble: the prototype's `say()` queue and its `.bubble` element.
 *
 * Each line shows for 2.1 s. At most two lines wait behind the one showing, and a third pushes
 * the oldest waiting line out, so a burst of events never leaves the pet talking for half a
 * minute. The look is the prototype's CSS: white, 10 px corners, 6 × 10 px padding, bold
 * 12.5 px ink `#1A2130`, a soft shadow, and a 0.2 s fade.
 */
class SpeechBubble {

    private val waiting = ArrayDeque<String>()
    private var left = 0.0
    private var visibility = 0.0
    private var shown: String? = null

    /** The line on screen now, or null. */
    val text: String? get() = if (left > 0) shown else null

    private val said = ArrayDeque<String>()

    /** The last few lines said, oldest first, whether or not they were shown. */
    val recent: List<String> get() = said.toList()

    /** Where the bubble was last drawn (x, y, w, h), for hit-testing; null when hidden. */
    var bounds: DoubleArray? = null
        private set

    fun say(line: String) {
        said.addLast(line)
        while (said.size > RECENT) said.removeFirst()
        waiting.addLast(line)
        while (waiting.size > MAX_WAITING) waiting.removeFirst()
        if (left <= 0) next()
    }

    fun clear() {
        waiting.clear()
        left = 0.0
        visibility = 0.0
        shown = null
        bounds = null
    }

    fun update(dt: Double) {
        if (left > 0) {
            left -= dt
            if (left <= 0) next()
        }
        val target = if (left > 0) 1.0 else 0.0
        visibility = if (visibility < target) {
            min(target, visibility + dt / FADE)
        } else {
            max(target, visibility - dt / FADE)
        }
        if (visibility <= 0) bounds = null
    }

    private fun next() {
        val line = waiting.removeFirstOrNull()
        if (line == null) {
            left = 0.0
            return
        }
        shown = line
        left = SHOW_SECONDS
    }

    /** Draws above ([anchorX], [anchorY]), kept inside a world [worldWidth] wide. */
    fun draw(canvas: PetCanvas, anchorX: Double, anchorY: Double, worldWidth: Double) {
        val line = shown
        // A line that has just started is still fading in, but it already takes the mouse.
        if (line == null || (visibility <= 0 && left <= 0)) {
            bounds = null
            return
        }
        val w = canvas.measureText(line, FONT_PX, bold = true) + PAD_X * 2
        val h = FONT_PX * LINE_HEIGHT + PAD_Y * 2
        val x = clamp(anchorX - w / 2, 4.0, max(4.0, worldWidth - w - 4))
        val y = max(4.0, anchorY - h - 10)
        bounds = doubleArrayOf(x, y, w, h)
        canvas.layer {
            canvas.globalAlpha = visibility
            canvas.shadow(SHADOW, 10.0)
            canvas.fillPaint(PetPaint.Solid(BG))
            canvas.fill(canvas.newPath().roundRect(x, y, w, h, RADIUS))
            canvas.shadow(null, 0.0)
            canvas.fillPaint(PetPaint.Solid(INK))
            canvas.fillText(line, x + PAD_X, y + PAD_Y + FONT_PX * BASELINE, FONT_PX, bold = true)
        }
    }

    fun hit(px: Double, py: Double): Boolean {
        val b = bounds ?: return false
        return px >= b[0] && px <= b[0] + b[2] && py >= b[1] && py <= b[1] + b[3]
    }

    private companion object {
        const val SHOW_SECONDS = 2.1
        const val MAX_WAITING = 2
        const val RECENT = 12
        const val FADE = 0.2

        const val FONT_PX = 12.5
        const val LINE_HEIGHT = 1.3
        const val PAD_X = 10.0
        const val PAD_Y = 6.0
        const val RADIUS = 10.0

        /** Where the alphabetic baseline sits inside a 1.3 line box, in font sizes. */
        const val BASELINE = 1.08

        val BG = PetColor.hex("#FFFFFF")
        val INK = PetColor.hex("#1A2130")
        val SHADOW = PetColor.rgba(0, 0, 0, 0.3)
    }
}
