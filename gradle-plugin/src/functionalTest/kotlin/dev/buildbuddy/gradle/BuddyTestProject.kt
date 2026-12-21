package dev.buildbuddy.gradle

import dev.buildbuddy.model.BuildRecord
import dev.buildbuddy.store.BuddyPaths
import dev.buildbuddy.store.BuildLogStore
import dev.buildbuddy.store.InitScriptTemplate
import dev.buildbuddy.store.LiveStore
import dev.buildbuddy.store.StateStore
import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import java.io.File

/**
 * A throwaway Gradle project wired up the way a real machine is: the plugin arrives through an
 * init script in a temp `GRADLE_USER_HOME`, and `BUILDBUDDY_HOME` points at a temp folder.
 *
 * Nothing here may touch the developer's real `~/.gradle` or `~/.buildbuddy`.
 */
class BuddyTestProject(root: File) {

    val projectDir: File = root.resolve("project").apply { mkdirs() }
    val buddyHome: File = root.resolve("buddy-home").apply { mkdirs() }

    /**
     * One Gradle home for the whole suite. Per-test homes would re-extract the distribution and
     * leave running daemons holding files that Windows then refuses to delete.
     */
    private val gradleHome: File = SHARED_GRADLE_HOME

    val paths: BuddyPaths = BuddyPaths.at(buddyHome.toPath())

    /** A specific Gradle to run, or null for the one running these tests. */
    var gradleVersion: String? = null

    /**
     * AGP keeps its own files in `~/.android`; point it at a temp folder instead. Its `cache`
     * folder is made up front, as on any machine that has built an app before: AGP 8 checks for
     * it while configuring, so creating it during the first build would cost the second build
     * its configuration cache, through no fault of ours.
     */
    private val androidUserHome: File = root.resolve("android-user-home").apply { resolve("cache").mkdirs() }

    private val initScript: File = root.resolve("init.gradle")

    init {
        val jar = System.getProperty("buildbuddy.plugin.jar")
            ?: error("buildbuddy.plugin.jar system property is missing")
        require(File(jar).isFile) { "the plugin jar under test is missing: $jar" }
        // Exactly the script the IDE installs, so the tests exercise the real thing.
        initScript.writeText(InitScriptTemplate.render(jar))
    }

    fun settings(content: String) = apply {
        projectDir.resolve("settings.gradle").writeText(content)
    }

    fun buildFile(content: String) = apply {
        projectDir.resolve("build.gradle").writeText(content)
    }

    fun file(path: String, content: String) = apply {
        val target = projectDir.resolve(path)
        target.parentFile.mkdirs()
        target.writeText(content)
    }

    /** A plain JVM project with a task that succeeds and one that fails. */
    fun plainJvmProject() = apply {
        settings("rootProject.name = 'demo'")
        buildFile(
            """
            // Captured outside the closure so the fixture itself is configuration-cache safe.
            def workFile = layout.buildDirectory.file('work.txt')
            tasks.register('work') {
                outputs.file(workFile)
                doLast { workFile.get().asFile.text = 'done' }
            }
            tasks.register('explode') {
                doLast { throw new GradleException('boom') }
            }
            tasks.register('slow') {
                doLast { Thread.sleep(1500) }
            }
            """.trimIndent()
        )
    }

    /**
     * A one-module Android app on [agpVersion] whose activity calls BuildBuddyWhatsNew, using the
     * SDK at [sdk]. Framework classes only, so nothing beyond AGP has to be downloaded.
     */
    fun androidApp(agpVersion: String, sdk: File, callsWhatsNew: Boolean = true) = apply {
        val import = if (callsWhatsNew) "import com.example.wn.buildbuddy.BuildBuddyWhatsNew;" else ""
        val call = if (callsWhatsNew) "BuildBuddyWhatsNew.showIfNew(this);" else ""
        settings(
            """
            pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
            dependencyResolutionManagement { repositories { google(); mavenCentral() } }
            rootProject.name = 'wn'
            include ':app'
            """.trimIndent()
        )
        buildFile("plugins { id 'com.android.application' version '$agpVersion' apply false }")
        file("gradle.properties", "org.gradle.jvmargs=-Xmx2g\n")
        file("local.properties", "sdk.dir=" + sdk.absolutePath.replace('\\', '/') + "\n")
        file(
            "app/build.gradle",
            """
            plugins { id 'com.android.application' }
            android {
                namespace = 'com.example.wn'
                compileSdk = 35
                defaultConfig {
                    applicationId = 'com.example.wn'
                    minSdk = 24
                    targetSdk = 35
                    versionCode = 240
                    versionName = '2.4.0'
                }
            }
            """.trimIndent()
        )
        file(
            "app/src/main/AndroidManifest.xml",
            """
            <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                <application>
                    <activity android:name=".MainActivity" android:exported="true"/>
                </application>
            </manifest>
            """.trimIndent()
        )
        file(
            "app/src/main/java/com/example/wn/MainActivity.java",
            """
            package com.example.wn;

            import android.app.Activity;
            import android.os.Bundle;
            $import

            public class MainActivity extends Activity {
                @Override
                protected void onCreate(Bundle state) {
                    super.onCreate(state);
                    $call
                }
            }
            """.trimIndent()
        )
    }

    fun run(vararg arguments: String): BuildResult = runner(arguments.toList()).build()

    fun runAndFail(vararg arguments: String): BuildResult = runner(arguments.toList()).buildAndFail()

    fun runWithEnv(env: Map<String, String>, vararg arguments: String): BuildResult =
        runner(arguments.toList(), env).build()

    private fun runner(
        arguments: List<String>,
        extraEnv: Map<String, String> = emptyMap(),
    ): GradleRunner {
        val environment = HashMap(System.getenv())
        // A real CI machine would otherwise disable the plugin under test.
        environment.remove("CI")
        environment.remove("BUILDBUDDY_DISABLED")
        environment[BuddyPaths.ENV_HOME] = buddyHome.absolutePath
        environment["ANDROID_USER_HOME"] = androidUserHome.absolutePath
        environment.putAll(extraEnv)

        return GradleRunner.create()
            .apply { gradleVersion?.let { withGradleVersion(it) } }
            .withProjectDir(projectDir)
            .withEnvironment(environment)
            .withArguments(
                buildList {
                    add("--init-script")
                    add(initScript.absolutePath)
                    add("--gradle-user-home")
                    add(gradleHome.absolutePath)
                    add("--stacktrace")
                    addAll(arguments)
                }
            )
            .forwardOutput()
    }

    fun records(): List<BuildRecord> = BuildLogStore(paths).readAll()

    fun state() = StateStore(paths).read()

    fun liveBuilds() = LiveStore(paths).read()

    companion object {
        private val SHARED_GRADLE_HOME: File by lazy {
            val fromProperty = System.getProperty("buildbuddy.testkit.home")
            val dir = if (fromProperty != null) File(fromProperty) else
                File(System.getProperty("java.io.tmpdir"), "buildbuddy-testkit")
            dir.mkdirs()
            dir
        }
    }
}
