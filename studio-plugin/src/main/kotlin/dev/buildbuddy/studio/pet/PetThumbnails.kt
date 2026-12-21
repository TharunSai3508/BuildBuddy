package dev.buildbuddy.studio.pet

import com.intellij.util.ui.JBUI
import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.pet.PetRandom
import dev.buildbuddy.pet.PetWorld
import dev.buildbuddy.pet.dragon.Dragon
import dev.buildbuddy.pet.dragon.DragonStyle
import dev.buildbuddy.pet.dragon.drawDragon
import dev.buildbuddy.pet.quadruped.LookVector
import dev.buildbuddy.pet.quadruped.QuadOptions
import dev.buildbuddy.pet.quadruped.QuadPose
import dev.buildbuddy.pet.quadruped.QuadSpecies
import dev.buildbuddy.pet.quadruped.drawQuad
import dev.buildbuddy.render.java2d.Java2DPetCanvas
import java.awt.Component
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import javax.swing.Icon

/**
 * A still of each pet, drawn by the same code that animates it, for the species picker.
 *
 * Nothing is cached in a bitmap: the drawing is a few hundred paths and the picker repaints
 * rarely, and this way a thumbnail can never drift from the live pet.
 */
class PetThumbnail(
    private val species: PetSpecies,
    private val size: Int = 40,
) : Icon {

    override fun getIconWidth(): Int = JBUI.scale(size)

    override fun getIconHeight(): Int = JBUI.scale(size)

    override fun paintIcon(component: Component?, graphics: Graphics, x: Int, y: Int) {
        val g = graphics.create() as Graphics2D
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
            g.translate(x, y)
            val scale = iconWidth / BOX
            g.scale(scale, scale)
            draw(Java2DPetCanvas(g, BOX, BOX))
        } catch (_: Throwable) {
            // An icon is never worth an exception in a settings dialog.
        } finally {
            g.dispose()
        }
    }

    private fun draw(canvas: Java2DPetCanvas) {
        if (species == PetSpecies.DRAGON) {
            val world = PetWorld(BOX, BOX, r = 4.0, sp = 2.4)
            val dragon = Dragon(
                world,
                DragonStyle.DEFAULT,
                16,
                PetRandom.seeded(11),
                lite = true,
                reduceMotion = true,
            )
            dragon.place(BOX * 0.62, BOX * 0.46, 0.0)
            repeat(40) { dragon.update(1.0 / 60) }
            canvas.drawDragon(dragon)
            return
        }
        val quad = when (species) {
            PetSpecies.DOG -> QuadSpecies.DOG
            PetSpecies.PANDA -> QuadSpecies.PANDA
            else -> QuadSpecies.CAT
        }
        canvas.drawQuad(
            quad,
            BOX / 2,
            BOX * 0.9,
            BOX * 0.3,
            1.0,
            QuadPose.SIT,
            QuadOptions(t = 0.6, phase = 0.0, look = LookVector(0.2, -0.1), noShadow = true),
        )
    }

    private companion object {
        /** The pets are drawn in their own units and scaled into whatever the icon size is. */
        const val BOX = 64.0
    }
}
