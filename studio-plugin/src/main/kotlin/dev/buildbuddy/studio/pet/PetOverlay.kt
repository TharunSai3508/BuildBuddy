package dev.buildbuddy.studio.pet

import dev.buildbuddy.host.PetSession
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.openapi.wm.WindowManager
import com.intellij.openapi.wm.ex.ToolWindowManagerListener
import dev.buildbuddy.engine.AchievementCatalogue
import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.model.UnlockedAchievement
import dev.buildbuddy.pet.PetWorld
import dev.buildbuddy.pet.behaviour.PetDirector
import dev.buildbuddy.pet.behaviour.PetScene
import dev.buildbuddy.studio.BuddyFiles
import dev.buildbuddy.host.BuddySnapshot
import dev.buildbuddy.studio.BuddyStateListener
import dev.buildbuddy.studio.BuddyStateWatcher
import java.awt.Window
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.HierarchyBoundsListener
import java.awt.event.HierarchyEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.swing.JComponent
import javax.swing.JLayeredPane
import javax.swing.SwingUtilities

/**
 * Puts the pet over the Terminal or Build tool window of one project.
 *
 * The [PetLayer] sits in the frame's layered pane, above the tool window's content and sized to
 * it, so the floor is the bottom of the tool window and the home sits in its bottom-right corner.
 * It follows whichever of the two windows is showing (the active one when both are) and stops
 * animating when neither is, when the frame is not focused, or when the pet lives elsewhere.
 * Only the focused frame animates, so several open projects cost no more than one.
 *
 * Everything here runs on the EDT.
 */
@Service(Service.Level.PROJECT)
class PetOverlay(private val project: Project) : Disposable {

    private val session: PetSession
    private val layer: PetLayer

    private var started = false
    private var target: JComponent? = null
    private var preferred: String? = null
    private var frame: Window? = null

    private val follow = object : ComponentAdapter(), HierarchyBoundsListener {
        override fun componentResized(e: ComponentEvent) = refresh()
        override fun componentMoved(e: ComponentEvent) = refresh()
        override fun componentShown(e: ComponentEvent) = refresh()
        override fun componentHidden(e: ComponentEvent) = refresh()
        override fun ancestorMoved(e: HierarchyEvent) = refresh()
        override fun ancestorResized(e: HierarchyEvent) = refresh()
    }

    private val focus = object : WindowAdapter() {
        override fun windowActivated(e: WindowEvent) = refresh()
        override fun windowDeactivated(e: WindowEvent) = refresh()
    }

    init {
        val scene = PetScene(PetWorld(), PetSpecies.DRAGON)
        val director = PetDirector(scene)
        director.onHomebody = ::saveHomebody
        session = PetSession(director)
        layer = PetLayer(session)
    }

    fun start() {
        if (started) return
        started = true
        ApplicationManager.getApplication().messageBus.connect(this)
            .subscribe(BuddyStateListener.TOPIC, BuddyStateListener { snapshot -> onSnapshot(snapshot) })
        project.messageBus.connect(this).subscribe(
            ToolWindowManagerListener.TOPIC,
            object : ToolWindowManagerListener {
                override fun stateChanged(manager: ToolWindowManager) {
                    manager.activeToolWindowId?.takeIf { it in TOOL_WINDOWS }?.let { preferred = it }
                    refresh()
                }

                override fun toolWindowShown(toolWindow: ToolWindow) {
                    if (toolWindow.id in TOOL_WINDOWS) preferred = toolWindow.id
                    refresh()
                }
            },
        )
        frame = WindowManager.getInstance().getFrame(project)
        frame?.addWindowListener(focus)
        BuddyStateWatcher.getInstance().latest?.let { session.apply(it) }
        refresh()
    }

    private fun onSnapshot(snapshot: BuddySnapshot) {
        ApplicationManager.getApplication().invokeLater({
            guard {
                session.apply(snapshot)
                refresh()
            }
        }, project.disposed)
    }

    private fun pick(): JComponent? {
        val manager = ToolWindowManager.getInstance(project)
        val showing = TOOL_WINDOWS.mapNotNull { manager.getToolWindow(it) }
            .filter { it.isVisible && it.component.isShowing }
        val chosen = showing.firstOrNull { it.id == preferred } ?: showing.firstOrNull()
        return chosen?.component
    }

    /** Re-places the layer over the right tool window and starts or stops the clock. */
    fun refresh() {
        guard { place() }
    }

    private fun place() {
        if (project.isDisposed) return
        val component = pick()
        if (component !== target) {
            target?.removeComponentListener(follow)
            target?.removeHierarchyBoundsListener(follow)
            target = component
            component?.addComponentListener(follow)
            component?.addHierarchyBoundsListener(follow)
        }
        val layered = component?.let { SwingUtilities.getRootPane(it)?.layeredPane }
        if (component == null || layered == null || !session.visible) {
            layer.stop()
            layer.isVisible = false
            return
        }
        if (layer.parent !== layered) {
            layer.parent?.remove(layer)
            attach(layered, layer)
        }
        layer.bounds = SwingUtilities.convertRectangle(component.parent, component.bounds, layered)
        layer.isVisible = true
        if (frame?.isActive == true) layer.start() else layer.stop()
        layer.repaint()
    }

    /** Homebody is earned in the UI, so the UI stores it, in `ui-state.json`. */
    private fun saveHomebody() {
        ApplicationManager.getApplication().executeOnPooledThread {
            guard {
                val id = AchievementCatalogue.HOMEBODY_ID
                BuddyFiles.getInstance().uiState.update { ui ->
                    if (ui.isUnlocked(id)) {
                        ui
                    } else {
                        ui.copy(unlocked = ui.unlocked + UnlockedAchievement(id, System.currentTimeMillis()))
                    }
                }
            }
        }
    }

    private inline fun guard(block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            LOG.info("BuildBuddy pet overlay: ${e.javaClass.simpleName}")
        }
    }

    override fun dispose() {
        layer.stop()
        layer.parent?.let { parent ->
            parent.remove(layer)
            parent.repaint()
        }
        target?.removeComponentListener(follow)
        target?.removeHierarchyBoundsListener(follow)
        frame?.removeWindowListener(focus)
    }

    companion object {
        private val LOG = logger<PetOverlay>()

        /**
         * Puts the pet on the palette layer, above the IDE's panels. The `as Any` matters: from
         * Kotlin, a bare `PALETTE_LAYER` picks `add(Component, int index)`, which treats the
         * layer number as a position among the IDE's own components and hides the pet.
         */
        internal fun attach(layered: JLayeredPane, layer: java.awt.Component) {
            layered.add(layer, JLayeredPane.PALETTE_LAYER as Any, 0)
        }
        /** The ids of the Terminal and Build tool windows. */
        private val TOOL_WINDOWS = listOf("Terminal", "Build")

        fun getInstance(project: Project): PetOverlay = project.service()
    }
}
