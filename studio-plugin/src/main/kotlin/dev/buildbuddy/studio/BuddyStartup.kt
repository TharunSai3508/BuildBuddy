package dev.buildbuddy.studio

import com.intellij.ide.plugins.DynamicPluginListener
import com.intellij.ide.plugins.IdeaPluginDescriptor
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.extensions.PluginId
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity
import dev.buildbuddy.studio.pet.PetOverlay

/**
 * Installs the Gradle side on the first project that opens, starts watching `~/.buildbuddy`,
 * and puts the pet over this project's Terminal and Build windows.
 *
 * Everything here is wrapped: BuildBuddy failing to set itself up must never show up as an error
 * in somebody's IDE, let alone stop a project from opening.
 */
class BuddyStartup : ProjectActivity {

    override suspend fun execute(project: Project) {
        try {
            val result = BuddyInstaller.getInstance().ensureInstalled()
            WelcomeNotifier.showIfFirstRun(project, result)
            BuddyStateWatcher.getInstance().start()
            ApplicationManager.getApplication().invokeLater({
                try {
                    PetOverlay.getInstance(project).start()
                } catch (e: Throwable) {
                    LOG.info("BuildBuddy pet skipped: ${e.javaClass.simpleName}")
                }
            }, project.disposed)
        } catch (e: Throwable) {
            LOG.info("BuildBuddy start-up skipped: ${e.javaClass.simpleName}")
        }
    }

    private companion object {
        val LOG = logger<BuddyStartup>()
    }
}

/**
 * Takes the init script away when the plugin is disabled or uninstalled.
 *
 * BuildBuddy's whole install footprint outside its own folder is one file, and leaving it behind
 * would keep loading a jar from a plugin that is no longer there.
 */
class BuddyUninstallListener : DynamicPluginListener {

    override fun beforePluginUnload(pluginDescriptor: IdeaPluginDescriptor, isUpdate: Boolean) {
        if (isUpdate || pluginDescriptor.pluginId != PLUGIN_ID) return
        try {
            // The jars stay: a terminal build may be using one right now, and ~/.buildbuddy is
            // the user's data, not ours to clear out.
            BuddyInstaller.getInstance().uninstall(removeJars = false)
        } catch (e: Throwable) {
            LOG.info("BuildBuddy could not remove its init script: ${e.javaClass.simpleName}")
        }
    }

    private companion object {
        val LOG = logger<BuddyUninstallListener>()
        val PLUGIN_ID: PluginId = PluginId.getId("dev.buildbuddy.studio")
    }
}
