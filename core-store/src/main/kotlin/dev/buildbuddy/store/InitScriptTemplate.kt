package dev.buildbuddy.store

import java.nio.file.Path

/**
 * The init script that applies BuildBuddy to every build on the machine.
 *
 * One source of truth, shared by the IDE installer and the functional tests, so the thing we
 * test is the thing we ship. It lives in the data layer because its job is to be a file we own
 * in someone else's directory.
 *
 * Groovy rather than Kotlin DSL on purpose: an init script is compiled on every single build,
 * and the Groovy one is noticeably cheaper.
 *
 * The plugin is applied by class, not by id. An init script's `classpath` is not part of the
 * plugin-resolution scope for a settings script, so `apply("dev.buildbuddy.settings")` does not
 * find it; the class on the initscript classloader does.
 */
object InitScriptTemplate {

    const val FILE_NAME = "buildbuddy.gradle"
    const val PLUGIN_CLASS = "dev.buildbuddy.gradle.BuildBuddySettingsPlugin"

    /** Marks the file as ours, so the installer never overwrites somebody else's script. */
    const val MARKER = "managed by BuildBuddy"

    fun render(jarPath: Path): String = render(jarPath.toAbsolutePath().toString())

    fun render(jarPath: String): String {
        // Forward slashes everywhere: Gradle accepts them on Windows and they need no escaping.
        val path = jarPath.replace('\\', '/')
        return """
            // ${InitScriptTemplate.FILE_NAME} - $MARKER for Android Studio.
            // Delete this file, or set BUILDBUDDY_DISABLED=1, to turn BuildBuddy off.
            import $PLUGIN_CLASS

            initscript {
                dependencies {
                    classpath files("$path")
                }
            }

            if (System.getenv("CI") == null && System.getenv("BUILDBUDDY_DISABLED") == null) {
                beforeSettings { settings ->
                    try {
                        settings.pluginManager.apply(BuildBuddySettingsPlugin)
                    } catch (Throwable t) {
                        logger.info("BuildBuddy skipped: " + t.message)
                    }
                }
            }
        """.trimIndent() + "\n"
    }

    /** True when the file was written by us and so is safe to replace or remove. */
    fun isOurs(content: String): Boolean = content.contains(MARKER)
}
