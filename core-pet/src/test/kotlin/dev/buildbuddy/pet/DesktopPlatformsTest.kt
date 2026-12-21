package dev.buildbuddy.pet

import dev.buildbuddy.pet.behaviour.DesktopPlatforms
import dev.buildbuddy.pet.behaviour.DesktopPlatforms.ScreenWindow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DesktopPlatformsTest {

    private val world = PetWorld(width = 1920.0, height = 1040.0, floorInset = 14.0)

    private fun edges(vararg frontToBack: ScreenWindow) =
        DesktopPlatforms(world).apply { update(frontToBack.toList()) }.platforms()
            .map { Triple(it.top, it.left, it.right) }

    @Test
    fun `a lone window offers its whole top edge`() {
        assertEquals(listOf(Triple(300.0, 100.0, 700.0)), edges(ScreenWindow(1, 100.0, 300.0, 700.0, 800.0)))
    }

    @Test
    fun `a window in front cuts a hole where it covers the edge`() {
        val front = ScreenWindow(1, 300.0, 200.0, 500.0, 600.0)
        val back = ScreenWindow(2, 100.0, 300.0, 900.0, 800.0)
        assertEquals(
            listOf(Triple(200.0, 300.0, 500.0), Triple(300.0, 100.0, 300.0), Triple(300.0, 500.0, 900.0)),
            edges(front, back),
        )
    }

    @Test
    fun `a window behind never hides one in front, and one wholly below an edge leaves it alone`() {
        val high = ScreenWindow(1, 100.0, 300.0, 700.0, 800.0)
        val low = ScreenWindow(2, 200.0, 500.0, 400.0, 900.0)
        // high in front: low's edge at 500 is hidden where high covers it, which is all of it
        assertEquals(listOf(Triple(300.0, 100.0, 700.0)), edges(high, low))
        // low in front: it starts below high's edge, so high's edge stays whole
        assertEquals(listOf(Triple(500.0, 200.0, 400.0), Triple(300.0, 100.0, 700.0)), edges(low, high))
    }

    @Test
    fun `edges are kept on screen, away from its top and the taskbar, and wide enough to stand on`() {
        assertEquals(listOf(Triple(300.0, 0.0, 400.0)), edges(ScreenWindow(1, -200.0, 300.0, 400.0, 800.0)))
        assertTrue(edges(ScreenWindow(1, 0.0, 0.0, 1920.0, 1040.0)).isEmpty(), "maximized: no room above")
        assertTrue(edges(ScreenWindow(1, 0.0, 10.0, 800.0, 600.0)).isEmpty(), "too high to stand under the screen top")
        assertTrue(edges(ScreenWindow(1, 100.0, 1000.0, 800.0, 1200.0)).isEmpty(), "too close to the floor")
        assertTrue(edges(ScreenWindow(1, 100.0, 300.0, 140.0, 600.0)).isEmpty(), "too narrow")
    }

    @Test
    fun `a platform follows its window when it moves`() {
        val source = DesktopPlatforms(world)
        source.update(listOf(ScreenWindow(7, 100.0, 300.0, 700.0, 800.0)))
        val standingOn = source.platforms().single()

        source.update(listOf(ScreenWindow(7, 150.0, 250.0, 750.0, 750.0)))

        assertTrue(source.refresh(standingOn))
        assertEquals(250.0, standingOn.top)
        assertEquals(150.0, standingOn.left)
        assertEquals(750.0, standingOn.right)
    }

    @Test
    fun `a platform is gone when its window closes, is minimised or is covered where the pet stands`() {
        val source = DesktopPlatforms(world)
        source.update(listOf(ScreenWindow(7, 100.0, 300.0, 700.0, 800.0)))
        val standingOn = source.platforms().single()

        source.update(emptyList())
        assertFalse(source.refresh(standingOn))

        source.update(listOf(ScreenWindow(7, 100.0, 300.0, 700.0, 800.0)))
        val again = source.platforms().single()
        source.update(listOf(ScreenWindow(9, 0.0, 100.0, 1900.0, 900.0), ScreenWindow(7, 100.0, 300.0, 700.0, 800.0)))
        assertFalse(source.refresh(again), "a window dragged over it buries the edge")
    }

    @Test
    fun `when a hole splits the edge the pet keeps the piece it overlaps most`() {
        val source = DesktopPlatforms(world)
        source.update(listOf(ScreenWindow(7, 100.0, 300.0, 900.0, 800.0)))
        val standingOn = source.platforms().single()
        standingOn.left = 600.0 // the pet's piece, narrowed for the test
        standingOn.right = 900.0

        source.update(listOf(ScreenWindow(1, 350.0, 200.0, 450.0, 400.0), ScreenWindow(7, 100.0, 300.0, 900.0, 800.0)))

        assertTrue(source.refresh(standingOn))
        assertEquals(450.0, standingOn.left)
        assertEquals(900.0, standingOn.right)
    }

    @Test
    fun `platforms of one window share a key, so the pet treats them as one surface`() {
        val source = DesktopPlatforms(world)
        source.update(listOf(ScreenWindow(1, 300.0, 200.0, 500.0, 600.0), ScreenWindow(2, 100.0, 300.0, 900.0, 800.0)))
        val keys = source.platforms().map { it.key }
        assertEquals(2, keys.toSet().size)
    }
}
