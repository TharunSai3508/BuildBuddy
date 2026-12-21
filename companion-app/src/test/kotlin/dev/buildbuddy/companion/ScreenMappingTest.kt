package dev.buildbuddy.companion

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ScreenMappingTest {

    @Test
    fun `at 100 percent a window's pixels are world units from the work area's corner`() {
        val m = ScreenMapping(scale = 1.0, workX = 0.0, workY = 0.0)
        val w = m.toWorld("a", left = 100, top = 200, right = 700, bottom = 800)
        assertEquals(100.0, w.left); assertEquals(200.0, w.top); assertEquals(700.0, w.right)
    }

    @Test
    fun `at 150 percent physical pixels are scaled down to Java's units`() {
        val m = ScreenMapping(scale = 1.5, workX = 0.0, workY = 0.0)
        val w = m.toWorld("a", left = 150, top = 300, right = 1500, bottom = 900)
        assertEquals(100.0, w.left); assertEquals(200.0, w.top); assertEquals(1000.0, w.right); assertEquals(600.0, w.bottom)
    }

    @Test
    fun `a taskbar on the left or top moves the world's origin`() {
        val m = ScreenMapping(scale = 1.25, workX = 48.0, workY = 40.0)
        val w = m.toWorld("a", left = 250, top = 250, right = 500, bottom = 500)
        assertEquals(200.0 - 48.0, w.left); assertEquals(200.0 - 40.0, w.top)
        assertEquals(48.0 + 10.0, m.screenX(10.0)); assertEquals(40.0 + 5.0, m.screenY(5.0))
        assertEquals(10.0, m.worldX(58.0)); assertEquals(5.0, m.worldY(45.0))
    }
}
