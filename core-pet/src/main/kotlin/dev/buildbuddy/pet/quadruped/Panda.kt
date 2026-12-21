package dev.buildbuddy.pet.quadruped

import dev.buildbuddy.pet.ColorStop
import dev.buildbuddy.pet.LineCap
import dev.buildbuddy.pet.PetCanvas
import dev.buildbuddy.pet.PetColor
import dev.buildbuddy.pet.PetMath.TAU
import dev.buildbuddy.pet.PetPaint
import dev.buildbuddy.pet.PetPath
import dev.buildbuddy.pet.layer
import dev.buildbuddy.pet.shapes.ShapeItem
import dev.buildbuddy.pet.shapes.TuftSpec
import dev.buildbuddy.pet.shapes.blob
import dev.buildbuddy.pet.shapes.capsule
import dev.buildbuddy.pet.shapes.ellipseAt
import dev.buildbuddy.pet.shapes.furStrokes
import dev.buildbuddy.pet.shapes.FurStroke
import dev.buildbuddy.pet.shapes.group
import dev.buildbuddy.pet.shapes.ik
import dev.buildbuddy.pet.shapes.rect
import dev.buildbuddy.pet.shapes.rimTop
import dev.buildbuddy.pet.shapes.roundRect
import dev.buildbuddy.pet.shapes.scalePoints
import dev.buildbuddy.pet.shapes.tufts
import dev.buildbuddy.pet.shapes.verticalGradient
import dev.buildbuddy.pet.ColorMatrix
import dev.buildbuddy.pet.FilteredCanvas
import kotlin.math.PI
import kotlin.math.sin

/**
 * The panda is a dedicated bear build rather than a recoloured cat: its own palette, its own
 * poses, paw pads and a stick of bamboo. Ported from the prototype's `PD` section.
 */
data class PandaPalette(
    val w: PetColor,
    val wHi: PetColor,
    val wSh: PetColor,
    val wCool: PetColor,
    val b: PetColor,
    val bHi: PetColor,
    val bSh: PetColor,
    val line: PetColor,
    val pad: PetColor,
    val padHi: PetColor,
    val nose: PetColor,
) {
    companion object {
        val DEFAULT = PandaPalette(
            w = PetColor.hex("#FBFAF6"),
            wHi = PetColor.hex("#FFFFFF"),
            wSh = PetColor.hex("#C9C5BC"),
            wCool = PetColor.hex("#B9C0CC"),
            b = PetColor.hex("#22222A"),
            bHi = PetColor.hex("#50505E"),
            bSh = PetColor.hex("#0E0E12"),
            line = PetColor.hex("#121216"),
            pad = PetColor.hex("#3E3E48"),
            padHi = PetColor.hex("#5A5A66"),
            nose = PetColor.hex("#141418"),
        )
    }
}

private fun pWhite(pd: PandaPalette, u: Double, top: Double, bottom: Double): PetPaint.Linear =
    verticalGradient(top * u, bottom * u, 0.0 to pd.wHi, 0.55 to pd.w, 1.0 to pd.wSh)

private fun pBlack(
    pd: PandaPalette,
    u: Double,
    top: Double,
    bottom: Double,
    far: Boolean = false,
): PetPaint.Linear = verticalGradient(
    top * u,
    bottom * u,
    0.0 to if (far) PetColor.hex("#2C2C35") else pd.bHi,
    0.35 to if (far) PetColor.hex("#1A1A20") else pd.b,
    1.0 to pd.bSh,
)

/** A cool blue-grey sheen along the top of a black limb. */
private fun PetCanvas.pSheen(path: PetPath, ow: Double) {
    layer {
        clip(path)
        layer {
            translate(ow * 0.4, ow * 2.4)
            strokePaint(PetPaint.Solid(PetColor.rgba(170, 175, 200, 0.28)))
            lineWidth = ow * 3
            stroke(path)
        }
    }
}

/** A sole with toe beans, seen from below. */
private fun PetCanvas.pPads(pd: PandaPalette, x: Double, y: Double, r: Double, a: Double) {
    layer {
        translate(x, y)
        rotate(a)
        fillEllipse(0.0, r * 0.25, r * 0.62, r * 0.48, 0.0, PetPaint.Solid(pd.pad))
        fillEllipse(-r * 0.12, r * 0.12, r * 0.22, r * 0.12, -0.3, PetPaint.Solid(pd.padHi))
        val pad = PetPaint.Solid(pd.pad)
        listOf(-0.55, -0.2, 0.2, 0.55).forEachIndexed { i, d ->
            fillCircle(d * r, -r * 0.48 - (if (i % 3 == 0) 0.0 else r * 0.08), r * 0.17, pad)
        }
    }
}

/** The panda's face, drawn around the origin. */
fun PetCanvas.pandaFace(pd: PandaPalette, r: Double, angle: Double, o: HeadOptions) {
    val t = o.t
    val eyes = o.eyes
    val look = o.look
    val ow = r * 0.055
    layer {
        rotate(angle)

        fun ear(x: Double, y: Double, s: Double): PetPath =
            newPath().ellipseAt(x * r, y * r, r * 0.3 * s, r * 0.27 * s, 0.0)

        group(listOf(ShapeItem(ear(-0.6, -0.68, 0.92), pBlack(pd, r, -1.0, -0.4, far = true))), pd.line, ow)

        val skull = newPath()
        skull.blob(
            listOf(
                -1.0 to 0.0, -0.88 to -0.58, -0.3 to -0.94, 0.38 to -0.9, 0.88 to -0.5,
                1.02 to 0.05, 1.18 to 0.3, 1.0 to 0.62, 0.45 to 0.82, -0.2 to 0.86,
                -0.7 to 0.68, -0.98 to 0.36,
            ).map { doubleArrayOf(it.first * r, it.second * r) },
        )
        val cheeks = newPath()
        cheeks.tufts(
            listOf(
                TuftSpec(-0.92, 0.42, 2.55, 0.2, 0.08),
                TuftSpec(-0.72, 0.66, 2.15, 0.18, 0.07),
                TuftSpec(-0.4, 0.82, 1.95, 0.14, 0.06),
            ),
            r,
        )
        val hg = PetPaint.Radial(
            r * 0.1, -r * 0.35, r * 0.1, 0.0, 0.0, r * 1.2,
            listOf(ColorStop(0.0, pd.wHi), ColorStop(0.7, pd.w), ColorStop(1.0, pd.wSh)),
        )
        group(
            listOf(
                ShapeItem(skull, hg),
                ShapeItem(cheeks, PetColor.hex("#E8E5DD")),
                ShapeItem(ear(0.34, -0.84, 1.0), pBlack(pd, r, -1.1, -0.6)),
            ),
            pd.line,
            ow,
        )
        fillEllipse(0.36 * r, -0.82 * r, r * 0.14, r * 0.12, 0.0, PetPaint.Solid(PetColor.hex("#3A3A46")))

        // cool shade on the back of the head
        layer {
            clip(skull)
            fillPaint(
                PetPaint.Radial(
                    -r * 0.75, r * 0.35, 0.0, -r * 0.75, r * 0.35, r * 1.2,
                    listOf(
                        ColorStop(0.0, PetColor.rgba(120, 130, 150, 0.28)),
                        ColorStop(1.0, PetColor.rgba(120, 130, 150, 0.0)),
                    ),
                ),
            )
            fill(newPath().rect(-r * 2, -r * 2, r * 4, r * 4))
        }
        rimTop(skull, ow, PetColor.rgba(255, 255, 255, 0.9))

        // muzzle bump
        fillEllipse(
            r * 0.82, r * 0.36, r * 0.38, r * 0.26, -0.1,
            PetPaint.Solid(PetColor.rgba(255, 255, 255, 0.95)),
        )
        strokePaint(PetPaint.Solid(PetColor.rgba(150, 150, 160, 0.35)))
        lineWidth = ow * 0.8
        val muzzleEdge = newPath()
        muzzleEdge.ellipse(r * 0.82, r * 0.36, r * 0.38, r * 0.26, -0.1, 0.5, 2.4)
        stroke(muzzleEdge)

        // eye patches: teardrops slanting down and out
        fun patch(cx: Double, cy: Double, s: Double, rot: Double) {
            layer {
                translate(cx, cy)
                rotate(rot)
                scale(s, s)
                val p = newPath()
                p.moveTo(0.0, -r * 0.2)
                p.cubicTo(r * 0.2, -r * 0.22, r * 0.24, r * 0.1, r * 0.08, r * 0.34)
                p.cubicTo(-r * 0.02, r * 0.46, -r * 0.2, r * 0.36, -r * 0.2, r * 0.1)
                p.cubicTo(-r * 0.22, -r * 0.1, -r * 0.12, -r * 0.2, 0.0, -r * 0.2)
                p.close()
                fillPaint(pBlack(pd, r, -0.3, 0.4))
                fill(p)
            }
        }
        patch(r * 0.08, -r * 0.08, 1.05, 0.5)
        patch(r * 0.66, -r * 0.02, 0.8, 0.35)

        fun eye(ex: Double, ey: Double, s: Double) {
            if (eyes < 0.12) {
                strokePaint(PetPaint.Solid(PetColor.hex("#E9E6DE")))
                lineWidth = r * 0.05
                lineCap = LineCap.ROUND
                val lid = newPath()
                lid.moveTo(ex - r * 0.1 * s, ey)
                lid.quadTo(ex, ey + r * 0.08 * s, ex + r * 0.1 * s, ey)
                stroke(lid)
                return
            }
            val rx = r * 0.1 * s
            val ry = r * 0.12 * s * maxOf(0.3, eyes)
            val lx = look.x * rx * 0.3
            val ly = look.y * ry * 0.25
            fillEllipse(ex + lx, ey + ly, rx, ry, 0.0, PetPaint.Solid(PetColor.hex("#5A4636")))
            fillEllipse(
                ex + lx * 1.2, ey + ly * 1.2, rx * 0.72, ry * 0.78, 0.0,
                PetPaint.Solid(PetColor.hex("#0A0A0D")),
            )
            val white = PetPaint.Solid(PetColor.hex("#FFFFFF"))
            fillCircle(ex + rx * 0.35, ey - ry * 0.35, r * 0.045 * s, white)
            fillCircle(ex - rx * 0.3, ey + ry * 0.4, r * 0.022 * s, white)
            if (o.sad) {
                strokePaint(PetPaint.Solid(PetColor.hex("#E9E6DE")))
                lineWidth = r * 0.04
                val brow = newPath()
                brow.moveTo(ex - rx * 1.3, ey - ry * 1.6)
                brow.lineTo(ex + rx * 0.8, ey - ry * 1.2)
                stroke(brow)
            }
        }
        eye(r * 0.12, -r * 0.05, 1.0)
        eye(r * 0.66, 0.0, 0.8)

        // nose and mouth
        val nx = r * 1.04
        val ny = r * 0.24
        fillPaint(PetPaint.Solid(pd.nose))
        val nose = newPath()
        nose.moveTo(nx - r * 0.16, ny - r * 0.06)
        nose.quadTo(nx, ny - r * 0.12, nx + r * 0.1, ny - r * 0.05)
        nose.quadTo(nx + r * 0.06, ny + r * 0.08, nx - r * 0.04, ny + r * 0.09)
        nose.quadTo(nx - r * 0.14, ny + r * 0.06, nx - r * 0.16, ny - r * 0.06)
        fill(nose)
        fillEllipse(
            nx - r * 0.04, ny - r * 0.05, r * 0.045, r * 0.022, 0.0,
            PetPaint.Solid(PetColor.rgba(255, 255, 255, 0.5)),
        )

        strokePaint(PetPaint.Solid(pd.line))
        lineWidth = r * 0.04
        lineCap = LineCap.ROUND
        val my = ny + r * 0.17
        val mouth = newPath()
        mouth.moveTo(nx - r * 0.04, ny + r * 0.09)
        mouth.lineTo(nx - r * 0.05, my)
        if (o.open) {
            stroke(mouth)
            val maw = newPath()
            maw.moveTo(nx - r * 0.3, my)
            maw.quadTo(nx - r * 0.12, my + r * 0.26, nx + r * 0.06, my)
            maw.close()
            fillPaint(PetPaint.Solid(PetColor.hex("#5E1A26")))
            fill(maw)
            fillEllipse(
                nx - r * 0.12, my + r * 0.12, r * 0.08, r * 0.05, 0.0,
                PetPaint.Solid(PetColor.hex("#E8798E")),
            )
        } else if (o.sad) {
            mouth.moveTo(nx - r * 0.05, my)
            mouth.quadTo(nx - r * 0.16, my - r * 0.06, nx - r * 0.28, my + r * 0.05)
            stroke(mouth)
        } else {
            mouth.moveTo(nx - r * 0.05, my)
            mouth.quadTo(nx - r * 0.14, my + r * 0.1, nx - r * 0.26, my + r * 0.02)
            mouth.moveTo(nx - r * 0.05, my)
            mouth.quadTo(nx + r * 0.03, my + r * 0.08, nx + r * 0.1, my + r * 0.02)
            stroke(mouth)
        }
        if (eyes > 0.3) {
            fillEllipse(
                r * 0.62, r * 0.42, r * 0.15, r * 0.07, 0.0,
                PetPaint.Solid(PetColor.rgba(255, 130, 150, 0.22)),
            )
        }
    }
}

private fun PetCanvas.pandaHead(
    pd: PandaPalette,
    x: Double,
    y: Double,
    r: Double,
    a: Double,
    o: HeadOptions,
) {
    layer {
        translate(x, y)
        pandaFace(pd, r, a, o)
    }
}

/** One built panda limb: its path, where the foot landed and its radius. */
private class PandaLimb(val path: PetPath, val fx: Double, val fy: Double, val r: Double)

private const val OW = 0.017

/**
 * Routes a pose to the right panda build. The prototype's `drawPanda`.
 *
 * A sick panda is drawn as the prototype draws it: the normal panda under
 * `filter: saturate(0.6) sepia(0.35) hue-rotate(40deg)`, which [FilteredCanvas] reproduces by
 * mapping every colour, the eyes, blush and bamboo included, through the same matrix.
 */
internal fun PetCanvas.drawPanda(pose: QuadPose, u: Double, o: QuadOptions) {
    if (o.sick) {
        FilteredCanvas(this, ColorMatrix.SICK_PANDA).drawPanda(pose, u, o.copy(sick = false))
        return
    }
    val pd = PandaPalette.DEFAULT
    when (pose) {
        QuadPose.WALK -> pandaWalk(pd, u, o, o.phase, moving = true)
        QuadPose.STAND -> pandaWalk(pd, u, o, 0.0, moving = false)
        QuadPose.SIT -> pandaSit(pd, u, o)
        QuadPose.REST -> pandaBack(pd, u, o)
        QuadPose.SLEEP -> pandaSleep(pd, u, o)
        QuadPose.HELD -> pandaHeld(pd, u, o)
    }
}

private fun PetCanvas.pandaWalk(
    pd: PandaPalette,
    u: Double,
    o: QuadOptions,
    phase: Double,
    moving: Boolean,
) {
    val t = o.t
    val ow = u * OW
    val bob = if (moving) sin(phase * 2) * u * 0.018 else sin(t * 1.4) * u * 0.006
    val roll = if (moving) sin(phase) * 0.025 else 0.0
    layer {
        translate(0.0, -bob)
        rotate(roll)
        val hipX = -0.34 * u
        val hipY = -0.5 * u
        val shX = 0.3 * u
        val shY = -0.56 * u
        val stride = 0.24 * u
        val lift = 0.1 * u

        fun foot(bx: Double, ph: Double): DoubleArray {
            if (!moving) return doubleArrayOf(bx, bob)
            val p = ((ph % TAU) + TAU) % TAU
            if (p < PI) return doubleArrayOf(bx + stride / 2 - stride * (p / PI), bob)
            val s2 = (p - PI) / PI
            return doubleArrayOf(bx - stride / 2 + stride * s2, bob - lift * sin(PI * s2))
        }

        fun limb(
            rootX: Double,
            rootY: Double,
            ft: DoubleArray,
            hind: Boolean,
            scaleFactor: Double,
        ): PandaLimb {
            val path = newPath()
            val l1 = (if (hind) 0.27 else 0.25) * u
            val l2 = 0.26 * u
            val j = ik(rootX, rootY, ft[0], ft[1], l1, l2, 1.0)
            val r = 0.12 * u * scaleFactor
            path.capsule(rootX, rootY, r * (if (hind) 1.75 else 1.5), j.jx, j.jy, r * 1.05)
            path.capsule(j.jx, j.jy, r * 1.05, j.fx, j.fy - r * 0.7, r * 0.95)
            path.ellipseAt(j.fx + r * 0.35, j.fy - r * 0.62, r * 1.18, r * 0.66, 0.0)
            return PandaLimb(path, j.fx, j.fy, r)
        }

        val fh = limb(hipX + u * 0.05, hipY, foot(hipX - u * 0.02, phase + PI), true, 0.92)
        val ff = limb(shX + u * 0.05, shY, foot(shX + u * 0.07, phase + PI * 1.5), false, 0.92)
        group(
            listOf(
                ShapeItem(fh.path, pBlack(pd, u, -0.6, 0.0, far = true)),
                ShapeItem(ff.path, pBlack(pd, u, -0.6, 0.0, far = true)),
            ),
            pd.line,
            ow,
        )

        val body = newPath()
        body.blob(
            scalePoints(
                u,
                listOf(
                    doubleArrayOf(-0.6, -0.56), doubleArrayOf(-0.5, -0.84), doubleArrayOf(-0.2, -0.95),
                    doubleArrayOf(0.16, -0.96), doubleArrayOf(0.42, -0.9), doubleArrayOf(0.58, -0.72),
                    doubleArrayOf(0.56, -0.48), doubleArrayOf(0.36, -0.32), doubleArrayOf(0.06, -0.28),
                    doubleArrayOf(-0.26, -0.3), doubleArrayOf(-0.52, -0.38),
                ),
            ),
        )
        val tail = newPath()
        tail.ellipseAt(-0.6 * u, -0.66 * u, u * 0.08, u * 0.07, 0.0)
        val nh = limb(hipX, hipY, foot(hipX - u * 0.06, phase), true, 1.0)
        val nf = limb(shX, shY, foot(shX + u * 0.02, phase + PI / 2), false, 1.0)
        val bt = newPath()
        bt.tufts(
            listOf(
                TuftSpec(-0.62, -0.6, 2.9, 0.06, 0.025),
                TuftSpec(0.05, -0.29, 1.75, 0.05, 0.02),
                TuftSpec(-0.18, -0.3, 1.85, 0.05, 0.02),
            ),
            u,
        )
        group(
            listOf(
                ShapeItem(tail, pWhite(pd, u, -0.75, -0.55)),
                ShapeItem(body, pWhite(pd, u, -1.0, -0.3)),
                ShapeItem(bt, PetColor.hex("#E6E2D8")),
                ShapeItem(nh.path, pBlack(pd, u, -0.6, 0.0)),
                ShapeItem(nf.path, pBlack(pd, u, -0.6, 0.0)),
            ),
            pd.line,
            ow,
        )
        rimTop(body, ow, PetColor.rgba(255, 255, 255, 0.85))

        // hind trousers and the shoulder saddle that runs over the back
        layer {
            clip(body)
            fillPaint(
                verticalGradient(
                    -0.56 * u,
                    -0.2 * u,
                    0.0 to PetColor.hex("#34343F"),
                    0.5 to pd.b,
                    1.0 to pd.bSh,
                ),
            )
            fill(newPath().ellipseAt(hipX + u * 0.02, -0.34 * u, u * 0.25, u * 0.21, 0.2))

            val saddle = newPath()
            saddle.moveTo(0.0, -1.0 * u)
            saddle.cubicTo(0.08 * u, -0.82 * u, 0.06 * u, -0.55 * u, 0.12 * u, -0.28 * u)
            saddle.lineTo(0.7 * u, -0.28 * u)
            saddle.lineTo(0.7 * u, -0.58 * u)
            saddle.cubicTo(0.5 * u, -0.62 * u, 0.36 * u, -0.72 * u, 0.3 * u, -1.0 * u)
            saddle.close()
            fillPaint(pBlack(pd, u, -1.0, -0.3))
            fill(saddle)

            // soft fur edge where white meets black
            strokePaint(PetPaint.Solid(PetColor.rgba(60, 60, 70, 0.35)))
            lineWidth = ow * 1.2
            lineDash = doubleArrayOf(ow * 1.2, ow * 1.6)
            val edge = newPath()
            edge.moveTo(0.0, -1.0 * u)
            edge.cubicTo(0.08 * u, -0.82 * u, 0.06 * u, -0.55 * u, 0.12 * u, -0.28 * u)
            edge.moveTo(0.7 * u, -0.58 * u)
            edge.cubicTo(0.5 * u, -0.62 * u, 0.36 * u, -0.72 * u, 0.3 * u, -1.0 * u)
            stroke(edge)
            lineDash = null

            fillPaint(
                verticalGradient(
                    -0.95 * u,
                    -0.28 * u,
                    0.0 to PetColor.rgba(255, 255, 255, 0.0),
                    1.0 to PetColor.rgba(120, 130, 150, 0.22),
                ),
            )
            fill(newPath().rect(-u, -u, u * 2, u))
        }
        furStrokes(
            body,
            listOf(
                FurStroke(-0.42, -0.8, 0.3, 0.08),
                FurStroke(-0.2, -0.88, 0.15, 0.07),
                FurStroke(-0.5, -0.62, 1.4, 0.06),
                FurStroke(-0.05, -0.5, 1.8, 0.06),
            ),
            u,
            PetColor.rgba(150, 150, 160, 0.4),
            ow,
        )

        val r = 0.33 * u * o.headScale
        pandaHead(
            pd,
            shX + u * 0.36,
            shY - u * 0.28 + (if (o.sad) r * 0.4 else 0.0),
            r,
            (if (o.sad) 0.3 else 0.06) +
                (if (moving) sin(phase * 2) * 0.03 else sin(t * 0.8) * 0.03),
            o.head(),
        )
    }
}

private fun PetCanvas.pandaSit(pd: PandaPalette, u: Double, o: QuadOptions) {
    val t = o.t
    val ow = u * OW
    val chew = sin(t * 5) * 0.5 + 0.5
    val br = sin(t * 1.5) * u * 0.006

    val farLeg = newPath()
    farLeg.capsule(-0.05 * u, -0.22 * u, u * 0.17, 0.3 * u, -0.14 * u, u * 0.13)
    farLeg.ellipseAt(0.36 * u, -0.15 * u, u * 0.12, u * 0.14, 0.3)
    group(listOf(ShapeItem(farLeg, pBlack(pd, u, -0.35, 0.0, far = true))), pd.line, ow)

    val body = newPath()
    body.blob(
        scalePoints(
            u,
            listOf(
                doubleArrayOf(-0.44, -0.16), doubleArrayOf(-0.46, -0.52), doubleArrayOf(-0.34, -0.84),
                doubleArrayOf(-0.04, -0.98), doubleArrayOf(0.26, -0.88), doubleArrayOf(0.4, -0.58),
                doubleArrayOf(0.38, -0.22), doubleArrayOf(0.14, -0.03), doubleArrayOf(-0.24, -0.02),
            ),
        ),
    )
    val nearLeg = newPath()
    nearLeg.capsule(-0.02 * u, -0.18 * u, u * 0.18, 0.38 * u, -0.1 * u, u * 0.14)
    val bt = newPath()
    bt.tufts(
        listOf(
            TuftSpec(-0.46, -0.36, 2.9, 0.06, 0.03),
            TuftSpec(0.38, -0.36, 0.1, 0.05, 0.025),
        ),
        u,
    )
    group(
        listOf(
            ShapeItem(body, pWhite(pd, u, -1.0, 0.0)),
            ShapeItem(bt, PetColor.hex("#E6E2D8")),
            ShapeItem(nearLeg, pBlack(pd, u, -0.35, 0.0)),
        ),
        pd.line,
        ow,
    )

    layer {
        clip(body)
        val band = newPath()
        band.moveTo(-0.6 * u, -0.95 * u)
        band.quadTo(0.0, -0.62 * u, 0.6 * u, -0.95 * u)
        band.lineTo(0.6 * u, -0.74 * u)
        band.quadTo(0.0, -0.46 * u, -0.6 * u, -0.74 * u)
        band.close()
        fillPaint(pBlack(pd, u, -1.0, -0.55))
        fill(band)
        fillPaint(
            PetPaint.Radial(
                -0.3 * u, -0.35 * u, 0.0, -0.3 * u, -0.35 * u, 0.5 * u,
                listOf(
                    ColorStop(0.0, PetColor.rgba(120, 130, 150, 0.22)),
                    ColorStop(1.0, PetColor.rgba(120, 130, 150, 0.0)),
                ),
            ),
        )
        fill(newPath().rect(-u, -u, u * 2, u))
    }
    rimTop(body, ow, PetColor.rgba(255, 255, 255, 0.85))
    pSheen(nearLeg, ow)
    pPads(pd, 0.47 * u, -0.12 * u, u * 0.1, -1.4)

    val r = 0.34 * u * o.headScale
    pandaHead(pd, 0.0, -1.06 * u + br, r, -0.04 + chew * 0.04, o.head(open = chew > 0.55))

    // bamboo and the arm holding it
    layer {
        translate(0.34 * u, -0.66 * u - chew * u * 0.05)
        rotate(-0.28)
        val bam = newPath()
        bam.roundRect(-u * 0.042, -u * 0.42, u * 0.084, u * 0.74, u * 0.035)
        group(
            listOf(
                ShapeItem(
                    bam,
                    PetPaint.Linear(
                        -u * 0.04, 0.0, u * 0.04, 0.0,
                        listOf(
                            ColorStop(0.0, PetColor.hex("#5E9A2E")),
                            ColorStop(0.5, PetColor.hex("#AEE06A")),
                            ColorStop(1.0, PetColor.hex("#5E9A2E")),
                        ),
                    ),
                ),
            ),
            PetColor.hex("#2E5414"),
            ow * 0.8,
        )
        strokePaint(PetPaint.Solid(PetColor.hex("#2E5414")))
        lineWidth = ow
        val nodes = newPath()
        listOf(-0.2, 0.06).forEach { y ->
            nodes.moveTo(-u * 0.042, y * u)
            nodes.lineTo(u * 0.042, y * u)
        }
        stroke(nodes)
        fillEllipse(0.0, -0.42 * u, u * 0.04, u * 0.015, 0.0, PetPaint.Solid(PetColor.hex("#F3EFC8")))
        listOf(
            doubleArrayOf(0.13, -0.38, -0.6),
            doubleArrayOf(-0.13, -0.3, 0.6),
            doubleArrayOf(0.15, -0.22, -0.3),
        ).forEach { v ->
            val leaf = newPath()
            leaf.ellipseAt(v[0] * u, v[1] * u, u * 0.15, u * 0.042, v[2])
            group(listOf(ShapeItem(leaf, PetColor.hex("#6DB33F"))), PetColor.hex("#2E5414"), ow * 0.6)
        }
    }
    val arm = newPath()
    arm.capsule(0.16 * u, -0.7 * u, u * 0.15, 0.36 * u, -0.58 * u - chew * u * 0.05, u * 0.11)
    arm.ellipseAt(0.38 * u, -0.6 * u - chew * u * 0.05, u * 0.11, u * 0.1, 0.0)
    group(listOf(ShapeItem(arm, pBlack(pd, u, -0.85, -0.45))), pd.line, ow)
}

private fun PetCanvas.pandaBack(pd: PandaPalette, u: Double, o: QuadOptions) {
    val ow = u * OW
    val wig = o.t * 3

    fun limb(ph: Double, x: Double): PandaLimb {
        val a = sin(wig + ph) * 0.25
        val path = newPath()
        val fx = x + sin(a) * u * 0.14
        val fy = -0.8 * u
        path.capsule(x, -0.36 * u, u * 0.16, fx, fy + u * 0.04, u * 0.12)
        path.ellipseAt(fx, fy, u * 0.13, u * 0.1, 0.0)
        return PandaLimb(path, fx, fy, u * 0.13)
    }

    val l1 = limb(0.0, -0.24 * u)
    val l2 = limb(1.3, 0.2 * u)
    group(
        listOf(
            ShapeItem(l1.path, pBlack(pd, u, -0.9, -0.3, far = true)),
            ShapeItem(l2.path, pBlack(pd, u, -0.9, -0.3, far = true)),
        ),
        pd.line,
        ow,
    )

    val body = newPath()
    body.blob(
        scalePoints(
            u,
            listOf(
                doubleArrayOf(-0.52, -0.2), doubleArrayOf(-0.42, -0.5), doubleArrayOf(0.0, -0.62),
                doubleArrayOf(0.42, -0.54), doubleArrayOf(0.54, -0.28), doubleArrayOf(0.38, -0.02),
                doubleArrayOf(-0.1, 0.0), doubleArrayOf(-0.44, -0.04),
            ),
        ),
    )
    val l3 = limb(2.1, -0.08 * u)
    val l4 = limb(0.7, 0.34 * u)
    group(
        listOf(
            ShapeItem(body, pWhite(pd, u, -0.62, 0.0)),
            ShapeItem(l3.path, pBlack(pd, u, -0.9, -0.3)),
            ShapeItem(l4.path, pBlack(pd, u, -0.9, -0.3)),
        ),
        pd.line,
        ow,
    )
    layer {
        clip(body)
        fillEllipse(-0.42 * u, -0.3 * u, u * 0.15, u * 0.42, 0.0, PetPaint.Solid(pd.b))
    }
    rimTop(body, ow, PetColor.rgba(255, 255, 255, 0.85))
    listOf(l3, l4).forEach { pPads(pd, it.fx, it.fy, u * 0.1, 0.0) }
    pandaHead(pd, -0.56 * u, -0.3 * u, 0.32 * u * o.headScale, -1.15, o.head(open = true))
}

private fun PetCanvas.pandaSleep(pd: PandaPalette, u: Double, o: QuadOptions) {
    val ow = u * OW
    val br = 1 + sin(o.t * 1.4) * 0.02
    val rx = 0.55 * u
    val ry = 0.34 * u * br

    val body = newPath()
    body.blob(
        listOf(
            doubleArrayOf(-rx, -ry * 0.6),
            doubleArrayOf(-rx * 0.7, -ry * 1.75),
            doubleArrayOf(0.0, -ry * 2.0),
            doubleArrayOf(rx * 0.7, -ry * 1.8),
            doubleArrayOf(rx, -ry * 0.9),
            doubleArrayOf(rx * 0.8, -ry * 0.05),
            doubleArrayOf(0.0, 0.0),
            doubleArrayOf(-rx * 0.85, -ry * 0.08),
        ),
    )
    val hind = newPath()
    hind.capsule(-rx * 0.55, -ry * 0.5, u * 0.16, -rx * 0.05, -ry * 0.22, u * 0.13)
    group(
        listOf(
            ShapeItem(body, pWhite(pd, u, -0.7, 0.0)),
            ShapeItem(hind, pBlack(pd, u, -0.5, 0.0)),
        ),
        pd.line,
        ow,
    )
    layer {
        clip(body)
        fillEllipse(rx * 0.25, -ry * 1.05, u * 0.15, ry * 1.35, 0.35, pBlack(pd, u, -0.75, -0.1))
    }
    rimTop(body, ow, PetColor.rgba(255, 255, 255, 0.85))
    val arm = newPath()
    arm.capsule(rx * 0.3, -ry * 0.6, u * 0.13, rx * 0.95, -ry * 0.18, u * 0.11)
    group(listOf(ShapeItem(arm, pBlack(pd, u, -0.5, 0.0))), pd.line, ow)
    pandaHead(pd, rx * 0.48, -ry * 0.62, 0.31 * u * o.headScale, 0.32, o.head(eyes = 0.0))
}

private fun PetCanvas.pandaHeld(pd: PandaPalette, u: Double, o: QuadOptions) {
    val t = o.t
    val ow = u * OW
    val kick = sin(t * 9) * 0.12
    val bw = 0.36 * u

    fun limb(x: Double, y: Double, ph: Double, side: Double): PandaLimb {
        val a = sin(t * 6 + ph) * 0.15 + kick * side
        val path = newPath()
        val fx = x + side * u * 0.06 + sin(a) * u * 0.12
        val fy = y + u * 0.36
        path.capsule(x, y, u * 0.15, fx, fy, u * 0.12)
        path.ellipseAt(fx, fy + u * 0.04, u * 0.13, u * 0.11, 0.0)
        return PandaLimb(path, fx, fy + u * 0.04, u * 0.13)
    }

    val a1 = limb(-bw * 0.72, 0.38 * u, 0.0, -1.0)
    val a2 = limb(-bw * 0.6, 0.88 * u, 1.0, -1.0)
    group(
        listOf(
            ShapeItem(a1.path, pBlack(pd, u, 0.3, 1.4, far = true)),
            ShapeItem(a2.path, pBlack(pd, u, 0.3, 1.4, far = true)),
        ),
        pd.line,
        ow,
    )

    val body = newPath()
    body.blob(
        listOf(
            doubleArrayOf(-bw * 0.78, 0.2 * u),
            doubleArrayOf(-bw * 1.1, 0.55 * u),
            doubleArrayOf(-bw * 0.98, 0.96 * u),
            doubleArrayOf(-bw * 0.4, 1.1 * u),
            doubleArrayOf(bw * 0.4, 1.1 * u),
            doubleArrayOf(bw * 0.98, 0.96 * u),
            doubleArrayOf(bw * 1.1, 0.55 * u),
            doubleArrayOf(bw * 0.78, 0.2 * u),
            doubleArrayOf(0.0, 0.1 * u),
        ),
    )
    val b1 = limb(bw * 0.72, 0.38 * u, 2.0, 1.0)
    val b2 = limb(bw * 0.6, 0.88 * u, 3.0, 1.0)
    val bf = PetPaint.Linear(
        -bw, 0.0, bw, 0.0,
        listOf(
            ColorStop(0.0, pd.wSh),
            ColorStop(0.42, pd.wHi),
            ColorStop(1.0, pd.wSh),
        ),
    )
    group(
        listOf(
            ShapeItem(body, bf),
            ShapeItem(b1.path, pBlack(pd, u, 0.3, 1.4)),
            ShapeItem(b2.path, pBlack(pd, u, 0.3, 1.4)),
        ),
        pd.line,
        ow,
    )
    layer {
        clip(body)
        val band = newPath()
        band.moveTo(-bw * 1.2, 0.2 * u)
        band.quadTo(0.0, 0.42 * u, bw * 1.2, 0.2 * u)
        band.lineTo(bw * 1.2, 0.44 * u)
        band.quadTo(0.0, 0.62 * u, -bw * 1.2, 0.44 * u)
        band.close()
        fillPaint(pBlack(pd, u, 0.15, 0.5))
        fill(band)
        fillPaint(PetPaint.Solid(pd.b))
        val ears = newPath()
        ears.ellipseAt(-bw * 0.75, 0.98 * u, bw * 0.35, u * 0.16, 0.3)
        ears.ellipseAt(bw * 0.75, 0.98 * u, bw * 0.35, u * 0.16, -0.3)
        fill(ears)
    }
    listOf(b1, b2).forEach { pPads(pd, it.fx, it.fy + u * 0.02, u * 0.09, 0.0) }
    pandaHead(pd, 0.0, 0.1 * u, 0.33 * u * o.headScale, 0.06, o.head(eyes = 1.0, sad = true))
}

/** The bounding box multipliers each pose needs, for hit-testing and layout. */
object PoseBox {
    fun height(pose: QuadPose): Double = when (pose) {
        QuadPose.WALK, QuadPose.STAND -> 1.25
        QuadPose.SIT -> 1.5
        QuadPose.REST -> 0.8
        QuadPose.SLEEP -> 0.75
        QuadPose.HELD -> 1.5
    }

    fun width(pose: QuadPose): Double = when (pose) {
        QuadPose.WALK, QuadPose.STAND -> 1.5
        QuadPose.SIT -> 0.9
        QuadPose.REST -> 1.3
        QuadPose.SLEEP -> 1.05
        QuadPose.HELD -> 0.6
    }
}
