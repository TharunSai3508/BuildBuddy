package dev.buildbuddy.pet.shapes

import dev.buildbuddy.pet.ColorStop
import dev.buildbuddy.pet.LineCap
import dev.buildbuddy.pet.LineJoin
import dev.buildbuddy.pet.PetCanvas
import dev.buildbuddy.pet.PetColor
import dev.buildbuddy.pet.PetMath.TAU
import dev.buildbuddy.pet.PetMath.clamp
import dev.buildbuddy.pet.PetPaint
import dev.buildbuddy.pet.PetPath
import dev.buildbuddy.pet.layer
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The shape vocabulary the pets are built from, ported one for one from the prototype.
 *
 * The look depends on these being exactly right, so the formulas are kept as they were rather
 * than tidied into something more Kotlin-ish.
 */

/** A path plus the paint it is filled with, for [group]. */
data class ShapeItem(val path: PetPath, val fill: PetPaint) {
    constructor(path: PetPath, color: PetColor) : this(path, PetPaint.Solid(color))
}

/** A tapered capsule between two circles. The workhorse for limbs and tails. */
fun PetPath.capsule(
    x1: Double,
    y1: Double,
    r1: Double,
    x2: Double,
    y2: Double,
    r2: Double,
): PetPath {
    val dx = x2 - x1
    val dy = y2 - y1
    val d = hypot(dx, dy).takeIf { it > 0.0 } ?: 0.001
    val th = atan2(dy, dx)
    val a = acos(clamp((r1 - r2) / d, -0.999, 0.999))
    moveTo(x1 + cos(th + a) * r1, y1 + sin(th + a) * r1)
    arc(x1, y1, r1, th + a, th + TAU - a)
    lineTo(x2 + cos(th - a) * r2, y2 + sin(th - a) * r2)
    arc(x2, y2, r2, th - a, th + a)
    close()
    return this
}

/** A closed Catmull-Rom curve through the given points. Bodies are blobs. */
fun PetPath.blob(points: List<DoubleArray>): PetPath {
    val n = points.size
    if (n == 0) return this
    moveTo(points[0][0], points[0][1])
    for (i in 0 until n) {
        val p0 = points[(i - 1 + n) % n]
        val p1 = points[i]
        val p2 = points[(i + 1) % n]
        val p3 = points[(i + 2) % n]
        cubicTo(
            p1[0] + (p2[0] - p0[0]) / 6,
            p1[1] + (p2[1] - p0[1]) / 6,
            p2[0] - (p3[0] - p1[0]) / 6,
            p2[1] - (p3[1] - p1[1]) / 6,
            p2[0],
            p2[1],
        )
    }
    close()
    return this
}

/** An ellipse as a subpath, starting at its own rightmost point so it never links to the last. */
fun PetPath.ellipseAt(
    x: Double,
    y: Double,
    rx: Double,
    ry: Double,
    rotation: Double = 0.0,
): PetPath {
    moveTo(x + cos(rotation) * rx, y + sin(rotation) * rx)
    ellipse(x, y, rx, ry, rotation, 0.0, TAU)
    return this
}

/** Scales a list of unit-space points by `u`. */
fun scalePoints(u: Double, points: List<DoubleArray>): List<DoubleArray> =
    points.map { doubleArrayOf(it[0] * u, it[1] * u) }

fun pt(x: Double, y: Double) = doubleArrayOf(x, y)

/**
 * The sticker look: every piece is stroked first with one shared outline, then filled. Overlaps
 * disappear and the whole animal reads as a single silhouette.
 */
fun PetCanvas.group(items: List<ShapeItem>, line: PetColor, outlineWidth: Double) {
    lineJoin = LineJoin.ROUND
    lineCap = LineCap.ROUND
    strokePaint(PetPaint.Solid(line))
    lineWidth = outlineWidth * 2
    items.forEach { stroke(it.path) }
    items.forEach {
        fillPaint(it.fill)
        fill(it.path)
    }
}

/** A small curved fur tuft rooted at (x, y). */
fun PetPath.tuft(x: Double, y: Double, angle: Double, length: Double, width: Double): PetPath {
    val ca = cos(angle)
    val sa = sin(angle)
    val nx = -sa
    val ny = ca
    moveTo(x - nx * width, y - ny * width)
    quadTo(
        x + ca * length * 0.5 - nx * width * 0.6,
        y + sa * length * 0.5 - ny * width * 0.6,
        x + ca * length + nx * width * 0.4,
        y + sa * length + ny * width * 0.4,
    )
    quadTo(
        x + ca * length * 0.45 + nx * width * 0.5,
        y + sa * length * 0.45 + ny * width * 0.5,
        x + nx * width,
        y + ny * width,
    )
    close()
    return this
}

/** One tuft entry: x, y, angle, length, width, all in unit space. */
data class TuftSpec(
    val x: Double,
    val y: Double,
    val angle: Double,
    val length: Double,
    val width: Double,
)

fun PetPath.tufts(list: List<TuftSpec>, u: Double): PetPath {
    list.forEach { tuft(it.x * u, it.y * u, it.angle, it.length * u, it.width * u) }
    return this
}

val RIM_LIGHT: PetColor = PetColor.rgba(255, 255, 255, 0.32)
val RIM_DARK: PetColor = PetColor.rgba(40, 15, 0, 0.18)

/** An inner highlight along the top edges and an inner shade along the bottom ones. */
fun PetCanvas.rim(path: PetPath, outlineWidth: Double, light: PetColor, dark: PetColor) {
    layer {
        clip(path)
        layer {
            translate(outlineWidth * 0.6, outlineWidth * 2.4)
            strokePaint(PetPaint.Solid(light))
            lineWidth = outlineWidth * 3
            stroke(path)
        }
        layer {
            translate(-outlineWidth * 0.4, -outlineWidth * 2.6)
            strokePaint(PetPaint.Solid(dark))
            lineWidth = outlineWidth * 3.4
            stroke(path)
        }
    }
}

/** The highlight half of [rim], for shapes with a single contour. */
fun PetCanvas.rimTop(path: PetPath, outlineWidth: Double, light: PetColor) {
    layer {
        clip(path)
        layer {
            translate(outlineWidth * 0.5, outlineWidth * 2.6)
            strokePaint(PetPaint.Solid(light))
            lineWidth = outlineWidth * 3
            stroke(path)
        }
    }
}

/** One fur stroke: x, y, angle, length in unit space. */
data class FurStroke(val x: Double, val y: Double, val angle: Double, val length: Double)

fun PetCanvas.furStrokes(
    clipPath: PetPath,
    list: List<FurStroke>,
    u: Double,
    color: PetColor,
    outlineWidth: Double,
) {
    layer {
        clip(clipPath)
        strokePaint(PetPaint.Solid(color))
        lineWidth = outlineWidth * 0.9
        lineCap = LineCap.ROUND
        list.forEach { s ->
            val p = newPath()
            p.moveTo(s.x * u, s.y * u)
            p.quadTo(
                (s.x + cos(s.angle) * s.length * 0.6) * u,
                (s.y + sin(s.angle) * s.length * 0.6 - s.length * 0.15) * u,
                (s.x + cos(s.angle) * s.length) * u,
                (s.y + sin(s.angle) * s.length) * u,
            )
            stroke(p)
        }
    }
}

/** The two toe lines on a paw. */
fun PetCanvas.toes(x: Double, y: Double, r: Double, line: PetColor, outlineWidth: Double) {
    strokePaint(PetPaint.Solid(line))
    lineWidth = outlineWidth * 0.8
    lineCap = LineCap.ROUND
    val p = newPath()
    listOf(-0.25, 0.2).forEach { d ->
        p.moveTo(x + r * (0.3 + d * 2), y - r * 0.1)
        p.lineTo(x + r * (0.25 + d * 2), y - r * 0.55)
    }
    stroke(p)
}

/** Where a two-bone leg bends and where its foot lands. */
data class Joint(val jx: Double, val jy: Double, val fx: Double, val fy: Double)

/**
 * Two-bone inverse kinematics. [bend] of 1 puts the knee on one side, -1 on the other, which is
 * the difference between a front leg and a hind leg.
 */
fun ik(
    rootX: Double,
    rootY: Double,
    targetX: Double,
    targetY: Double,
    a: Double,
    b: Double,
    bend: Double,
): Joint {
    var dx = targetX - rootX
    var dy = targetY - rootY
    var d = hypot(dx, dy)
    if (d > a + b - 0.001) {
        val k = (a + b - 0.001) / d
        dx *= k
        dy *= k
        d = a + b - 0.001
    }
    val ang = atan2(dy, dx)
    val c1 = acos(clamp((a * a + d * d - b * b) / (2 * a * d), -1.0, 1.0))
    val j = ang + bend * c1
    return Joint(rootX + cos(j) * a, rootY + sin(j) * a, rootX + dx, rootY + dy)
}

/** The result of building a leg: its knee, its foot, and the limb radius used. */
data class LegGeometry(val jx: Double, val jy: Double, val fx: Double, val fy: Double, val r: Double)

/**
 * Appends a whole leg (thigh, shin and paw) to [path].
 *
 * [legRadius] is the species' `legR`; hind legs are thicker at the hip and a touch longer.
 */
fun PetPath.leg(
    hipX: Double,
    hipY: Double,
    footX: Double,
    footY: Double,
    u: Double,
    legRadius: Double,
    hind: Boolean,
    thickness: Double = 1.0,
): LegGeometry {
    val l1 = (if (hind) 0.32 else 0.3) * u
    val l2 = 0.3 * u
    val r = legRadius * u * thickness
    val joint = ik(hipX, hipY, footX, footY, l1, l2, 1.0)
    capsule(hipX, hipY, r * (if (hind) 1.9 else 1.45), joint.jx, joint.jy, r * 0.95)
    capsule(joint.jx, joint.jy, r * 0.95, joint.fx, joint.fy - r * 0.6, r * 0.8)
    ellipseAt(joint.fx + r * 0.45, joint.fy - r * 0.62, r * 1.15, r * 0.72)
    return LegGeometry(joint.jx, joint.jy, joint.fx, joint.fy, r)
}

/** Helper for the linear gradients the species renderers build constantly. */
fun verticalGradient(
    topY: Double,
    bottomY: Double,
    vararg stops: Pair<Double, PetColor>,
): PetPaint.Linear =
    PetPaint.Linear(0.0, topY, 0.0, bottomY, stops.map { ColorStop(it.first, it.second) })

/** A rectangle as a subpath, for the gradient washes the prototype paints with `fillRect`. */
fun PetPath.rect(x: Double, y: Double, w: Double, h: Double): PetPath {
    moveTo(x, y)
    lineTo(x + w, y)
    lineTo(x + w, y + h)
    lineTo(x, y + h)
    close()
    return this
}

/** Canvas2D's `roundRect` with one radius for every corner. */
fun PetPath.roundRect(x: Double, y: Double, w: Double, h: Double, r: Double): PetPath {
    val rr = minOf(r, w / 2, h / 2)
    moveTo(x + rr, y)
    lineTo(x + w - rr, y)
    quadTo(x + w, y, x + w, y + rr)
    lineTo(x + w, y + h - rr)
    quadTo(x + w, y + h, x + w - rr, y + h)
    lineTo(x + rr, y + h)
    quadTo(x, y + h, x, y + h - rr)
    lineTo(x, y + rr)
    quadTo(x, y, x + rr, y)
    close()
    return this
}

/** Fills [path] with [paint] clipped to [clipPath], the prototype's clip-and-wash idiom. */
fun PetCanvas.washIn(clipPath: PetPath, build: PetCanvas.() -> Unit) {
    layer {
        clip(clipPath)
        build()
    }
}
