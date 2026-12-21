package dev.buildbuddy.studio

import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.logger
import dev.buildbuddy.model.BuddyConfig
import dev.buildbuddy.model.BuddyState
import dev.buildbuddy.model.LiveBuild
import dev.buildbuddy.store.BuddyPaths
import dev.buildbuddy.store.ConfigStore
import dev.buildbuddy.store.InitScriptInstaller
import dev.buildbuddy.store.LiveStore
import dev.buildbuddy.store.StateStore
import dev.buildbuddy.store.UiStateStore

/**
 * One place that knows where BuildBuddy's files are, shared by everything in the IDE plugin.
 *
 * Every read is wrapped: a missing or malformed file gives the defaults rather than an error
 * balloon. The IDE only ever writes `config.json` and `ui-state.json`; the build log, `state.json`
 * and `live.json` belong to Gradle.
 */
@Service(Service.Level.APP)
class BuddyFiles {

    val paths: BuddyPaths = BuddyPaths.detect()
    val gradleUserHome = InitScriptInstaller.detectGradleUserHome()

    val config = ConfigStore(paths)
    val state = StateStore(paths)
    val live = LiveStore(paths)
    val uiState = UiStateStore(paths)

    val installer = InitScriptInstaller(paths, gradleUserHome)

    fun readConfig(): BuddyConfig = guard("config.json", BuddyConfig.DEFAULT) { config.read() }

    fun writeConfig(value: BuddyConfig) {
        guard("config.json", Unit) { config.write(value) }
    }

    fun readState(): BuddyState = guard("state.json", BuddyState()) { state.read() }

    fun readLive(): List<LiveBuild> = guard("live.json", emptyList()) { live.read() }

    private fun <T> guard(what: String, fallback: T, block: () -> T): T = try {
        block()
    } catch (e: Throwable) {
        LOG.info("BuildBuddy could not use $what: ${e.javaClass.simpleName}")
        fallback
    }

    companion object {
        private val LOG = logger<BuddyFiles>()

        fun getInstance(): BuddyFiles = service()
    }
}
