package dev.buildbuddy.pet.quadruped

import dev.buildbuddy.pet.ColorStop
import dev.buildbuddy.pet.LineCap
import dev.buildbuddy.pet.PetCanvas
import dev.buildbuddy.pet.PetColor
import dev.buildbuddy.pet.PetMath.TAU
import dev.buildbuddy.pet.PetPaint
import dev.buildbuddy.pet.PetPath
import dev.buildbuddy.pet.layer
import dev.buildbuddy.pet.shapes.RIM_LIGHT
import dev.buildbuddy.pet.shapes.ShapeItem
import dev.buildbuddy.pet.shapes.TuftSpec
import dev.buildbuddy.pet.shapes.blob
import dev.buildbuddy.pet.shapes.ellipseAt
import dev.buildbuddy.pet.shapes.group
import dev.buildbuddy.pet.shapes.rect
import dev.buildbuddy.pet.shapes.rimTop
import dev.buildbuddy.pet.shapes.tufts
import dev.buildbuddy.pet.shapes.verticalGradient
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** The three code-drawn quadrupeds. The dragon is a different animal entirely. */
enum class QuadSpecies { CAT, DOG, PANDA }

/** Where the pet is looking, in -1..1 of the eye. */
data class LookVector(val x: Double = 0.0, val y: Double = 0.0) {
    companion object {
        val CENTRE = LookVector()
    }
}

/**
 * Everything the head reacts to.
 *
 * [eyes] is the open fraction: 1 is wide, 0 is a blink. [flick] twitches the far ear.
 */
data class HeadOptions(
    val t: Double = 0.0,
    val eyes: Double = 1.0,
    val sad: Boolean = false,
    val open: Boolean = false,
    val flick: Double = 0.0,
    val look: LookVector = LookVector.CENTRE,
)

internal fun PetCanvas.fillEllipse(
    x: Double,
    y: Double,
    rx: Double,
    ry: Double,
    rotation: Double,
    paint: PetPaint,
) {
    fillPaint(paint)
    fill(newPath().ellipseAt(x, y, rx, ry, rotation))
}

internal fun PetCanvas.fillCircle(x: Double, y: Double, r: Double, paint: PetPaint) {
    fillPaint(paint)
    val p = newPath()
    p.moveTo(x + r, y)
    p.arc(x, y, r, 0.0, TAU)
    fill(p)
}

/** Rotates then translates, matching `DOMMatrix().translate(tx, ty).rotate(deg)`. */
private fun transformPoint(
    x: Double,
    y: Double,
    tx: Double,
    ty: Double,
    rotation: Double,
): Pair<Double, Double> {
    val ca = cos(rotation)
    val sa = sin(rotation)
    return (tx + x * ca - y * sa) to (ty + x * sa + y * ca)
}

/**
 * Draws a head centred on (hx, hy) with radius [r], tilted by [angle].
 *
 * Ported from the prototype's `drawHead`; every constant is the prototype's.
 */
fun PetCanvas.drawQuadHead(
    species: QuadSpecies,
    p: SpeciesPalette,
    hx: Double,
    hy: Double,
    r: Double,
    angle: Double,
    o: HeadOptions,
) {
    val ow = r * 0.055
    val t = o.t
    val eyes = o.eyes
    layer {
        translate(hx, hy)
        rotate(angle)

        val flick = o.flick
        val droop = if (o.sad) 1.0 else 0.0
        val look = o.look

        fun earPath(ex: Double, ey: Double, rot: Double, s: Double): PetPath {
            val local = newPath()
            if (p.ear == EarKind.ROUND) {
                local.ellipseAt(0.0, 0.0, r * 0.3 * s, r * 0.28 * s, 0.0)
            } else {
                val h = (if (p.ear == EarKind.CAT) 0.72 else 0.66) * s * r
                val w = (if (p.ear == EarKind.CAT) 0.34 else 0.38) * s * r
                local.moveTo(-w, r * 0.05)
                local.quadTo(-w * 0.75, -h * 0.55, -w * 0.05, -h)
                local.quadTo(w * 0.45, -h * 0.75, w, r * 0.05)
                local.close()
            }
            val out = newPath()
            out.addPath(local, ex * r, ey * r, rot)
            return out
        }

        fun earInner(ex: Double, ey: Double, rot: Double, s: Double): PetPath? {
            if (p.ear == EarKind.ROUND) return null
            val h = (if (p.ear == EarKind.CAT) 0.52 else 0.46) * s * r
            val w = (if (p.ear == EarKind.CAT) 0.19 else 0.22) * s * r
            val local = newPath()
            local.moveTo(-w, r * 0.02)
            local.quadTo(-w * 0.6, -h * 0.55, -w * 0.05, -h)
            local.quadTo(w * 0.4, -h * 0.65, w, r * 0.02)
            local.close()
            val out = newPath()
            out.addPath(local, ex * r, ey * r + r * 0.02, rot)
            return out
        }

        val farEar = if (p.ear == EarKind.ROUND) {
            Triple(-0.62, -0.6, -0.3)
        } else {
            Triple(-0.5, -0.55, -0.42 - flick * 0.4 - droop * 0.55)
        }
        val nearEar = if (p.ear == EarKind.ROUND) {
            Triple(0.32, -0.8, 0.2)
        } else {
            Triple(0.24 - droop * 0.12, -0.7 + droop * 0.08, 0.18 - droop * 0.7)
        }
        val eFar = earPath(farEar.first, farEar.second, farEar.third, 0.9)
        val eNear = earPath(nearEar.first, nearEar.second, nearEar.third, 1.0)

        // skull with cheek fluff
        val skullPoints = when (species) {
            QuadSpecies.CAT -> listOf(
                -0.95 to -0.05, -0.8 to -0.62, -0.2 to -0.92, 0.45 to -0.85, 0.92 to -0.35,
                1.0 to 0.12, 0.78 to 0.52, 0.3 to 0.72, -0.1 to 0.78, -0.55 to 0.62,
                -0.88 to 0.62, -0.78 to 0.4, -1.02 to 0.3,
            )
            QuadSpecies.DOG -> listOf(
                -0.92 to 0.0, -0.78 to -0.62, -0.15 to -0.92, 0.45 to -0.8, 0.8 to -0.4,
                1.28 to -0.12, 1.42 to 0.12, 1.2 to 0.42, 0.6 to 0.6, 0.0 to 0.74,
                -0.5 to 0.66, -0.9 to 0.42,
            )
            QuadSpecies.PANDA -> listOf(
                -1.0 to 0.05, -0.85 to -0.6, -0.2 to -0.95, 0.5 to -0.88, 0.95 to -0.4,
                1.0 to 0.2, 0.72 to 0.66, 0.1 to 0.84, -0.55 to 0.72, -0.92 to 0.42,
            )
        }
        val skull = newPath()
        skull.blob(skullPoints.map { doubleArrayOf(it.first * r, it.second * r) })

        val headFill: PetPaint = if (p.patches) {
            verticalGradient(
                -r,
                r,
                0.0 to PetColor.hex("#FFFFFF"),
                1.0 to PetColor.hex("#DAD6CB"),
            )
        } else {
            verticalGradient(-r, r, 0.0 to p.hi, 0.55 to p.fur, 1.0 to p.shade)
        }
        val earFill: PetPaint = if (p.ear == EarKind.ROUND) PetPaint.Solid(p.black) else headFill

        group(
            listOf(
                ShapeItem(
                    eFar,
                    if (p.ear == EarKind.ROUND) PetColor.hex("#1A1A20") else p.fur.mix(p.shade, 0.5),
                ),
            ),
            p.line,
            ow,
        )

        val cheekTufts = when (species) {
            QuadSpecies.CAT -> listOf(
                TuftSpec(-0.86, 0.5, 2.5, 0.3, 0.08),
                TuftSpec(-0.7, 0.66, 2.1, 0.26, 0.07),
                TuftSpec(-0.95, 0.25, 2.9, 0.24, 0.07),
                TuftSpec(0.2, 0.72, 1.9, 0.18, 0.06),
            )
            QuadSpecies.DOG -> listOf(
                TuftSpec(-0.82, 0.42, 2.5, 0.26, 0.08),
                TuftSpec(-0.62, 0.6, 2.1, 0.22, 0.07),
                TuftSpec(-0.92, 0.1, 2.95, 0.2, 0.07),
            )
            QuadSpecies.PANDA -> listOf(
                TuftSpec(-0.9, 0.4, 2.6, 0.16, 0.07),
                TuftSpec(-0.65, 0.68, 2.2, 0.14, 0.06),
            )
        }
        val cheekT = newPath()
        cheekT.tufts(cheekTufts, r)

        val cheekFill = when {
            p.patches -> PetColor.hex("#E6E3DA")
            species == QuadSpecies.DOG -> p.white
            else -> p.fur
        }
        group(
            listOf(
                ShapeItem(skull, headFill),
                ShapeItem(cheekT, cheekFill),
                ShapeItem(eNear, earFill),
            ),
            p.line,
            ow,
        )
        rimTop(skull, ow, RIM_LIGHT)

        val ein = earInner(nearEar.first, nearEar.second, nearEar.third, 1.0)
        if (ein != null) {
            fillPaint(PetPaint.Solid(p.earIn))
            fill(ein)
            layer {
                clip(ein)
                strokePaint(PetPaint.Solid(PetColor.rgba(255, 255, 255, 0.7)))
                lineWidth = ow * 0.7
                val lines = newPath()
                listOf(
                    doubleArrayOf(-0.12, 0.0, -0.05, -0.3),
                    doubleArrayOf(0.0, 0.0, 0.02, -0.34),
                    doubleArrayOf(0.1, 0.0, 0.08, -0.28),
                ).forEach { v ->
                    val (x1, y1) = transformPoint(
                        v[0] * r,
                        v[1] * r,
                        nearEar.first * r,
                        nearEar.second * r,
                        nearEar.third,
                    )
                    val (x2, y2) = transformPoint(
                        v[2] * r,
                        v[3] * r,
                        nearEar.first * r,
                        nearEar.second * r,
                        nearEar.third,
                    )
                    lines.moveTo(x1, y1)
                    lines.lineTo(x2, y2)
                }
                stroke(lines)
            }
        }

        // light patches: muzzle, cheeks, tabby forehead
        layer {
            clip(skull)
            if (p.chestWhite && species == QuadSpecies.CAT) {
                fillEllipse(r * 0.48, r * 0.42, r * 0.5, r * 0.36, -0.1, PetPaint.Solid(p.white))
            }
            if (p.cheeks) {
                fillEllipse(r * 0.55, r * 0.42, r * 0.85, r * 0.4, -0.12, PetPaint.Solid(p.white))
                fillEllipse(r * 0.25, r * 0.2, r * 0.25, r * 0.12, 0.0, PetPaint.Solid(p.white))
            }
            val mark = p.mark
            if (species == QuadSpecies.CAT && mark != null) {
                strokePaint(PetPaint.Solid(mark))
                lineWidth = r * 0.075
                lineCap = LineCap.ROUND
                val stripes = newPath()
                listOf(
                    doubleArrayOf(-0.05, -0.9, 0.02, -0.6),
                    doubleArrayOf(0.2, -0.86, 0.22, -0.6),
                    doubleArrayOf(-0.3, -0.82, -0.22, -0.56),
                ).forEach {
                    stripes.moveTo(it[0] * r, it[1] * r)
                    stripes.lineTo(it[2] * r, it[3] * r)
                }
                stroke(stripes)
                val swirls = newPath()
                swirls.moveTo(-0.92 * r, -0.05 * r)
                swirls.quadTo(-0.6 * r, -0.12 * r, -0.45 * r, 0.05 * r)
                swirls.moveTo(-0.9 * r, 0.2 * r)
                swirls.quadTo(-0.62 * r, 0.12 * r, -0.5 * r, 0.25 * r)
                stroke(swirls)
            }
            // soft shading on the back of the head
            fillPaint(
                PetPaint.Radial(
                    -r * 0.7,
                    r * 0.3,
                    0.0,
                    -r * 0.7,
                    r * 0.3,
                    r * 1.1,
                    listOf(
                        ColorStop(0.0, PetColor.rgba(0, 0, 0, 0.16)),
                        ColorStop(1.0, PetColor.rgba(0, 0, 0, 0.0)),
                    ),
                ),
            )
            fill(newPath().rect(-r * 2, -r * 2, r * 4, r * 4))
        }

        drawEye(species, p, r, r * 0.08, -r * 0.12, 1.0, eyes, o, look)
        drawEye(species, p, r, r * 0.62, -r * 0.12 + r * 0.02, 0.78, eyes, o, look)

        drawMuzzle(species, p, r, t, o, eyes)
    }
}

private fun PetCanvas.drawEye(
    species: QuadSpecies,
    p: SpeciesPalette,
    r: Double,
    ex: Double,
    ey: Double,
    s: Double,
    eyes: Double,
    o: HeadOptions,
    look: LookVector,
) {
    if (p.patches) {
        fillEllipse(
            ex - r * 0.02,
            ey + r * 0.06,
            r * 0.22 * s,
            r * 0.3 * s,
            0.55,
            PetPaint.Solid(p.black),
        )
    }
    if (eyes < 0.12) {
        strokePaint(PetPaint.Solid(if (p.patches) PetColor.hex("#ECE9E0") else p.line))
        lineWidth = r * 0.06
        lineCap = LineCap.ROUND
        val lid = newPath()
        lid.moveTo(ex - r * 0.13 * s, ey - r * 0.01)
        lid.quadTo(ex, ey + r * 0.1 * s, ex + r * 0.13 * s, ey - r * 0.01)
        stroke(lid)
        return
    }
    val rx = r * (if (species == QuadSpecies.CAT) 0.15 else 0.13) * s
    val ry = r * (if (species == QuadSpecies.CAT) 0.19 else 0.15) * s * max(0.25, eyes)

    fillEllipse(
        ex + (if (p.patches) look.x * rx * 0.15 else 0.0),
        ey,
        rx,
        ry,
        0.0,
        PetPaint.Solid(if (p.patches) PetColor.hex("#0E0E12") else PetColor.hex("#FFFFFF")),
    )

    if (!p.patches) {
        layer {
            clip(newPath().ellipseAt(ex, ey, rx, ry, 0.0))
            val iris = PetPaint.Radial(
                ex + rx * 0.2,
                ey + ry * 0.2,
                0.0,
                ex,
                ey,
                rx * 1.1,
                listOf(
                    ColorStop(0.0, p.iris.mix(PetColor.hex("#FFFFFF"), 0.35)),
                    ColorStop(1.0, p.iris),
                ),
            )
            val lx = look.x * rx * 0.28
            val ly = look.y * ry * 0.22
            fillEllipse(ex + rx * 0.12 + lx, ey + ry * 0.05 + ly, rx * 0.92, ry * 0.96, 0.0, iris)
            fillEllipse(
                ex + rx * 0.18 + lx * 1.2,
                ey + ry * 0.05 + ly * 1.2,
                rx * (if (species == QuadSpecies.CAT) 0.32 else 0.55),
                ry * (if (species == QuadSpecies.CAT) 0.85 else 0.6),
                0.0,
                PetPaint.Solid(PetColor.hex("#120A06")),
            )
            fillPaint(PetPaint.Solid(PetColor.rgba(0, 0, 0, 0.25)))
            fill(newPath().rect(ex - rx, ey - ry, rx * 2, ry * 0.35))
        }
        strokePaint(PetPaint.Solid(p.line))
        lineWidth = r * 0.045
        val lid = newPath()
        lid.ellipse(ex, ey, rx, ry, 0.0, PI * 1.05, PI * 1.95)
        stroke(lid)
    }

    val white = PetPaint.Solid(PetColor.hex("#FFFFFF"))
    fillCircle(ex + rx * 0.35, ey - ry * 0.35, r * 0.05 * s, white)
    fillCircle(ex - rx * 0.25, ey + ry * 0.35, r * 0.025 * s, white)

    if (o.sad) {
        strokePaint(PetPaint.Solid(p.line))
        lineWidth = r * 0.05
        val brow = newPath()
        brow.moveTo(ex - rx * 1.1, ey - ry * 1.5)
        brow.lineTo(ex + rx * 0.9, ey - ry * 1.15)
        stroke(brow)
    }
}

private fun PetCanvas.drawMuzzle(
    species: QuadSpecies,
    p: SpeciesPalette,
    r: Double,
    t: Double,
    o: HeadOptions,
    eyes: Double,
) {
    val nx = if (species == QuadSpecies.DOG) r * 1.36 else r * 0.82
    val ny = if (species == QuadSpecies.DOG) r * 0.06 else r * 0.2

    fillPaint(PetPaint.Solid(p.nose))
    val nose = newPath()
    if (species == QuadSpecies.DOG) {
        nose.ellipseAt(nx, ny, r * 0.13, r * 0.09, 0.0)
    } else {
        nose.moveTo(nx - r * 0.1, ny - r * 0.05)
        nose.quadTo(nx, ny - r * 0.1, nx + r * 0.07, ny - r * 0.05)
        nose.quadTo(nx + r * 0.02, ny + r * 0.06, nx - r * 0.02, ny + r * 0.07)
        nose.quadTo(nx - r * 0.08, ny + r * 0.04, nx - r * 0.1, ny - r * 0.05)
    }
    fill(nose)
    fillEllipse(
        nx - r * 0.02,
        ny - r * 0.03,
        r * 0.035,
        r * 0.02,
        0.0,
        PetPaint.Solid(PetColor.rgba(255, 255, 255, 0.55)),
    )

    strokePaint(PetPaint.Solid(p.line))
    lineWidth = r * 0.045
    lineCap = LineCap.ROUND
    val my = ny + r * 0.08
    val mouth = newPath()
    mouth.moveTo(nx - r * 0.02, ny + r * 0.06)
    mouth.lineTo(nx - r * 0.03, my + r * 0.05)

    if (o.open) {
        stroke(mouth)
        val maw = newPath()
        maw.moveTo(nx - r * 0.3, my + r * 0.04)
        maw.quadTo(nx - r * 0.12, my + r * 0.38, nx + r * 0.04, my + r * 0.04)
        maw.close()
        fillPaint(PetPaint.Solid(PetColor.hex("#6E1E2A")))
        fill(maw)
        fillEllipse(
            nx - r * 0.12,
            my + r * 0.22,
            r * 0.1,
            r * 0.08,
            0.0,
            PetPaint.Solid(PetColor.hex("#F07C93")),
        )
        if (species == QuadSpecies.DOG) {
            val pant = sin(t * 16) * r * 0.03
            val tongue = newPath()
            tongue.moveTo(nx - r * 0.22, my + r * 0.12)
            tongue.quadTo(nx - r * 0.26, my + r * 0.42 + pant, nx - r * 0.1, my + r * 0.44 + pant)
            tongue.quadTo(nx + r * 0.02, my + r * 0.38 + pant, nx - r * 0.02, my + r * 0.12)
            tongue.close()
            fillPaint(PetPaint.Solid(PetColor.hex("#F2718A")))
            fill(tongue)
            strokePaint(PetPaint.Solid(PetColor.hex("#A8344C")))
            lineWidth = r * 0.03
            stroke(tongue)
            val crease = newPath()
            crease.moveTo(nx - r * 0.12, my + r * 0.18)
            crease.lineTo(nx - r * 0.13, my + r * 0.34 + pant)
            stroke(crease)
        }
    } else if (o.sad) {
        mouth.moveTo(nx - r * 0.03, my + r * 0.05)
        mouth.quadTo(nx - r * 0.15, my - r * 0.02, nx - r * 0.28, my + r * 0.08)
        stroke(mouth)
    } else {
        mouth.moveTo(nx - r * 0.03, my + r * 0.05)
        mouth.quadTo(nx - r * 0.12, my + r * 0.15, nx - r * 0.24, my + r * 0.06)
        if (species == QuadSpecies.CAT) {
            mouth.moveTo(nx - r * 0.03, my + r * 0.05)
            mouth.quadTo(nx + r * 0.06, my + r * 0.14, nx + r * 0.14, my + r * 0.06)
        }
        stroke(mouth)
    }

    if (species == QuadSpecies.CAT) {
        strokePaint(PetPaint.Solid(PetColor.rgba(255, 255, 255, 0.9)))
        lineWidth = r * 0.022
        val whiskers = newPath()
        listOf(
            doubleArrayOf(-0.02, 0.04),
            doubleArrayOf(0.06, 0.1),
            doubleArrayOf(0.14, 0.17),
        ).forEachIndexed { i, v ->
            whiskers.moveTo(nx - r * 0.1, ny + v[0] * r)
            whiskers.quadTo(
                nx + r * 0.35,
                ny + v[0] * r - r * 0.03,
                nx + r * 0.7,
                ny + v[1] * r * 1.6 - r * 0.08 + sin(t * 2 + i) * r * 0.02,
            )
        }
        stroke(whiskers)
    }

    if (!p.patches && eyes > 0.3) {
        fillEllipse(
            r * 0.5,
            r * 0.3,
            r * 0.16,
            r * 0.08,
            0.0,
            PetPaint.Solid(PetColor.rgba(255, 120, 140, 0.25)),
        )
    }
}
