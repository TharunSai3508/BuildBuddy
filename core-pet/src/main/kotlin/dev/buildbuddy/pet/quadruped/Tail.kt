package dev.buildbuddy.pet.quadruped

import dev.buildbuddy.pet.LineCap
import dev.buildbuddy.pet.PetCanvas
import dev.buildbuddy.pet.PetMath.TAU
import dev.buildbuddy.pet.PetPaint
import dev.buildbuddy.pet.PetPath
import dev.buildbuddy.pet.shapes.capsule
import dev.buildbuddy.pet.shapes.ellipseAt
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** How the tail should hang when the pose offers a choice. */
enum class TailKindHint { DEFAULT, UP, DOWN }

/** Whether the tail is wagging happily or hanging. Drives the sway frequencies. */
enum class TailMood { NEUTRAL, HAPPY, DOWN }

/**
 * A built tail: the path to fill, plus the spine points `[x, y, radius]` that [tailMarks] and the
 * cat's end tufts hang off.
 */
class TailShape(val path: PetPath, val points: List<DoubleArray>)

/**
 * The prototype's `tailPath`. Returns the spine as well as the path, because the cat's stripes and
 * tip are drawn from it afterwards.
 */
fun PetCanvas.tailPath(
    p: SpeciesPalette,
    u: Double,
    x: Double,
    y: Double,
    t: Double = 0.0,
    mood: TailMood = TailMood.NEUTRAL,
    kind: TailKindHint = TailKindHint.DEFAULT,
): TailShape {
    val path = newPath()

    if (p.tail == TailKind.NUB) {
        path.ellipseAt(x - u * 0.05, y, u * 0.09, u * 0.08, 0.0)
        return TailShape(path, emptyList())
    }

    if (p.tail == TailKind.CURL) {
        val happy = mood == TailMood.HAPPY
        val wag = sin(t * (if (happy) 14.0 else 3.0)) * (if (happy) 0.3 else 0.06)
        val cx = x + u * 0.02
        val cy = y - u * 0.17
        val pts = (0..14).map { i ->
            val s = i / 14.0
            val ang = PI * 0.55 + wag - s * PI * 1.75
            val rr = u * (0.15 - s * 0.05)
            doubleArrayOf(cx + cos(ang) * rr, cy + sin(ang) * rr, u * (0.085 - s * 0.03))
        }
        linkCapsules(path, pts)
        return TailShape(path, pts)
    }

    val sway = if (mood == TailMood.HAPPY) sin(t * 5) * 0.5 else sin(t * 1.6) * 0.25
    val pts = ArrayList<DoubleArray>(13)
    pts.add(doubleArrayOf(x, y, u * 0.075))
    for (i in 1..12) {
        val s = i / 12.0
        val ang = if (kind == TailKindHint.DOWN) {
            -2.6 + s * 2.2 + sway * s
        } else {
            -2.35 - s * 0.9 + sway * s * 1.6 + (if (mood == TailMood.DOWN) 1.5 * s else 0.0)
        }
        val prev = pts[i - 1]
        pts.add(
            doubleArrayOf(
                prev[0] + cos(ang) * u * 0.055,
                prev[1] + sin(ang) * u * 0.055,
                u * (0.072 - s * 0.022),
            ),
        )
    }
    linkCapsules(path, pts)
    return TailShape(path, pts)
}

/** Chains tapered capsules along a `[x, y, radius]` spine. */
internal fun linkCapsules(path: PetPath, pts: List<DoubleArray>) {
    for (i in 0 until pts.size - 1) {
        path.capsule(pts[i][0], pts[i][1], pts[i][2], pts[i + 1][0], pts[i + 1][1], pts[i + 1][2])
    }
}

/** The cat's tail rings and the darker tip. A no-op for species without markings. */
fun PetCanvas.tailMarks(p: SpeciesPalette, pts: List<DoubleArray>, u: Double) {
    val mark = p.mark ?: return
    if (pts.isEmpty()) return
    strokePaint(PetPaint.Solid(mark))
    lineCap = LineCap.BUTT
    lineWidth = u * 0.035
    val rings = newPath()
    var any = false
    listOf(3, 6, 9, 11).forEach { i ->
        if (i + 1 >= pts.size) return@forEach
        val a = pts[i]
        val b = pts[i + 1]
        val ang = atan2(b[1] - a[1], b[0] - a[0]) + PI / 2
        rings.moveTo(a[0] + cos(ang) * a[2], a[1] + sin(ang) * a[2])
        rings.lineTo(a[0] - cos(ang) * a[2], a[1] - sin(ang) * a[2])
        any = true
    }
    if (any) stroke(rings)
    val e = pts.last()
    fillPaint(PetPaint.Solid(p.shade.mix(p.line, 0.3)))
    val tip = newPath()
    tip.moveTo(e[0] + e[2] * 1.05, e[1])
    tip.arc(e[0], e[1], e[2] * 1.05, 0.0, TAU)
    fill(tip)
}

/** The torso outline each species is blobbed from, in unit space. */
fun torsoPoints(species: QuadSpecies): List<DoubleArray> = when (species) {
    QuadSpecies.CAT -> listOf(
        doubleArrayOf(-0.48, -0.64), doubleArrayOf(-0.4, -0.84), doubleArrayOf(-0.12, -0.86),
        doubleArrayOf(0.18, -0.83), doubleArrayOf(0.4, -0.8), doubleArrayOf(0.5, -0.64),
        doubleArrayOf(0.42, -0.47), doubleArrayOf(0.2, -0.46), doubleArrayOf(-0.06, -0.52),
        doubleArrayOf(-0.3, -0.48), doubleArrayOf(-0.46, -0.52),
    )
    QuadSpecies.DOG -> listOf(
        doubleArrayOf(-0.48, -0.66), doubleArrayOf(-0.4, -0.86), doubleArrayOf(-0.1, -0.88),
        doubleArrayOf(0.2, -0.88), doubleArrayOf(0.44, -0.84), doubleArrayOf(0.54, -0.64),
        doubleArrayOf(0.44, -0.44), doubleArrayOf(0.22, -0.42), doubleArrayOf(-0.04, -0.5),
        doubleArrayOf(-0.3, -0.48), doubleArrayOf(-0.46, -0.54),
    )
    QuadSpecies.PANDA -> listOf(
        doubleArrayOf(-0.5, -0.6), doubleArrayOf(-0.42, -0.9), doubleArrayOf(-0.1, -0.98),
        doubleArrayOf(0.25, -0.96), doubleArrayOf(0.48, -0.86), doubleArrayOf(0.56, -0.62),
        doubleArrayOf(0.46, -0.38), doubleArrayOf(0.15, -0.32), doubleArrayOf(-0.18, -0.34),
        doubleArrayOf(-0.42, -0.4),
    )
}
