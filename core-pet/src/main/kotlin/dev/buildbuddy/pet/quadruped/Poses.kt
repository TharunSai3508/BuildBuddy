package dev.buildbuddy.pet.quadruped

import dev.buildbuddy.pet.ColorStop
import dev.buildbuddy.pet.LineCap
import dev.buildbuddy.pet.PetCanvas
import dev.buildbuddy.pet.PetColor
import dev.buildbuddy.pet.PetPaint
import dev.buildbuddy.pet.PetPath
import dev.buildbuddy.pet.layer
import dev.buildbuddy.pet.shapes.FurStroke
import dev.buildbuddy.pet.shapes.RIM_LIGHT
import dev.buildbuddy.pet.shapes.ShapeItem
import dev.buildbuddy.pet.shapes.TuftSpec
import dev.buildbuddy.pet.shapes.blob
import dev.buildbuddy.pet.shapes.capsule
import dev.buildbuddy.pet.shapes.ellipseAt
import dev.buildbuddy.pet.shapes.furStrokes
import dev.buildbuddy.pet.shapes.group
import dev.buildbuddy.pet.shapes.leg
import dev.buildbuddy.pet.shapes.rect
import dev.buildbuddy.pet.shapes.rimTop
import dev.buildbuddy.pet.shapes.scalePoints
import dev.buildbuddy.pet.shapes.toes
import dev.buildbuddy.pet.shapes.tufts
import dev.buildbuddy.pet.shapes.verticalGradient
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.sin

/** The poses a quadruped can be drawn in. */
enum class QuadPose { WALK, STAND, SIT, REST, SLEEP, HELD }

/**
 * Everything the body reacts to, the prototype's `o` bag made explicit.
 *
 * [phase] is the walk cycle, [groom] the 0..1 progress of a cat licking its paw, [squash] the
 * landing squash and [headScale] the baby-proportions multiplier.
 */
data class QuadOptions(
    val t: Double = 0.0,
    val phase: Double = 0.0,
    val mood: TailMood = TailMood.NEUTRAL,
    val eyes: Double = 1.0,
    val sad: Boolean = false,
    val open: Boolean = false,
    val flick: Double = 0.0,
    val look: LookVector = LookVector.CENTRE,
    val groom: Double = 0.0,
    val sick: Boolean = false,
    val headScale: Double = 1.0,
    val rot: Double = 0.0,
    val squash: Double = 0.0,
    val noShadow: Boolean = false,
) {
    fun head(
        eyes: Double = this.eyes,
        sad: Boolean = this.sad,
        open: Boolean = this.open,
    ): HeadOptions = HeadOptions(t, eyes, sad, open, flick, look)
}

private const val OUTLINE = 0.017

/**
 * Draws a cat, dog or panda standing on the ground at (x, y), facing [dir] (1 right, -1 left),
 * at scale [u].
 *
 * Ported from the prototype's `drawQuad`.
 */
fun PetCanvas.drawQuad(
    species: QuadSpecies,
    x: Double,
    y: Double,
    u: Double,
    dir: Double,
    pose: QuadPose,
    o: QuadOptions = QuadOptions(),
) {
    var p = when (species) {
        QuadSpecies.CAT -> SpeciesPalette.CAT
        QuadSpecies.DOG -> SpeciesPalette.DOG
        QuadSpecies.PANDA -> SpeciesPalette.PANDA
    }
    if (o.sick) p = p.sick()
    if (o.headScale != 1.0) p = p.copy(headR = p.headR * o.headScale)

    layer {
        translate(x, y)
        if (pose != QuadPose.HELD && !o.noShadow) {
            val rx = u * when (pose) {
                QuadPose.SLEEP -> 0.5
                QuadPose.SIT -> 0.4
                else -> 0.6
            }
            fillEllipse(0.0, 0.0, rx, u * 0.06, 0.0, PetPaint.Solid(PetColor.rgba(0, 0, 0, 0.22)))
        }
        scale(dir, 1.0)
        if (o.rot != 0.0) rotate(o.rot * dir)
        if (o.squash != 0.0) scale(1 + 0.18 * o.squash, 1 - 0.18 * o.squash)

        if (species == QuadSpecies.PANDA) {
            drawPanda(pose, u, o)
        } else {
            when (pose) {
                QuadPose.WALK -> poseWalk(species, p, u, o, o.phase, moving = true)
                QuadPose.STAND -> poseWalk(species, p, u, o, 0.0, moving = false)
                QuadPose.SIT -> poseSit(species, p, u, o)
                QuadPose.REST -> poseRest(species, p, u, o)
                QuadPose.SLEEP -> poseSleep(species, p, u, o)
                QuadPose.HELD -> poseHeld(species, p, u, o)
            }
        }
    }
}

// ---------------------------------------------------------------- walk / stand

private fun PetCanvas.poseWalk(
    species: QuadSpecies,
    p: SpeciesPalette,
    u: Double,
    o: QuadOptions,
    phase: Double,
    moving: Boolean,
) {
    val t = o.t
    val ow = u * OUTLINE
    val bob = if (moving) sin(phase * 2) * u * 0.015 else sin(t * 1.6) * u * 0.006
    layer {
        translate(0.0, -bob)
        val panda = species == QuadSpecies.PANDA
        val hipY = (if (panda) -0.6 else -0.64) * u
        val hipX = -0.3 * u
        val shX = 0.32 * u
        val shY = (if (panda) -0.62 else -0.66) * u
        val stride = (if (panda) 0.26 else 0.32) * u
        val lift = 0.12 * u

        fun foot(baseX: Double, ph: Double): DoubleArray {
            if (!moving) return doubleArrayOf(baseX, bob)
            val tau = PI * 2
            val pp = ((ph % tau) + tau) % tau
            if (pp < PI) return doubleArrayOf(baseX + stride / 2 - stride * (pp / PI), bob)
            val s = (pp - PI) / PI
            return doubleArrayOf(baseX - stride / 2 + stride * s, bob - lift * sin(PI * s))
        }

        val thick = if (panda) 1.15 else 1.0

        // far legs
        val fl = newPath()
        val fh = foot(hipX - u * 0.02, phase + PI)
        fl.leg(hipX + u * 0.04, hipY, fh[0], fh[1], u, p.legR, hind = true, thickness = thick * 0.92)
        val ff = foot(shX + u * 0.06, phase + PI * 1.5)
        fl.leg(shX + u * 0.04, shY, ff[0], ff[1], u, p.legR, hind = false, thickness = thick * 0.92)
        group(
            listOf(
                ShapeItem(
                    fl,
                    if (p.patches) {
                        blackGradient(p, u, -0.7, 0.0, dark = true)
                    } else {
                        furGradient(p, u, -0.8, 0.0, dark = true)
                    },
                ),
            ),
            p.line,
            ow,
        )

        // tail behind the body
        if (p.tail == TailKind.CAT) {
            val tail = tailPath(p, u, -0.46 * u, -0.72 * u, t, o.mood, TailKindHint.UP)
            val pts = tail.points
            val e = pts[pts.size - 1]
            val e0 = pts[pts.size - 3]
            val a = atan2(e[1] - e0[1], e[0] - e0[0])
            tail.path.tufts(
                listOf(
                    TuftSpec(e[0] / u, e[1] / u, a + 0.4, 0.06, 0.02),
                    TuftSpec(e[0] / u, e[1] / u, a - 0.4, 0.06, 0.02),
                ),
                u,
            )
            group(listOf(ShapeItem(tail.path, furGradient(p, u, -1.4, -0.6))), p.line, ow)
            tailMarks(p, pts, u)
        }

        // body and near legs as one silhouette
        val body = newPath()
        body.blob(scalePoints(u, torsoPoints(species)))
        val nl = newPath()
        val nf = newPath()
        val hf = foot(hipX - u * 0.06, phase)
        val lh = nl.leg(hipX, hipY, hf[0], hf[1], u, p.legR, hind = true, thickness = thick)
        val frontFoot = foot(shX + u * 0.02, phase + PI / 2)
        val lf = nf.leg(shX, shY, frontFoot[0], frontFoot[1], u, p.legR, hind = false, thickness = thick)
        val neck = newPath()
        neck.capsule(shX + u * 0.06, shY - u * 0.08, u * 0.17, shX + u * 0.2, shY - u * 0.24, u * 0.15)

        val fg = furGradient(p, u, -0.95, -0.4)
        val legFill: PetPaint = if (p.patches) blackGradient(p, u, -0.7, 0.0) else fg

        val bt = newPath()
        if (panda) {
            bt.tufts(
                listOf(
                    TuftSpec(-0.1, -0.33, 1.9, 0.07, 0.03),
                    TuftSpec(0.1, -0.33, 1.6, 0.07, 0.03),
                    TuftSpec(-0.48, -0.5, 2.6, 0.06, 0.03),
                ),
                u,
            )
        } else {
            bt.tufts(
                listOf(
                    TuftSpec(0.47, -0.52, 1.5, 0.075, 0.03),
                    TuftSpec(0.4, -0.48, 1.75, 0.065, 0.025),
                    TuftSpec(-0.47, -0.58, 2.7, 0.06, 0.025),
                ),
                u,
            )
        }
        val ct2 = newPath()
        if (!p.patches) {
            ct2.tufts(
                listOf(
                    TuftSpec(0.05, -0.49, 1.85, 0.05, 0.02),
                    TuftSpec(-0.15, -0.49, 1.95, 0.045, 0.02),
                ),
                u,
            )
        }
        val tuftFill: PetPaint = if (p.chestWhite) PetPaint.Solid(p.white) else fg
        group(
            listOf(
                ShapeItem(body, fg),
                ShapeItem(neck, fg),
                ShapeItem(bt, tuftFill),
                ShapeItem(ct2, tuftFill),
                ShapeItem(nl, legFill),
                ShapeItem(nf, legFill),
            ),
            p.line,
            ow,
        )
        rimTop(body, ow, RIM_LIGHT)

        // markings, clipped to the body
        layer {
            clip(body)
            if (p.patches) {
                fillEllipse(
                    shX - u * 0.02,
                    -0.66 * u,
                    u * 0.17,
                    u * 0.4,
                    0.2,
                    blackGradient(p, u, -1.0, -0.3),
                )
            }
            if (p.chestWhite) {
                val white = PetPaint.Solid(p.white)
                fillEllipse(u * 0.32, -0.5 * u, u * 0.25, u * 0.13, -0.2, white)
                fillEllipse(-u * 0.02, -0.45 * u, u * 0.42, u * 0.07, 0.0, white)
            }
            val mark = p.mark
            if (mark != null) {
                strokePaint(PetPaint.Solid(mark))
                lineWidth = u * 0.045
                lineCap = LineCap.ROUND
                val stripes = newPath()
                listOf(-0.36, -0.22, -0.08, 0.06).forEachIndexed { i, dx ->
                    stripes.moveTo(dx * u, -0.9 * u)
                    stripes.quadTo(
                        dx * u + u * 0.07,
                        -0.72 * u,
                        dx * u - u * 0.01,
                        -0.6 * u + (i % 2) * u * 0.03,
                    )
                }
                stroke(stripes)
            }
            fillPaint(
                verticalGradient(
                    -0.9 * u,
                    -0.4 * u,
                    0.0 to PetColor.rgba(255, 255, 255, 0.18),
                    0.5 to PetColor.rgba(255, 255, 255, 0.0),
                    1.0 to PetColor.rgba(0, 0, 0, 0.14),
                ),
            )
            fill(newPath().rect(-u, -u, u * 2, u))
        }

        // socks and thigh shading on the near legs
        if (p.socks) {
            val white = PetPaint.Solid(p.white)
            layer {
                clip(nl)
                fillPaint(white)
                fill(newPath().rect(lh.fx - u * 0.2, lh.fy - u * 0.16, u * 0.4, u * 0.2))
            }
            layer {
                clip(nf)
                fillPaint(white)
                fill(newPath().rect(lf.fx - u * 0.2, lf.fy - u * 0.14, u * 0.4, u * 0.18))
            }
        }
        strokePaint(PetPaint.Solid(p.line.mix(p.fur, 0.45)))
        lineWidth = ow
        val hipArc = newPath()
        hipArc.arc(hipX + u * 0.02, hipY + u * 0.02, u * 0.15, 0.3, 2.2)
        stroke(hipArc)

        furStrokes(
            body,
            listOf(
                FurStroke(-0.3, -0.78, 0.3, 0.08),
                FurStroke(-0.05, -0.82, 0.2, 0.08),
                FurStroke(0.2, -0.8, 0.1, 0.07),
                FurStroke(0.35, -0.6, 1.9, 0.07),
                FurStroke(-0.4, -0.62, 1.3, 0.06),
            ),
            u,
            if (p.patches) PetColor.rgba(160, 155, 145, 0.45) else PetColor.rgba(255, 230, 190, 0.45),
            ow,
        )
        val toeColor = if (p.patches) PetColor.hex("#000000") else p.line.mix(p.white, 0.4)
        toes(lh.fx + lh.r * 0.45, lh.fy, lh.r, toeColor, ow)
        toes(lf.fx + lf.r * 0.45, lf.fy, lf.r, toeColor, ow)

        if (p.tail == TailKind.CURL) {
            val tl = tailPath(p, u, -0.44 * u, -0.8 * u, t, o.mood)
            group(listOf(ShapeItem(tl.path, furGradient(p, u, -1.2, -0.7))), p.line, ow)
            strokePaint(PetPaint.Solid(p.white))
            lineWidth = u * 0.05
            val streak = newPath()
            tl.points.subList(3, minOf(12, tl.points.size)).forEachIndexed { i, q ->
                if (i == 0) streak.moveTo(q[0], q[1] + u * 0.015) else streak.lineTo(q[0], q[1] + u * 0.015)
            }
            stroke(streak)
        }
        if (p.tail == TailKind.NUB) {
            val tl = tailPath(p, u, -0.5 * u, -0.72 * u)
            group(listOf(ShapeItem(tl.path, p.white)), p.line, ow)
        }

        val r = p.headR * u
        val nod = if (moving) sin(phase * 2) * 0.03 else sin(t * 0.8) * 0.03
        drawQuadHead(
            species,
            p,
            shX + u * 0.3,
            shY - u * 0.34 + (if (o.sad) r * 0.45 else 0.0),
            r,
            (if (o.sad) 0.32 else -0.04) + nod,
            o.head(),
        )
    }
}

// ---------------------------------------------------------------- sit

private fun PetCanvas.poseSit(species: QuadSpecies, p: SpeciesPalette, u: Double, o: QuadOptions) {
    val t = o.t
    val ow = u * OUTLINE
    val br = sin(t * 1.6) * u * 0.006

    // the cat curls its tail around the front on the ground
    var sitTail: TailShape? = null
    if (p.tail == TailKind.CAT) {
        val pts = (0..14).map { i ->
            val s = i / 14.0
            val droop = if (s > 0.82) (s - 0.82) * (0.9 + sin(t * 1.5) * 0.2) else 0.0
            doubleArrayOf(
                (-0.36 + s * 0.78) * u,
                (-0.06 - sin(s * PI) * 0.05 - droop) * u,
                u * (0.072 - s * 0.02),
            )
        }
        val path = newPath()
        linkCapsules(path, pts)
        sitTail = TailShape(path, pts)
    }

    val farLeg = newPath()
    farLeg.capsule(u * 0.22, -0.66 * u, u * 0.11, u * 0.26, -0.08 * u, u * 0.07)
    farLeg.ellipseAt(u * 0.29, -0.05 * u, u * 0.09, u * 0.055, 0.0)
    group(listOf(ShapeItem(farLeg, furGradient(p, u, -0.8, 0.0, dark = true))), p.line, ow)

    val haunch = newPath()
    haunch.blob(
        scalePoints(
            u,
            listOf(
                doubleArrayOf(-0.42, -0.2), doubleArrayOf(-0.36, -0.46), doubleArrayOf(-0.12, -0.56),
                doubleArrayOf(0.1, -0.46), doubleArrayOf(0.16, -0.22), doubleArrayOf(0.08, -0.02),
                doubleArrayOf(-0.2, 0.0), doubleArrayOf(-0.4, -0.06),
            ),
        ),
    )
    val chest = newPath()
    chest.blob(
        scalePoints(
            u,
            listOf(
                doubleArrayOf(-0.22, -0.4), doubleArrayOf(-0.16, -0.78), doubleArrayOf(0.04, -0.98),
                doubleArrayOf(0.26, -0.96), doubleArrayOf(0.36, -0.72), doubleArrayOf(0.32, -0.4),
                doubleArrayOf(0.1, -0.3),
            ),
        ),
    )
    val legPath = newPath()
    legPath.capsule(u * 0.2, -0.66 * u, u * 0.12, u * 0.22, -0.08 * u, u * 0.075)
    legPath.ellipseAt(u * 0.25, -0.05 * u, u * 0.1, u * 0.06, 0.0)
    val hindPaw = newPath()
    hindPaw.ellipseAt(u * 0.06, -0.05 * u, u * 0.13, u * 0.06, 0.0)

    val fg = furGradient(p, u, -1.0, 0.0)
    val ct = newPath()
    ct.tufts(
        listOf(
            TuftSpec(0.34, -0.58, 0.7, 0.09, 0.035),
            TuftSpec(0.36, -0.48, 0.55, 0.08, 0.03),
            TuftSpec(0.32, -0.7, 0.9, 0.07, 0.03),
            TuftSpec(-0.4, -0.12, 2.9, 0.07, 0.03),
        ),
        u,
    )
    group(
        listOf(
            ShapeItem(haunch, fg),
            ShapeItem(chest, fg),
            ShapeItem(ct, if (p.chestWhite) PetPaint.Solid(p.white) else fg),
            ShapeItem(hindPaw, if (p.socks) PetPaint.Solid(p.white) else fg),
        ),
        p.line,
        ow,
    )
    rimTop(chest, ow, RIM_LIGHT)

    layer {
        clip(chest)
        if (p.chestWhite) {
            fillEllipse(u * 0.27, -0.62 * u, u * 0.14, u * 0.3, -0.15, PetPaint.Solid(p.white))
        }
        val mark = p.mark
        if (mark != null) {
            strokePaint(PetPaint.Solid(mark))
            lineWidth = u * 0.045
            lineCap = LineCap.ROUND
            val stripes = newPath()
            listOf(-0.75, -0.6, -0.45).forEach { y ->
                stripes.moveTo(-0.2 * u, y * u)
                stripes.quadTo(-0.05 * u, y * u - u * 0.03, 0.06 * u, y * u + u * 0.04)
            }
            stroke(stripes)
        }
    }
    layer {
        clip(haunch)
        val mark = p.mark
        if (mark != null) {
            strokePaint(PetPaint.Solid(mark))
            lineWidth = u * 0.045
            val arcs = newPath()
            listOf(
                doubleArrayOf(-0.3, -0.48),
                doubleArrayOf(-0.18, -0.52),
                doubleArrayOf(-0.38, -0.36),
            ).forEach {
                arcs.arc(it[0] * u + u * 0.18, it[1] * u + u * 0.24, u * 0.2, PI * 1.1, PI * 1.45)
            }
            stroke(arcs)
        }
        fillPaint(
            verticalGradient(
                -0.5 * u,
                0.0,
                0.0 to PetColor.rgba(255, 255, 255, 0.12),
                1.0 to PetColor.rgba(0, 0, 0, 0.16),
            ),
        )
        fill(newPath().rect(-u, -u, u * 2, u))
    }

    sitTail?.let {
        group(listOf(ShapeItem(it.path, furGradient(p, u, -0.2, 0.0))), p.line, ow)
        tailMarks(p, it.points, u)
    }
    if (p.tail == TailKind.CURL) {
        val tl = tailPath(p, u, -0.38 * u, -0.38 * u, t, o.mood)
        group(listOf(ShapeItem(tl.path, furGradient(p, u, -0.8, -0.3))), p.line, ow)
    }

    val r = p.headR * u
    val groom = o.groom
    if (groom > 0.01) {
        // lift the near paw to the mouth and lick it
        val lick = sin(t * 9) * 0.5 + 0.5
        val hx = u * 0.2
        val hy = -1.16 * u - r * 0.1 + br
        val px = u * (0.22 + groom * 0.2)
        val py = -0.08 * u + groom * (hy + r * 0.45 + 0.08 * u + lick * u * 0.03)
        val gl = newPath()
        gl.capsule(u * 0.2, -0.66 * u, u * 0.12, px, py, u * 0.075)
        gl.ellipseAt(px + u * 0.03, py - u * 0.02, u * 0.1, u * 0.065, -groom * 0.8)
        group(listOf(ShapeItem(legPath, fg)), p.line, ow)
        if (p.socks) {
            layer {
                clip(legPath)
                fillPaint(PetPaint.Solid(p.white))
                fill(newPath().rect(0.0, -0.2 * u, u * 0.5, u * 0.2))
            }
        }
        drawQuadHead(
            species,
            p,
            hx,
            hy,
            r,
            0.18 * groom,
            o.head(eyes = if (groom > 0.6) 0.0 else o.eyes, open = groom > 0.6 && lick > 0.5),
        )
        group(listOf(ShapeItem(gl, if (p.socks) PetPaint.Solid(p.white) else fg)), p.line, ow)
        if (groom > 0.6) {
            val droplets = PetPaint.Solid(PetColor.hex("#F2A0B4"))
            listOf(
                doubleArrayOf(0.02, 0.0),
                doubleArrayOf(-0.03, -0.02),
                doubleArrayOf(0.07, -0.03),
            ).forEach {
                fillCircle(px + u * (0.03 + it[0]), py + u * it[1], u * 0.018, droplets)
            }
        }
        return
    }

    group(listOf(ShapeItem(legPath, fg)), p.line, ow)
    if (p.socks) {
        layer {
            clip(legPath)
            fillPaint(PetPaint.Solid(p.white))
            fill(newPath().rect(0.0, -0.2 * u, u * 0.5, u * 0.2))
        }
    }
    toes(u * 0.28, -0.03 * u, u * 0.08, p.line.mix(p.white, 0.4), ow)
    drawQuadHead(species, p, u * 0.2, -1.16 * u - r * 0.1 + br, r, -0.06, o.head())
}

// ---------------------------------------------------------------- rest

private fun PetCanvas.poseRest(species: QuadSpecies, p: SpeciesPalette, u: Double, o: QuadOptions) {
    val t = o.t
    val ow = u * OUTLINE
    val br = 1 + sin(t * 1.6) * 0.015

    if (p.tail == TailKind.CAT) {
        val pts = (0..13).map { i ->
            val s = i / 13.0
            doubleArrayOf(
                (-0.5 + s * 0.55) * u,
                (-0.05 - sin(s * PI) * 0.04) * u,
                u * (0.07 - s * 0.02),
            )
        }
        val path = newPath()
        linkCapsules(path, pts)
        group(listOf(ShapeItem(path, furGradient(p, u, -0.2, 0.0))), p.line, ow)
        tailMarks(p, pts, u)
    }

    val body = newPath()
    body.blob(
        scalePoints(
            u,
            listOf(
                doubleArrayOf(-0.5, -0.12), doubleArrayOf(-0.46, -0.36), doubleArrayOf(-0.2, -0.46 * br),
                doubleArrayOf(0.12, -0.46 * br), doubleArrayOf(0.34, -0.42), doubleArrayOf(0.44, -0.24),
                doubleArrayOf(0.36, -0.02), doubleArrayOf(-0.1, 0.0), doubleArrayOf(-0.44, -0.02),
            ),
        ),
    )
    val haunch = newPath()
    haunch.ellipseAt(-0.28 * u, -0.2 * u, u * 0.2, u * 0.17, -0.2)
    val paws = newPath()
    paws.capsule(u * 0.28, -0.08 * u, u * 0.08, u * 0.62, -0.05 * u, u * 0.06)

    val fg = furGradient(p, u, -0.55, 0.0)
    val loaf = species == QuadSpecies.CAT
    val rt = newPath()
    rt.tufts(
        listOf(
            TuftSpec(0.42, -0.14, 0.4, 0.07, 0.03),
            TuftSpec(-0.48, -0.08, 2.8, 0.07, 0.03),
            TuftSpec(-0.48, -0.3, 3.2, 0.06, 0.03),
        ),
        u,
    )
    val items = mutableListOf(
        ShapeItem(body, fg),
        ShapeItem(haunch, fg),
        ShapeItem(rt, fg),
    )
    if (!loaf) items += ShapeItem(paws, if (p.socks) PetPaint.Solid(p.white) else fg)
    group(items, p.line, ow)
    rimTop(body, ow, RIM_LIGHT)

    layer {
        clip(body)
        val mark = p.mark
        if (mark != null) {
            strokePaint(PetPaint.Solid(mark))
            lineWidth = u * 0.045
            lineCap = LineCap.ROUND
            val stripes = newPath()
            listOf(-0.3, -0.16, -0.02, 0.12).forEach { x ->
                stripes.moveTo(x * u, -0.48 * u)
                stripes.quadTo(x * u + u * 0.05, -0.32 * u, x * u, -0.18 * u)
            }
            stroke(stripes)
        }
        if (p.chestWhite) {
            fillEllipse(0.32 * u, -0.12 * u, u * 0.2, u * 0.14, 0.0, PetPaint.Solid(p.white))
        }
        fillPaint(
            verticalGradient(
                -0.5 * u,
                0.0,
                0.0 to PetColor.rgba(255, 255, 255, 0.15),
                1.0 to PetColor.rgba(0, 0, 0, 0.16),
            ),
        )
        fill(newPath().rect(-u, -u, u * 2, u))
    }

    if (p.tail == TailKind.CURL) {
        val tl = tailPath(p, u, -0.5 * u, -0.3 * u, t, o.mood)
        group(listOf(ShapeItem(tl.path, furGradient(p, u, -0.6, -0.1))), p.line, ow)
    }
    if (loaf) {
        val tuck = newPath()
        tuck.ellipseAt(0.3 * u, -0.04 * u, u * 0.1, u * 0.045, 0.0)
        group(listOf(ShapeItem(tuck, p.white)), p.line, ow)
    }

    val r = p.headR * u
    if (loaf) {
        drawQuadHead(species, p, 0.36 * u, -0.5 * u, r, 0.02, o.head(open = false))
    } else {
        drawQuadHead(species, p, 0.42 * u, -0.3 * u, r, 0.14, o.head(open = false))
        val pp = newPath()
        pp.ellipseAt(0.66 * u, -0.06 * u, u * 0.09, u * 0.055, 0.0)
        group(listOf(ShapeItem(pp, p.white)), p.line, ow)
    }
}

// ---------------------------------------------------------------- sleep

private fun PetCanvas.poseSleep(species: QuadSpecies, p: SpeciesPalette, u: Double, o: QuadOptions) {
    val t = o.t
    val ow = u * OUTLINE
    val br = 1 + sin(t * 1.4) * 0.02
    val panda = species == QuadSpecies.PANDA
    val rx = (if (panda) 0.52 else 0.44) * u
    val ry = (if (panda) 0.33 else 0.29) * u * br

    val body = newPath()
    body.blob(
        listOf(
            doubleArrayOf(-rx, -ry * 0.6),
            doubleArrayOf(-rx * 0.7, -ry * 1.75),
            doubleArrayOf(0.0, -ry * 2.0),
            doubleArrayOf(rx * 0.7, -ry * 1.78),
            doubleArrayOf(rx, -ry * 0.9),
            doubleArrayOf(rx * 0.8, -ry * 0.05),
            doubleArrayOf(0.0, 0.0),
            doubleArrayOf(-rx * 0.85, -ry * 0.08),
        ),
    )
    val fg: PetPaint = if (p.patches) {
        verticalGradient(
            -2 * ry,
            0.0,
            0.0 to PetColor.hex("#FFFFFF"),
            1.0 to PetColor.hex("#D4D0C5"),
        )
    } else {
        furGradient(p, u, -0.6, 0.0)
    }

    var tail: TailShape? = null
    if (p.tail != TailKind.NUB) {
        val pts = (0..14).map { i ->
            val s = i / 14.0
            val a = PI * (1.0 - s * 0.82)
            doubleArrayOf(
                kotlin.math.cos(a) * rx * 1.02,
                -ry + sin(a) * ry * 1.02 + ry * 0.05,
                u * ((if (species == QuadSpecies.DOG) 0.1 else 0.07) - s * 0.025),
            )
        }
        val path = newPath()
        linkCapsules(path, pts)
        tail = TailShape(path, pts)
    }

    group(listOf(ShapeItem(body, fg)), p.line, ow)
    rimTop(body, ow, if (p.patches) PetColor.rgba(255, 255, 255, 0.7) else RIM_LIGHT)

    layer {
        clip(body)
        val mark = p.mark
        if (mark != null) {
            strokePaint(PetPaint.Solid(mark))
            lineWidth = u * 0.045
            lineCap = LineCap.ROUND
            val arcs = newPath()
            for (k in 0 until 5) {
                arcs.arc(-rx * 0.1, -ry * 0.3, rx * (0.45 + k * 0.14), PI * 1.12, PI * 1.42)
            }
            stroke(arcs)
        }
        if (p.patches) {
            fillEllipse(rx * 0.25, -ry, u * 0.15, ry * 1.3, 0.3, PetPaint.Solid(p.black))
            fillEllipse(-rx * 0.72, -ry * 0.35, u * 0.2, u * 0.13, 0.0, PetPaint.Solid(p.black))
        }
        if (p.chestWhite && species == QuadSpecies.DOG) {
            fillEllipse(rx * 0.2, -ry * 0.1, rx * 0.7, ry * 0.35, 0.0, PetPaint.Solid(p.white))
        }
        fillPaint(
            verticalGradient(
                -2 * ry,
                0.0,
                0.0 to PetColor.rgba(255, 255, 255, 0.15),
                1.0 to PetColor.rgba(0, 0, 0, 0.18),
            ),
        )
        fill(newPath().rect(-u, -u, u * 2, u))
    }

    tail?.let {
        group(listOf(ShapeItem(it.path, furGradient(p, u, -0.3, 0.0))), p.line, ow)
        tailMarks(p, it.points, u)
        if (species == QuadSpecies.DOG) {
            val e = it.points[it.points.size - 2]
            fillCircle(e[0], e[1], e[2] * 1.1, PetPaint.Solid(p.white))
        }
    }

    val r = p.headR * u * 0.95
    drawQuadHead(species, p, rx * 0.5, -ry * 0.55, r, 0.3, HeadOptions(t = t, eyes = 0.0))
    if (p.socks) {
        val pw = newPath()
        pw.ellipseAt(rx * 0.95, -ry * 0.12, u * 0.08, u * 0.05, 0.0)
        group(listOf(ShapeItem(pw, p.white)), p.line, ow)
    }
}

// ---------------------------------------------------------------- held

private fun PetCanvas.poseHeld(species: QuadSpecies, p: SpeciesPalette, u: Double, o: QuadOptions) {
    val t = o.t
    val ow = u * OUTLINE
    val kick = sin(t * 9) * 0.12
    val bw = (if (species == QuadSpecies.PANDA) 0.34 else 0.25) * u

    fun legOf(x: Double, y: Double, ph: Double, side: Double): PetPath {
        val a = sin(t * 6 + ph) * 0.15 + kick * side
        val path = newPath()
        val kx = x + side * u * 0.05 + sin(a) * u * 0.1
        val ky = y + u * 0.22
        val fx = x + side * u * 0.06 + sin(a * 1.4) * u * 0.16
        val fy = y + u * 0.4
        path.capsule(x, y, p.legR * u * 1.5, kx, ky, p.legR * u)
        path.capsule(kx, ky, p.legR * u, fx, fy, p.legR * u * 0.85)
        path.ellipseAt(fx, fy + u * 0.02, p.legR * u * 1.1, p.legR * u * 0.8, 0.0)
        return path
    }

    fun legFill(dark: Boolean): PetPaint =
        if (p.patches) blackGradient(p, u, 0.3, 1.4, dark) else furGradient(p, u, 0.3, 1.4, dark)

    group(
        listOf(
            ShapeItem(legOf(-bw * 0.7, 0.42 * u, 0.0, -1.0), legFill(true)),
            ShapeItem(legOf(-bw * 0.6, 0.9 * u, 1.0, -1.0), legFill(true)),
        ),
        p.line,
        ow,
    )

    if (p.tail != TailKind.NUB) {
        val pts = (0..10).map { i ->
            val s = i / 10.0
            doubleArrayOf(
                sin(t * 3 + s * 3) * u * 0.08 * s,
                (1.0 + s * (if (p.tail == TailKind.CURL) 0.22 else 0.5)) * u,
                u * (0.07 - s * 0.02),
            )
        }
        val path = newPath()
        linkCapsules(path, pts)
        group(listOf(ShapeItem(path, furGradient(p, u, 1.0, 1.6))), p.line, ow)
        tailMarks(p, pts, u)
    }

    val body = newPath()
    body.blob(
        listOf(
            doubleArrayOf(-bw * 0.75, 0.22 * u),
            doubleArrayOf(-bw * 1.08, 0.55 * u),
            doubleArrayOf(-bw * 0.95, 0.95 * u),
            doubleArrayOf(-bw * 0.4, 1.08 * u),
            doubleArrayOf(bw * 0.4, 1.08 * u),
            doubleArrayOf(bw * 0.95, 0.95 * u),
            doubleArrayOf(bw * 1.08, 0.55 * u),
            doubleArrayOf(bw * 0.75, 0.22 * u),
            doubleArrayOf(0.0, 0.12 * u),
        ),
    )
    val bf: PetPaint = if (p.patches) {
        PetPaint.Linear(
            -bw, 0.0, bw, 0.0,
            listOf(
                ColorStop(0.0, PetColor.hex("#D4D0C5")),
                ColorStop(0.4, PetColor.hex("#FFFFFF")),
                ColorStop(1.0, PetColor.hex("#D4D0C5")),
            ),
        )
    } else {
        PetPaint.Linear(
            -bw, 0.0, bw, 0.0,
            listOf(
                ColorStop(0.0, p.shade),
                ColorStop(0.45, p.hi),
                ColorStop(1.0, p.shade),
            ),
        )
    }
    group(
        listOf(
            ShapeItem(body, bf),
            ShapeItem(legOf(bw * 0.7, 0.42 * u, 2.0, 1.0), legFill(false)),
            ShapeItem(legOf(bw * 0.6, 0.9 * u, 3.0, 1.0), legFill(false)),
        ),
        p.line,
        ow,
    )

    layer {
        clip(body)
        if (p.chestWhite) {
            fillEllipse(0.0, 0.66 * u, bw * 0.55, u * 0.34, 0.0, PetPaint.Solid(p.white))
        }
        if (p.patches) {
            fillPaint(PetPaint.Solid(p.black))
            fill(newPath().rect(-bw * 2, 0.24 * u, bw * 4, 0.16 * u))
        }
        val mark = p.mark
        if (mark != null) {
            strokePaint(PetPaint.Solid(mark))
            lineWidth = u * 0.045
            lineCap = LineCap.ROUND
            val stripes = newPath()
            listOf(0.42, 0.6, 0.78).forEach { y ->
                listOf(-1.0, 1.0).forEach { sd ->
                    stripes.moveTo(sd * bw * 1.1, y * u)
                    stripes.quadTo(sd * bw * 0.65, y * u - u * 0.04, sd * bw * 0.45, y * u + u * 0.03)
                }
            }
            stroke(stripes)
        }
    }

    drawQuadHead(
        species,
        p,
        0.0,
        0.12 * u,
        p.headR * u,
        0.08,
        HeadOptions(t = t, eyes = 1.0, sad = true, look = o.look),
    )
}
