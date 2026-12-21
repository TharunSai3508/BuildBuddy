package dev.buildbuddy.companion

import dev.buildbuddy.companion.win32.Win32
import dev.buildbuddy.engine.AchievementCatalogue
import dev.buildbuddy.host.BuddySnapshot
import dev.buildbuddy.host.PetSession
import dev.buildbuddy.model.PetHost
import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.model.UnlockedAchievement
import dev.buildbuddy.pet.BoundsCanvas
import dev.buildbuddy.pet.PetBox
import dev.buildbuddy.pet.PetClock
import dev.buildbuddy.pet.PetRandom
import dev.buildbuddy.pet.PetWorld
import dev.buildbuddy.pet.behaviour.DesktopPlatforms
import dev.buildbuddy.pet.behaviour.GoHomeReason
import dev.buildbuddy.pet.behaviour.PaintPacer
import dev.buildbuddy.pet.behaviour.PetDirector
import dev.buildbuddy.pet.behaviour.PetScene
import dev.buildbuddy.render.java2d.Java2DPetCanvas
import dev.buildbuddy.store.BuddyPaths
import dev.buildbuddy.store.UiStateStore
import java.awt.Cursor
import java.awt.Desktop
import java.awt.GraphicsEnvironment
import java.awt.MouseInfo
import java.awt.Toolkit
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.swing.JOptionPane
import javax.swing.SwingUtilities
import javax.swing.Timer
import kotlin.math.min

/**
 * The pet on the whole screen. Owns the two layer windows, the 60 Hz loop and the platform scan;
 * everything the pet does is decided by the same core code the IDE overlay runs.
 *
 * All Swing and pet state is touched on the EDT only. The window scan runs on its own thread
 * and hands over finished lists.
 */
class Companion(private val paths: BuddyPaths, private val quit: () -> Unit) {

    private val clock = PetClock.system()
    private val random = PetRandom.system()

    private var mapping: ScreenMapping
    private val world: PetWorld

    init {
        val area = workArea()
        mapping = area.first
        // The prototype's whole-screen constants: a bigger pet, further from the edges.
        world = PetWorld(
            width = area.second,
            height = area.third,
            scale = 1.3,
            floorInset = 14.0,
            homeRightInset = 26.0,
            homeBottomInset = 26.0,
            dragonBaseR = 17.0,
        )
    }

    private val platforms = DesktopPlatforms(world)
    private val scene = PetScene(world, PetSpecies.DRAGON, random, clock, platforms)
    private val director = PetDirector(scene, random, clock).apply { onHomebody = ::saveHomebody }
    private val session = PetSession(director, PetHost.DESKTOP) { clock.nowMs() }

    private val home = LayerWindow({ mapping }, director::drawHome)
    private val pet = LayerWindow({ mapping }, director::drawPet)

    private val measureGraphics = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics()
    private val measurer = Java2DPetCanvas(measureGraphics, 1.0, 1.0)
    private val bounds = BoundsCanvas(world.width, world.height) { text, size, bold ->
        measurer.measureText(text, size, bold)
    }

    private val pacer = PaintPacer()
    private val timer = Timer(FRAME_MS) { frame() }.apply { isCoalesce = true }
    private var lastNanos = 0L
    private var pending = 0.0
    private var lastCursor: java.awt.Point? = null
    private var lastAreaCheck = 0L
    private var frames = 0
    private var lastHomePrint = 0L
    private var lastPetPrint = 0L

    private val background = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "BuildBuddy companion windows").apply { isDaemon = true }
    }
    private val feed = StateFeed(paths) { snapshot -> SwingUtilities.invokeLater { onSnapshot(snapshot) } }
    private val tray = Tray(
        sendHome = { SwingUtilities.invokeLater { scene.goHome(GoHomeReason.MANUAL) } },
        callOut = { SwingUtilities.invokeLater { if (scene.atHome()) scene.wake() } },
        settings = ::openSettings,
        quit = { SwingUtilities.invokeLater(::stop) },
    )
    private var started = false

    fun start() {
        wireMouse(home)
        wireMouse(pet)
        tray.install()
        background.scheduleWithFixedDelay(::scanWindows, 0, SCAN_MS, TimeUnit.MILLISECONDS)
        feed.start()
    }

    private fun onSnapshot(snapshot: BuddySnapshot) {
        // Without the IDE plugin there is no config.json, and running the companion is the
        // choice: the pet lives here. With one, it lives where the settings say.
        val effective = if (Files.exists(paths.configFile)) snapshot
        else snapshot.copy(config = snapshot.config.copy(petLives = PetHost.DESKTOP))
        session.apply(effective)
        if (!session.visible) {
            stop()
            return
        }
        if (!started) {
            started = true
            lastNanos = System.nanoTime()
            timer.start()
        }
    }

    // ---- the loop ----

    private fun frame() {
        val now = System.nanoTime()
        val elapsed = min(MAX_CATCH_UP, (now - lastNanos) / 1e9)
        lastNanos = now
        checkWorkArea()
        session.tick()
        pending += elapsed
        while (pending >= STEP) {
            director.step(STEP)
            pending -= STEP
        }
        followCursor()
        if (pacer.shouldPaint(director)) layout()
    }

    /**
     * Sizes each window to what its layer draws this frame, and repaints it only if the drawing
     * changed: a layer whose calls and arguments are the same as last time would paint the same
     * pixels (a home with its pet out, a pet asleep between breaths).
     */
    private fun layout() {
        val h = measure { director.drawHome(it) }
        val homePrint = bounds.fingerprint()
        val p = measure { director.drawPet(it) }
        val petPrint = bounds.fingerprint()
        frames++
        home.show(h, paint = homePrint != lastHomePrint)
        pet.show(p, paint = petPrint != lastPetPrint)
        lastHomePrint = homePrint
        lastPetPrint = petPrint
        if (DEBUG && frames % 120 == 0) System.err.println("home=$h pet=$p world=${world.width}x${world.height} scale=${mapping.scale}")
    }

    private fun measure(draw: (BoundsCanvas) -> Unit): PetBox? {
        bounds.reset()
        draw(bounds)
        return bounds.bounds()?.inflate(PAD)
    }

    /** The eyes follow the mouse anywhere, and the windows take clicks only over the pet. */
    private fun followCursor() {
        val p = MouseInfo.getPointerInfo()?.location ?: return
        val x = mapping.worldX(p.x.toDouble())
        val y = mapping.worldY(p.y.toDouble())
        if (p != lastCursor) {
            lastCursor = p
            director.pointerMove(x, y, System.currentTimeMillis())
        }
        val over = director.hit(x, y)
        home.clickThrough(!over)
        pet.clickThrough(!over)
        val cursor = when (director.cursor) {
            PetDirector.Cursor.POINTER -> Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            PetDirector.Cursor.GRABBING -> Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR)
            PetDirector.Cursor.DEFAULT -> Cursor.getDefaultCursor()
        }
        home.component.cursor = cursor
        pet.component.cursor = cursor
    }

    private fun wireMouse(layer: LayerWindow) {
        val mouse = object : MouseAdapter() {
            private fun x(e: MouseEvent) = mapping.worldX(e.xOnScreen.toDouble())
            private fun y(e: MouseEvent) = mapping.worldY(e.yOnScreen.toDouble())

            override fun mousePressed(e: MouseEvent) {
                if (SwingUtilities.isLeftMouseButton(e)) director.pointerDown(x(e), y(e), e.`when`)
            }

            override fun mouseDragged(e: MouseEvent) = director.pointerMove(x(e), y(e), e.`when`)

            override fun mouseReleased(e: MouseEvent) = director.pointerUp(e.`when`)
        }
        layer.component.addMouseListener(mouse)
        layer.component.addMouseMotionListener(mouse)
    }

    // ---- the desktop ----

    private fun scanWindows() {
        try {
            val m = mapping
            val windows = Win32.windowsFrontToBack().map { f -> m.toWorld(f.handle, f.left, f.top, f.right, f.bottom) }
            platforms.update(windows)
        } catch (_: Throwable) {
            // No platforms this time; the pet still has the floor.
        }
    }

    /** The taskbar moved, auto-hid or the resolution changed: refit the world. */
    private fun checkWorkArea() {
        val now = System.currentTimeMillis()
        if (now - lastAreaCheck < AREA_CHECK_MS) return
        lastAreaCheck = now
        val (m, w, h) = workArea()
        if (m != mapping || w != world.width || h != world.height) {
            mapping = m
            scene.resize(w, h)
        }
    }

    /** The primary monitor's work area: the screen minus the taskbar. */
    private fun workArea(): Triple<ScreenMapping, Double, Double> {
        val gc = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration
        val screen = gc.bounds
        val insets = Toolkit.getDefaultToolkit().getScreenInsets(gc)
        val x = (screen.x + insets.left).toDouble()
        val y = (screen.y + insets.top).toDouble()
        val w = (screen.width - insets.left - insets.right).toDouble()
        val h = (screen.height - insets.top - insets.bottom).toDouble()
        return Triple(ScreenMapping(gc.defaultTransform.scaleX, x, y), w, h)
    }

    // ---- the rest ----

    private fun saveHomebody() {
        background.execute {
            try {
                val id = AchievementCatalogue.HOMEBODY_ID
                UiStateStore(paths).update { ui ->
                    if (ui.isUnlocked(id)) ui
                    else ui.copy(unlocked = ui.unlocked + UnlockedAchievement(id, System.currentTimeMillis()))
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun openSettings() {
        SwingUtilities.invokeLater {
            val file = paths.configFile.toFile()
            val opened = try {
                if (file.isFile && Desktop.isDesktopSupported()) {
                    Desktop.getDesktop().open(file)
                    true
                } else {
                    false
                }
            } catch (_: Exception) {
                false
            }
            if (!opened) {
                JOptionPane.showMessageDialog(
                    null,
                    "Pet settings live in Android Studio: Tools → BuildBuddy → Settings.",
                    "BuildBuddy",
                    JOptionPane.INFORMATION_MESSAGE,
                )
            }
        }
    }

    fun stop() {
        timer.stop()
        feed.stop()
        background.shutdownNow()
        tray.remove()
        home.dispose()
        pet.dispose()
        measureGraphics.dispose()
        quit()
    }

    private companion object {
        val DEBUG = System.getProperty("buildbuddy.debug") != null
        const val STEP = 1.0 / 60
        const val FRAME_MS = 16

        const val MAX_CATCH_UP = 0.25
        const val SCAN_MS = 250L
        const val AREA_CHECK_MS = 2_000L

        /** Anti-aliasing reaches a pixel past the geometry. */
        const val PAD = 3.0
    }
}
