package dev.buildbuddy.pet.home

import dev.buildbuddy.pet.ColorStop
import dev.buildbuddy.pet.LineCap
import dev.buildbuddy.pet.PetCanvas
import dev.buildbuddy.pet.PetColor
import dev.buildbuddy.pet.PetMath.TAU
import dev.buildbuddy.pet.PetPaint
import dev.buildbuddy.pet.PetPath
import dev.buildbuddy.pet.layer
import dev.buildbuddy.pet.linear
import dev.buildbuddy.pet.radial
import dev.buildbuddy.pet.shapes.ellipseAt
import dev.buildbuddy.pet.shapes.rect
import dev.buildbuddy.pet.shapes.roundRect
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** Which home to draw. One per species. */
enum class HomeType { CAT, DOG, PANDA, DRAGON }

/**
 * Where the pet sits inside its home and how big it is there.
 *
 * [spotX] is measured from the centre and [spotY] up from the bottom, both as fractions of the
 * home's height `k`; [spotScale] is the pet's size in the same unit. [doorX]/[doorY] is where the
 * pet walks in.
 */
data class HomeGeometry(
    /** Width as a fraction of height. */
    val widthRatio: Double,
    val spotX: Double,
    val spotY: Double,
    val spotScale: Double,
    val doorX: Double,
    val doorY: Double,
) {
    companion object {
        val CAT = HomeGeometry(1.42, -0.02, 0.16, 0.5, 0.0, 0.42)
        val DOG = HomeGeometry(1.52, -0.04, 0.02, 0.5, 0.02, 0.3)
        val PANDA = HomeGeometry(1.12, 0.0, 0.03, 0.42, 0.03, 0.3)
        val DRAGON = HomeGeometry(1.0, 0.0, 0.36, 1.0, 0.0, 0.6)

        fun of(type: HomeType): HomeGeometry = when (type) {
            HomeType.CAT -> CAT
            HomeType.DOG -> DOG
            HomeType.PANDA -> PANDA
            HomeType.DRAGON -> DRAGON
        }
    }
}

/** The lightning flash under the dragon's cloud, in home-relative units. */
class HomeBolt(var life: Double, var points: List<DoubleArray>)

/**
 * What the home draws besides itself.
 *
 * [drawPet] is invoked at the point in the painting order where the pet belongs, so the home can
 * draw walls in front of it.
 */
data class HomeOptions(
    val lit: Boolean = false,
    val name: String? = null,
    val t: Double = 0.0,
    val bolt: HomeBolt? = null,
    val drawPet: (() -> Unit)? = null,
)

/** Draws a home with its bottom centre at (x, y) and height [k]. */
fun PetCanvas.drawHomeAt(type: HomeType, x: Double, y: Double, k: Double, o: HomeOptions) {
    layer {
        translate(x, y)
        when (type) {
            HomeType.CAT -> homeCat(k, o)
            HomeType.DOG -> homeDog(k, o)
            HomeType.PANDA -> homePanda(k, o)
            HomeType.DRAGON -> homeDragon(k, o)
        }
    }
}

private fun PetCanvas.fillShape(paint: PetPaint, build: PetPath.() -> Unit): PetPath {
    val p = newPath().apply(build)
    fillPaint(paint)
    fill(p)
    return p
}

private fun PetCanvas.fillRectangle(paint: PetPaint, x: Double, y: Double, w: Double, h: Double) {
    fillPaint(paint)
    fill(newPath().rect(x, y, w, h))
}

private fun PetCanvas.fillEllipseAt(
    paint: PetPaint,
    x: Double,
    y: Double,
    rx: Double,
    ry: Double,
    rotation: Double = 0.0,
) {
    fillPaint(paint)
    fill(newPath().ellipseAt(x, y, rx, ry, rotation))
}

private fun PetCanvas.fillCircleAt(paint: PetPaint, x: Double, y: Double, r: Double) {
    fillPaint(paint)
    val p = newPath()
    p.moveTo(x + r, y)
    p.arc(x, y, r, 0.0, TAU)
    fill(p)
}

private fun PetCanvas.groundShadow(x: Double, rx: Double, ry: Double) {
    fillEllipseAt(PetPaint.Solid(PetColor.rgba(0, 0, 0, 0.28)), x, 0.0, rx, ry)
}

// ---------------------------------------------------------------- cat: a cardboard box

private fun PetCanvas.homeCat(k: Double, o: HomeOptions) {
    val ow = max(1.0, k * 0.012)
    val w = k * 1.0
    val d = k * 0.18
    val h = k * 0.62

    groundShadow(0.0, w * 0.62, k * 0.05)

    // back and inside
    fillShape(
        linear(0.0, -h, 0.0, 0.0, 0.0 to PetColor.hex("#8A5A2B"), 1.0 to PetColor.hex("#5E3A18")),
    ) {
        moveTo(-w / 2 + d, -h - d * 0.6)
        lineTo(w / 2 + d, -h - d * 0.6)
        lineTo(w / 2 + d, -d * 0.6)
        lineTo(-w / 2 + d, -d * 0.6)
        close()
    }
    // floor
    fillShape(PetPaint.Solid(PetColor.hex("#7A4E22"))) {
        moveTo(-w / 2, 0.0)
        lineTo(w / 2, 0.0)
        lineTo(w / 2 + d, -d * 0.6)
        lineTo(-w / 2 + d, -d * 0.6)
        close()
    }
    // cushion
    val cushion = newPath().ellipseAt(-k * 0.02, -k * 0.1, k * 0.36, k * 0.11, 0.0)
    fillPaint(
        radial(
            -k * 0.02, -k * 0.12, k * 0.36,
            0.0 to PetColor.hex("#E0424B"),
            1.0 to PetColor.hex("#9C1E26"),
        ),
    )
    fill(cushion)
    strokePaint(PetPaint.Solid(PetColor.hex("#7A141B")))
    lineWidth = ow
    stroke(cushion)

    // blanket
    fillShape(PetPaint.Solid(PetColor.hex("#F1E4CF"))) {
        moveTo(k * 0.18, -k * 0.2)
        quadTo(k * 0.36, -k * 0.26, k * 0.42, -k * 0.02)
        lineTo(k * 0.26, -k * 0.02)
        quadTo(k * 0.24, -k * 0.12, k * 0.14, -k * 0.14)
        close()
    }
    strokePaint(PetPaint.Solid(PetColor.hex("#C9473F")))
    lineWidth = k * 0.02
    val stripes = newPath()
    for (i in 0 until 4) {
        stripes.moveTo(k * (0.2 + i * 0.05), -k * 0.2 + i * k * 0.01)
        stripes.lineTo(k * (0.24 + i * 0.05), -k * 0.04)
    }
    stroke(stripes)

    o.drawPet?.invoke()

    // right side wall (depth)
    val right = fillShape(
        linear(
            w / 2, 0.0, w / 2 + d, 0.0,
            0.0 to PetColor.hex("#B98345"),
            1.0 to PetColor.hex("#9A6A35"),
        ),
    ) {
        moveTo(w / 2, 0.0)
        lineTo(w / 2 + d, -d * 0.6)
        lineTo(w / 2 + d, -h - d * 0.6)
        lineTo(w / 2, -h)
        close()
    }
    strokePaint(PetPaint.Solid(PetColor.hex("#6E4720")))
    lineWidth = ow
    stroke(right)

    // left side wall (front-facing)
    val left = fillShape(
        linear(
            -w / 2, -h, -w / 2, 0.0,
            0.0 to PetColor.hex("#D9A45F"),
            1.0 to PetColor.hex("#B8803F"),
        ),
    ) {
        moveTo(-w / 2, 0.0)
        lineTo(-w / 2, -h)
        lineTo(-w / 2 + d, -h - d * 0.6)
        lineTo(-w / 2 + d, -d * 0.6)
        close()
    }
    stroke(left)

    // flaps
    val flap = fillShape(PetPaint.Solid(PetColor.hex("#D9A45F"))) {
        moveTo(-w / 2 + d, -h - d * 0.6)
        lineTo(w / 2 + d, -h - d * 0.6)
        lineTo(w / 2 + d * 0.4, -h - k * 0.22)
        lineTo(-w / 2 + d * 0.4, -h - k * 0.22)
        close()
    }
    stroke(flap)
    val sideFlap = fillShape(PetPaint.Solid(PetColor.hex("#C9914F"))) {
        moveTo(-w / 2, -h)
        lineTo(-w / 2 - k * 0.16, -h + k * 0.08)
        lineTo(-w / 2 - k * 0.16 + d, -h - d * 0.6 + k * 0.08)
        lineTo(-w / 2 + d, -h - d * 0.6)
        close()
    }
    stroke(sideFlap)

    // front edge of the floor
    val edge = newPath().rect(-w / 2, -k * 0.035, w, k * 0.035)
    fillPaint(PetPaint.Solid(PetColor.hex("#C08A49")))
    fill(edge)
    stroke(edge)

    // tape and the stencilled paw print
    fillRectangle(
        PetPaint.Solid(PetColor.rgba(225, 200, 150, 0.7)),
        -w / 2 + d * 0.2,
        -h - d * 0.5,
        w,
        k * 0.04,
    )
    val paw = PetPaint.Solid(PetColor.hex("#6E4720"))
    val px = -w / 2 + d * 0.5
    val py = -h * 0.5
    fillEllipseAt(paw, px, py, k * 0.035, k * 0.045)
    listOf(
        doubleArrayOf(-0.04, -0.06),
        doubleArrayOf(-0.005, -0.08),
        doubleArrayOf(0.03, -0.06),
    ).forEach { fillCircleAt(paw, px + it[0] * k, py + it[1] * k, k * 0.014) }
}

// ---------------------------------------------------------------- dog: a kennel

private fun PetCanvas.homeDog(k: Double, o: HomeOptions) {
    val ow = max(1.0, k * 0.012)
    val w = k * 0.78
    val h = k * 0.5
    val d = k * 0.16

    groundShadow(k * 0.05, w * 0.75, k * 0.05)
    fillEllipseAt(
        linear(
            0.0, -k * 0.05, 0.0, k * 0.02,
            0.0 to PetColor.hex("#6DBB4A"),
            1.0 to PetColor.hex("#3F7D2C"),
        ),
        k * 0.05,
        -k * 0.01,
        w * 0.72,
        k * 0.06,
    )

    val side = fillShape(PetPaint.Solid(PetColor.hex("#9A6337"))) {
        moveTo(w / 2, 0.0)
        lineTo(w / 2 + d, -d * 0.5)
        lineTo(w / 2 + d, -h - d * 0.5)
        lineTo(w / 2, -h)
        close()
    }
    strokePaint(PetPaint.Solid(PetColor.hex("#5A3518")))
    lineWidth = ow
    stroke(side)

    val front = fillShape(
        linear(
            -w / 2, 0.0, w / 2, 0.0,
            0.0 to PetColor.hex("#C88A55"),
            1.0 to PetColor.hex("#B07440"),
        ),
    ) {
        moveTo(-w / 2, 0.0)
        lineTo(-w / 2, -h)
        lineTo(0.0, -h - k * 0.26)
        lineTo(w / 2, -h)
        lineTo(w / 2, 0.0)
        close()
    }
    stroke(front)
    layer {
        clip(front)
        strokePaint(PetPaint.Solid(PetColor.rgba(90, 53, 24, 0.45)))
        lineWidth = ow
        val planks = newPath()
        var y = -k * 0.08
        while (y > -h - k * 0.3) {
            planks.moveTo(-w, y)
            planks.lineTo(w, y)
            y -= k * 0.085
        }
        stroke(planks)
    }

    // door
    val dw = w * 0.42
    val dh = h * 0.72
    val door = newPath()
    door.moveTo(-dw / 2, 0.0)
    door.lineTo(-dw / 2, -dh + dw / 2)
    door.arc(0.0, -dh + dw / 2, dw / 2, PI, 0.0)
    door.lineTo(dw / 2, 0.0)
    door.close()
    fillPaint(PetPaint.Solid(PetColor.hex("#2A1A10")))
    fill(door)
    if (o.lit) {
        fillPaint(
            radial(
                0.0, -dh * 0.4, dw,
                0.0 to PetColor.rgba(255, 190, 110, 0.45),
                1.0 to PetColor.rgba(255, 190, 110, 0.0),
            ),
        )
        fill(door)
    }
    strokePaint(PetPaint.Solid(PetColor.hex("#7A4A24")))
    lineWidth = k * 0.025
    stroke(door)

    // name plate
    val plate = newPath().roundRect(-w * 0.24, -h - k * 0.1, w * 0.48, k * 0.08, k * 0.015)
    fillPaint(PetPaint.Solid(PetColor.hex("#E7C690")))
    fill(plate)
    strokePaint(PetPaint.Solid(PetColor.hex("#7A4A24")))
    lineWidth = ow
    stroke(plate)
    val label = (o.name ?: "Biscuit").take(10)
    val size = (k * 0.055).roundToInt().toDouble()
    fillPaint(PetPaint.Solid(PetColor.hex("#5A3518")))
    fillText(label, -measureText(label, size, bold = true) / 2, -h - k * 0.06 + size * 0.35, size, bold = true)

    // roof
    strokePaint(PetPaint.Solid(PetColor.hex("#5E1712")))
    lineWidth = ow
    val roofSide = fillShape(PetPaint.Solid(PetColor.hex("#A8322B"))) {
        moveTo(0.0, -h - k * 0.31)
        lineTo(d, -h - k * 0.31 - d * 0.5)
        lineTo(w / 2 + d + k * 0.06, -h + k * 0.03 - d * 0.5)
        lineTo(w / 2 + k * 0.06, -h + k * 0.03)
        close()
    }
    stroke(roofSide)
    val roof = fillShape(PetPaint.Solid(PetColor.hex("#C8423A"))) {
        moveTo(-w / 2 - k * 0.06, -h + k * 0.03)
        lineTo(0.0, -h - k * 0.31)
        lineTo(w / 2 + k * 0.06, -h + k * 0.03)
        lineTo(w / 2, -h + k * 0.06)
        lineTo(0.0, -h - k * 0.24)
        lineTo(-w / 2, -h + k * 0.06)
        close()
    }
    stroke(roof)
    strokePaint(PetPaint.Solid(PetColor.rgba(94, 23, 18, 0.5)))
    lineWidth = ow
    val tiles = newPath()
    for (i in 1 until 4) {
        tiles.moveTo(w / 2 + k * 0.06 - i * k * 0.07, -h + k * 0.03 - i * k * 0.08)
        tiles.lineTo(w / 2 + d + k * 0.06 - i * k * 0.07, -h + k * 0.03 - i * k * 0.08 - d * 0.5)
    }
    stroke(tiles)

    // bowl
    val bx = w * 0.82
    val by = -k * 0.005
    fillShape(
        linear(
            bx - k * 0.1, 0.0, bx + k * 0.1, 0.0,
            0.0 to PetColor.hex("#9AA3AE"),
            0.5 to PetColor.hex("#E3E8EE"),
            1.0 to PetColor.hex("#8B939D"),
        ),
    ) {
        moveTo(bx - k * 0.1, by - k * 0.06)
        lineTo(bx + k * 0.1, by - k * 0.06)
        lineTo(bx + k * 0.08, by)
        lineTo(bx - k * 0.08, by)
        close()
    }
    fillEllipseAt(PetPaint.Solid(PetColor.hex("#8A5A2E")), bx, by - k * 0.06, k * 0.1, k * 0.025)

    o.drawPet?.invoke()
}

// ---------------------------------------------------------------- panda: a bamboo hut

private fun PetCanvas.homePanda(k: Double, o: HomeOptions) {
    val ow = max(1.0, k * 0.012)
    val r = k * 0.34
    val h = k * 0.42
    val t = o.t

    groundShadow(0.0, k * 0.55, k * 0.06)
    fillEllipseAt(
        linear(
            0.0, -k * 0.06, 0.0, k * 0.03,
            0.0 to PetColor.hex("#7CC456"),
            1.0 to PetColor.hex("#3F7D2C"),
        ),
        0.0,
        -k * 0.01,
        k * 0.52,
        k * 0.07,
    )

    fun stalk(x: Double, stalkH: Double, sway: Double, w: Double) {
        val a = sin(t * 1.2 + x) * sway
        layer {
            translate(x, -k * 0.02)
            rotate(a)
            fillRectangle(
                linear(
                    -w, 0.0, w, 0.0,
                    0.0 to PetColor.hex("#4F8F2C"),
                    0.5 to PetColor.hex("#9BD35E"),
                    1.0 to PetColor.hex("#4F8F2C"),
                ),
                -w / 2,
                -stalkH,
                w,
                stalkH,
            )
            strokePaint(PetPaint.Solid(PetColor.hex("#3B6E20")))
            lineWidth = ow
            val nodes = newPath()
            var y = -stalkH * 0.2
            while (y > -stalkH) {
                nodes.moveTo(-w / 2, y)
                nodes.lineTo(w / 2, y)
                y -= stalkH * 0.22
            }
            stroke(nodes)
            listOf(
                doubleArrayOf(0.75, 1.0),
                doubleArrayOf(0.55, -1.0),
                doubleArrayOf(0.92, -1.0),
            ).forEach { (f, s) ->
                fillEllipseAt(
                    PetPaint.Solid(PetColor.hex("#5FAE3A")),
                    s * w * 2.2,
                    -stalkH * f,
                    w * 2.6,
                    w * 0.6,
                    s * -0.6,
                )
            }
        }
    }

    stalk(-k * 0.42, k * 0.92, 0.05, k * 0.045)
    stalk(-k * 0.34, k * 0.72, 0.06, k * 0.04)

    // wall of bamboo poles
    layer {
        clip(newPath().rect(-r, -h, r * 2, h))
        var x = -r
        while (x < r) {
            fillRectangle(
                linear(
                    x, 0.0, x + k * 0.058, 0.0,
                    0.0 to PetColor.hex("#9C8A3A"),
                    0.5 to PetColor.hex("#D9C26A"),
                    1.0 to PetColor.hex("#8C7A30"),
                ),
                x,
                -h,
                k * 0.058,
                h,
            )
            strokePaint(PetPaint.Solid(PetColor.hex("#6E5F22")))
            lineWidth = ow * 0.8
            val node = newPath()
            node.moveTo(x, -h * 0.45)
            node.lineTo(x + k * 0.058, -h * 0.42)
            stroke(node)
            x += k * 0.058
        }
        fillRectangle(PetPaint.Solid(PetColor.rgba(0, 0, 0, 0.25)), r * 0.35, -h, r, h)
    }
    strokePaint(PetPaint.Solid(PetColor.hex("#5E4F18")))
    lineWidth = ow
    stroke(newPath().rect(-r, -h, r * 2, h))

    // round door
    val dr = k * 0.15
    val dy = -k * 0.19
    val door = newPath()
    door.moveTo(k * 0.03 + dr, dy)
    door.arc(k * 0.03, dy, dr, 0.0, TAU)
    fillPaint(PetPaint.Solid(PetColor.hex("#20180C")))
    fill(door)
    if (o.lit) {
        fillPaint(
            radial(
                k * 0.03, dy, dr * 1.4,
                0.0 to PetColor.rgba(255, 190, 110, 0.45),
                1.0 to PetColor.rgba(255, 190, 110, 0.0),
            ),
        )
        fill(door)
    }
    strokePaint(PetPaint.Solid(PetColor.hex("#B79A3E")))
    lineWidth = k * 0.03
    stroke(door)

    // thatched roof
    val top = -h - k * 0.4
    fillShape(
        linear(0.0, top, 0.0, -h, 0.0 to PetColor.hex("#E8C878"), 1.0 to PetColor.hex("#B88E3E")),
    ) {
        moveTo(0.0, top)
        quadTo(-r * 0.9, -h - k * 0.12, -r - k * 0.1, -h + k * 0.05)
        lineTo(r + k * 0.1, -h + k * 0.05)
        quadTo(r * 0.9, -h - k * 0.12, 0.0, top)
        close()
    }
    strokePaint(PetPaint.Solid(PetColor.rgba(110, 80, 30, 0.55)))
    lineWidth = ow
    val thatch = newPath()
    for (i in -9..9) {
        val f = i / 9.0
        thatch.moveTo(f * k * 0.04, top + k * 0.03)
        thatch.quadTo(
            f * r * 0.8,
            -h - k * 0.1,
            f * (r + k * 0.1),
            -h + k * 0.05 + abs(sin(i * 7.0)) * k * 0.02,
        )
    }
    stroke(thatch)
    fillEllipseAt(PetPaint.Solid(PetColor.hex("#C9A24F")), 0.0, top + k * 0.03, k * 0.05, k * 0.03)

    stalk(r + k * 0.08, k * 0.62, 0.08, k * 0.04)

    o.drawPet?.invoke()
}

// ---------------------------------------------------------------- dragon: a shrine on a cloud

private fun PetCanvas.homeDragon(k: Double, o: HomeOptions) {
    val ow = max(1.0, k * 0.01)
    val base = -k * 0.32
    val pw = k * 0.5
    val t = o.t

    val bolt = o.bolt
    if (bolt != null && bolt.life > 0) {
        strokePaint(PetPaint.Solid(PetColor.rgba(200, 245, 255, kotlin.math.min(1.0, bolt.life * 6))))
        lineWidth = max(1.5, k * 0.012)
        shadow(PetColor.hex("#6FD2FF"), 10.0)
        val flash = newPath()
        bolt.points.forEachIndexed { i, p ->
            if (i == 0) flash.moveTo(p[0] * k, p[1] * k) else flash.lineTo(p[0] * k, p[1] * k)
        }
        stroke(flash)
        shadow(null, 0.0)
    }

    val bob = sin(t * 0.9) * k * 0.01
    layer {
        translate(0.0, bob)

        val puffs = listOf(
            doubleArrayOf(-0.3, -0.16, 0.13),
            doubleArrayOf(-0.12, -0.12, 0.16),
            doubleArrayOf(0.1, -0.13, 0.15),
            doubleArrayOf(0.3, -0.16, 0.12),
            doubleArrayOf(0.0, -0.22, 0.14),
            doubleArrayOf(-0.2, -0.25, 0.11),
            doubleArrayOf(0.22, -0.25, 0.1),
        )
        puffs.forEach {
            fillCircleAt(
                PetPaint.Solid(PetColor.hex("#2C3140")),
                it[0] * k,
                it[1] * k,
                (it[2] + 0.012) * k,
            )
        }
        puffs.forEach {
            val x = it[0]
            val y = it[1] - 0.01
            val r = it[2]
            fillPaint(
                PetPaint.Radial(
                    x * k - r * k * 0.3, y * k - r * k * 0.4, 0.0,
                    x * k - r * k * 0.3, y * k - r * k * 0.4, r * k * 1.3,
                    listOf(
                        ColorStop(0.0, PetColor.hex("#9AA3B5")),
                        ColorStop(0.6, PetColor.hex("#5E6678")),
                        ColorStop(1.0, PetColor.hex("#3A4050")),
                    ),
                ),
            )
            val puff = newPath()
            puff.moveTo(x * k + r * k, y * k)
            puff.arc(x * k, y * k, r * k, 0.0, TAU)
            fill(puff)
        }

        // platform
        fillRectangle(
            PetPaint.Solid(PetColor.hex("#6A2A1E")),
            -pw * 0.62,
            base - k * 0.03,
            pw * 1.24,
            k * 0.04,
        )
        fillRectangle(
            PetPaint.Solid(PetColor.hex("#E2B13C")),
            -pw * 0.66,
            base - k * 0.045,
            pw * 1.32,
            k * 0.018,
        )

        // shrine body
        val bh = k * 0.24
        val bt = base - k * 0.045 - bh
        fillRectangle(
            linear(
                -pw / 2, 0.0, pw / 2, 0.0,
                0.0 to PetColor.hex("#B5251E"),
                0.5 to PetColor.hex("#D8352B"),
                1.0 to PetColor.hex("#9C1E18"),
            ),
            -pw / 2,
            bt,
            pw,
            bh,
        )
        val door = newPath()
        door.moveTo(-pw * 0.16, base - k * 0.045)
        door.lineTo(-pw * 0.16, bt + k * 0.08)
        door.arc(0.0, bt + k * 0.08, pw * 0.16, PI, 0.0)
        door.lineTo(pw * 0.16, base - k * 0.045)
        door.close()
        fillPaint(PetPaint.Solid(PetColor.hex("#2A0E0A")))
        fill(door)
        if (o.lit) {
            fillPaint(
                radial(
                    0.0, bt + k * 0.13, pw * 0.3,
                    0.0 to PetColor.rgba(255, 200, 120, 0.55),
                    1.0 to PetColor.rgba(255, 200, 120, 0.0),
                ),
            )
            fill(door)
        }
        listOf(-0.46, 0.4).forEach { f ->
            fillRectangle(PetPaint.Solid(PetColor.hex("#E2B13C")), f * pw, bt, pw * 0.06, bh)
        }

        // railing
        strokePaint(PetPaint.Solid(PetColor.hex("#E2B13C")))
        lineWidth = max(1.0, k * 0.012)
        val rail = newPath()
        rail.moveTo(-pw * 0.66, base - k * 0.1)
        rail.lineTo(pw * 0.66, base - k * 0.1)
        for (i in -6..6) {
            rail.moveTo(i * pw * 0.11, base - k * 0.1)
            rail.lineTo(i * pw * 0.11, base - k * 0.045)
        }
        stroke(rail)

        fun roof(y: Double, w: Double, h: Double) {
            val shape = newPath()
            shape.moveTo(-w * 0.32, y - h)
            shape.lineTo(w * 0.32, y - h)
            shape.quadTo(w * 0.36, y - h * 0.2, w * 0.62, y - h * 0.45)
            shape.quadTo(w * 0.5, y + h * 0.1, w * 0.4, y)
            shape.lineTo(-w * 0.4, y)
            shape.quadTo(-w * 0.5, y + h * 0.1, -w * 0.62, y - h * 0.45)
            shape.quadTo(-w * 0.36, y - h * 0.2, -w * 0.32, y - h)
            shape.close()
            fillPaint(
                linear(
                    0.0, y - h, 0.0, y,
                    0.0 to PetColor.hex("#3C4458"),
                    1.0 to PetColor.hex("#1E2230"),
                ),
            )
            fill(shape)
            strokePaint(PetPaint.Solid(PetColor.hex("#E2B13C")))
            lineWidth = max(1.0, k * 0.012)
            stroke(shape)
            strokePaint(PetPaint.Solid(PetColor.rgba(255, 255, 255, 0.12)))
            lineWidth = ow
            val ribs = newPath()
            for (i in -4..4) {
                ribs.moveTo(i * w * 0.07, y - h)
                ribs.lineTo(i * w * 0.09, y)
            }
            stroke(ribs)
        }

        roof(bt + k * 0.01, pw * 1.45, k * 0.1)
        fillRectangle(
            PetPaint.Solid(PetColor.hex("#C42A22")),
            -pw * 0.3,
            bt - k * 0.09 - k * 0.1,
            pw * 0.6,
            k * 0.1,
        )
        roof(bt - k * 0.18, pw * 1.05, k * 0.09)

        fillShape(PetPaint.Solid(PetColor.hex("#E2B13C"))) {
            moveTo(0.0, bt - k * 0.36)
            lineTo(k * 0.02, bt - k * 0.27)
            lineTo(-k * 0.02, bt - k * 0.27)
            close()
        }
        fillCircleAt(PetPaint.Solid(PetColor.hex("#E2B13C")), 0.0, bt - k * 0.28, k * 0.022)

        // lanterns
        listOf(-1.0, 1.0).forEach { s ->
            val lx = s * pw * 0.72
            val ly = bt + k * 0.06 + sin(t * 2 + s) * k * 0.005
            strokePaint(PetPaint.Solid(PetColor.hex("#2A0E0A")))
            lineWidth = ow
            lineCap = LineCap.BUTT
            val cord = newPath()
            cord.moveTo(lx, bt + k * 0.005)
            cord.lineTo(lx, ly - k * 0.03)
            stroke(cord)
            fillCircleAt(
                radial(
                    lx, ly, k * 0.12,
                    0.0 to PetColor.rgba(255, 170, 80, 0.5),
                    1.0 to PetColor.rgba(255, 170, 80, 0.0),
                ),
                lx,
                ly,
                k * 0.12,
            )
            fillEllipseAt(
                radial(
                    lx, ly, k * 0.04,
                    0.0 to PetColor.hex("#FFD27A"),
                    1.0 to PetColor.hex("#E0482A"),
                ),
                lx,
                ly,
                k * 0.03,
                k * 0.038,
            )
            val cap = PetPaint.Solid(PetColor.hex("#E2B13C"))
            fillRectangle(cap, lx - k * 0.02, ly - k * 0.042, k * 0.04, k * 0.008)
            fillRectangle(cap, lx - k * 0.02, ly + k * 0.034, k * 0.04, k * 0.008)
        }
    }

    o.drawPet?.invoke()
}
