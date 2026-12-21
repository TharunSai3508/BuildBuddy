package dev.buildbuddy.studio

import com.intellij.openapi.application.ApplicationManager
import com.intellij.util.messages.Topic
import dev.buildbuddy.host.BuddySnapshot
import dev.buildbuddy.model.BuddyConfig

/**
 * Told when the user changes the settings, after `config.json` has been written.
 *
 * Delivered on a background thread, like [BuddyStateListener]: Swing work hops to the EDT.
 */
fun interface BuddySettingsListener {
    fun settingsChanged(config: BuddyConfig)

    companion object {
        @JvmField
        val TOPIC: Topic<BuddySettingsListener> =
            Topic.create("BuildBuddy settings", BuddySettingsListener::class.java)

        fun publish(config: BuddyConfig) {
            ApplicationManager.getApplication().messageBus.syncPublisher(TOPIC)
                .settingsChanged(config)
        }
    }
}

/**
 * Told whenever `state.json`, `live.json`, `config.json` or `ui-state.json` changes.
 *
 * Always delivered on a background thread: listeners that touch Swing must hop to the EDT
 * themselves.
 */
fun interface BuddyStateListener {
    fun stateChanged(snapshot: BuddySnapshot)

    companion object {
        @JvmField
        val TOPIC: Topic<BuddyStateListener> =
            Topic.create("BuildBuddy state", BuddyStateListener::class.java)
    }
}
