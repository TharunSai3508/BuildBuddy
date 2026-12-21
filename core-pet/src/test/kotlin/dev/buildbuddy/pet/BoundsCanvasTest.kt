package dev.buildbuddy.pet

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI

class BoundsCanvasTest {

    private fun canvas() = BoundsCanvas(800.0, 600.0) { text, size, _ -> text.length * size * 0.5 }
    private fun near(expected: Double, actual: Double) = assertEquals(expected, actual, 1e-6)

    @Test
    fun `nothing drawn means no bounds`() {
        val c = canvas()
        c.newPath().apply { moveTo(1.0, 1.0); lineTo(5.0, 5.0) } // built but never drawn
        assertNull(c.bounds())
    }

    @Test
    fun `a filled path covers its points`() {
        val c = canvas()
        c.fill(c.newPath().apply { moveTo(10.0, 20.0); lineTo(30.0, 25.0); lineTo(15.0, 40.0); close() })
        val b = c.bounds()!!
        near(10.0, b.left); near(20.0, b.top); near(30.0, b.right); near(40.0, b.bottom)
    }

    @Test
    fun `strokes grow by half the line width, shadows by their blur`() {
        val c = canvas()
        c.lineWidth = 4.0
        c.stroke(c.newPath().apply { moveTo(10.0, 10.0); lineTo(20.0, 10.0) })
        val b = c.bounds()!!
        near(8.0, b.left); near(8.0, b.top); near(22.0, b.right); near(12.0, b.bottom)

        val s = canvas()
        s.shadow(PetColor.hex("#000"), 6.0)
        s.fill(s.newPath().apply { moveTo(10.0, 10.0); lineTo(20.0, 20.0) })
        near(4.0, s.bounds()!!.left); near(26.0, s.bounds()!!.bottom)
    }

    @Test
    fun `transforms move the bounds, and restore undoes them`() {
        val c = canvas()
        c.save()
        c.translate(100.0, 50.0)
        c.scale(2.0, 2.0)
        c.fill(c.newPath().apply { moveTo(0.0, 0.0); lineTo(10.0, 5.0) })
        c.restore()
        c.fill(c.newPath().apply { moveTo(1.0, 1.0); lineTo(2.0, 2.0) })
        val b = c.bounds()!!
        near(1.0, b.left); near(1.0, b.top); near(120.0, b.right); near(60.0, b.bottom)
    }

    @Test
    fun `a rotated square is covered whole`() {
        val c = canvas()
        c.translate(50.0, 50.0)
        c.rotate(PI / 4)
        c.fill(c.newPath().apply { moveTo(-10.0, -10.0); lineTo(10.0, -10.0); lineTo(10.0, 10.0); lineTo(-10.0, 10.0); close() })
        val b = c.bounds()!!
        val half = 10.0 * Math.sqrt(2.0)
        near(50.0 - half, b.left); near(50.0 + half, b.right)
    }

    @Test
    fun `arcs, ellipses and curves are covered conservatively`() {
        val c = canvas()
        c.fill(c.newPath().apply { arc(100.0, 100.0, 20.0, 0.0, 0.1) })
        val b = c.bounds()!!
        assertTrue(b.left <= 80.0 && b.right >= 120.0 && b.top <= 80.0 && b.bottom >= 120.0)

        val e = canvas()
        e.fill(e.newPath().apply { ellipse(0.0, 0.0, 30.0, 10.0, PI / 2, 0.0, 2 * PI) })
        assertTrue(e.bounds()!!.top <= -30.0 && e.bounds()!!.bottom >= 30.0)

        val q = canvas()
        q.stroke(q.newPath().apply { moveTo(0.0, 0.0); quadTo(50.0, -40.0, 100.0, 0.0) })
        assertTrue(q.bounds()!!.top <= -20.0, "the curve's peak is inside")
    }

    @Test
    fun `text covers its measured width from the baseline`() {
        val c = canvas()
        c.fillText("hello", 10.0, 50.0, 12.0)
        val b = c.bounds()!!
        near(10.0, b.left); assertTrue(b.right >= 10.0 + 30.0)
        assertTrue(b.top <= 50.0 - 12.0 && b.bottom >= 50.0)
    }

    @Test
    fun `invisible drawing does not count`() {
        val c = canvas()
        c.globalAlpha = 0.0
        c.fill(c.newPath().apply { moveTo(0.0, 0.0); lineTo(10.0, 10.0) })
        assertNull(c.bounds())
    }

    @Test
    fun `clips only ever shrink what was drawn`() {
        val c = canvas()
        c.save()
        c.clip(c.newPath().apply { moveTo(0.0, 0.0); lineTo(20.0, 0.0); lineTo(20.0, 20.0); lineTo(0.0, 20.0); close() })
        c.fill(c.newPath().apply { moveTo(-50.0, -50.0); lineTo(50.0, 50.0) })
        c.restore()
        val b = c.bounds()!!
        near(0.0, b.left); near(20.0, b.right)
    }

    @Test
    fun `clips that do not overlap hide everything`() {
        val c = canvas()
        c.clip(c.newPath().apply { moveTo(0.0, 0.0); lineTo(10.0, 10.0) })
        c.clip(c.newPath().apply { moveTo(50.0, 50.0); lineTo(60.0, 60.0) })
        c.fill(c.newPath().apply { moveTo(0.0, 0.0); lineTo(100.0, 100.0) })
        assertNull(c.bounds())
    }

    // ---- fingerprint: the same calls with the same arguments, or not ----

    /** A small scene touching every kind of call, with [tweak] applied at one point. */
    private fun scene(tweak: String? = null): Long {
        val c = canvas()
        c.reset()
        c.save()
        c.translate(10.0, if (tweak == "translate") 20.5 else 20.0)
        c.rotate(if (tweak == "rotate") 0.31 else 0.3)
        c.globalAlpha = if (tweak == "alpha") 0.8 else 0.9
        c.lineWidth = if (tweak == "lineWidth") 2.5 else 2.0
        c.lineCap = if (tweak == "cap") LineCap.ROUND else LineCap.BUTT
        c.lineDash = if (tweak == "dash") doubleArrayOf(2.0, 3.0) else null
        c.fillPaint(PetPaint.Solid(PetColor.of(10, 20, if (tweak == "color") 31 else 30)))
        c.strokePaint(PetPaint.Linear(0.0, 0.0, 10.0, 0.0, listOf(ColorStop(0.0, PetColor.of(1, 2, 3)), ColorStop(1.0, PetColor.of(4, 5, 6)))))
        c.shadow(PetColor.of(0, 0, 0), if (tweak == "shadow") 5.0 else 4.0)
        val body = c.newPath().apply {
            moveTo(0.0, 0.0)
            quadTo(5.0, 5.0, 10.0, 0.0)
            cubicTo(12.0, 1.0, 14.0, if (tweak == "curve") 2.1 else 2.0, 16.0, 0.0)
            arc(20.0, 20.0, 5.0, 0.0, if (tweak == "arc") PI else PI / 2)
            close()
        }
        c.fill(body)
        if (tweak == "order") { c.stroke(body); c.clip(body) } else { c.clip(body); c.stroke(body) }
        c.fillText(if (tweak == "text") "Hi!" else "Hi", 3.0, 4.0, 12.0, bold = false)
        c.restore()
        return c.fingerprint()
    }

    @Test
    fun `the same drawing gives the same fingerprint, frame after frame`() {
        assertEquals(scene(), scene())
        val c = canvas()
        val first = scene()
        c.reset()
        assertTrue(c.fingerprint() != first, "an empty frame is not the drawn one")
    }

    @Test
    fun `any change to any call changes the fingerprint`() {
        val base = scene()
        val tweaks = listOf("translate", "rotate", "alpha", "lineWidth", "cap", "dash", "color", "shadow", "curve", "arc", "order", "text")
        val prints = tweaks.associateWith { scene(it) }
        for ((t, f) in prints) assertTrue(f != base, "changing $t must change the fingerprint")
        assertEquals(tweaks.size, prints.values.toSet().size, "every change gives a different fingerprint")
    }
}
