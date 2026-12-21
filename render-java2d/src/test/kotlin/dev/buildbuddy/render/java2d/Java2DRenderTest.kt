package dev.buildbuddy.render.java2d

import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.pet.PetClock
import dev.buildbuddy.pet.PetRandom
import dev.buildbuddy.pet.PetWorld
import dev.buildbuddy.pet.behaviour.PetScene
import dev.buildbuddy.petlab.PetFigures
import dev.buildbuddy.petlab.renderFigure
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.awt.image.BufferedImage

/**
 * The golden tests in core-pet check what the pets ask the canvas to do. These check that a real
 * canvas can do it: every figure goes through Java2D, and something has to land on the pixels.
 */
class Java2DRenderTest {

    /** The fraction of pixels that differ from the background. */
    private fun inked(image: BufferedImage): Double {
        val background = image.getRGB(0, 0)
        var n = 0
        for (y in 0 until image.height step 2) {
            for (x in 0 until image.width step 2) {
                if (image.getRGB(x, y) != background) n++
            }
        }
        return n.toDouble() / (image.width / 2 * (image.height / 2))
    }

    @Test
    fun `every figure renders through Java2D and puts ink on the canvas`() {
        PetFigures.all().forEach { figure ->
            val image = renderFigure(figure)
            val ink = inked(image)
            assertTrue(ink > 0.005, "'${figure.name}' covered only ${"%.4f".format(ink)} of the canvas")
            assertTrue(ink < 0.95, "'${figure.name}' covered the whole canvas, which is a bug")
        }
    }

    @Test
    fun `a running scene renders every frame without throwing`() {
        PetSpecies.values().forEach { species ->
            val world = PetWorld(width = 600.0, height = 420.0)
            val scene = PetScene(world, species, PetRandom.seeded(5), PetClock.Companion.Fixed(0))
            scene.stageIndex = 3
            scene.reset()
            scene.busy = true
            var drew = false
            repeat(300) { frame ->
                scene.update(1.0 / 60)
                if (frame % 30 == 0) {
                    val image = BufferedImage(600, 420, BufferedImage.TYPE_INT_ARGB)
                    val g = image.createGraphics()
                    try {
                        scene.draw(Java2DPetCanvas(g, 600.0, 420.0))
                    } finally {
                        g.dispose()
                    }
                    if (inked(image) > 0) drew = true
                }
            }
            assertTrue(drew, "$species drew nothing in 5 seconds")
        }
    }

    @Test
    fun `the canvas leaves the graphics it was handed alone`() {
        val image = BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB)
        val g = image.createGraphics()
        try {
            val before = g.transform
            val canvas = Java2DPetCanvas(g, 200.0, 200.0)
            canvas.save()
            canvas.translate(40.0, 40.0)
            canvas.rotate(0.6)
            canvas.globalAlpha = 0.3
            canvas.restore()
            assertEquals(before, g.transform)
            assertFalse(canvas.globalAlpha < 1.0, "restore should put the alpha back")
        } finally {
            g.dispose()
        }
    }
}
