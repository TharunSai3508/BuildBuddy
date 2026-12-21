package dev.buildbuddy.gradle.whatsnew

import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import org.gradle.process.ExecOperations
import java.io.ByteArrayOutputStream
import javax.inject.Inject

/**
 * Commit subjects since the last tag, newest first: `git log <lastTag>..HEAD --pretty=%s`.
 *
 * A [ValueSource] rather than `providers.exec` so that a machine without git, a folder that is
 * not a repository or a repository without tags each just give fewer notes instead of failing
 * the build. It is wired lazily into the task, so it runs only when the task does.
 */
abstract class GitSubjectsSource : ValueSource<List<String>, GitSubjectsSource.Params> {

    interface Params : ValueSourceParameters {
        val workingDir: DirectoryProperty
    }

    @get:Inject
    abstract val exec: ExecOperations

    override fun obtain(): List<String> = try {
        val tag = git("describe", "--tags", "--abbrev=0")?.trim().orEmpty()
        val range = if (tag.isEmpty()) "HEAD" else "$tag..HEAD"
        git("log", range, "--max-count=$MAX_COMMITS", "--pretty=%s")
            ?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }
            .orEmpty()
    } catch (_: Exception) {
        emptyList()
    }

    private fun git(vararg args: String): String? {
        val out = ByteArrayOutputStream()
        val result = exec.exec { spec ->
            spec.workingDir(parameters.workingDir.get().asFile)
            spec.commandLine(listOf("git") + args)
            spec.standardOutput = out
            spec.errorOutput = ByteArrayOutputStream()
            spec.isIgnoreExitValue = true
        }
        return if (result.exitValue == 0) out.toString(Charsets.UTF_8.name()) else null
    }

    private companion object {
        /** Plenty to find eight feat/fix among, without reading a whole history. */
        const val MAX_COMMITS = 200
    }
}
