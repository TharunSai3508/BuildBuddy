package dev.buildbuddy.pet.behaviour

import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.pet.PetCanvas
import dev.buildbuddy.pet.PetColor
import dev.buildbuddy.pet.PetMath.TAU
import dev.buildbuddy.pet.PetMath.clamp
import dev.buildbuddy.pet.PetPaint
import dev.buildbuddy.pet.PetRandom
import dev.buildbuddy.pet.PetWorld
import dev.buildbuddy.pet.layer
import dev.buildbuddy.pet.quadruped.LookVector
import dev.buildbuddy.pet.quadruped.PoseBox
import dev.buildbuddy.pet.quadruped.QuadOptions
import dev.buildbuddy.pet.quadruped.QuadPose
import dev.buildbuddy.pet.quadruped.QuadSpecies
import dev.buildbuddy.pet.quadruped.TailMood
import dev.buildbuddy.pet.quadruped.drawQuad
import dev.buildbuddy.pet.shapes.ellipseAt
import dev.buildbuddy.pet.shapes.rect
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Where the pet should look, in world coordinates. Usually the mouse pointer. */
class LookTarget(val x: Double, val y: Double)

/**
 * The cat, dog and panda behaviour: wandering, jumping between platforms, going home and running
 * through the home pose sequence.
 *
 * Ported from the prototype's quad behaviour block. [update] is stepped on a fixed timestep and
 * never draws; [draw] never changes state.
 */
class PetSim(
    val world: PetWorld,
    var species: PetSpecies,
    private val home: HomeAnchor,
    private val platformSource: PlatformSource,
    private val random: PetRandom = PetRandom.system(),
) {

    // ---- what the host tells us about the pet ----

    /** 0..4. Drives [grow], which in turn drives the pet's size and head proportions. */
    var stageIndex: Int = 0

    var sick: Boolean = false
    var sad: Boolean = false
    var reduceMotion: Boolean = false
    var lookAt: LookTarget? = null

    // ---- state ----

    var grow: Double = 0.0
        private set
    var x: Double = 120.0
    var y: Double = 0.0
    var vx: Double = 0.0
    var vy: Double = 0.0
    var dir: Double = 1.0
    var state: PetSimState = PetSimState.PAUSE
        private set
    var stateTime: Double = 1.0
        private set
    var anim: Double = 0.0
        private set
    var alpha: Double = 1.0
        private set
    var rot: Double = 0.0
    var why: GoHomeReason = GoHomeReason.IDLE
        private set

    private var targetX: Double = 0.0
    private var poseIndex: Int = 0
    private var poseTime: Double = 0.0
    private var land: Double = 0.0
    private var after: (() -> Unit)? = null
    private var phase: Double = 0.0
    private var pausePose: QuadPose = QuadPose.STAND
    private var prevPose: QuadPose? = null
    private var lastPose: QuadPose? = null
    private var fade: Double = 1.0
    private var blinkT: Double = 3.0
    private var happyT: Double = 0.0
    private var groom: Boolean = false
    private var groomLen: Double = 0.0
    private var jumpToPlatform: Platform? = null
    private var jumpToX: Double = 0.0
    private var homing: Boolean = false
    private var hopping: Boolean = false
    private var leaping: Boolean = false
    private var platform: Platform? = null
    private var zT: Double = 0.0

    val particles: MutableList<PetParticle> = ArrayList()

    /** Called with a line the pet wants to say. */
    var onSay: ((String) -> Unit)? = null

    /** Called the first time the pet settles into its home, for the Homebody achievement. */
    var onEnteredHome: (() -> Unit)? = null

    private val floor = Platform(0.0, 0.0, 0.0, floor = true)

    private val profile: PetProfile get() = PetProfile.of(species)

    private val quadSpecies: QuadSpecies
        get() = when (species) {
            PetSpecies.DOG -> QuadSpecies.DOG
            PetSpecies.PANDA -> QuadSpecies.PANDA
            else -> QuadSpecies.CAT
        }

    /** The pet's drawing unit at the current size. */
    fun unit(): Double = profile.u * world.scale * (0.58 + 0.54 * grow)

    private fun floorPlatform(): Platform {
        floor.top = world.floorY
        floor.left = 0.0
        floor.right = world.width
        return floor
    }

    private fun allPlatforms(): List<Platform> = buildList {
        add(floorPlatform())
        addAll(platformSource.platforms())
    }

    private fun refresh(p: Platform?): Boolean {
        if (p == null || p.floor) {
            floorPlatform()
            return true
        }
        return platformSource.refresh(p)
    }

    private fun groundY(): Double = platform?.top ?: world.floorY

    private fun say(line: String) {
        onSay?.invoke(line)
    }

    fun setState(s: PetSimState, time: Double? = null) {
        state = s
        stateTime = time ?: random.between(1.5, 4.0)
        groom = false
    }

    /** True when the pet is inside its home (or walking in through the door). */
    fun atHome(): Boolean = state == PetSimState.HOME || state == PetSimState.ENTER

    /** True when the pet has reached the sleeping pose at home. */
    fun asleep(): Boolean =
        state == PetSimState.HOME && profile.sequence.getOrNull(poseIndex) == QuadPose.SLEEP

    private fun wanderTarget() {
        val pl = platform ?: floorPlatform()
        jumpToPlatform = null
        if (!sad && !sick && random.chance(0.6)) {
            val here = platform
            val candidates = allPlatforms().filter { p ->
                val sameAsHere = here != null &&
                    ((p.floor && here.floor) || (p.key != null && p.key == here.key))
                !sameAsHere && abs(p.top - y) < 520 && p.right - p.left > 60
            }
            if (candidates.isNotEmpty()) {
                val p = random.pick(candidates)
                val lx = clamp(x + random.between(-220.0, 220.0), p.left + 30, p.right - 30)
                jumpToPlatform = p
                jumpToX = lx
                targetX = clamp(
                    lx + (if (lx > x) -1 else 1) * 110 * world.scale,
                    pl.left + 20,
                    pl.right - 20,
                )
                return
            }
        }
        val box = home.box()
        val lo = if (pl.floor) 50.0 else pl.left + 20
        val hi = if (pl.floor) max(60.0, box.x - box.width / 2 - 50) else pl.right - 20
        targetX = random.between(lo, max(lo + 1, hi))
    }

    private fun startJump(plat: Platform, toX: Double) {
        refresh(plat)
        val g = 1500 * world.scale
        val dx = toX - x
        val dy = plat.top - y
        val tt = clamp(0.38 + hypot(dx, dy) / 1100, 0.42, 0.95)
        vx = dx / tt
        vy = (dy - 0.5 * g * tt * tt) / tt
        jumpToPlatform = null
        platform = null
        dir = if (dx >= 0) 1.0 else -1.0
        hopping = true
        setState(PetSimState.FALL, 3.0)
        leaping = true
        if (random.chance(0.25)) {
            say(
                if (dy < -40) random.pick(listOf("Hup!", "Boing!", "Up we go!")) else "Wheee!",
            )
        }
    }

    private fun choose() {
        if (reduceMotion) {
            setState(PetSimState.PAUSE, 6.0)
            pausePose = QuadPose.STAND
            return
        }
        val r = random.next()
        if (sick || sad) {
            setState(
                if (r < 0.65) PetSimState.PAUSE else PetSimState.WANDER,
                random.between(2.5, 4.5),
            )
            pausePose = QuadPose.REST
            if (state == PetSimState.WANDER) wanderTarget()
            return
        }
        if (r < 0.6) {
            setState(PetSimState.WANDER, random.between(3.0, 7.0))
            wanderTarget()
        } else {
            setState(PetSimState.PAUSE, random.between(2.0, 4.0))
            pausePose = if (random.chance(0.55)) {
                QuadPose.SIT
            } else if (random.chance(0.6)) {
                QuadPose.STAND
            } else {
                QuadPose.REST
            }
            groom = species == PetSpecies.CAT && pausePose == QuadPose.SIT && random.chance(0.6)
            if (groom) stateTime = random.between(3.5, 5.0)
            groomLen = stateTime
        }
    }

    /** Sends the pet home. [quiet] skips the spoken line. */
    fun goHome(reason: GoHomeReason, quiet: Boolean = false) {
        why = reason
        if (state == PetSimState.HOME || state == PetSimState.ENTER || state == PetSimState.HELD) {
            return
        }
        val pl = platform
        val door = home.door()
        if (pl != null && !pl.floor) {
            // hop down to the floor first, then walk to the door
            jumpToPlatform = floorPlatform()
            jumpToX = clamp(door.x - 120 * world.scale, 40.0, world.width - 40)
            targetX = clamp(door.x, pl.left + 20, pl.right - 20)
            homing = true
        } else {
            jumpToPlatform = null
            targetX = door.x
        }
        if (state == PetSimState.FALL || state == PetSimState.LAND) {
            homing = true
            return
        }
        setState(PetSimState.GO_HOME, 99.0)
        if (!quiet) {
            when (reason) {
                GoHomeReason.IDLE -> say("Nap time…")
                GoHomeReason.BUILD -> say("This one'll take a while. Wake me up?")
                GoHomeReason.MANUAL -> say("Going home!")
            }
        }
    }

    /** Brings the pet back out of its home. [then] runs once it is outside. */
    fun wake(message: String? = null, then: (() -> Unit)? = null) {
        if (!atHome()) {
            then?.invoke()
            return
        }
        val d = home.door()
        x = d.x
        y = world.floorY
        platform = floorPlatform()
        alpha = 0.0
        dir = -1.0
        after = then
        setState(PetSimState.EXIT, 0.45)
        say(message ?: profile.wakeText)
    }

    /** A little jump, for the celebration after a green build. */
    fun hop(power: Double) {
        if (reduceMotion) return
        if (state == PetSimState.HELD || state == PetSimState.HOME || state == PetSimState.ENTER) {
            return
        }
        vy = -power * sqrt(world.scale)
        vx = 0.0
        platform = null
        setState(PetSimState.FALL, 2.0)
        hopping = true
    }

    /** Makes the pet look pleased for a couple of seconds. */
    fun beHappy(seconds: Double = 1.6) {
        happyT = seconds
    }

    /** After a red build: a three-second rest, as the prototype's `reactTo` does. */
    fun restAfterFailure() {
        if (state == PetSimState.HELD || atHome()) return
        setState(PetSimState.PAUSE, 3.0)
        pausePose = QuadPose.REST
    }

    /** Cancels a walk home that has not reached the door yet. */
    fun stopGoingHome() {
        if (state == PetSimState.GO_HOME) choose()
    }

    fun startHeld() {
        setState(PetSimState.HELD, 999.0)
    }

    fun releaseHeld(throwVx: Double, throwVy: Double) {
        vx = throwVx
        vy = throwVy
        platform = null
        hopping = false
        leaping = false
        setState(PetSimState.FALL, 3.0)
    }

    fun burst(kind: PetParticleKind, count: Int) {
        val a = anchorPoint()
        for (i in 0 until count) {
            particles.add(
                PetParticle(
                    kind,
                    a.x + random.between(-20.0, 20.0) * world.scale,
                    a.y + random.between(0.0, 16.0),
                    random.between(-50.0, 50.0),
                    random.between(-110.0, -50.0),
                    gravity = if (kind == PetParticleKind.TEAR) 400.0 else 0.0,
                    life = random.between(0.9, 1.4),
                    max = 1.4,
                ),
            )
        }
    }

    fun update(dt: Double) {
        for (i in particles.indices.reversed()) {
            val q = particles[i]
            q.vy += q.gravity * dt
            q.x += q.vx * dt
            q.y += q.vy * dt
            q.life -= dt
            if (q.life <= 0) particles.removeAt(i)
        }
        anim += dt
        happyT = max(0.0, happyT - dt)
        val growTarget = stageIndex / 4.0
        grow += (growTarget - grow) * min(1.0, dt * 1.8)

        blinkT -= dt
        if (blinkT < -0.14) blinkT = random.between(2.5, 5.0)
        if (fade < 1) fade = min(1.0, fade + dt * 5)

        val u = unit()
        val st = state

        if (st in STANDING_STATES && platform != null && !refresh(platform)) {
            // the panel under the pet scrolled away or vanished: fall
            platform = null
            vx = 0.0
            vy = 0.0
            hopping = true
            setState(PetSimState.FALL, 3.0)
        }

        val fy = groundY()
        val speed = profile.speed * world.scale * (if (sick) 0.4 else if (sad) 0.6 else 1.0)
        stateTime -= dt

        when (st) {
            PetSimState.WANDER, PetSimState.GO_HOME, PetSimState.EXIT -> {
                if (st == PetSimState.EXIT) alpha = min(1.0, alpha + dt * 3)
                val fast = if (st == PetSimState.GO_HOME) {
                    if (why == GoHomeReason.BUILD) 2.2 else 1.35
                } else {
                    1.0
                }
                val dx = targetX - x
                if (abs(dx) > 3) {
                    dir = if (dx > 0) 1.0 else -1.0
                    val step = min(abs(dx), speed * fast * dt)
                    x += dir * step
                    phase += step / (u * (if (species == PetSpecies.PANDA) 0.26 else 0.32)) * Math.PI
                } else {
                    val jump = jumpToPlatform
                    if (jump != null) {
                        startJump(jump, jumpToX)
                    } else if (st == PetSimState.GO_HOME) {
                        setState(PetSimState.ENTER, 0.45)
                    } else if (st == PetSimState.EXIT) {
                        alpha = 1.0
                        choose()
                        val a = after
                        after = null
                        a?.invoke()
                    } else {
                        choose()
                    }
                }
                if (state != PetSimState.FALL) y = groundY()
                if (st == PetSimState.WANDER && stateTime <= 0) choose()
                if (st == PetSimState.EXIT && state == PetSimState.EXIT &&
                    stateTime <= -0.1 && abs(dx) <= 3
                ) {
                    choose()
                }
            }

            PetSimState.PAUSE -> {
                y = fy
                if (stateTime <= 0) choose()
            }

            PetSimState.ENTER -> {
                alpha = max(0.0, stateTime / 0.45)
                val d = home.door()
                x += (d.x - x) * min(1.0, dt * 6)
                if (stateTime <= 0) {
                    val p = home.spot()
                    x = p.x
                    y = p.y
                    alpha = 1.0
                    poseIndex = 0
                    poseTime = 0.0
                    fade = 0.0
                    setState(PetSimState.HOME, 1e9)
                    onEnteredHome?.invoke()
                }
            }

            PetSimState.HOME -> {
                val p = home.spot()
                x = p.x
                y = p.y
                poseTime += dt
                val seq = profile.sequence
                if (poseIndex < seq.size - 1 && poseTime > 3.2) {
                    prevPose = seq[poseIndex]
                    poseIndex++
                    poseTime = 0.0
                    fade = 0.0
                }
                if (seq.getOrNull(poseIndex) == QuadPose.SLEEP) {
                    zT -= dt
                    if (zT <= 0) {
                        zT = 1.1
                        particles.add(
                            PetParticle(
                                PetParticleKind.Z,
                                x + p.size * 0.2,
                                y - p.size * 0.75,
                                10.0,
                                -22.0,
                                life = 1.8,
                                max = 1.8,
                            ),
                        )
                    }
                }
            }

            PetSimState.FALL -> {
                val off = if (hopping) 0.0 else u * 1.35
                val prevBottom = y + off
                vy += 1500 * world.scale * dt
                x += vx * dt
                y += vy * dt
                if (x < 30) {
                    x = 30.0
                    vx *= -0.5
                }
                if (x > world.width - 30) {
                    x = world.width - 30
                    vx *= -0.5
                }
                if (y < -u * 2 && vy < 0) vy *= 0.5
                rot *= 1 - dt * 3
                val bottom = y + off
                if (vy > 0) {
                    var hit: Platform? = null
                    allPlatforms().forEach { p ->
                        if (x >= p.left && x <= p.right && prevBottom <= p.top + 2 &&
                            bottom >= p.top && (hit == null || p.top < hit!!.top)
                        ) {
                            hit = p
                        }
                    }
                    if (hit == null && bottom >= world.floorY) hit = floorPlatform()
                    val landed = hit
                    if (landed != null) {
                        platform = landed
                        val ly = landed.top
                        land = min(1.0, vy / (900 * sqrt(world.scale)))
                        y = ly
                        vy = 0.0
                        vx = 0.0
                        rot = 0.0
                        if (land > 0.35) {
                            for (i in 0 until 6) {
                                particles.add(
                                    PetParticle(
                                        PetParticleKind.PUFF,
                                        x + random.between(-20.0, 20.0) * world.scale,
                                        ly - 2,
                                        random.between(-40.0, 40.0),
                                        random.between(-30.0, -8.0),
                                        life = 0.6,
                                        max = 0.6,
                                    ),
                                )
                            }
                        }
                        setState(PetSimState.LAND, 0.25)
                        hopping = false
                        leaping = false
                        fade = 1.0
                    }
                }
            }

            PetSimState.LAND -> {
                if (stateTime <= 0) {
                    if (homing) {
                        homing = false
                        setState(PetSimState.PAUSE, 0.1)
                        goHome(why, quiet = true)
                    } else {
                        choose()
                    }
                }
            }

            PetSimState.HELD -> Unit
        }
    }

    /** The pose the current state draws in. */
    fun currentPose(): QuadPose = when (state) {
        PetSimState.HELD -> QuadPose.HELD
        PetSimState.HOME -> profile.sequence.getOrElse(poseIndex) { QuadPose.SLEEP }
        PetSimState.FALL -> if (leaping) {
            QuadPose.WALK
        } else if (hopping) {
            QuadPose.STAND
        } else {
            QuadPose.HELD
        }
        PetSimState.LAND -> QuadPose.STAND
        PetSimState.WANDER, PetSimState.GO_HOME, PetSimState.EXIT, PetSimState.ENTER ->
            QuadPose.WALK
        PetSimState.PAUSE -> pausePose
    }

    private fun lookVector(): LookVector {
        val target = lookAt ?: return LookVector.CENTRE
        val u = unit()
        val hx = x + dir * u * 0.55
        val hy = y - u * 1.0
        val dx = (target.x - hx) * dir
        val dy = target.y - hy
        val d = hypot(dx, dy).takeIf { it != 0.0 } ?: 1.0
        val k = min(1.0, d / (u * 1.5))
        return LookVector(dx / d * k, dy / d * k)
    }

    private fun groomAmount(pose: QuadPose): Double {
        if (species != PetSpecies.CAT || pose != QuadPose.SIT ||
            state != PetSimState.PAUSE || !groom
        ) {
            return 0.0
        }
        val elapsed = groomLen - stateTime
        val ramp = 0.5
        return clamp(min(elapsed / ramp, stateTime / ramp), 0.0, 1.0)
    }

    /** The drawing options for [pose], ported from the prototype's `poseOpts`. */
    fun poseOptions(pose: QuadPose): QuadOptions {
        val st = state
        val lazy = st == PetSimState.HOME && pose != QuadPose.SLEEP
        val pant = species == PetSpecies.DOG && !sad && !sick &&
            (happyT > 0 || (st == PetSimState.WANDER || pose == QuadPose.SIT) && happyMood)
        return QuadOptions(
            t = anim,
            phase = phase,
            mood = if (happyT > 0) TailMood.HAPPY else if (sad) TailMood.DOWN else TailMood.NEUTRAL,
            eyes = if (blinkT < 0) 0.0 else if (lazy) 0.45 else if (sad || sick) 0.7 else 1.0,
            sad = sad || sick,
            open = happyT > 0.6 || pant,
            flick = max(0.0, sin(anim * 0.7) - 0.95) * 20,
            look = if (st == PetSimState.HOME) LookVector.CENTRE else lookVector(),
            groom = groomAmount(pose),
            sick = sick,
            headScale = 1 + 0.3 * (1 - grow),
            rot = if (st == PetSimState.HELD || (st == PetSimState.FALL && !hopping)) {
                rot
            } else if (st == PetSimState.FALL && leaping) {
                clamp(atan2(vy, abs(vx) + 1) * 0.45, -0.45, 0.45)
            } else {
                0.0
            },
            squash = if (st == PetSimState.LAND) clamp(stateTime / 0.25, 0.0, 1.0) * land else 0.0,
        )
    }

    /** Set by the host from the pet's mood score; only the dog's panting reads it. */
    var happyMood: Boolean = false

    /** Draws the pet, cross-fading when the pose has just changed. */
    fun draw(canvas: PetCanvas) {
        val pose = currentPose()
        val st = state
        val sc = if (st == PetSimState.HOME) home.spot().size else unit()
        val facing = if (st == PetSimState.HOME) -1.0 else dir
        canvas.layer {
            canvas.globalAlpha = alpha
            val previous = prevPose
            if (fade < 1 && previous != null && previous != pose) {
                canvas.globalAlpha = alpha * (1 - fade)
                canvas.drawQuad(
                    quadSpecies, x, y, sc, facing, previous, poseOptions(previous),
                )
                canvas.globalAlpha = alpha * fade
            }
            canvas.drawQuad(quadSpecies, x, y, sc, facing, pose, poseOptions(pose))
        }
        if (pose != lastPose) {
            prevPose = lastPose
            lastPose = pose
            if (fade >= 1 && prevPose != null) fade = 0.0
        }
    }

    /** Where a speech bubble should point. */
    fun anchorPoint(): LookTarget {
        val pose = currentPose()
        val sc = if (state == PetSimState.HOME) home.spot().size else unit()
        if (pose == QuadPose.HELD) return LookTarget(x, y - 10)
        return LookTarget(x, y - PoseBox.height(pose) * sc)
    }

    /** The clickable box around the pet: left, top, width, height. */
    fun boundingBox(): DoubleArray {
        val pose = currentPose()
        val sc = if (state == PetSimState.HOME) home.spot().size else unit()
        val w = PoseBox.width(pose) * sc
        val h = PoseBox.height(pose) * sc
        return doubleArrayOf(x - w / 2, y - h, w, h)
    }

    fun hit(px: Double, py: Double): Boolean {
        val b = boundingBox()
        return px >= b[0] && px <= b[0] + b[2] && py >= b[1] && py <= b[1] + b[3]
    }

    /** Draws the hearts, stars, tears, sleep `z`s and landing puffs. */
    fun drawParticles(canvas: PetCanvas) {
        val k = world.scale
        for (q in particles) {
            val a = clamp(q.life / (if (q.max == 0.0) 1.0 else q.max), 0.0, 1.0)
            canvas.globalAlpha = min(1.0, a * 1.5)
            when (q.kind) {
                PetParticleKind.HEART -> {
                    canvas.fillPaint(PetPaint.Solid(PetColor.hex("#FF4D6D")))
                    val ps = 2.6 * k
                    val path = canvas.newPath()
                    HEART.forEachIndexed { r, row ->
                        row.forEachIndexed { j, ch ->
                            if (ch == 'R') path.rect(q.x + j * ps, q.y + r * ps, ps, ps)
                        }
                    }
                    canvas.fill(path)
                }

                PetParticleKind.STAR -> {
                    canvas.fillPaint(PetPaint.Solid(PetColor.hex("#FFD45A")))
                    val sz = 5 * k * a + 1
                    val path = canvas.newPath()
                    path.moveTo(q.x, q.y - sz)
                    path.lineTo(q.x + sz * 0.3, q.y)
                    path.lineTo(q.x, q.y + sz)
                    path.lineTo(q.x - sz * 0.3, q.y)
                    path.close()
                    path.moveTo(q.x - sz, q.y)
                    path.lineTo(q.x, q.y + sz * 0.3)
                    path.lineTo(q.x + sz, q.y)
                    path.lineTo(q.x, q.y - sz * 0.3)
                    path.close()
                    canvas.fill(path)
                }

                PetParticleKind.TEAR -> {
                    canvas.fillPaint(PetPaint.Solid(PetColor.hex("#5BB8F5")))
                    canvas.fill(canvas.newPath().ellipseAt(q.x, q.y, 2.2 * k, 3.4 * k, 0.0))
                }

                PetParticleKind.Z -> {
                    canvas.fillPaint(PetPaint.Solid(world.ink))
                    canvas.fillText("z", q.x, q.y, (13 * k).roundToInt().toDouble(), bold = true)
                }

                PetParticleKind.PUFF -> {
                    canvas.fillPaint(PetPaint.Solid(PetColor.rgba(200, 200, 210, 0.6)))
                    val r = (3 + 5 * (1 - a)) * k
                    val path = canvas.newPath()
                    path.moveTo(q.x + r, q.y)
                    path.arc(q.x, q.y, r, 0.0, TAU)
                    canvas.fill(path)
                }
            }
        }
        canvas.globalAlpha = 1.0
    }

    private companion object {
        val STANDING_STATES = setOf(
            PetSimState.WANDER,
            PetSimState.GO_HOME,
            PetSimState.PAUSE,
            PetSimState.LAND,
        )

        val HEART = listOf("RR.RR", "RRRRR", ".RRR.", "..R..")
    }
}
