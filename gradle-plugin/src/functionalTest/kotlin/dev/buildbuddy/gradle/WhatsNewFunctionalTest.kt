package dev.buildbuddy.gradle

import org.gradle.testkit.runner.TaskOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * What's New on a real Android app, on AGP 8 and AGP 9. Needs an Android SDK with platform 35;
 * skipped without one. The dialog itself needs a device and is checked by hand.
 */
class WhatsNewFunctionalTest {

    @TempDir
    lateinit var root: File

    private fun app(agp: String, gradle: String?): BuddyTestProject {
        val sdk = androidSdk()
        assumeTrue(sdk != null, "no Android SDK with platforms/android-35")
        return BuddyTestProject(root).apply {
            gradleVersion = gradle
            androidApp(agp, sdk!!)
        }
    }

    /** AGP decides where generated sources go (AGP 8 moves them), so look wherever it put it. */
    private fun generatedJava(project: BuddyTestProject): String =
        project.projectDir.resolve("app/build/generated").walkTopDown()
            .single { it.isFile && it.invariantSeparatorsPath.endsWith("com/example/wn/buildbuddy/BuildBuddyWhatsNew.java") }
            .readText()

    @ParameterizedTest(name = "AGP {0}")
    @MethodSource("versions")
    fun `with the flag off nothing is added`(agp: String, gradle: String?) {
        val project = app(agp, gradle)
        val tasks = project.run(":app:tasks", "--all").output
        assertFalse(tasks.contains("buildbuddyWhatsNew"), "no task without the flag")

        val off = project.file("gradle.properties", "buildbuddy.whatsNew=true\n")
            .run(":app:tasks", "--all", "-Pbuildbuddy.whatsNew=false").output
        assertFalse(off.contains("buildbuddyWhatsNew"), "-P...=false overrides the file")
        assertFalse(project.projectDir.resolve("app/build/generated/buildbuddy").exists())
    }

    @ParameterizedTest(name = "AGP {0}")
    @MethodSource("versions")
    fun `with the flag on the app compiles against the generated class`(agp: String, gradle: String?) {
        val project = app(agp, gradle)
            .file("gradle.properties", "org.gradle.jvmargs=-Xmx2g\nbuildbuddy.whatsNew=true\n")
            .file("app/whatsnew.md", "# 2.4.0\n- Dark mode for settings\n- Fixed \"crash\" on login\n")

        val result = project.run(":app:compileDebugJavaWithJavac", "--configuration-cache")

        assertEquals(TaskOutcome.SUCCESS, result.task(":app:buildbuddyWhatsNewDebug")?.outcome)
        assertEquals(TaskOutcome.SUCCESS, result.task(":app:compileDebugJavaWithJavac")?.outcome)
        assertTrue(result.output.contains("BuildBuddy What's New for 2.4.0, from whatsnew.md:"), result.output)
        assertTrue(result.output.contains("  • Dark mode for settings"))

        val java = generatedJava(project)
        assertTrue(java.contains("""VERSION_NAME = "2.4.0";"""))
        assertTrue(java.contains("VERSION_CODE = 240;"))
        assertTrue(java.contains(""""Fixed \"crash\" on login""""))

        // A configuration cache hit must give the same task graph and still be up to date.
        val again = project.run(":app:compileDebugJavaWithJavac", "--configuration-cache")
        assertTrue(again.output.contains("Configuration cache entry reused"), again.output)
        assertEquals(TaskOutcome.UP_TO_DATE, again.task(":app:buildbuddyWhatsNewDebug")?.outcome)

        // Editing the notes is picked up even on a cache hit.
        project.file("app/whatsnew.md", "- Brand new note\n")
        val edited = project.run(":app:compileDebugJavaWithJavac", "--configuration-cache")
        assertTrue(edited.output.contains("Configuration cache entry reused"))
        assertTrue(generatedJava(project).contains("Brand new note"))
    }

    @ParameterizedTest(name = "AGP {0}")
    @MethodSource("newest")
    fun `without whatsnew md the notes come from feat and fix commits since the last tag`(agp: String, gradle: String?) {
        val project = app(agp, gradle).file("gradle.properties", "buildbuddy.whatsNew=true\n")
        val dir = project.projectDir
        assumeTrue(git(dir, "init", "-q"), "git is not available")
        git(dir, "add", ".")
        commit(dir, "feat: before the tag")
        git(dir, "tag", "v2.3.0")
        commit(dir, "fix(login): crash on rotate")
        commit(dir, "chore: bump things")
        commit(dir, "feat: dark mode")

        val result = project.run(":app:buildbuddyWhatsNewDebug")

        assertTrue(result.output.contains("from commits:"), result.output)
        val java = generatedJava(project)
        assertTrue(java.contains("""ITEMS = { "Dark mode", "Crash on rotate" };"""), java)
    }

    @ParameterizedTest(name = "AGP {0}")
    @MethodSource("newest")
    fun `no notes at all still compiles, and says why`(agp: String, gradle: String?) {
        val project = app(agp, gradle).file("gradle.properties", "buildbuddy.whatsNew=true\n")

        val result = project.run(":app:compileDebugJavaWithJavac")

        assertTrue(result.output.contains("no notes ("), result.output)
        assertTrue(generatedJava(project).contains("ITEMS = {};"))
    }

    private fun commit(dir: File, message: String) {
        dir.resolve("history.txt").appendText("$message\n")
        git(dir, "add", ".")
        git(dir, "-c", "user.name=t", "-c", "user.email=t@example.invalid", "commit", "-q", "-m", message)
    }

    private fun git(dir: File, vararg args: String): Boolean = try {
        val process = ProcessBuilder(listOf("git") + args).directory(dir).redirectErrorStream(true).start()
        process.inputStream.readBytes()
        process.waitFor(60, TimeUnit.SECONDS) && process.exitValue() == 0
    } catch (_: Exception) {
        false
    }

    companion object {
        /** AGP 8 on the Gradle it wants, AGP 9 on the Gradle running this build. */
        @JvmStatic
        fun versions(): List<Arguments> = listOf(
            Arguments.of("8.11.1", "8.14.3"),
            Arguments.of("9.3.1", null),
        )

        @JvmStatic
        fun newest(): List<Arguments> = versions().takeLast(1)

        fun androidSdk(): File? {
            val candidates = listOfNotNull(
                System.getenv("ANDROID_HOME"),
                System.getenv("ANDROID_SDK_ROOT"),
                System.getenv("LOCALAPPDATA")?.let { "$it/Android/Sdk" },
                System.getProperty("user.home")?.let { "$it/Library/Android/sdk" },
                System.getProperty("user.home")?.let { "$it/Android/Sdk" },
            )
            return candidates.map(::File).firstOrNull { it.resolve("platforms/android-35").isDirectory }
        }
    }
}
