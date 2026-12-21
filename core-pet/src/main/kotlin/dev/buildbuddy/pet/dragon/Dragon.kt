package dev.buildbuddy.pet.dragon

import dev.buildbuddy.pet.PetColor
import dev.buildbuddy.pet.PetWorld
import dev.buildbuddy.pet.PetMath.TAU
import dev.buildbuddy.pet.PetMath.clamp
import dev.buildbuddy.pet.PetMath.wrapAngle
import dev.buildbuddy.pet.PetRandom
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** A mutable point. The dragon is a chain of these. */
class Vec(var x: Double, var y: Double)

enum class DragonMood { HAPPY, SAD, SICK, SLEEPY }

enum class DragonState { ROAM, HOVER, CHASE, SAD, SICK, SLEEP, DRAG, THROWN }

enum class SleepPhase { NONE, APPROACH, COIL, STILL }

enum class ParticleKind { FIRE, SMOKE, TEAR, SPARK, SHELL, PETAL, EMBER, BOLT, Z }

/** One effect particle. Everything the prototype stores in its loose particle objects. */
class Particle(
    val kind: ParticleKind,
    var x: Double,
    var y: Double,
    var vx: Double = 0.0,
    var vy: Double = 0.0,
    val gravity: Double = 0.0,
    var life: Double,
    val max: Double,
    val color: PetColor? = null,
    var rot: Double = 0.0,
    val vr: Double = 0.0,
    val small: Boolean = false,
    val points: List<Vec> = emptyList(),
)

/** The unhatched dragon. */
class DragonEgg(
    var x: Double,
    var y: Double,
    var vy: Double = 0.0,
    var wobble: Double = 0.0,
    var crack: Double = 0.0,
    var hatching: Boolean = false,
    var held: Boolean = false,
)

private class Coil(val cx: Double, val cy: Double, val r: Double, var a: Double, var turned: Double)

private class Pearl(
    val cx: Double,
    val cy: Double,
    val ax: Double,
    val ay: Double,
    var t: Double,
    var x: Double,
    var y: Double,
)

/**
 * The procedural Chinese dragon: a chain of points dragged behind a head that steers itself,
 * plus the behaviour that decides where the head goes.
 *
 * Ported from the prototype's `Dragon` class. Chance comes from the injected [random] so a seeded
 * run is reproducible; the simulation is stepped by [update] on a fixed timestep.
 */
class Dragon(
    val world: PetWorld,
    var style: DragonStyle = DragonStyle.DEFAULT,
    segments: Int = 16,
    private val random: PetRandom = PetRandom.system(),
    /** Cheap mode: no trails, no fire, no glow. Used by the status-bar thumbnail. */
    val lite: Boolean = false,
    /** The user's reduced-motion setting. Slows or removes the showy parts. */
    var reduceMotion: Boolean = false,
) {

    var mood: DragonMood = DragonMood.HAPPY
    var n: Int = segments
    var targetN: Int = segments
    val points: MutableList<Vec> = ArrayList()
    var t: Double = random.between(0.0, 10.0)
    var heading: Double = 0.0
    var speed: Double = 0.0
    var flip: Double = 1.0
    var flipV: Double = 1.0
    var state: DragonState = DragonState.ROAM
    private var st: Double = 3.0
    var sleepPhase: SleepPhase = SleepPhase.NONE
    private var targetX: Double = world.width / 2
    private var targetY: Double = world.height / 2
    var open: Double = 0.12
    val particles: MutableList<Particle> = ArrayList()
    private var pearl: Pearl? = null
    var egg: DragonEgg? = null
    var grab: Int = -1
    var dragX: Double? = null
    var dragY: Double? = null
    private var velX: Double = 0.0
    private var velY: Double = 0.0
    private var coil: Coil? = null
    var breath: Double = 1.0
    var legend: Boolean = false
    var blinkT: Double = random.between(2.0, 4.0)
    private var sneezeT: Double = 3.0
    private var fireT: Double = random.between(4.0, 9.0)
    private var breatheFire: Double = 0.0
    var droop: Double = 0.0
    var jerk: Double = 0.0
    var forceSleep: Boolean = false
    private var zT: Double = 0.0
    private var growT: Double = 0.0
    private var trailT: Double = 0.0
    private var anchorX: Double = 0.0
    private var anchorY: Double = 0.0
    private var sleepSpeed: Double = 0.0
    private var hatchN: Int? = null

    var onWake: (() -> Unit)? = null
    var onHatch: (() -> Unit)? = null

    val head: Vec? get() = points.firstOrNull()

    fun palette(): DragonPalette = DragonPalette(style, mood == DragonMood.SICK)

    fun place(x: Double, y: Double, h: Double = 0.0) {
        points.clear()
        heading = h
        for (i in 0..n) {
            points.add(Vec(x - cos(heading) * i * world.sp, y - sin(heading) * i * world.sp))
        }
    }

    fun base(): Double = (if (reduceMotion) 26.0 else 78.0) * world.r / 10

    fun radius(i: Int): Double {
        val n = points.size - 1
        val u = i.toDouble() / max(1, n)
        val r = world.r
        val value = if (u < 0.18) {
            r * (0.6 + 0.4 * sin(min(1.0, u / 0.18) * Math.PI / 2))
        } else {
            r * (1 - (u - 0.18) / 0.82).pow(0.7)
        }
        return max(value, r * 0.14) * breath
    }

    private fun newTarget() {
        val m = world.r * 4
        targetX = random.between(m, max(m + 1, world.width - m))
        targetY = random.between(m, max(m + 1, world.height - m * 1.5))
    }

    fun setState(s: DragonState, time: Double? = null) {
        state = s
        st = time ?: random.between(3.0, 6.0)
        sleepPhase = SleepPhase.NONE
    }

    fun headAngle(): Double {
        val a = points.getOrNull(0) ?: return 0.0
        val b = points.getOrNull(1) ?: Vec(a.x - 1, a.y)
        return atan2(a.y - b.y, a.x - b.x)
    }

    /** Converts head-local coordinates (in units of `R * 1.3`) to world space. */
    fun local(x: Double, y: Double): Vec {
        val a = headAngle()
        val f = flip
        val r = world.r
        val h = head ?: return Vec(0.0, 0.0)
        val lx = x * r * 1.3
        val ly = y * r * 1.3 * f
        return Vec(h.x + lx * cos(a) - ly * sin(a), h.y + lx * sin(a) + ly * cos(a))
    }

    /** Picks the state that matches the current mood. Called after any interruption ends. */
    fun resume() {
        if (egg != null) return
        when (mood) {
            DragonMood.SICK -> setState(DragonState.SICK)
            DragonMood.SAD -> setState(DragonState.SAD)
            DragonMood.SLEEPY -> sleep()
            DragonMood.HAPPY -> {
                setState(DragonState.ROAM)
                newTarget()
            }
        }
    }

    /** Chase the flaming pearl for [duration] seconds. */
    fun celebrate(duration: Double) {
        val w = world.width
        val h = world.height
        val r = world.r
        val e = egg
        val hd = head
        val cx = clamp(e?.x ?: hd?.x ?: w / 2, w * 0.3, w * 0.7)
        val cy = clamp(
            if (e != null) e.y - r * 4 else hd?.y ?: h / 2,
            h * 0.3,
            h * 0.6,
        )
        pearl = Pearl(cx, cy, min(w * 0.32, r * 15), min(h * 0.26, r * 7), 0.0, cx, cy)
        setState(DragonState.CHASE, if (reduceMotion) 0.1 else duration)
    }

    /** Curl up and sleep, at [atX]/[atY] if given, otherwise near the bottom of the world. */
    fun sleep(atX: Double? = null, atY: Double? = null, atR: Double? = null) {
        setState(DragonState.SLEEP, if (lite) 999.0 else 10.0)
        sleepPhase = SleepPhase.APPROACH
        val r = world.r
        val len = targetN * world.sp
        val rc = atR ?: max(r * 3, len / TAU * 0.7)
        coil = if (atX != null && atY != null) {
            Coil(atX, atY, rc, 0.0, 0.0)
        } else {
            Coil(
                clamp(head?.x ?: (world.width / 2), rc + r * 2, world.width - rc - r * 2),
                world.height - rc - r * 1.4,
                rc,
                0.0,
                0.0,
            )
        }
    }

    fun makeEgg(x: Double? = null, y: Double? = null) {
        egg = DragonEgg(x ?: (world.width / 2), y ?: (world.height - 2))
        points.clear()
    }

    fun hatch(segments: Int) {
        egg?.let {
            it.hatching = true
            hatchN = segments
        }
    }

    fun startDrag(k: Int) {
        setState(DragonState.DRAG, 999.0)
        grab = k
        dragX = null
        dragY = null
    }

    fun release(vx: Double, vy: Double) {
        grab = -1
        val e = egg
        if (e != null) {
            e.held = false
            e.vy = min(0.0, vy)
            return
        }
        velX = vx
        velY = vy
        setState(DragonState.THROWN, 0.9)
    }

    /** The index of the body point under (x, y), or -1. 0 means the head. */
    fun hit(x: Double, y: Double): Int {
        val e = egg
        if (e != null) {
            val r = world.r
            return if (hypot(e.x - x, e.y - r * 1.6 - y) < r * 2) 0 else -1
        }
        val hp = local(0.8, 0.0)
        if (hypot(hp.x - x, hp.y - y) < world.r * 1.5) return 0
        for (i in points.indices) {
            val p = points[i]
            val r = radius(i) + 6
            if ((p.x - x) * (p.x - x) + (p.y - y) * (p.y - y) < r * r) return i
        }
        return -1
    }

    /** Drags every segment up to the one in front of it, which is what makes the body a chain. */
    private fun follow() {
        val sp = world.sp
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val d = hypot(dx, dy).takeIf { it != 0.0 } ?: 1.0
            b.x = a.x + dx / d * sp
            b.y = a.y + dy / d * sp
        }
    }

    fun update(dt: Double) {
        val w = world.width
        val h = world.height
        val r = world.r
        t += dt

        for (i in particles.indices.reversed()) {
            val p = particles[i]
            p.vy += p.gravity * dt
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.life -= dt
            if (p.vr != 0.0) p.rot += p.vr * dt
            if (p.life <= 0) particles.removeAt(i)
        }

        if (egg != null) {
            updateEgg(dt)
            return
        }
        if (points.isEmpty()) return

        if (points.size - 1 < targetN) {
            growT += dt
            while (growT > 0.03 && points.size - 1 < targetN) {
                growT -= 0.03
                val a = points[points.size - 1]
                val b = points.getOrNull(points.size - 2) ?: Vec(a.x + 1, a.y)
                points.add(Vec(a.x + (a.x - b.x), a.y + (a.y - b.y)))
            }
        } else if (points.size - 1 > targetN) {
            while (points.size - 1 > targetN) points.removeAt(points.size - 1)
        }

        blinkT -= dt
        if (blinkT < -0.14) blinkT = random.between(2.5, 5.0)

        val headPoint = points[0]
        val base = base()
        var tSpeed = base
        var turn = 3.2
        var still = false
        st -= dt
        val near = hypot(targetX - headPoint.x, targetY - headPoint.y) < r * 3

        when (state) {
            DragonState.ROAM -> {
                if (near || st <= 0) {
                    newTarget()
                    st = random.between(3.0, 6.0)
                    if (!lite && !reduceMotion && random.chance(0.25)) {
                        setState(DragonState.HOVER, random.between(2.0, 4.0))
                        anchorX = headPoint.x
                        anchorY = headPoint.y
                    }
                }
                fireT -= dt
                if (fireT <= 0 && !lite && !reduceMotion) {
                    fireT = random.between(7.0, 13.0)
                    breatheFire = 1.0
                }
            }

            DragonState.HOVER -> {
                tSpeed = base * 0.5
                targetX = anchorX + cos(t * 1.3) * r * 5
                targetY = anchorY + sin(t * 2.6) * r * 2
                if (st <= 0) setState(DragonState.ROAM)
            }

            DragonState.CHASE -> {
                tSpeed = base * 1.7
                turn = 5.5
                val p = pearl
                if (p != null) {
                    p.t += dt
                    p.x = p.cx + sin(p.t * 1.7) * p.ax
                    p.y = p.cy + sin(p.t * 2.9) * p.ay
                    targetX = p.x
                    targetY = p.y
                }
                if (st <= 0) {
                    if (p != null) burst(ParticleKind.SPARK, 14, p.x, p.y)
                    pearl = null
                    resume()
                }
            }

            DragonState.SAD, DragonState.SICK -> {
                val sick = state == DragonState.SICK
                tSpeed = base * (if (sick) 0.3 else 0.4)
                turn = 2.0
                if (near || st <= 0) {
                    targetX = random.between(r * 4, w - r * 4)
                    targetY = random.between(h * 0.55, max(h * 0.56, h - r * 3))
                    st = random.between(3.0, 6.0)
                }
                if (sick) {
                    sneezeT -= dt
                    if (sneezeT <= 0) {
                        sneezeT = random.between(2.5, 4.5)
                        jerk = 1.0
                        smoke()
                    }
                }
                if (!sick && random.chance(dt * 0.6)) tear()
            }

            DragonState.SLEEP -> {
                updateSleep(dt)
                if (state != DragonState.SLEEP) {
                    follow()
                    after(dt)
                    return
                }
                if (sleepPhase == SleepPhase.STILL) still = true
                tSpeed = sleepSpeed
                turn = if (sleepPhase == SleepPhase.COIL) 6.0 else 3.0
            }

            DragonState.DRAG -> {
                updateDrag(dt)
                return
            }

            DragonState.THROWN -> {
                headPoint.x += velX * dt
                headPoint.y += velY * dt
                velX *= 1 - 1.5 * dt
                velY = velY * (1 - 1.5 * dt) + 260 * dt
                if (headPoint.x < r) {
                    headPoint.x = r
                    velX *= -0.6
                }
                if (headPoint.x > w - r) {
                    headPoint.x = w - r
                    velX *= -0.6
                }
                if (headPoint.y < r) {
                    headPoint.y = r
                    velY *= -0.6
                }
                if (headPoint.y > h - r) {
                    headPoint.y = h - r
                    velY *= -0.6
                }
                heading = atan2(velY, velX)
                speed = min(base * 1.5, hypot(velX, velY))
                if (st <= 0) resume()
                follow()
                after(dt)
                return
            }
        }

        if (!still) {
            val desired = atan2(targetY - headPoint.y, targetX - headPoint.x)
            heading += clamp(wrapAngle(desired - heading), -turn * dt, turn * dt)
            if (state == DragonState.SICK) heading += sin(t * 7) * 0.8 * dt
            speed += (tSpeed - speed) * min(1.0, dt * 2)
            val wig = sin(t * 5) * 0.35 * min(1.0, speed / base)
            val dir = heading + wig
            headPoint.x += cos(dir) * speed * dt
            headPoint.y += sin(dir) * speed * dt
            val m = r * 1.2
            if (headPoint.x < m || headPoint.x > w - m || headPoint.y < m || headPoint.y > h - m) {
                headPoint.x = clamp(headPoint.x, m, w - m)
                headPoint.y = clamp(headPoint.y, m, h - m)
                if (state == DragonState.ROAM || state == DragonState.HOVER) {
                    setState(DragonState.ROAM)
                    targetX = w / 2 + random.between(-w / 4, w / 4)
                    targetY = h / 2 + random.between(-h / 4, h / 4)
                }
            }
        }

        follow()
        after(dt)
    }

    private fun updateSleep(dt: Double) {
        val c = coil ?: return
        val h = points.firstOrNull() ?: return
        when (sleepPhase) {
            SleepPhase.APPROACH -> {
                targetX = c.cx + c.r
                targetY = c.cy
                sleepSpeed = base() * 0.8
                if (hypot(targetX - h.x, targetY - h.y) < world.r * 1.6) {
                    sleepPhase = SleepPhase.COIL
                    c.a = 0.0
                }
            }

            SleepPhase.COIL -> {
                val w = base() * 0.6 / c.r
                c.a += w * dt
                c.turned += w * dt
                val rr = c.r * (1 - min(0.3, c.turned * 0.04))
                targetX = c.cx + cos(c.a + 0.6) * rr
                targetY = c.cy + sin(c.a + 0.6) * rr
                sleepSpeed = base() * 0.6
                if (c.turned > TAU * 1.3) {
                    sleepPhase = SleepPhase.STILL
                    speed = 0.0
                }
            }

            else -> speed = 0.0
        }
        if (st <= 0 && !forceSleep) {
            onWake?.invoke()
            if (mood == DragonMood.SLEEPY) mood = DragonMood.HAPPY
            resume()
        }
    }

    private fun updateDrag(dt: Double) {
        val k = grab
        val p = points
        val sp = world.sp
        val e = egg
        if (e != null) {
            val dx = dragX
            val dy = dragY
            if (dx != null && dy != null) {
                e.x = dx
                e.y = dy + world.r * 1.6
            }
            return
        }
        if (k !in p.indices) return
        val dx = dragX
        val dy = dragY
        if (dx != null && dy != null) {
            p[k].x = dx
            p[k].y = dy
        }
        for (i in p.indices) if (i != k) p[i].y += 150 * dt * world.r / 10

        fun con(b: Vec, a: Vec) {
            val ddx = b.x - a.x
            val ddy = b.y - a.y
            val d = hypot(ddx, ddy).takeIf { it != 0.0 } ?: 1.0
            b.x = a.x + ddx / d * sp
            b.y = a.y + ddy / d * sp
        }
        repeat(2) {
            for (i in k - 1 downTo 0) con(p[i], p[i + 1])
            for (i in k + 1 until p.size) con(p[i], p[i - 1])
        }
        after(dt)
    }

    private fun updateEgg(dt: Double) {
        val e = egg ?: return
        val r = world.r
        if (!e.held && state != DragonState.DRAG) {
            e.vy += 900 * dt
            e.y += e.vy * dt
            if (e.y > world.height - 2) {
                e.y = world.height - 2
                e.vy = 0.0
            }
        }
        e.x = clamp(e.x, r * 1.4, world.width - r * 1.4)
        e.wobble = if ((t % 2.8) < 0.6) sin(t * 20) * 0.15 else 0.0
        if (e.hatching) {
            e.crack += dt * 1.5
            e.wobble = sin(t * 32) * 0.12
            if (e.crack >= 1) {
                val s = palette()
                for (i in 0 until 16) {
                    particles.add(
                        Particle(
                            kind = ParticleKind.SHELL,
                            color = if (i % 2 == 1) s.body else s.belly,
                            x = e.x + random.between(-r, r),
                            y = e.y - r * 1.6 + random.between(-r, r),
                            vx = random.between(-200.0, 200.0) * r / 10,
                            vy = random.between(-320.0, -120.0) * r / 10,
                            gravity = 900 * r / 10,
                            life = random.between(0.6, 1.1),
                            max = 1.1,
                        ),
                    )
                }
                egg = null
                n = 3
                place(e.x, e.y - r * 1.8, -Math.PI / 2)
                targetN = hatchN ?: 16
                state = DragonState.ROAM
                celebrate(3.0)
                onHatch?.invoke()
            }
        }
    }

    /** The per-frame bookkeeping every branch of [update] ends with. */
    private fun after(dt: Double) {
        val c = cos(headAngle())
        if (c > 0.3) flip = 1.0 else if (c < -0.3) flip = -1.0
        flipV += (flip - flipV) * min(1.0, dt * 5)

        var openT = 0.12
        if (state == DragonState.CHASE) openT = 0.75
        if (breatheFire > 0) {
            openT = 1.0
            breatheFire -= dt
            fire()
        }
        if (state == DragonState.SLEEP) openT = 0.0
        if (state == DragonState.SAD) openT = 0.04
        open += (openT - open) * min(1.0, dt * 6)

        breath = if (state == DragonState.SLEEP && sleepPhase == SleepPhase.STILL) {
            1 + 0.05 * sin(t * 1.6)
        } else {
            1.0
        }
        val droopT = if (state == DragonState.SAD || state == DragonState.SICK) 1.0 else 0.0
        droop += (droopT - droop) * min(1.0, dt * 3)
        jerk = max(0.0, jerk - dt * 3)

        if (!lite && !reduceMotion && points.size > 3 && state != DragonState.SLEEP) {
            trailT -= dt
            if (trailT <= 0) {
                trailT = if (style.trail == TrailKind.PETAL) 0.2 else 0.1
                trail()
            }
        }
        val p = pearl
        if (state == DragonState.CHASE && p != null && style.trail == TrailKind.SPARK &&
            random.chance(dt * 6)
        ) {
            bolt(p.x, p.y, random.between(0.0, TAU), world.r * random.between(1.5, 3.0))
        }
        if (state == DragonState.SLEEP && sleepPhase == SleepPhase.STILL) {
            zT -= dt
            if (zT <= 0) {
                zT = 1.1
                val h = points.firstOrNull()
                if (h != null) {
                    particles.add(
                        Particle(
                            kind = ParticleKind.Z,
                            x = h.x + world.r,
                            y = h.y - world.r,
                            vx = 12.0,
                            vy = -22.0,
                            life = 1.8,
                            max = 1.8,
                        ),
                    )
                }
            }
        }
    }

    private fun fire() {
        if (!random.chance(0.6)) return
        val m = local(1.9, 0.25)
        val a = headAngle()
        val sp = random.between(90.0, 160.0) * world.r / 10
        particles.add(
            Particle(
                kind = ParticleKind.FIRE,
                x = m.x,
                y = m.y,
                vx = cos(a + random.between(-0.25, 0.25)) * sp,
                vy = sin(a + random.between(-0.25, 0.25)) * sp,
                gravity = -30.0,
                life = random.between(0.35, 0.6),
                max = 0.6,
            ),
        )
    }

    private fun trail() {
        val r = world.r
        val i = floor(random.between(1.0, (points.size - 1).toDouble())).toInt()
        val p = points.getOrNull(i) ?: return
        val rr = radius(i)
        val x = p.x + random.between(-rr, rr)
        val y = p.y + random.between(-rr, rr)
        when (style.trail) {
            TrailKind.SPARKLE -> particles.add(
                Particle(
                    ParticleKind.SPARK, x, y,
                    random.between(-10.0, 10.0), random.between(-20.0, 0.0),
                    life = 0.7, max = 0.7, color = PetColor.hex("#D8F7FF"), small = true,
                ),
            )

            TrailKind.PETAL -> particles.add(
                Particle(
                    ParticleKind.PETAL, x, y,
                    random.between(-25.0, 25.0), random.between(5.0, 25.0),
                    gravity = 10.0, life = 2.2, max = 2.2,
                    rot = random.between(0.0, TAU), vr = random.between(-3.0, 3.0),
                ),
            )

            TrailKind.SPARK -> if (random.chance(0.3)) {
                bolt(p.x, p.y, random.between(0.0, TAU), r * random.between(1.5, 3.0))
            } else {
                particles.add(
                    Particle(
                        ParticleKind.SPARK, x, y,
                        life = 0.3, max = 0.3, color = PetColor.hex("#9FEFFF"), small = true,
                    ),
                )
            }

            TrailKind.EMBER -> particles.add(
                Particle(
                    ParticleKind.EMBER, x, y,
                    random.between(-10.0, 10.0), random.between(-40.0, -15.0),
                    life = 1.0, max = 1.0,
                ),
            )
        }
    }

    private fun bolt(px: Double, py: Double, a: Double, len: Double) {
        val pts = ArrayList<Vec>()
        pts.add(Vec(px, py))
        for (k in 1..5) {
            val d = len * k / 5
            pts.add(
                Vec(
                    px + cos(a) * d + random.between(-1.0, 1.0) * len * 0.15,
                    py + sin(a) * d + random.between(-1.0, 1.0) * len * 0.15,
                ),
            )
        }
        particles.add(Particle(ParticleKind.BOLT, 0.0, 0.0, life = 0.18, max = 0.18, points = pts))
    }

    /** A puff of sick smoke from the mouth. */
    fun smoke() {
        val m = local(1.9, 0.0)
        repeat(7) {
            particles.add(
                Particle(
                    ParticleKind.SMOKE, m.x, m.y,
                    random.between(-30.0, 30.0), random.between(-40.0, -10.0),
                    life = random.between(0.8, 1.3), max = 1.3,
                ),
            )
        }
    }

    /** One tear from the eye. */
    fun tear() {
        val e = local(0.6, -0.2)
        particles.add(
            Particle(ParticleKind.TEAR, e.x, e.y, 0.0, 10.0, gravity = 200.0, life = 0.9, max = 0.9),
        )
    }

    /** A puff of [count] particles, at the given point or at the head. */
    fun burst(kind: ParticleKind, count: Int, atX: Double? = null, atY: Double? = null) {
        val e = egg
        val x = atX ?: e?.x ?: head?.x ?: return
        val y = atY ?: (if (e != null) e.y - world.r * 2 else head?.y) ?: return
        val colors = listOf(
            PetColor.hex("#FFD45A"),
            PetColor.hex("#FF5A3C"),
            PetColor.hex("#FFF1C2"),
            PetColor.hex("#7FD6FF"),
        )
        for (i in 0 until count) {
            val a = random.between(0.0, TAU)
            val s = random.between(40.0, 170.0) * world.r / 10
            particles.add(
                Particle(
                    kind, x, y, cos(a) * s, sin(a) * s,
                    gravity = 50.0,
                    life = random.between(0.6, 1.2),
                    max = 1.2,
                    color = colors[i % colors.size],
                ),
            )
        }
    }

    /** Where a speech bubble should point. */
    fun anchorPoint(): Vec {
        val e = egg
        if (e != null) return Vec(e.x, e.y - world.r * 3.4)
        val h = head ?: return Vec(0.0, 0.0)
        return Vec(h.x, h.y - world.r * 2)
    }

    /** True when the dragon is curled up and motionless. */
    val asleep: Boolean
        get() = state == DragonState.SLEEP && sleepPhase == SleepPhase.STILL

    internal fun pearlPosition(): Vec? = pearl?.let { Vec(it.x, it.y) }

    internal fun absFlip(): Double = abs(flipV)
}
