package dev.buildbuddy.pet.dragon

import dev.buildbuddy.pet.ColorStop
import dev.buildbuddy.pet.LineCap
import dev.buildbuddy.pet.LineJoin
import dev.buildbuddy.pet.PetCanvas
import dev.buildbuddy.pet.PetColor
import dev.buildbuddy.pet.PetMath.TAU
import dev.buildbuddy.pet.PetMath.wrapAngle
import dev.buildbuddy.pet.PetPaint
import dev.buildbuddy.pet.PetPath
import dev.buildbuddy.pet.layer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Draws the dragon. Ported from the prototype's `Dragon.draw` and its helpers, which build the
 * whole body from the point chain every frame rather than from fixed art.
 */
fun PetCanvas.drawDragon(d: Dragon) {
    if (d.egg != null) {
        drawDragonEgg(d)
        drawDragonParts(d)
        return
    }
    if (d.points.size < 2) return

    val r = d.world.r
    val p = d.points
    val n = p.size - 1
    val pal = d.palette()
    val fv = d.flipV
    val fs = if (fv >= 0) 1.0 else -1.0

    // tangents, normals and radii along the body
    val tx = DoubleArray(n + 1)
    val ty = DoubleArray(n + 1)
    val nx = DoubleArray(n + 1)
    val ny = DoubleArray(n + 1)
    val rr = DoubleArray(n + 1)
    for (i in 0..n) {
        val a = p[max(0, i - 1)]
        val b = p[min(n, i + 1)]
        var dx = a.x - b.x
        var dy = a.y - b.y
        val dd = kotlin.math.hypot(dx, dy).takeIf { it != 0.0 } ?: 1.0
        dx /= dd
        dy /= dd
        tx[i] = dx
        ty[i] = dy
        nx[i] = dy
        ny[i] = -dx
        rr[i] = d.radius(i)
    }

    fun atX(i: Int, o: Double) = p[i].x + nx[i] * fv * o * rr[i]
    fun atY(i: Int, o: Double) = p[i].y + ny[i] * fv * o * rr[i]

    fun band(o1: Double, o2: Double, from: Int, to: Int): PetPath {
        val path = newPath()
        path.moveTo(atX(from, o1), atY(from, o1))
        for (i in from..to) path.lineTo(atX(i, o1), atY(i, o1))
        for (i in to downTo from) path.lineTo(atX(i, o2), atY(i, o2))
        path.close()
        return path
    }

    fun outline(): PetPath {
        val path = newPath()
        path.moveTo(p[0].x + nx[0] * rr[0], p[0].y + ny[0] * rr[0])
        for (i in 0..n) path.lineTo(p[i].x + nx[i] * rr[i], p[i].y + ny[i] * rr[i])
        for (i in n downTo 0) path.lineTo(p[i].x - nx[i] * rr[i], p[i].y - ny[i] * rr[i])
        path.close()
        return path
    }

    val fancy = !d.lite
    lineJoin = LineJoin.ROUND
    lineCap = LineCap.ROUND

    drawDragonTail(d, p[n], tx[n], ty[n], nx[n], ny[n], pal)

    val legs = listOf(0.2 to 0, 0.245 to 1, 0.58 to 2, 0.625 to 3)
    legs.forEach { (f, j) ->
        if (j % 2 == 1) {
            val i = (f * n).roundToInt()
            if (i in 1 until n) {
                drawDragonLeg(d, p[i], tx[i], ty[i], nx[i], ny[i], rr[i], pal, j, fs, far = true)
            }
        }
    }
    drawDragonCrest(d, p, tx, ty, nx, ny, rr, pal, fv, n, fancy)

    val body = outline()
    layer {
        if (d.legend) {
            shadow(PetColor.rgba(255, 205, 70, 0.95), r * 2)
        } else if (fancy) {
            shadow(pal.glow, r * 1.2)
        }
        fillPaint(PetPaint.Solid(pal.body))
        fill(body)
        shadow(null, 0.0)
    }

    layer {
        clip(body)
        fillPaint(PetPaint.Solid(pal.belly))
        fill(band(-1.1, -0.12, 0, n))
        fillPaint(PetPaint.Solid(pal.bellyDark))
        globalAlpha = 0.45
        fill(band(-1.1, -0.72, 0, n))
        globalAlpha = 1.0

        strokePaint(PetPaint.Solid(pal.bellyDark))
        lineWidth = max(0.7, r * 0.07)
        val plates = newPath()
        for (i in 1 until n) {
            val a1x = atX(i, -0.14)
            val a1y = atY(i, -0.14)
            val a2x = atX(i, -1.05)
            val a2y = atY(i, -1.05)
            val mx = atX(i, -0.6)
            val my = atY(i, -0.6)
            plates.moveTo(a1x, a1y)
            plates.quadTo(mx + tx[i] * rr[i] * 0.25, my + ty[i] * rr[i] * 0.25, a2x, a2y)
        }
        stroke(plates)

        strokePaint(PetPaint.Solid(PetColor.hex("#FFFFFF")))
        globalAlpha = 0.35
        lineWidth = max(0.5, r * 0.04)
        val sheen = newPath()
        for (i in 1 until n) {
            val a1x = atX(i, -0.2) - tx[i] * d.world.sp * 0.35
            val a1y = atY(i, -0.2) - ty[i] * d.world.sp * 0.35
            val a2x = atX(i, -0.55) - tx[i] * d.world.sp * 0.35
            val a2y = atY(i, -0.55) - ty[i] * d.world.sp * 0.35
            sheen.moveTo(a1x, a1y)
            sheen.lineTo(a2x, a2y)
        }
        stroke(sheen)
        globalAlpha = 1.0

        // three rows of scales down the body
        val rows = listOf(
            Triple(0.05, 0.0, pal.body),
            Triple(0.4, 0.5, pal.mid),
            Triple(0.75, 0.0, pal.hi),
        )
        lineWidth = max(0.6, r * 0.055)
        for (i in n - 1 downTo 1) {
            val sr = rr[i] * 0.42
            if (sr < 1.1) continue
            val ang = atan2(ty[i], tx[i])
            rows.forEach { (o, stg, col) ->
                val cx = atX(i, o) - tx[i] * stg * d.world.sp
                val cy = atY(i, o) - ty[i] * stg * d.world.sp
                val scale = newPath()
                scale.moveTo(cx + cos(ang + PI / 2) * sr, cy + sin(ang + PI / 2) * sr)
                scale.arc(cx, cy, sr, ang + PI / 2, ang + PI * 1.5)
                scale.close()
                fillPaint(PetPaint.Solid(col))
                fill(scale)
                strokePaint(PetPaint.Solid(pal.dark))
                globalAlpha = 0.5
                stroke(scale)
                if (sr > 2.2) {
                    strokePaint(PetPaint.Solid(pal.light))
                    globalAlpha = 0.45
                    val gleam = newPath()
                    gleam.moveTo(
                        cx + cos(ang + PI * 0.8) * sr * 0.6,
                        cy + sin(ang + PI * 0.8) * sr * 0.6,
                    )
                    gleam.arc(cx, cy, sr * 0.6, ang + PI * 0.8, ang + PI * 1.2)
                    stroke(gleam)
                }
                globalAlpha = 1.0
            }
        }

        fillPaint(PetPaint.Solid(pal.light))
        globalAlpha = 0.16
        fill(band(0.45, 0.85, 1, n))
        fillPaint(PetPaint.Solid(pal.dark))
        globalAlpha = 0.18
        fill(band(-0.05, -0.3, 1, n))
        globalAlpha = 1.0
    }

    strokePaint(PetPaint.Solid(pal.dark))
    lineWidth = max(1.0, r * 0.08)
    stroke(body)

    val spine = newPath()
    spine.moveTo(atX(1, 0.96), atY(1, 0.96))
    for (i in 1..n) spine.lineTo(atX(i, 0.96), atY(i, 0.96))
    strokePaint(PetPaint.Solid(pal.light))
    globalAlpha = 0.55
    lineWidth = max(0.8, r * 0.07)
    stroke(spine)
    globalAlpha = 1.0

    legs.forEach { (f, j) ->
        if (j % 2 == 0) {
            val i = (f * n).roundToInt()
            if (i in 1 until n) {
                drawDragonLeg(d, p[i], tx[i], ty[i], nx[i], ny[i], rr[i], pal, j, fs, far = false)
            }
        }
    }

    // the mane that streams off the first few segments
    for (i in 1..min(7, n)) {
        val s0x = atX(i, 0.75)
        val s0y = atY(i, 0.75)
        val segR = rr[i]
        for (k in 0 until 2) {
            val len = r * (1.6 - i * 0.1) * (if (k == 1) 0.75 else 1.0)
            val w = sin(d.t * 3.4 + i * 0.7 + k) * r * 0.45
            val ex = s0x - tx[i] * len + nx[i] * fv * r * 0.5 + nx[i] * w
            val ey = s0y - ty[i] * len + ny[i] * fv * r * 0.5 + ny[i] * w
            strokePaint(PetPaint.Solid(if (k == 1) pal.mane else pal.crest))
            lineWidth = r * (if (k == 1) 0.12 else 0.2)
            globalAlpha = 0.95
            val strand = newPath()
            strand.moveTo(s0x, s0y)
            strand.quadTo(
                s0x + nx[i] * fv * segR * 0.9,
                s0y + ny[i] * fv * segR * 0.9,
                ex,
                ey,
            )
            stroke(strand)
        }
    }
    globalAlpha = 1.0

    drawDragonHead(d, pal)
    d.pearlPosition()?.let { drawDragonPearl(d, it.x, it.y) }
    drawDragonParts(d)
}

private fun PetCanvas.drawDragonCrest(
    d: Dragon,
    p: List<Vec>,
    tx: DoubleArray,
    ty: DoubleArray,
    nx: DoubleArray,
    ny: DoubleArray,
    rr: DoubleArray,
    pal: DragonPalette,
    fv: Double,
    n: Int,
    fancy: Boolean,
) {
    val t = d.t
    for (pass in 0 until 2) {
        layer {
            if (pass == 1 && fancy) shadow(pal.glow, d.world.r * 0.8)
            fillPaint(PetPaint.Solid(if (pass == 1) pal.crestTip else pal.crest))
            globalAlpha = if (pass == 1) 0.8 else 1.0
            val fins = newPath()
            var i = 2
            while (i < n * 0.96) {
                val r = rr[i]
                val big = if (i % 2 == 0) 1.0 else 0.6
                val h = r * 1.15 * big * (1 - i.toDouble() / n * 0.3) * (if (pass == 1) 0.55 else 1.0)
                val bx = p[i].x + nx[i] * fv * r * 0.75
                val by = p[i].y + ny[i] * fv * r * 0.75
                val sway = sin(t * 5 - i * 0.45) * 0.25
                val tipX = bx + nx[i] * fv * h - tx[i] * h * (0.75 + sway)
                val tipY = by + ny[i] * fv * h - ty[i] * h * (0.75 + sway)
                fins.moveTo(bx + tx[i] * r * 0.55, by + ty[i] * r * 0.55)
                fins.quadTo(bx + nx[i] * fv * h * 0.7, by + ny[i] * fv * h * 0.7, tipX, tipY)
                fins.lineTo(bx - tx[i] * r * 0.35, by - ty[i] * r * 0.35)
                fins.close()
                i++
            }
            fill(fins)
            shadow(null, 0.0)
        }
    }
    globalAlpha = 1.0
}

private fun PetCanvas.drawDragonTail(
    d: Dragon,
    p: Vec,
    tx: Double,
    ty: Double,
    nx: Double,
    ny: Double,
    pal: DragonPalette,
) {
    val r = d.world.r
    val t = d.t
    listOf(-1.1, -0.55, 0.0, 0.55, 1.1).forEachIndexed { j, k ->
        val len = r * (2.4 - abs(k) * 0.7)
        val w = sin(t * 6 + j) * r * 0.35
        val tipX = p.x - tx * len + nx * (r * 0.95 * k + w)
        val tipY = p.y - ty * len + ny * (r * 0.95 * k + w)
        fillPaint(
            PetPaint.Linear(
                p.x, p.y, tipX, tipY,
                listOf(ColorStop(0.0, pal.crest), ColorStop(1.0, pal.crestTip)),
            ),
        )
        globalAlpha = 0.92
        val fin = newPath()
        fin.moveTo(p.x + nx * r * 0.2 * k, p.y + ny * r * 0.2 * k)
        fin.quadTo(
            p.x - tx * len * 0.5 + nx * r * (0.9 * k + 0.35),
            p.y - ty * len * 0.5 + ny * r * (0.9 * k + 0.35),
            tipX,
            tipY,
        )
        fin.quadTo(
            p.x - tx * len * 0.45 + nx * r * (0.6 * k - 0.2),
            p.y - ty * len * 0.45 + ny * r * (0.6 * k - 0.2),
            p.x,
            p.y,
        )
        fill(fin)
    }
    globalAlpha = 1.0
}

private fun PetCanvas.drawDragonLeg(
    d: Dragon,
    p: Vec,
    tx: Double,
    ty: Double,
    nx: Double,
    ny: Double,
    r: Double,
    pal: DragonPalette,
    j: Int,
    fs: Double,
    far: Boolean,
) {
    val bigR = d.world.r
    val bx0 = -nx * fs
    val by0 = -ny * fs
    val moving = if (d.state == DragonState.DRAG) 1.4 else min(1.0, d.speed / d.base())
    val swing = sin(d.t * (if (d.state == DragonState.DRAG) 14.0 else 6.0) + j * 1.7) * 0.6 * moving
    val angB = atan2(by0, bx0)
    val angTail = atan2(-ty, -tx)
    val angHead = atan2(ty, tx)
    val sc = (if (j < 2) 1.1 else 1.0) * (if (far) 0.88 else 1.0)
    val up = angB + wrapAngle(angTail - angB) * 0.42 + swing * 0.5
    val bx = p.x + bx0 * r * 0.25
    val by = p.y + by0 * r * 0.25
    val kx = bx + cos(up) * bigR * 1.25 * sc
    val ky = by + sin(up) * bigR * 1.25 * sc
    val lo = up + wrapAngle(angHead - up) * 0.62
    val fx = kx + cos(lo) * bigR * 1.0 * sc
    val fy = ky + sin(lo) * bigR * 1.0 * sc
    val col = if (far) pal.far else pal.body
    val n1x = -sin(up)
    val n1y = cos(up)
    val n2x = -sin(lo)
    val n2y = cos(lo)
    val nkx = (n1x + n2x) / 2
    val nky = (n1y + n2y) / 2
    val wB = bigR * 0.95 * sc
    val wK = bigR * 0.42 * sc
    val wF = bigR * 0.3 * sc
    val bulge = bigR * 0.35 * sc
    val side = if (wrapAngle(angTail - angB) > 0) 1.0 else -1.0

    val limb = newPath()
    limb.moveTo(bx + n1x * wB / 2, by + n1y * wB / 2)
    limb.quadTo(
        (bx + kx) / 2 + n1x * (wB / 2 + bulge * (if (side > 0) 1.0 else 0.3)),
        (by + ky) / 2 + n1y * (wB / 2 + bulge * (if (side > 0) 1.0 else 0.3)),
        kx + nkx * wK / 2,
        ky + nky * wK / 2,
    )
    limb.quadTo(
        (kx + fx) / 2 + n2x * wK * 0.7,
        (ky + fy) / 2 + n2y * wK * 0.7,
        fx + n2x * wF / 2,
        fy + n2y * wF / 2,
    )
    limb.lineTo(fx - n2x * wF / 2, fy - n2y * wF / 2)
    limb.quadTo(
        (kx + fx) / 2 - n2x * wK * 0.6,
        (ky + fy) / 2 - n2y * wK * 0.6,
        kx - nkx * wK / 2,
        ky - nky * wK / 2,
    )
    limb.quadTo(
        (bx + kx) / 2 - n1x * (wB / 2 + bulge * (if (side < 0) 1.0 else 0.3)),
        (by + ky) / 2 - n1y * (wB / 2 + bulge * (if (side < 0) 1.0 else 0.3)),
        bx - n1x * wB / 2,
        by - n1y * wB / 2,
    )
    limb.close()
    fillPaint(PetPaint.Solid(col))
    fill(limb)
    strokePaint(PetPaint.Solid(pal.dark))
    lineWidth = max(0.8, bigR * 0.07)
    stroke(limb)

    if (!far && bigR > 6) {
        strokePaint(PetPaint.Solid(pal.dark))
        globalAlpha = 0.4
        lineWidth = max(0.5, bigR * 0.045)
        val rings = newPath()
        for (k in 1..3) {
            val s = k / 4.0
            val cx = kx + (fx - kx) * s
            val cy = ky + (fy - ky) * s
            rings.moveTo(cx + cos(lo + PI / 2) * wK * 0.45, cy + sin(lo + PI / 2) * wK * 0.45)
            rings.arc(cx, cy, wK * 0.45, lo + PI / 2, lo + PI * 1.5)
        }
        stroke(rings)

        globalAlpha = 0.5
        strokePaint(PetPaint.Solid(pal.light))
        lineWidth = max(0.6, bigR * 0.08)
        val shine = newPath()
        shine.moveTo(
            bx + (kx - bx) * 0.2 + n1x * wB * 0.2 * side,
            by + (ky - by) * 0.2 + n1y * wB * 0.2 * side,
        )
        shine.lineTo(
            bx + (kx - bx) * 0.75 + n1x * wK * 0.2 * side,
            by + (ky - by) * 0.75 + n1y * wK * 0.2 * side,
        )
        stroke(shine)
        globalAlpha = 1.0

        for (k in 0 until 3) {
            val len = bigR * (1.3 - k * 0.25)
            val w = sin(d.t * 4 + k + j) * 0.4
            val a = angTail + w + (k - 1) * 0.35
            val ex = kx + cos(a) * len
            val ey = ky + sin(a) * len
            strokePaint(PetPaint.Solid(pal.mane))
            lineWidth = bigR * 0.11 * (1 - k * 0.2)
            globalAlpha = 0.9
            val tuft = newPath()
            tuft.moveTo(kx, ky)
            tuft.quadTo(
                (kx + ex) / 2 + cos(angB) * bigR * 0.3,
                (ky + ey) / 2 + sin(angB) * bigR * 0.3,
                ex,
                ey,
            )
            stroke(tuft)
        }
        globalAlpha = 1.0
    }

    fillPaint(PetPaint.Solid(col))
    val pawPad = newPath()
    pawPad.moveTo(fx + wF * 0.75, fy)
    pawPad.arc(fx, fy, wF * 0.75, 0.0, TAU)
    fill(pawPad)

    strokePaint(PetPaint.Solid(pal.horn))
    lineWidth = max(0.8, bigR * 0.11)
    val claws = newPath()
    listOf(-0.7, -0.25, 0.2, 0.65).forEach { c ->
        val ca = lo + c
        val clawX = fx + cos(ca) * bigR * 0.5 * sc
        val clawY = fy + sin(ca) * bigR * 0.5 * sc
        claws.moveTo(fx + cos(ca) * wF * 0.5, fy + sin(ca) * wF * 0.5)
        claws.quadTo(
            fx + cos(ca - 0.45) * bigR * 0.42 * sc,
            fy + sin(ca - 0.45) * bigR * 0.42 * sc,
            clawX,
            clawY,
        )
    }
    stroke(claws)
}

private fun PetCanvas.antler(color: PetColor, dx: Double, dy: Double, s: Double) {
    layer {
        translate(dx, dy)
        strokePaint(PetPaint.Solid(color))
        lineCap = LineCap.ROUND
        lineWidth = 0.24 * s
        val main = newPath()
        main.moveTo(0.15, -0.8)
        main.quadTo(-0.45, -1.75, -1.55, -1.95)
        stroke(main)

        lineWidth = 0.15 * s
        val tines = newPath()
        tines.moveTo(-0.45, -1.45)
        tines.quadTo(-0.45, -1.9, -0.2, -2.25)
        tines.moveTo(-1.0, -1.82)
        tines.quadTo(-1.05, -2.15, -0.85, -2.45)
        tines.moveTo(-1.35, -1.92)
        tines.quadTo(-1.7, -2.0, -1.95, -1.7)
        stroke(tines)

        strokePaint(PetPaint.Solid(PetColor.rgba(255, 255, 255, 0.35)))
        lineWidth = 0.06 * s
        val gleam = newPath()
        gleam.moveTo(0.05, -0.92)
        gleam.quadTo(-0.45, -1.72, -1.4, -1.93)
        stroke(gleam)
    }
}

private fun PetCanvas.whisker(
    t: Double,
    color: PetColor,
    x0: Double,
    y0: Double,
    dy: Double,
    len: Double,
    amp: Double,
    w: Double,
    phase: Double,
) {
    strokePaint(PetPaint.Solid(color))
    var px = x0
    var py = y0
    for (k in 1..18) {
        val s = k / 18.0
        val x = x0 - len * s
        val y = y0 + dy * len * s * 0.5 + s * s * 0.9 + sin(t * 2.6 - s * 6 + phase) * amp * s
        lineWidth = w * (1 - s * 0.8)
        val seg = newPath()
        seg.moveTo(px, py)
        seg.lineTo(x, y)
        stroke(seg)
        px = x
        py = y
    }
}

private fun PetCanvas.wisp(
    t: Double,
    x0: Double,
    y0: Double,
    dx: Double,
    dy: Double,
    len: Double,
    phase: Double,
    w: Double,
    color: PetColor,
    alpha: Double,
) {
    strokePaint(PetPaint.Solid(color))
    globalAlpha = alpha
    var px = x0
    var py = y0
    for (k in 1..8) {
        val s = k / 8.0
        val x = x0 + dx * len * s
        val y = y0 + dy * len * s + sin(t * 3.2 + phase - s * 4) * 0.22 * s * len
        lineWidth = w * (1 - s * 0.8)
        val seg = newPath()
        seg.moveTo(px, py)
        seg.lineTo(x, y)
        stroke(seg)
        px = x
        py = y
    }
    globalAlpha = 1.0
}

private fun PetCanvas.drawDragonHead(d: Dragon, pal: DragonPalette) {
    val h = d.head ?: return
    val a = d.headAngle()
    val r = d.world.r
    val f = if (d.flipV >= 0) 1.0 else -1.0
    val o = d.open * 0.5
    val t = d.t

    layer {
        translate(h.x, h.y)
        rotate(a)
        scale(r * 1.3, r * 1.3 * f)
        rotate(d.droop * 0.35 - d.jerk * 0.35)
        lineJoin = LineJoin.ROUND
        lineCap = LineCap.ROUND

        fun line(color: PetColor, w: Double, alpha: Double = 1.0, build: PetPath.() -> Unit) {
            globalAlpha = alpha
            strokePaint(PetPaint.Solid(color))
            lineWidth = w
            stroke(newPath().apply(build))
            globalAlpha = 1.0
        }

        val maneO = listOf(
            -0.55 to -0.55, -0.8 to -0.2, -0.8 to 0.15,
            -0.6 to 0.5, -0.2 to 0.72, 0.25 to 0.8,
        )

        antler(pal.hornDark, -0.15, -0.05, 0.9)
        maneO.forEachIndexed { k, (x, y) ->
            wisp(t, x, y, -1.0, 0.2 + k * 0.09, 2.5 - k * 0.15, k.toDouble(), 0.24, pal.crest, 0.95)
        }
        whisker(t, pal.whisker, 1.95, -0.12, -0.9, 5.0, 0.4, 0.07, 1.2)

        // lower jaw
        val jaw = newPath()
        jaw.moveTo(-0.25, 0.3)
        jaw.quadTo(0.8, 0.42 + o, 1.75, 0.4 + o)
        jaw.quadTo(1.9, 0.48 + o, 1.78, 0.6 + o)
        jaw.quadTo(0.9, 0.86 + o * 0.6, -0.15, 0.72)
        jaw.close()
        fillPaint(
            PetPaint.Linear(
                0.0, 0.3, 0.0, 0.9 + o,
                listOf(ColorStop(0.0, pal.body), ColorStop(1.0, pal.dark)),
            ),
        )
        fill(jaw)
        strokePaint(PetPaint.Solid(pal.dark))
        lineWidth = 0.05
        stroke(jaw)
        line(pal.belly, 0.05, 0.6) {
            var x = 0.3
            while (x < 1.6) {
                moveTo(x, 0.56 + o * 0.6)
                lineTo(x + 0.04, 0.72 + o * 0.5)
                x += 0.22
            }
        }

        if (o > 0.05) {
            fillPaint(PetPaint.Solid(PetColor.hex("#4A0814")))
            val maw = newPath()
            maw.moveTo(0.15, 0.33)
            maw.quadTo(1.0, 0.36 + o * 0.8, 1.72, 0.42 + o * 0.9)
            maw.lineTo(1.95, 0.22)
            maw.quadTo(1.0, 0.32, 0.15, 0.33)
            fill(maw)
            fillPaint(PetPaint.Solid(PetColor.hex("#C2405A")))
            val tongue = newPath()
            tongue.moveTo(0.4, 0.38 + o * 0.5)
            tongue.quadTo(1.1, 0.42 + o * 0.6, 1.5, 0.36 + o * 0.7)
            tongue.quadTo(1.0, 0.5 + o * 0.6, 0.4, 0.42 + o * 0.5)
            fill(tongue)
            fillPaint(PetPaint.Solid(PetColor.hex("#FFFFFF")))
            val lowerTeeth = newPath()
            listOf(1.6, 1.2).forEach { x ->
                lowerTeeth.moveTo(x - 0.05, 0.42 + o * 0.9)
                lowerTeeth.lineTo(x, 0.26 + o * 0.75)
                lowerTeeth.lineTo(x + 0.05, 0.42 + o * 0.9)
                lowerTeeth.close()
            }
            fill(lowerTeeth)
        }

        // skull and snout
        val skull = newPath()
        skull.moveTo(-0.7, 0.4)
        skull.quadTo(-0.95, -0.5, -0.2, -0.78)
        skull.quadTo(0.35, -0.98, 0.75, -0.72)
        skull.quadTo(0.95, -0.62, 1.15, -0.6)
        skull.quadTo(1.8, -0.58, 2.15, -0.35)
        skull.quadTo(2.35, -0.25, 2.3, -0.05)
        skull.quadTo(2.25, 0.15, 2.0, 0.2)
        skull.lineTo(1.0, 0.3)
        skull.quadTo(0.2, 0.42, -0.7, 0.4)
        skull.close()
        fillPaint(
            PetPaint.Linear(
                0.0, -0.95, 0.0, 0.42,
                listOf(
                    ColorStop(0.0, pal.hi),
                    ColorStop(0.45, pal.body),
                    ColorStop(1.0, pal.dark),
                ),
            ),
        )
        fill(skull)
        strokePaint(PetPaint.Solid(pal.dark))
        lineWidth = 0.06
        stroke(skull)

        line(pal.dark, 0.035, 0.45) {
            listOf(1.3, 1.55, 1.8).forEach { x ->
                moveTo(x + 0.12, -0.48)
                arc(x, -0.48, 0.12, 0.0, PI, counterClockwise = true)
            }
        }
        line(pal.light, 0.05, 0.55) {
            moveTo(1.15, -0.63)
            quadTo(1.75, -0.6, 2.1, -0.4)
        }
        line(pal.dark, 0.05) {
            moveTo(2.12 + 0.07, -0.18)
            arc(2.12, -0.18, 0.07, 0.0, PI * 1.6)
        }
        line(pal.dark, 0.04, 0.35) {
            moveTo(0.3, 0.05)
            quadTo(0.9, 0.0, 1.5, 0.12)
        }

        // brow horns
        fillPaint(PetPaint.Solid(pal.crest))
        val brow = newPath()
        brow.moveTo(0.15, -0.86)
        brow.quadTo(0.6, -1.02, 1.1, -0.66)
        brow.lineTo(0.7, -0.74)
        brow.close()
        fill(brow)
        val spikes = newPath()
        listOf(0.3 to -0.92, 0.55 to -0.96).forEach { (x, y) ->
            spikes.moveTo(x, y)
            spikes.lineTo(x - 0.4, y - 0.28)
            spikes.lineTo(x - 0.12, y + 0.02)
            spikes.close()
        }
        fill(spikes)

        fillPaint(PetPaint.Solid(pal.dark))
        globalAlpha = 0.28
        val socket = newPath()
        socket.moveTo(0.8 + 0.3, -0.48)
        socket.ellipse(0.8, -0.48, 0.3, 0.19, -0.12, 0.0, TAU)
        fill(socket)
        globalAlpha = 1.0

        val closed = d.asleep || d.blinkT < 0
        layer {
            translate(0.8, -0.5)
            rotate(-0.12)
            if (closed) {
                line(pal.dark, 0.06) {
                    moveTo(-0.2, 0.0)
                    quadTo(0.0, 0.08, 0.2, 0.0)
                }
            } else {
                val ry = if (d.droop > 0.5) 0.07 else 0.12
                if (!d.lite) shadow(pal.eyeGlow, r * 0.6)
                fillPaint(PetPaint.Solid(pal.eye))
                val eyeball = newPath()
                eyeball.moveTo(0.21, 0.0)
                eyeball.ellipse(0.0, 0.0, 0.21, ry, 0.0, 0.0, TAU)
                fill(eyeball)
                shadow(null, 0.0)
                fillPaint(PetPaint.Solid(PetColor.hex("#0A0A14")))
                val pupil = newPath()
                pupil.moveTo(0.02 + 0.035, 0.0)
                pupil.ellipse(0.02, 0.0, 0.035, ry * 0.9, 0.0, 0.0, TAU)
                fill(pupil)
                fillPaint(PetPaint.Solid(PetColor.hex("#FFFFFF")))
                val glint = newPath()
                glint.moveTo(0.07 + 0.028, -ry * 0.4)
                glint.arc(0.07, -ry * 0.4, 0.028, 0.0, TAU)
                fill(glint)
                line(pal.dark, 0.05) {
                    moveTo(-0.22, -0.02)
                    quadTo(0.0, -ry - 0.06, 0.24, -0.04)
                }
            }
        }

        // the ragged ear fin behind the jaw
        fillPaint(PetPaint.Solid(pal.crest))
        val earFin = newPath()
        earFin.moveTo(-0.25, -0.5)
        earFin.lineTo(-1.15, -0.95)
        earFin.lineTo(-0.75, -0.55)
        earFin.lineTo(-1.3, -0.55)
        earFin.lineTo(-0.75, -0.3)
        earFin.lineTo(-1.1, -0.05)
        earFin.lineTo(-0.3, -0.15)
        earFin.close()
        fill(earFin)
        line(pal.crestTip, 0.04, 0.8) {
            moveTo(-0.35, -0.4)
            lineTo(-1.0, -0.82)
            moveTo(-0.4, -0.35)
            lineTo(-1.15, -0.55)
            moveTo(-0.4, -0.28)
            lineTo(-0.98, -0.1)
        }

        maneO.forEachIndexed { k, (x, y) ->
            wisp(t, x + 0.05, y, -1.0, 0.15 + k * 0.09, 2.1 - k * 0.12, k + 0.6, 0.15, pal.mane, 0.95)
        }
        listOf(0.7 to 0.78, 1.1 to 0.8, 1.45 to 0.72).forEachIndexed { k, (x, y) ->
            wisp(t, x, y + o * 0.6, -0.55, 1.0, 1.1, k * 1.3, 0.11, pal.mane, 0.9)
        }

        fillPaint(PetPaint.Solid(PetColor.hex("#FFFFFF")))
        val fangs = newPath()
        listOf(1.9 to 0.42, 1.35 to 0.32).forEach { (x, l) ->
            fangs.moveTo(x - 0.06, 0.2)
            fangs.lineTo(x, 0.2 + l * 0.6 + o * 0.25)
            fangs.lineTo(x + 0.06, 0.2)
            fangs.close()
        }
        fill(fangs)

        antler(pal.horn, 0.0, 0.0, 1.0)
        whisker(t, pal.whisker, 2.05, 0.12, 0.5, 5.6, 0.45, 0.08, 0.0)
    }
}

private fun PetCanvas.drawDragonPearl(d: Dragon, px: Double, py: Double) {
    val r = d.world.r
    val t = d.t
    fillPaint(
        PetPaint.Radial(
            px, py, 0.0, px, py, r * 1.8,
            listOf(
                ColorStop(0.0, PetColor.rgba(255, 225, 140, 0.45)),
                ColorStop(1.0, PetColor.rgba(255, 225, 140, 0.0)),
            ),
        ),
    )
    val halo = newPath()
    halo.moveTo(px + r * 1.8, py)
    halo.arc(px, py, r * 1.8, 0.0, TAU)
    fill(halo)

    fillPaint(PetPaint.Solid(PetColor.hex("#FF8A2F")))
    for (k in 0 until 3) {
        val a = t * 4 + k * TAU / 3
        val ex = px + cos(a) * r * 1.35
        val ey = py + sin(a) * r * 1.35
        val flame = newPath()
        flame.moveTo(px + cos(a - 0.7) * r * 0.6, py + sin(a - 0.7) * r * 0.6)
        flame.quadTo(px + cos(a - 0.2) * r * 1.1, py + sin(a - 0.2) * r * 1.1, ex, ey)
        flame.quadTo(
            px + cos(a + 0.4) * r * 0.9,
            py + sin(a + 0.4) * r * 0.9,
            px + cos(a + 0.7) * r * 0.6,
            py + sin(a + 0.7) * r * 0.6,
        )
        flame.close()
        fill(flame)
    }

    fillPaint(
        PetPaint.Radial(
            px - r * 0.2, py - r * 0.2, r * 0.05, px, py, r * 0.65,
            listOf(
                ColorStop(0.0, PetColor.hex("#FFFFFF")),
                ColorStop(0.6, PetColor.hex("#D8ECFF")),
                ColorStop(1.0, PetColor.hex("#8FB6EA")),
            ),
        ),
    )
    val orb = newPath()
    orb.moveTo(px + r * 0.62, py)
    orb.arc(px, py, r * 0.62, 0.0, TAU)
    fill(orb)
}

private fun PetCanvas.drawDragonEgg(d: Dragon) {
    val e = d.egg ?: return
    val r = d.world.r
    val s = d.palette()
    layer {
        translate(e.x, e.y)
        rotate(e.wobble)
        val cy = -r * 1.6
        val rx = r * 1.2
        val ry = r * 1.6
        val shell = newPath()
        shell.moveTo(rx, cy)
        shell.ellipse(0.0, cy, rx, ry, 0.0, 0.0, TAU)
        fillPaint(PetPaint.Solid(s.belly))
        fill(shell)

        layer {
            clip(shell)
            strokePaint(PetPaint.Solid(s.body))
            lineWidth = r * 0.16
            val scales = newPath()
            for (row in 0 until 6) {
                for (col in -3..3) {
                    val x = col * r * 0.55 + (row % 2) * r * 0.27
                    val y = cy - ry + row * r * 0.55 + r * 0.4
                    scales.moveTo(x + r * 0.3, y)
                    scales.arc(x, y, r * 0.3, 0.0, PI)
                }
            }
            stroke(scales)
            fillPaint(PetPaint.Solid(s.crest))
            val belt = newPath()
            belt.moveTo(-rx, cy + r * 0.2)
            belt.lineTo(rx, cy + r * 0.2)
            belt.lineTo(rx, cy + r * 0.2 + r * 0.28)
            belt.lineTo(-rx, cy + r * 0.2 + r * 0.28)
            belt.close()
            fill(belt)
        }

        strokePaint(PetPaint.Solid(s.dark))
        lineWidth = max(1.0, r * 0.1)
        stroke(shell)

        if (e.crack > 0) {
            val k = min(1.0, e.crack)
            val crack = newPath()
            crack.moveTo(-rx * k, cy - r * 0.2)
            for (i in -3..3) {
                crack.lineTo(
                    i * rx / 3 * k,
                    cy - r * 0.2 + (if (i % 2 != 0) -r * 0.35 else r * 0.15),
                )
            }
            stroke(crack)
        }
    }
}

private fun PetCanvas.drawDragonParts(d: Dragon) {
    val r = d.world.r
    for (p in d.particles) {
        val k = (p.life / (if (p.max == 0.0) 1.0 else p.max)).coerceIn(0.0, 1.0)
        globalAlpha = min(1.0, k * 1.4)
        when (p.kind) {
            ParticleKind.FIRE -> {
                val color = when {
                    k > 0.6 -> PetColor.hex("#FFE38A")
                    k > 0.3 -> PetColor.hex("#FF9A3C")
                    else -> PetColor.hex("#E2452B")
                }
                fillPaint(PetPaint.Solid(color))
                circle(p.x, p.y, r * (0.2 + 0.3 * (1 - k)))
            }

            ParticleKind.SMOKE -> {
                fillPaint(PetPaint.Solid(PetColor.hex("#A4AE98")))
                circle(p.x, p.y, r * (0.3 + 0.6 * (1 - k)))
            }

            ParticleKind.TEAR -> {
                fillPaint(PetPaint.Solid(PetColor.hex("#5BB8F5")))
                val drop = newPath()
                drop.moveTo(p.x + r * 0.12, p.y)
                drop.ellipse(p.x, p.y, r * 0.12, r * 0.2, 0.0, 0.0, TAU)
                fill(drop)
            }

            ParticleKind.SPARK -> {
                val s = (if (p.small) r * 0.22 else r * 0.45) * k + 0.8
                fillPaint(PetPaint.Solid(p.color ?: PetColor.hex("#FFD45A")))
                val star = newPath()
                star.moveTo(p.x, p.y - s)
                star.lineTo(p.x + s * 0.3, p.y)
                star.lineTo(p.x, p.y + s)
                star.lineTo(p.x - s * 0.3, p.y)
                star.close()
                star.moveTo(p.x - s, p.y)
                star.lineTo(p.x, p.y + s * 0.3)
                star.lineTo(p.x + s, p.y)
                star.lineTo(p.x, p.y - s * 0.3)
                star.close()
                fill(star)
            }

            ParticleKind.SHELL -> {
                fillPaint(PetPaint.Solid(p.color ?: PetColor.hex("#FFFFFF")))
                val bit = newPath()
                bit.moveTo(p.x, p.y)
                bit.lineTo(p.x + r * 0.4, p.y)
                bit.lineTo(p.x + r * 0.4, p.y + r * 0.3)
                bit.lineTo(p.x, p.y + r * 0.3)
                bit.close()
                fill(bit)
            }

            ParticleKind.PETAL -> layer {
                translate(p.x, p.y)
                rotate(p.rot)
                fillPaint(PetPaint.Solid(PetColor.hex("#FFD3E4")))
                val petal = newPath()
                petal.moveTo(r * 0.26, 0.0)
                petal.ellipse(0.0, 0.0, r * 0.26, r * 0.13, 0.0, 0.0, TAU)
                fill(petal)
            }

            ParticleKind.EMBER -> {
                fillPaint(PetPaint.Solid(PetColor.hex("#FFB35C")))
                circle(p.x, p.y, max(0.8, r * 0.12))
            }

            ParticleKind.BOLT -> {
                strokePaint(PetPaint.Solid(PetColor.hex("#C8F8FF")))
                lineWidth = max(1.0, r * 0.09)
                val path = newPath()
                p.points.forEachIndexed { i, q ->
                    if (i == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y)
                }
                stroke(path)
            }

            ParticleKind.Z -> {
                fillPaint(PetPaint.Solid(d.world.ink))
                fillText("z", p.x, p.y, (r * 1.4 + 4).roundToInt().toDouble(), bold = true)
            }
        }
    }
    globalAlpha = 1.0
}

private fun PetCanvas.circle(x: Double, y: Double, radius: Double) {
    val p = newPath()
    p.moveTo(x + radius, y)
    p.arc(x, y, radius, 0.0, TAU)
    fill(p)
}
