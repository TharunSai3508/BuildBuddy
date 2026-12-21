package dev.buildbuddy.studio.pet

import dev.buildbuddy.host.PetSession
import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.pet.PetClock
import dev.buildbuddy.pet.PetRandom
import dev.buildbuddy.pet.PetWorld
import dev.buildbuddy.pet.behaviour.PetDirector
import dev.buildbuddy.pet.behaviour.PetScene
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.awt.image.BufferedImage

/** The overlay must never get in the terminal's way. Runs headless; no IDE needed. */
class PetLayerTest {

    private val clock = PetClock.Companion.Fixed(0)

    private fun layer(): PetLayer {
        val scene = PetScene(PetWorld(), PetSpecies.CAT, PetRandom.seeded(3), clock)
        val director = PetDirector(scene, PetRandom.seeded(4), clock)
        director.sync(PetSpecies.CAT, "Mochi", 2, 0, 65)
        val layer = PetLayer(PetSession(director) { clock.nowMs() })
        layer.setSize(900, 320)
        layer.advance(0.5)
        return layer
    }

    @Test
    fun `it floats on the palette layer above the IDE, not at some index among its panels`() {
        val layered = javax.swing.JLayeredPane()
        repeat(3) { layered.add(javax.swing.JPanel(), javax.swing.JLayeredPane.DEFAULT_LAYER as Any) }
        val layer = layer()

        PetOverlay.attach(layered, layer)

        assertEquals(javax.swing.JLayeredPane.PALETTE_LAYER, layered.getLayer(layer))
        assertEquals(0, layered.getPosition(layer))
    }

    @Test
    fun `it takes no focus and paints nothing behind the pet`() {
        val layer = layer()
        assertFalse(layer.isFocusable)
        assertFalse(layer.isOpaque)
    }

    @Test
    fun `the world follows the component size`() {
        val layer = layer()
        assertEquals(900.0, layer.session.director.scene.world.width)
        assertEquals(320.0, layer.session.director.scene.world.height)
    }

    @Test
    fun `clicks pass through everywhere except the pet and its home`() {
        val layer = layer()
        val scene = layer.session.director.scene
        assertFalse(layer.contains(10, 10), "empty space belongs to the terminal")
        assertFalse(layer.contains(450, 40))

        val b = scene.sim.boundingBox()
        assertTrue(layer.contains((b[0] + b[2] / 2).toInt(), (b[1] + b[3] / 2).toInt()), "the pet")
        val home = scene.box()
        assertTrue(layer.contains(home.x.toInt(), (home.y - 5).toInt()), "the home")
    }

    @Test
    fun `it paints into an image without a screen`() {
        val layer = layer()
        val image = BufferedImage(900, 320, BufferedImage.TYPE_INT_ARGB)
        val g = image.createGraphics()
        layer.paint(g)
        g.dispose()
        val alpha = image.getRGB(image.width - 40, image.height - 20) ushr 24
        assertTrue(alpha > 0, "the home should be drawn in the bottom-right corner")
        assertEquals(0, image.getRGB(5, 5) ushr 24, "the rest stays transparent")
    }
}
