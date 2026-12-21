package dev.buildbuddy.gradle.whatsnew

import dev.buildbuddy.engine.WhatsNewNotes
import dev.buildbuddy.render.WhatsNewJavaRenderer
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Writes `<namespace>.buildbuddy.BuildBuddyWhatsNew` for one variant.
 *
 * Only gathers inputs and writes the file: choosing the notes is [WhatsNewNotes] and the Java is
 * [WhatsNewJavaRenderer]. It never fails the build. Whatever happens, a class is written (empty
 * when there are no notes, in which case its dialog never shows), because the app's own code
 * calls it and would otherwise stop compiling.
 */
@CacheableTask
abstract class GenerateWhatsNewTask : DefaultTask() {

    /** `whatsnew.md` in the module; may not exist. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val notesFile: ConfigurableFileCollection

    /** `feat:`/`fix:` candidates, newest first; empty when there is no git. */
    @get:Input
    abstract val commitSubjects: ListProperty<String>

    @get:Input
    abstract val namespace: Property<String>

    @get:Input
    @get:Optional
    abstract val versionName: Property<String>

    @get:Input
    @get:Optional
    abstract val versionCode: Property<Int>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val dir = outputDir.get().asFile
        dir.deleteRecursively()
        dir.mkdirs()

        val ns = namespace.get()
        if (!WhatsNewJavaRenderer.isValidPackage(ns)) {
            logger.lifecycle("BuildBuddy What's New: namespace '$ns' is not a Java package, nothing generated")
            return
        }

        val notes = try {
            val curated = notesFile.files.firstOrNull { it.isFile }?.readText()
            WhatsNewNotes.collect(curated, commitSubjects.getOrElse(emptyList()))
        } catch (e: Exception) {
            logger.info("BuildBuddy What's New: could not read the notes: $e")
            WhatsNewNotes.collect(null, null)
        }

        val java = WhatsNewJavaRenderer.render(ns, versionName.orNull, versionCode.orNull, notes.items)
        val file = dir.resolve(WhatsNewJavaRenderer.relativePath(ns))
        file.parentFile.mkdirs()
        file.writeText(java, Charsets.UTF_8)

        // What ships inside the APK must be visible to the developer before it ships.
        val header = "BuildBuddy What's New for ${versionName.orNull ?: "this version"}"
        when (notes.source) {
            WhatsNewNotes.Source.NONE -> logger.lifecycle("$header: no notes (${notes.reason}); the dialog will not show")
            else -> {
                val from = if (notes.source == WhatsNewNotes.Source.CURATED) WhatsNewNotes.NOTES_FILE else "commits"
                logger.lifecycle("$header, from $from:")
                notes.items.forEach { logger.lifecycle("  • $it") }
            }
        }
    }
}
