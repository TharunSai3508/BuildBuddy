package dev.buildbuddy.studio

import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.ui.content.ContentFactory
import dev.buildbuddy.studio.achievements.AchievementsPanel
import dev.buildbuddy.studio.wrapped.WrappedPanel

/** The BuildBuddy tool window: Wrapped and the achievements gallery. */
class BuddyToolWindowFactory : ToolWindowFactory, DumbAware {

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val factory = ContentFactory.getInstance()

        val wrapped = WrappedPanel(project)
        val wrappedContent = factory.createContent(wrapped, WRAPPED_TAB, false)
        Disposer.register(wrappedContent, wrapped)
        toolWindow.contentManager.addContent(wrappedContent)

        val gallery = AchievementsPanel()
        val galleryContent = factory.createContent(gallery, ACHIEVEMENTS_TAB, false)
        Disposer.register(galleryContent, gallery)
        toolWindow.contentManager.addContent(galleryContent)

        // The gear in the title bar is the same action as Tools → BuildBuddy → Settings….
        ActionManager.getInstance().getAction(SETTINGS_ACTION)?.let { toolWindow.setTitleActions(listOf(it)) }
    }

    companion object {
        const val ID = "BuildBuddy"
        const val WRAPPED_TAB = "Wrapped"
        const val ACHIEVEMENTS_TAB = "Achievements"
        private const val SETTINGS_ACTION = "BuildBuddy.OpenSettings"

        /** Opens the tool window on the given tab. */
        fun show(project: Project, tab: String) {
            val window = ToolWindowManager.getInstance(project).getToolWindow(ID) ?: return
            window.show {
                window.contentManager.findContent(tab)?.let { window.contentManager.setSelectedContent(it) }
            }
        }
    }
}
