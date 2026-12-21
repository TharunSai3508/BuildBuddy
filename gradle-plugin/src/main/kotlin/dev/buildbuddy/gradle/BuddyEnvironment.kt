package dev.buildbuddy.gradle

import org.gradle.api.initialization.Settings
import org.gradle.api.provider.Provider
import java.io.File

/**
 * The kill switches and the few environment facts the plugin needs, read through Gradle's
 * provider API so the configuration cache stays correct.
 */
internal object BuddyEnvironment {

    const val ENABLED_PROPERTY = "buildbuddy.enabled"
    const val WHATS_NEW_PROPERTY = "buildbuddy.whatsNew"
    const val DISABLED_ENV = "BUILDBUDDY_DISABLED"
    const val CI_ENV = "CI"

    /** `~/.buildbuddy`, or wherever `BUILDBUDDY_HOME` points. */
    fun homeDir(settings: Settings): Provider<String> {
        val override = settings.providers.environmentVariable(BuddyPathsEnv.HOME)
        return override
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .orElse(
                settings.providers.systemProperty("user.home")
                    .map { File(it, ".buildbuddy").absolutePath }
            )
            .map { File(it).absoluteFile.normalize().path }
    }

    /**
     * True when BuildBuddy should stay completely out of the way: on CI, when the kill-switch
     * environment variable is set, or when the project turned it off.
     */
    fun isDisabled(settings: Settings): Boolean {
        val providers = settings.providers
        if (providers.environmentVariable(CI_ENV).isPresent) return true
        if (providers.environmentVariable(DISABLED_ENV).isPresent) return true
        val enabled = providers.gradleProperty(ENABLED_PROPERTY).orNull
        return enabled != null && !enabled.toBoolean()
    }

    /**
     * `buildbuddy.whatsNew=true` in the project's `gradle.properties` (or `-P`). Anything else,
     * including absent, leaves What's New completely inert.
     */
    fun whatsNewEnabled(settings: Settings): Boolean =
        settings.providers.gradleProperty(WHATS_NEW_PROPERTY).orNull?.trim()?.toBoolean() == true

    /**
     * Whether the build came from an IDE. Android Studio and IntelliJ both set `idea.active`
     * on the Gradle daemon, and AGP injects its own marker when Run is pressed.
     */
    fun invokedFromIde(settings: Settings): Provider<Boolean> {
        val providers = settings.providers
        val ideaActive = providers.systemProperty("idea.active").map { it.toBoolean() }
        val injected = providers.gradleProperty("android.injected.invoked.from.ide")
            .map { it.toBoolean() }
        return ideaActive.orElse(injected).orElse(false)
    }
}

/** Kept apart so the constant can be shared with core-store without importing Gradle there. */
internal object BuddyPathsEnv {
    const val HOME = "BUILDBUDDY_HOME"
}
