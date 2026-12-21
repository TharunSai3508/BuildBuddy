package dev.buildbuddy.companion

import dev.buildbuddy.store.BuddyPaths
import dev.buildbuddy.store.CompanionLock
import javax.swing.SwingUtilities
import kotlin.system.exitProcess

/**
 * Starts the desktop companion, unless one is already running. Windows only for now: other
 * systems either cannot pass clicks through a window (Wayland) or need their own window scan.
 */
fun main() {
    if (!System.getProperty("os.name").orEmpty().startsWith("Windows")) {
        System.err.println("The BuildBuddy desktop companion runs on Windows only for now.")
        return
    }
    val paths = BuddyPaths.detect()
    val instance = CompanionLock.acquire(paths.companionLockFile) ?: return
    SwingUtilities.invokeLater {
        Companion(paths) {
            instance.release()
            exitProcess(0)
        }.start()
    }
}
