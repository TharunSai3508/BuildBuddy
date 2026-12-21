package dev.buildbuddy.gradle.whatsnew

import org.gradle.api.Action
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.logging.Logging
import org.gradle.api.provider.Provider
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Hooks [GenerateWhatsNewTask] into an Android app through AGP's public variant API
 * (`androidComponents.onVariants`, `variant.sources.java.addGeneratedSourceDirectory`).
 *
 * Every AGP call is reflective. The init script's classloader cannot see the classes AGP was
 * loaded with, so naming an AGP type here would fail at runtime. Only the stable public API is
 * used, by name, and it is the same in AGP 8 and 9.
 */
internal object WhatsNewWiring {

    private val LOG = Logging.getLogger(WhatsNewWiring::class.java)
    const val TASK_PREFIX = "buildbuddyWhatsNew"
    const val NOTES_FILE = "whatsnew.md"

    fun apply(project: Project) {
        try {
            val components = project.extensions.findByName("androidComponents")
                ?: return LOG.info("BuildBuddy What's New: no androidComponents in ${project.path}")
            val selector = call(call(components, "selector"), "all")
            val onVariants = method(components, "onVariants", 2) { it[1] == Action::class.java }
            val callback = Action<Any> { variant -> wireSafely(project, variant) }
            if (onVariants != null) {
                onVariants.invoke(components, selector, callback)
            } else {
                // Only the Kotlin-lambda overload: Gradle's and AGP's kotlin.* are the same classes.
                val lambda: (Any) -> Unit = { callback.execute(it) }
                call(components, "onVariants", selector, lambda)
            }
        } catch (t: Throwable) {
            LOG.info("BuildBuddy What's New skipped in ${project.path}: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    private fun wireSafely(project: Project, variant: Any) {
        try {
            wire(project, variant)
        } catch (t: Throwable) {
            LOG.info("BuildBuddy What's New skipped for a variant: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun wire(project: Project, variant: Any) {
        val name = call(variant, "getName") as String
        val namespace = call(variant, "getNamespace") as Provider<String>
        val output = (call(variant, "getOutputs") as? List<*>)?.firstOrNull()
        val java = call(call(variant, "getSources"), "getJava")
            ?: return LOG.info("BuildBuddy What's New: $name has no Java sources to add to")

        val git = project.providers.of(GitSubjectsSource::class.java) { spec ->
            spec.parameters.workingDir.set(project.layout.projectDirectory)
        }
        val taskName = TASK_PREFIX + name.replaceFirstChar { it.uppercaseChar() }
        val task = project.tasks.register(taskName, GenerateWhatsNewTask::class.java) { t ->
            t.group = "build"
            t.description = "Generates BuildBuddyWhatsNew for the $name variant."
            t.notesFile.from(project.layout.projectDirectory.file(NOTES_FILE))
            t.commitSubjects.set(git)
            t.namespace.set(namespace)
            if (output != null) {
                t.versionName.set(call(output, "getVersionName") as Provider<String>)
                t.versionCode.set(call(output, "getVersionCode") as Provider<Int>)
            }
            t.outputDir.set(project.layout.buildDirectory.dir("generated/buildbuddy/whatsNew/$name"))
        }
        val wiredWith: (Task) -> DirectoryProperty = { (it as GenerateWhatsNewTask).outputDir }
        call(java, "addGeneratedSourceDirectory", task, wiredWith)
    }

    /** Calls the public method [name] taking [args], found on a public type of [target]. */
    private fun call(target: Any?, name: String, vararg args: Any?): Any? {
        requireNotNull(target) { "no receiver for $name" }
        val m = method(target, name, args.size) { types ->
            types.indices.all { i -> args[i] == null || boxed(types[i]).isInstance(args[i]) }
        } ?: throw NoSuchMethodException("${target.javaClass.name}.$name")
        return m.invoke(target, *args)
    }

    /**
     * A public method of a public class or interface that [target] implements. Calling the same
     * method through a non-public implementation class would be refused.
     */
    private fun method(target: Any, name: String, arity: Int, accept: (Array<Class<*>>) -> Boolean): Method? =
        publicTypes(target.javaClass).asSequence()
            .flatMap { it.methods.asSequence() }
            .firstOrNull { it.name == name && it.parameterCount == arity && accept(it.parameterTypes) }

    private fun publicTypes(type: Class<*>): List<Class<*>> {
        val seen = LinkedHashSet<Class<*>>()
        fun visit(c: Class<*>?) {
            if (c == null || !seen.add(c)) return
            visit(c.superclass)
            c.interfaces.forEach(::visit)
        }
        visit(type)
        return seen.filter { Modifier.isPublic(it.modifiers) }
    }

    private fun boxed(type: Class<*>): Class<*> = when (type) {
        Int::class.javaPrimitiveType -> Int::class.javaObjectType
        Boolean::class.javaPrimitiveType -> Boolean::class.javaObjectType
        Long::class.javaPrimitiveType -> Long::class.javaObjectType
        else -> type
    }
}
