package dev.buildbuddy.pet

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The CSS filter functions the prototype uses, checked against the Filter Effects spec's
 * matrices worked by hand.
 */
class ColorFilterTest {

    private fun rgb(r: Int, g: Int, b: Int) = PetColor.of(r, g, b)

    @Test
    fun `the neutral amounts leave a colour alone`() {
        val c = rgb(34, 120, 201)
        assertEquals(c, ColorMatrix.saturate(1.0).apply(c))
        assertEquals(c, ColorMatrix.sepia(0.0).apply(c))
        assertEquals(c, ColorMatrix.hueRotate(0.0).apply(c))
    }

    @Test
    fun `saturate 0 turns red into its luminance grey`() {
        // 0.213 * 255 = 54.3
        assertEquals(rgb(54, 54, 54), ColorMatrix.saturate(0.0).apply(rgb(255, 0, 0)))
    }

    @Test
    fun `full sepia of white is a warm off-white`() {
        // Rows sum to 1.351, 1.203 and 0.937: the first two clamp.
        assertEquals(rgb(255, 255, 239), ColorMatrix.sepia(1.0).apply(rgb(255, 255, 255)))
    }

    @Test
    fun `hue-rotate 180 turns red toward cyan`() {
        // Row 0: 0.213 - 0.787 < 0. Rows 1 and 2: 0.213 + 0.213 = 0.426.
        assertEquals(rgb(0, 109, 109), ColorMatrix.hueRotate(180.0).apply(rgb(255, 0, 0)))
    }

    @Test
    fun `alpha passes through untouched`() {
        val c = PetColor.rgba(120, 130, 150, 0.28)
        assertEquals(c.alpha, ColorMatrix.SICK_PANDA.apply(c).alpha)
    }

    @Test
    fun `the sick panda filter applies saturate, then sepia, then hue-rotate`() {
        val c = rgb(251, 250, 246)
        val chained = ColorMatrix.hueRotate(40.0).apply(
            ColorMatrix.sepia(0.35).apply(ColorMatrix.saturate(0.6).apply(c)),
        )
        val combined = ColorMatrix.SICK_PANDA.apply(c)
        // Rounding between steps may move a channel by one.
        assertEquals(chained.red.toDouble(), combined.red.toDouble(), 1.0)
        assertEquals(chained.green.toDouble(), combined.green.toDouble(), 1.0)
        assertEquals(chained.blue.toDouble(), combined.blue.toDouble(), 1.0)
    }

    @Test
    fun `a filtered canvas maps solid, gradient and shadow colours and nothing else`() {
        val inner = RecordingCanvas()
        val filter = ColorMatrix.sepia(1.0)
        val canvas = FilteredCanvas(inner, filter)
        val white = rgb(255, 255, 255)
        val warm = filter.apply(white)

        canvas.fillPaint(PetPaint.Solid(white))
        assertEquals(PetPaint.Solid(warm), inner.currentFill)

        canvas.strokePaint(
            PetPaint.Linear(0.0, 0.0, 1.0, 1.0, listOf(ColorStop(0.0, white), ColorStop(1.0, white))),
        )
        val stroke = inner.currentStroke as PetPaint.Linear
        assertEquals(listOf(warm, warm), stroke.stops.map { it.color })
        assertEquals(listOf(0.0, 1.0), stroke.stops.map { it.offset })

        canvas.lineWidth = 3.0
        assertEquals(3.0, inner.lineWidth)
    }
}
