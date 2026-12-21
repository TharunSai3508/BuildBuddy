package dev.buildbuddy.studio

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.DumbAwareAction

/*
 * Tools → BuildBuddy. Registered in plugin.xml; each one is a thin shortcut to a place that
 * already exists, so there is nothing here to keep in step with the rest of the plugin.
 */

/** Settings → Tools → BuildBuddy. Works without a project too, e.g. from the welcome screen. */
class OpenBuddySettingsAction : DumbAwareAction() {
    override fun actionPerformed(e: AnActionEvent) {
        ShowSettingsUtil.getInstance().showSettingsDialog(e.project, BuddyConfigurable::class.java)
    }

    override fun getActionUpdateThread() = ActionUpdateThread.BGT
}

/** Opens a tab of the BuildBuddy tool window; needs a project, so hidden without one. */
abstract class OpenBuddyTabAction(private val tab: String) : DumbAwareAction() {
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        BuddyToolWindowFactory.show(project, tab)
    }

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabledAndVisible = e.project != null
    }

    override fun getActionUpdateThread() = ActionUpdateThread.BGT
}

class OpenWrappedAction : OpenBuddyTabAction(BuddyToolWindowFactory.WRAPPED_TAB)

class OpenAchievementsAction : OpenBuddyTabAction(BuddyToolWindowFactory.ACHIEVEMENTS_TAB)
