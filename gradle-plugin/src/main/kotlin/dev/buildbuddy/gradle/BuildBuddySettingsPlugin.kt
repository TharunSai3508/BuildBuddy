package dev.buildbuddy.gradle

import dev.buildbuddy.gradle.collect.BuddyCollector
import dev.buildbuddy.gradle.collect.RecordBuildAction
import dev.buildbuddy.gradle.whatsnew.WhatsNewWiring
import dev.buildbuddy.gradle.wrapped.BuildBuddyWrappedTask
import dev.buildbuddy.store.BuddyPaths
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.flow.FlowProviders
import org.gradle.api.flow.FlowScope
import org.gradle.api.initialization.Settings
import org.gradle.api.logging.Logging
import org.gradle.build.event.BuildEventsListenerRegistry
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject

/**
 * The one plugin every build on the machine gets, applied by a small init script in
 * `$GRADLE_USER_HOME/init.d/`.
 *
 * It must never fail or noticeably slow a build, so `apply` swallows everything and all the real
 * work happens either on a background-ish listener or at the very end through the Flow API.
 */
abstract class BuildBuddySettingsPlugin @Inject constructor(
    private val flowScope: FlowScope,
    private val flowProviders: FlowProviders,
    private val eventsRegistry: BuildEventsListenerRegistry,
) : Plugin<Settings> {

    override fun apply(settings: Settings) {
        try {
            install(settings)
        } catch (t: Throwable) {
            LOG.info("BuildBuddy skipped: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    private fun install(settings: Settings) {
        // buildSrc and included builds evaluate settings too. Without this check a single build
        // would be counted several times.
        if (settings.gradle.parent != null) {
            LOG.info("BuildBuddy: not the root build, skipping")
            return
        }
        // What's New is part of the app's build, not of BuildBuddy's record keeping, so the
        // recording kill switches do not apply to it: an app that calls BuildBuddyWhatsNew must
        // keep compiling. Only its own flag decides.
        if (BuddyEnvironment.whatsNewEnabled(settings)) {
            settings.gradle.beforeProject { project ->
                project.pluginManager.withPlugin("com.android.application") {
                    WhatsNewWiring.apply(project)
                }
            }
        }

        if (BuddyEnvironment.isDisabled(settings)) {
            LOG.info("BuildBuddy: disabled for this build")
            return
        }

        // The init script applies us from `beforeSettings`, so the settings script has not run
        // yet and the root project still carries its directory name. Waiting is the only way to
        // record the name the developer actually chose.
        settings.gradle.settingsEvaluated { evaluated ->
            try {
                register(evaluated)
            } catch (t: Throwable) {
                LOG.info("BuildBuddy skipped: ${t.javaClass.simpleName}: ${t.message}")
            }
        }
    }

    private fun register(settings: Settings) {
        val homeDir = BuddyEnvironment.homeDir(settings).get()
        val rootDir = settings.rootDir
        val projectKey = BuddyPaths.projectKey(rootDir.toPath())
        val projectName = settings.rootProject.name

        val collector = settings.gradle.sharedServices.registerIfAbsent(
            BuddyCollector.NAME,
            BuddyCollector::class.java,
        ) { spec ->
            spec.parameters.homeDir.set(homeDir)
            spec.parameters.projectKey.set(projectKey)
            spec.parameters.projectName.set(projectName)
            spec.parameters.configuredAt.set(System.currentTimeMillis())
        }

        // Gradle creates the collector when the first task finishes, which is when it reads
        // state.json and writes the live entry. Forcing it earlier is tempting but wrong: any
        // file read during configuration becomes a configuration cache input, and state.json
        // changes on every build, so BuildBuddy would invalidate everyone's cache every time.
        // A live entry that appears a few milliseconds into the build is plenty for a feature
        // whose threshold is tens of seconds.
        eventsRegistry.onTaskCompletion(collector)

        val requestedTasks = settings.startParameter.taskNames.toList()
        val gradleVersion = settings.gradle.gradleVersion
        val fromIde = BuddyEnvironment.invokedFromIde(settings).get()

        // Filled in while projects are configured, read lazily: when the configuration is
        // cached, the provider is evaluated as it is stored, after every project has been seen.
        val agpVersion = AtomicReference<String?>(null)
        detectAgp(settings, agpVersion)

        flowScope.always(RecordBuildAction::class.java) { spec ->
            spec.parameters.buildResult.set(flowProviders.buildWorkResult)
            spec.parameters.homeDir.set(homeDir)
            spec.parameters.projectKey.set(projectKey)
            spec.parameters.projectName.set(projectName)
            spec.parameters.requestedTasks.set(requestedTasks)
            spec.parameters.gradleVersion.set(gradleVersion)
            spec.parameters.invokedFromIde.set(fromIde)
            spec.parameters.agpVersion.set(settings.providers.provider { agpVersion.get() })
        }

        settings.gradle.rootProject { project ->
            registerWrappedTask(project, homeDir)
        }
    }

    /**
     * Reads the AGP version from the project's own buildscript classpath, reflectively, so we
     * never need AGP on ours, into [agpVersion] for the record.
     *
     * It must not touch the [BuddyCollector]: getting the service here would create it during
     * configuration, and creating it reads `state.json`, which then becomes a configuration cache
     * input that changes on every build.
     */
    private fun detectAgp(settings: Settings, agpVersion: AtomicReference<String?>) {
        settings.gradle.beforeProject { project ->
            project.pluginManager.withPlugin("com.android.base") {
                runCatching {
                    val type = project.buildscript.classLoader.loadClass("com.android.Version")
                    type.getField("ANDROID_GRADLE_PLUGIN_VERSION").get(null) as? String
                }.getOrNull()?.let { agpVersion.compareAndSet(null, it) }
            }
        }
    }

    private fun registerWrappedTask(project: Project, homeDir: String) {
        val paths = BuddyPaths.at(File(homeDir).toPath())
        project.tasks.register("buildbuddyWrapped", BuildBuddyWrappedTask::class.java) { task ->
            task.group = "reporting"
            task.description = "Builds your Gradle Wrapped card for a month or a year."
            task.homeDir.set(homeDir)
            task.periodText.set(project.providers.gradleProperty("period").orElse(""))
            task.logFiles.setFrom(project.fileTree(paths.home) { tree ->
                tree.include("builds-*.jsonl")
            })
            task.outputDir.set(project.layout.dir(project.provider { paths.wrappedDir.toFile() }))
        }
    }

    companion object {
        private val LOG = Logging.getLogger(BuildBuddySettingsPlugin::class.java)
    }
}
