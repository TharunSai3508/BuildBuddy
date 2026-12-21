package dev.buildbuddy.studio.companion

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.util.SystemInfo
import dev.buildbuddy.host.BuddySnapshot
import dev.buildbuddy.model.BuddyConfig
import dev.buildbuddy.store.BuddyPaths
import dev.buildbuddy.store.CompanionLock
import dev.buildbuddy.studio.BuddySettingsListener
import dev.buildbuddy.studio.BuddyStateListener
import java.nio.file.Paths

/**
 * Starts the desktop companion when the pet should live on the whole screen.
 *
 * Only ever starts it: when the pet moves back into the IDE, or BuildBuddy is turned off, the
 * companion reads that from `config.json` and quits by itself, so it also behaves when it was
 * started some other way (the MSI, at login).
 */
@Service(Service.Level.APP)
class CompanionLauncher {

    private var lastLaunch = 0L

    /** Checks off the EDT, and starts the companion if it is wanted and not already running. */
    fun sync(config: BuddyConfig) {
        if (!CompanionCommand.wanted(config, SystemInfo.isWindows)) return
        ApplicationManager.getApplication().executeOnPooledThread { ensureRunning() }
    }

    @Synchronized
    private fun ensureRunning() {
        try {
            val paths = BuddyPaths.detect()
            if (CompanionLock.isHeld(paths.companionLockFile)) return
            // The companion takes a moment to start and take its lock: do not start two.
            val now = System.currentTimeMillis()
            if (now - lastLaunch < RELAUNCH_GUARD_MS) return
            val ownJar = Paths.get(CompanionLauncher::class.java.protectionDomain.codeSource.location.toURI())
            val dir = CompanionCommand.companionDir(ownJar)
                ?: return LOG.info("BuildBuddy: plugin folder not found, no companion")
            val command = CompanionCommand.build(Paths.get(System.getProperty("java.home")), dir)
                ?: return LOG.info("BuildBuddy: no companion to start in $dir")
            ProcessBuilder(command)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            lastLaunch = now
            LOG.info("BuildBuddy: started the desktop companion")
        } catch (t: Throwable) {
            LOG.info("BuildBuddy: could not start the desktop companion: $t")
        }
    }

    companion object {
        private val LOG = logger<CompanionLauncher>()
        private const val RELAUNCH_GUARD_MS = 10_000L

        fun getInstance(): CompanionLauncher = service()
    }
}

/** Settings changed in the IDE: maybe the pet just moved to the desktop. */
class CompanionSettingsListener : BuddySettingsListener {
    override fun settingsChanged(config: BuddyConfig) = CompanionLauncher.getInstance().sync(config)
}

/** `config.json` changed some other way, or the IDE just read it at start-up. */
class CompanionStateListener : BuddyStateListener {
    override fun stateChanged(snapshot: BuddySnapshot) = CompanionLauncher.getInstance().sync(snapshot.config)
}
