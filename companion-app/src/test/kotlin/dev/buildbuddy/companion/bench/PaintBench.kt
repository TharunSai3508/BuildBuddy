package dev.buildbuddy.companion.bench

import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.pet.BoundsCanvas
import dev.buildbuddy.pet.PetCanvas
import dev.buildbuddy.pet.PetClock
import dev.buildbuddy.pet.PetPath
import dev.buildbuddy.pet.PetRandom
import dev.buildbuddy.pet.PetWorld
import dev.buildbuddy.pet.behaviour.PaintPacer
import dev.buildbuddy.pet.behaviour.PetDirector
import dev.buildbuddy.pet.behaviour.PetScene
import dev.buildbuddy.render.java2d.Java2DPetCanvas
import java.awt.AlphaComposite
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.floor

/**
 * Times the companion's pet painting off screen, the same way LayerWindow paints, and saves
 * sample frames so a change can be compared pixel by pixel with an earlier run.
 *
 *   run <outDir>              time it and save frames
 *   compare <dirA> <dirB>     largest per-channel difference between two runs
 */
fun main(args: Array<String>) {
    when (args.firstOrNull()) {
        "compare" -> compare(File(args[1]), File(args[2]))
        "loop" -> loop(args.getOrElse(1) { "2" }.toInt())
        else -> run(File(args.getOrElse(1) { "build/bench" }))
    }
}

private val SPECIES = listOf(PetSpecies.CAT, PetSpecies.DOG, PetSpecies.PANDA, PetSpecies.DRAGON)
private const val FRAMES = 60 * 40

private class Counting(val d: PetCanvas) : PetCanvas by d {
    var fills = 0
    var strokes = 0
    var clips = 0
    override fun fill(path: PetPath) { fills++; d.fill(path) }
    override fun stroke(path: PetPath) { strokes++; d.stroke(path) }
    override fun clip(path: PetPath) { clips++; d.clip(path) }
}

private fun run(out: File) {
    out.mkdirs()
    // Twice: the first pass warms the JIT, the second is timed and saved.
    for (pass in 1..2) {
        for (species in SPECIES) {
            val clock = PetClock.Companion.Fixed(0)
            val world = PetWorld(width = 1900.0, height = 1000.0, scale = 1.3, floorInset = 14.0,
                homeRightInset = 26.0, homeBottomInset = 26.0, dragonBaseR = 17.0)
            val scene = PetScene(world, species, PetRandom.seeded(11), clock)
            val director = PetDirector(scene, PetRandom.seeded(12), clock).apply { sync(species, "Mochi", 2, 0, 65) }
            val bounds = BoundsCanvas(world.width, world.height) { t, s, _ -> t.length * s * 0.55 }
            var nanos = 0L
            var painted = 0
            var fills = 0
            var strokes = 0
            var clips = 0
            var pixels = 0L
            for (f in 0 until FRAMES) {
                clock.advance(17)
                director.step(1.0 / 60)
                if (f % 2 != 0) continue
                bounds.reset()
                director.drawPet(bounds)
                val box = bounds.bounds()?.inflate(3.0) ?: continue
                val left = floor(box.left)
                val top = floor(box.top)
                val w = kotlin.math.ceil(box.right - left).toInt() + 1
                val h = kotlin.math.ceil(box.bottom - top).toInt() + 1
                val image = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE)
                val start = System.nanoTime()
                val g = image.createGraphics()
                g.composite = AlphaComposite.Src
                g.translate(-left, -top)
                val canvas = Counting(Java2DPetCanvas(g, box.right, box.bottom))
                director.drawPet(canvas)
                g.dispose()
                nanos += System.nanoTime() - start
                painted++
                fills += canvas.fills
                strokes += canvas.strokes
                clips += canvas.clips
                pixels += w.toLong() * h
                if (pass == 2 && painted % 20 == 0) {
                    ImageIO.write(image, "png", File(out, "${species.name.lowercase()}-${"%04d".format(f)}.png"))
                }
            }
            if (pass == 2) {
                println("%-7s %6.3f ms/paint  %4.0f fills %4.0f strokes %3.0f clips  %5.0f px".format(
                    species, nanos / 1e6 / painted, fills.toDouble() / painted, strokes.toDouble() / painted,
                    clips.toDouble() / painted, pixels.toDouble() / painted))
            }
        }
    }
}

private fun compare(a: File, b: File) {
    var worst = 0
    var differing = 0L
    var total = 0L
    val files = a.listFiles { f -> f.name.endsWith(".png") }!!.sortedBy { it.name }
    for (fa in files) {
        val fb = File(b, fa.name)
        if (!fb.exists()) { println("missing ${fa.name}"); continue }
        val ia = ImageIO.read(fa)
        val ib = ImageIO.read(fb)
        if (ia.width != ib.width || ia.height != ib.height) { println("size differs ${fa.name}"); worst = 255; continue }
        var fileWorst = 0
        for (y in 0 until ia.height) for (x in 0 until ia.width) {
            val p = ia.getRGB(x, y)
            val q = ib.getRGB(x, y)
            total++
            if (p != q) differing++
            for (shift in intArrayOf(0, 8, 16, 24)) {
                fileWorst = maxOf(fileWorst, kotlin.math.abs(((p shr shift) and 255) - ((q shr shift) and 255)))
            }
        }
        worst = maxOf(worst, fileWorst)
    }
    println("${files.size} frames, ${"%.3f".format(differing * 100.0 / total)}% of pixels differ, largest channel difference $worst/255")
}

/**
 * The companion's frame loop without windows: pacing, fingerprints, the home and the pet. Prints
 * painting time as a share of one core, which is most of what the companion costs.
 */
private fun loop(movingEvery: Int) {
    val seconds = 120
    for (pass in 1..2) for (species in SPECIES) {
        val clock = PetClock.Companion.Fixed(0)
        val world = PetWorld(width = 1900.0, height = 1000.0, scale = 1.3, floorInset = 14.0,
            homeRightInset = 26.0, homeBottomInset = 26.0, dragonBaseR = 17.0)
        val scene = PetScene(world, species, PetRandom.seeded(21), clock)
        val director = PetDirector(scene, PetRandom.seeded(22), clock).apply { sync(species, "Mochi", 2, 0, 65) }
        val bounds = BoundsCanvas(world.width, world.height) { t, s, _ -> t.length * s * 0.55 }
        val pacer = PaintPacer(movingEvery)
        var nanos = 0L
        var petPaints = 0
        var homePaints = 0
        var lastPet = 0L
        var lastHome = 0L
        var layouts = 0
        fun paint(draw: (PetCanvas) -> Unit, box: dev.buildbuddy.pet.PetBox) {
            val left = floor(box.left)
            val top = floor(box.top)
            val image = BufferedImage(kotlin.math.ceil(box.right - left).toInt() + 1,
                kotlin.math.ceil(box.bottom - top).toInt() + 1, BufferedImage.TYPE_INT_ARGB_PRE)
            val start = System.nanoTime()
            val g = image.createGraphics()
            g.translate(-left, -top)
            draw(Java2DPetCanvas(g, box.right, box.bottom))
            g.dispose()
            nanos += System.nanoTime() - start
        }
        for (f in 0 until seconds * 60) {
            clock.advance(17)
            director.step(1.0 / 60)
            if (!pacer.shouldPaint(director)) continue
            layouts++
            bounds.reset(); director.drawHome(bounds)
            val h = bounds.bounds()?.inflate(3.0); val hp = bounds.fingerprint()
            bounds.reset(); director.drawPet(bounds)
            val p = bounds.bounds()?.inflate(3.0); val pp = bounds.fingerprint()
            if (h != null && hp != lastHome) { paint(director::drawHome, h); homePaints++ }
            if (p != null && pp != lastPet) { paint(director::drawPet, p); petPaints++ }
            lastHome = hp
            lastPet = pp
        }
        if (pass == 2) println("%-7s paint %4.1f%% of a core   %5.1f pet + %4.1f home paints/s   (%4.1f paced frames/s)".format(
            species, nanos / 1e7 / seconds, petPaints.toDouble() / seconds, homePaints.toDouble() / seconds, layouts.toDouble() / seconds))
    }
}
