package dev.buildbuddy.studio

import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.logger
import dev.buildbuddy.store.InstallOutcome
import dev.buildbuddy.store.InstallResult
import java.io.InputStream

/**
 * Puts the Gradle plugin where every build on this machine will pick it up.
 *
 * The jar travels inside the IDE plugin, so the only thing this class has to do that
 * [dev.buildbuddy.store.InitScriptInstaller] cannot is find it on its own classloader.
 */
@Service(Service.Level.APP)
class BuddyInstaller {

    /** The version of the bundled Gradle plugin, written into the jar at build time. */
    val bundledVersion: String by lazy {
        resource(VERSION_RESOURCE)?.use { it.readBytes().toString(Charsets.UTF_8).trim() }
            .orEmpty()
            .ifEmpty { "unknown" }
    }

    private fun jarResourceName(): String = "$RESOURCE_DIR/buildbuddy-gradle-$bundledVersion.jar"

    private fun resource(name: String): InputStream? =
        javaClass.classLoader.getResourceAsStream(name)

    /**
     * Makes sure the current version is installed. Safe to call on every IDE start: when nothing
     * has changed it reads two file stamps and stops.
     */
    fun ensureInstalled(): InstallResult {
        val files = BuddyFiles.getInstance()
        if (!files.readConfig().enabled) {
            // The user turned BuildBuddy off, which means no init script on their machine.
            files.installer.uninstall()
            return InstallResult(InstallOutcome.UP_TO_DATE)
        }
        val result = files.installer.install(bundledVersion) { resource(jarResourceName()) }
        when (result.outcome) {
            InstallOutcome.INSTALLED, InstallOutcome.UPDATED ->
                LOG.info("BuildBuddy ${result.outcome}: ${result.script}")

            InstallOutcome.FOREIGN_SCRIPT ->
                LOG.info("BuildBuddy left an existing ${result.script} alone")

            InstallOutcome.FAILED ->
                LOG.info("BuildBuddy could not install itself: ${result.error}")

            InstallOutcome.UP_TO_DATE -> Unit
        }
        return result
    }

    /** Takes the init script away again, for "turn off" and for uninstalling the plugin. */
    fun uninstall(removeJars: Boolean = false): Boolean =
        BuddyFiles.getInstance().installer.uninstall(removeJars)

    fun isInstalled(): Boolean = BuddyFiles.getInstance().installer.isInstalled()

    companion object {
        private val LOG = logger<BuddyInstaller>()
        private const val RESOURCE_DIR = "buildbuddy"
        private const val VERSION_RESOURCE = "$RESOURCE_DIR/gradle-plugin-version.txt"

        fun getInstance(): BuddyInstaller = service()
    }
}
