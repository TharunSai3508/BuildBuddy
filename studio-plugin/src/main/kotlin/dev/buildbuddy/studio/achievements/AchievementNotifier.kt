package dev.buildbuddy.studio.achievements

import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.diagnostic.logger
import dev.buildbuddy.engine.UnlockFeed
import dev.buildbuddy.studio.BuddyPluginSettings
import dev.buildbuddy.host.BuddySnapshot
import dev.buildbuddy.studio.BuddyToolWindowFactory
import dev.buildbuddy.studio.BuddyStateListener

/**
 * A balloon for every achievement the user has not been shown yet, including ones earned in a
 * terminal while the IDE was closed, and Homebody, which the pet earns in the UI.
 *
 * "Shown" is remembered as the unlock time of the newest balloon, in the IDE's own settings,
 * so each badge appears exactly once however many windows are open. Turning achievements off in
 * the settings still moves that mark along, so switching them back on does not replay a backlog.
 */
class AchievementNotifier : BuddyStateListener {

    override fun stateChanged(snapshot: BuddySnapshot) {
        try {
            val settings = BuddyPluginSettings.getInstance()
            val fresh = UnlockFeed.since(
                settings.lastAchievementShownAt,
                snapshot.state.unlocked,
                snapshot.ui.unlocked,
            )
            if (fresh.isEmpty()) return
            settings.lastAchievementShownAt = fresh.last().unlockedAt
            if (!snapshot.config.enabled || !snapshot.config.achievements) return
            show(fresh)
        } catch (e: Throwable) {
            LOG.info("BuildBuddy achievement balloon skipped: ${e.javaClass.simpleName}")
        }
    }

    private fun show(entries: List<UnlockFeed.Entry>) {
        val group = NotificationGroupManager.getInstance().getNotificationGroup(GROUP)
        // A first run can find a long backlog from terminal builds; a wall of balloons helps
        // nobody, so the newest few are shown and the rest are summed up.
        val shown = entries.takeLast(MAX_BALLOONS)
        shown.forEach { entry ->
            val a = entry.achievement
            group.createNotification(
                "${a.icon} Achievement unlocked: ${a.title}",
                a.description,
                NotificationType.INFORMATION,
            ).addAction(allAchievements()).notify(null)
        }
        val rest = entries.size - shown.size
        if (rest > 0) {
            group.createNotification(
                "…and $rest more achievement${if (rest == 1) "" else "s"}",
                entries.dropLast(MAX_BALLOONS).joinToString(", ") { it.achievement.title },
                NotificationType.INFORMATION,
            ).addAction(allAchievements()).notify(null)
        }
    }

    /** The balloon's link to the gallery, in whichever project the user clicked it from. */
    private fun allAchievements(): NotificationAction = NotificationAction.create("All achievements") { event, notification ->
        event.project?.let { BuddyToolWindowFactory.show(it, BuddyToolWindowFactory.ACHIEVEMENTS_TAB) }
        notification.expire()
    }

    private companion object {
        val LOG = logger<AchievementNotifier>()
        const val GROUP = "BuildBuddy"
        const val MAX_BALLOONS = 3
    }
}
