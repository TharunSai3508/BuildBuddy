package dev.buildbuddy.studio.pet

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.StatusBar
import com.intellij.openapi.wm.StatusBarWidget
import com.intellij.openapi.wm.StatusBarWidgetFactory
import com.intellij.util.Consumer
import dev.buildbuddy.engine.PetEngine
import dev.buildbuddy.render.PetStatusText
import dev.buildbuddy.studio.BuddyConfigurable
import dev.buildbuddy.host.BuddySnapshot
import dev.buildbuddy.studio.BuddyStateListener
import dev.buildbuddy.studio.BuddyStateWatcher
import java.awt.event.MouseEvent
import javax.swing.Icon

class PetStatusBarWidgetFactory : StatusBarWidgetFactory {
    override fun getId(): String = PetStatusBarWidget.ID
    override fun getDisplayName(): String = "BuildBuddy Pet"
    override fun createWidget(project: Project): StatusBarWidget = PetStatusBarWidget(project)
}

/**
 * A small still of the pet in the status bar: the tooltip says how it is doing, a click opens the
 * pet settings. It reads only the latest snapshot, never a file.
 */
class PetStatusBarWidget(private val project: Project) :
    StatusBarWidget, StatusBarWidget.IconPresentation {

    private var statusBar: StatusBar? = null

    @Volatile
    private var snapshot: BuddySnapshot? = BuddyStateWatcher.getInstance().latest

    override fun ID(): String = ID

    override fun install(statusBar: StatusBar) {
        this.statusBar = statusBar
        ApplicationManager.getApplication().messageBus.connect(this)
            .subscribe(
                BuddyStateListener.TOPIC,
                BuddyStateListener { next ->
                    snapshot = next
                    ApplicationManager.getApplication().invokeLater(
                        { this.statusBar?.updateWidget(ID) },
                        project.disposed,
                    )
                },
            )
    }

    override fun getPresentation(): StatusBarWidget.WidgetPresentation = this

    override fun getIcon(): Icon? {
        val config = snapshot?.config ?: return null
        if (!config.enabled) return null
        return PetThumbnail(config.species, ICON_SIZE)
    }

    override fun getTooltipText(): String {
        val s = snapshot ?: return "BuildBuddy"
        val now = System.currentTimeMillis()
        val pet = PetEngine.drift(s.state.pet, now).copy(species = s.config.species)
        val name = s.config.petName.ifBlank { s.config.species.defaultName }
        return PetStatusText.tooltip(pet, name, now)
    }

    override fun getClickConsumer(): Consumer<MouseEvent> = Consumer {
        ShowSettingsUtil.getInstance().showSettingsDialog(project, BuddyConfigurable::class.java)
    }

    override fun dispose() {
        statusBar = null
    }

    companion object {
        const val ID = "BuildBuddyPet"
        private const val ICON_SIZE = 16
    }
}
