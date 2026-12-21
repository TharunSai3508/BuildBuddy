package dev.buildbuddy.studio

import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.Project
import dev.buildbuddy.store.InstallOutcome
import dev.buildbuddy.store.InstallResult
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Tells the user, once, that we changed their machine's Gradle setup.
 *
 * Installing an init script affects every build on the machine, including ones started from a
 * terminal. That is the point of BuildBuddy, but it is not something to do quietly, so the first
 * run says what happened and offers to undo it in one click.
 */
object WelcomeNotifier {

    private const val GROUP = "BuildBuddy"

    /** Install problems are reported once per IDE session, not once per project opened. */
    private val warned = AtomicBoolean(false)

    fun showIfFirstRun(project: Project, result: InstallResult) {
        val settings = BuddyPluginSettings.getInstance()
        val problem = result.outcome == InstallOutcome.FOREIGN_SCRIPT ||
            result.outcome == InstallOutcome.FAILED
        if (problem && !warned.compareAndSet(false, true)) return
        if (result.outcome == InstallOutcome.FOREIGN_SCRIPT) {
            notify(
                project,
                "BuildBuddy left your init script alone",
                "There is already a ${result.script?.fileName} in your Gradle home that " +
                    "BuildBuddy did not write, so nothing was changed. Rename or remove it and " +
                    "restart the IDE to let BuildBuddy install itself.",
                NotificationType.WARNING,
            )
            return
        }
        if (result.outcome == InstallOutcome.FAILED) {
            notify(
                project,
                "BuildBuddy could not install itself",
                "Builds will carry on exactly as before. ${result.error.orEmpty()}",
                NotificationType.WARNING,
            )
            return
        }
        if (settings.welcomeShown || !result.changedSomething) return
        settings.welcomeShown = true

        val notification = NotificationGroupManager.getInstance()
            .getNotificationGroup(GROUP)
            .createNotification(
                "BuildBuddy is watching your builds",
                "A Gradle init script was added at ${result.script}, so every project on this " +
                    "machine gets a pet, achievements and Wrapped — from the IDE and from a " +
                    "terminal. Everything stays on your computer; nothing is sent anywhere.",
                NotificationType.INFORMATION,
            )
        notification.addAction(
            NotificationAction.createSimple("Open settings") {
                ShowSettingsUtil.getInstance().showSettingsDialog(project, BuddyConfigurable::class.java)
            },
        )
        notification.addAction(
            NotificationAction.createSimple("Turn off") {
                notification.expire()
                // Disk work stays off the EDT; the confirmation follows once it is done.
                ApplicationManager.getApplication().executeOnPooledThread {
                    val files = BuddyFiles.getInstance()
                    val config = files.readConfig().copy(enabled = false)
                    files.writeConfig(config)
                    BuddyInstaller.getInstance().uninstall()
                    BuddySettingsListener.publish(config)
                    notify(
                        project,
                        "BuildBuddy is off",
                        "The init script was removed. Turn it back on in Settings | Tools | BuildBuddy.",
                        NotificationType.INFORMATION,
                    )
                }
            },
        )
        notification.notify(project)
    }

    fun notify(project: Project?, title: String, body: String, type: NotificationType) {
        NotificationGroupManager.getInstance()
            .getNotificationGroup(GROUP)
            .createNotification(title, body, type)
            .notify(project)
    }
}
