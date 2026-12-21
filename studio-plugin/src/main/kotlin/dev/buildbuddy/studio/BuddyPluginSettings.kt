package dev.buildbuddy.studio

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service

/**
 * The handful of things the IDE plugin remembers for itself.
 *
 * User settings live in `~/.buildbuddy/config.json`, because every host reads them. These are
 * IDE-only facts — what we have already shown this user — so they belong in the IDE's own
 * storage instead.
 */
@Service(Service.Level.APP)
@State(name = "BuildBuddy", storages = [Storage("buildbuddy.xml")])
class BuddyPluginSettings : PersistentStateComponent<BuddyPluginSettings.Data> {

    class Data {
        /** The welcome notification explains that we wrote an init script; shown once. */
        var welcomeShown: Boolean = false

        /** When the newest achievement balloon we have shown was unlocked. */
        var lastAchievementShownAt: Long = 0

        /** The Wrapped nudge is shown at most once a month. */
        var lastWrappedNudgePeriod: String = ""
    }

    private var data = Data()

    override fun getState(): Data = data

    override fun loadState(state: Data) {
        data = state
    }

    var welcomeShown: Boolean
        get() = data.welcomeShown
        set(value) {
            data.welcomeShown = value
        }

    var lastAchievementShownAt: Long
        get() = data.lastAchievementShownAt
        set(value) {
            data.lastAchievementShownAt = value
        }

    var lastWrappedNudgePeriod: String
        get() = data.lastWrappedNudgePeriod
        set(value) {
            data.lastWrappedNudgePeriod = value
        }

    companion object {
        fun getInstance(): BuddyPluginSettings = service()
    }
}
