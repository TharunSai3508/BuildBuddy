package dev.buildbuddy.petlab

import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.pet.PetColor
import dev.buildbuddy.pet.PetWorld
import dev.buildbuddy.pet.behaviour.PetScene
import dev.buildbuddy.pet.quadruped.QuadOptions
import dev.buildbuddy.pet.quadruped.QuadPose
import dev.buildbuddy.pet.quadruped.QuadSpecies
import dev.buildbuddy.pet.quadruped.drawQuad
import dev.buildbuddy.render.java2d.Java2DPetCanvas
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import javax.swing.JButton
import javax.swing.JCheckBox
import javax.swing.JComboBox
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JSlider
import javax.swing.SwingUtilities
import javax.swing.Timer

/**
 * The pet lab: a window that draws the ported pets through the same canvas the IDE overlay uses,
 * so the port can be checked against the prototype by eye.
 *
 * Run it with `gradlew :render-java2d:runPetLab`.
 */
private const val BACKGROUND = 0xFF12121A.toInt()

private class LabPanel : JPanel() {

    var species: PetSpecies = PetSpecies.CAT
    var stage: Int = 2
    var sick: Boolean = false
    var sad: Boolean = false
    var showGrid: Boolean = false
    var time: Double = 0.0

    private val world = PetWorld(width = 900.0, height = 420.0)
    private var scene = PetScene(world, species)

    init {
        preferredSize = Dimension(900, 420)
        background = Color(BACKGROUND, true)
        isOpaque = true
    }

    fun rebuildScene() {
        scene = PetScene(world, species)
        scene.stageIndex = stage
    }

    fun step(dt: Double) {
        time += dt
        world.width = width.toDouble()
        world.height = height.toDouble()
        scene.stageIndex = stage
        scene.failStreak = if (sick) 6 else if (sad) 1 else 0
        scene.mood = if (sad) 30 else 70
        scene.busy = true // the lab never sends the pet off to nap on its own
        scene.update(dt)
        repaint()
    }

    /** Renders the current frame into an image, for the reference PNGs. */
    fun snapshot(w: Int = width, h: Int = height): BufferedImage {
        val image = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = image.createGraphics()
        g.color = Color(BACKGROUND, true)
        g.fillRect(0, 0, w, h)
        paintScene(g, w.toDouble(), h.toDouble())
        g.dispose()
        return image
    }

    override fun paintComponent(graphics: Graphics) {
        super.paintComponent(graphics)
        val g = graphics.create() as Graphics2D
        try {
            paintScene(g, width.toDouble(), height.toDouble())
        } finally {
            g.dispose()
        }
    }

    private fun paintScene(g: Graphics2D, w: Double, h: Double) {
        val canvas = Java2DPetCanvas(g, w, h)
        canvas.globalAlpha = 1.0
        if (showGrid && species != PetSpecies.DRAGON) {
            drawPoseGrid(canvas, w, h)
        } else {
            scene.draw(canvas)
        }
    }

    private fun drawPoseGrid(canvas: Java2DPetCanvas, w: Double, h: Double) {
        val quad = when (species) {
            PetSpecies.DOG -> QuadSpecies.DOG
            PetSpecies.PANDA -> QuadSpecies.PANDA
            else -> QuadSpecies.CAT
        }
        val poses = QuadPose.values().toList()
        val cell = w / poses.size
        val u = minOf(cell * 0.38, h * 0.3)
        poses.forEachIndexed { i, pose ->
            val cx = cell * (i + 0.5)
            val cy = if (pose == QuadPose.HELD) h * 0.3 else h * 0.78
            canvas.drawQuad(
                quad,
                cx,
                cy,
                u,
                1.0,
                pose,
                QuadOptions(
                    t = time,
                    phase = time * 6,
                    sick = sick,
                    sad = sad,
                    headScale = 1 + 0.3 * (1 - stage / 4.0),
                ),
            )
            canvas.fillPaint(
                dev.buildbuddy.pet.PetPaint.Solid(PetColor.hex("#9A9AB5")),
            )
            canvas.fillText(pose.name.lowercase(), cx - cell * 0.2, h - 10, 12.0)
        }
    }
}

fun main() {
    SwingUtilities.invokeLater {
        val panel = LabPanel()
        val frame = JFrame("BuildBuddy pet lab")
        frame.defaultCloseOperation = JFrame.EXIT_ON_CLOSE

        val speciesBox = JComboBox(PetSpecies.values()).apply {
            selectedItem = panel.species
            addActionListener {
                panel.species = selectedItem as PetSpecies
                panel.rebuildScene()
            }
        }
        val stageSlider = JSlider(0, 4, panel.stage).apply {
            paintTicks = true
            majorTickSpacing = 1
            snapToTicks = true
            addChangeListener { panel.stage = value }
        }
        val sickBox = JCheckBox("sick").apply { addActionListener { panel.sick = isSelected } }
        val sadBox = JCheckBox("sad").apply { addActionListener { panel.sad = isSelected } }
        val gridBox = JCheckBox("pose grid").apply {
            addActionListener { panel.showGrid = isSelected }
        }
        val saveButton = JButton("Save PNG").apply {
            addActionListener {
                val file = File("pet-lab.png").absoluteFile
                ImageIO.write(panel.snapshot(), "png", file)
                println("wrote $file")
            }
        }

        val controls = JPanel(FlowLayout(FlowLayout.LEFT)).apply {
            add(JLabel("species"))
            add(speciesBox)
            add(JLabel("stage"))
            add(stageSlider)
            add(sickBox)
            add(sadBox)
            add(gridBox)
            add(saveButton)
        }

        frame.layout = BorderLayout()
        frame.add(controls, BorderLayout.NORTH)
        frame.add(panel, BorderLayout.CENTER)
        frame.pack()
        frame.setLocationRelativeTo(null)
        frame.isVisible = true

        val dt = 1.0 / 60
        Timer(16) { panel.step(dt) }.start()
    }
}
