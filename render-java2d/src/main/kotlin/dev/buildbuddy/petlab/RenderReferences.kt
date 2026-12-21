package dev.buildbuddy.petlab

import dev.buildbuddy.render.java2d.Java2DPetCanvas
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** The prototype's page background, so the PNGs sit next to it fairly. */
private val BACKGROUND = Color(0x12, 0x12, 0x1A)

/** Draws one figure into an image. */
fun renderFigure(figure: PetFigure, scale: Double = 1.0): BufferedImage {
    val w = (PetFigures.WIDTH * scale).toInt()
    val h = (PetFigures.HEIGHT * scale).toInt()
    val image = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
    val g = image.createGraphics()
    try {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        g.color = BACKGROUND
        g.fillRect(0, 0, w, h)
        g.scale(scale, scale)
        figure.draw(Java2DPetCanvas(g, PetFigures.WIDTH, PetFigures.HEIGHT))
    } finally {
        g.dispose()
    }
    return image
}

/**
 * Writes one PNG per figure plus an index page, for comparing the port with
 * `docs/prototype/pets.html` side by side.
 *
 * Run it with `gradlew :render-java2d:renderReferences`.
 */
fun main(args: Array<String>) {
    val out = File(args.firstOrNull() ?: "build/pet-reference").absoluteFile
    out.mkdirs()
    val figures = PetFigures.all()
    figures.forEach { figure ->
        ImageIO.write(renderFigure(figure, scale = 2.0), "png", File(out, "${figure.name}.png"))
    }
    File(out, "index.html").writeText(
        buildString {
            append("<!doctype html>\n<meta charset=\"utf-8\">\n")
            append("<title>BuildBuddy pet reference</title>\n")
            append(
                "<style>body{background:#12121a;color:#e2dfff;font:14px system-ui;margin:24px}" +
                    "figure{display:inline-block;margin:0 16px 24px 0}" +
                    "img{width:300px;height:210px;display:block;border:1px solid #2a2a3a}" +
                    "figcaption{padding-top:6px;color:#9a9ab5}</style>\n",
            )
            append("<h1>Pet reference</h1>\n")
            append("<p>Compare with <code>docs/prototype/pets.html</code>.</p>\n")
            figures.forEach {
                append("<figure><img src=\"${it.name}.png\" alt=\"${it.name}\">")
                append("<figcaption>${it.name}</figcaption></figure>\n")
            }
        },
    )
    println("wrote ${figures.size} reference images to $out")
}
