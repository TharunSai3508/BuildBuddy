plugins {
    // Applied per module; declared here so every module resolves the same version.
    id("org.jetbrains.kotlin.jvm") apply false
}

allprojects {
    group = "dev.buildbuddy"
    version = providers.gradleProperty("buildbuddyVersion").getOrElse("0.1.0")
}

/*
 * Our code runs on someone else's Kotlin stdlib: Gradle's in the build plugin, the IDE's in the
 * IDE plugin. The oldest of each we support bundle Kotlin 1.8 (Gradle 8.1: 1.8.10, IntelliJ 2023.1:
 * 1.8.20), so every module is held to the 1.8 API. Without this the compiler happily emits calls
 * that only exist in a newer stdlib and the failure only shows up on the user's machine.
 */
subprojects {
    plugins.withId("org.jetbrains.kotlin.jvm") {
        extensions.configure<org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension> {
            compilerOptions {
                apiVersion.set(org.jetbrains.kotlin.gradle.dsl.KotlinVersion.KOTLIN_1_8)
            }
        }
    }
}

/**
 * Guards the layering rule from CLAUDE.md: the core modules must stay free of Gradle, Android,
 * IntelliJ, AWT and Compose types, because the Gradle plugin jar is injected into every build on
 * the machine and the pet code has to run unchanged in every host.
 */
val checkCorePurity by tasks.registering {
    group = "verification"
    description = "Fails if a core-* module imports a host-specific type."

    val coreProjects = listOf(
        "core-model", "core-engine", "core-store", "core-render", "core-pet", "core-host",
    )
    val sources = coreProjects.associateWith { name ->
        project(":$name").layout.projectDirectory.dir("src/main/kotlin").asFileTree.matching {
            include("**/*.kt")
        }
    }
    // core-pet legitimately names no host type; AWT only appears in host adapters.
    val banned = listOf(
        "org.gradle.", "com.android.", "com.intellij.", "java.awt.", "javax.swing.",
        "androidx.compose.", "org.jetbrains.skia.",
    )
    inputs.files(sources.values)

    doLast {
        val violations = mutableListOf<String>()
        sources.forEach { (module, tree) ->
            tree.forEach { file ->
                file.readLines().forEachIndexed { index, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("import ")) {
                        banned.firstOrNull { trimmed.removePrefix("import ").startsWith(it) }
                            ?.let { violations += "$module/${file.name}:${index + 1} imports $it" }
                    }
                }
            }
        }
        if (violations.isNotEmpty()) {
            throw GradleException(
                "core modules must stay host-free:\n" + violations.joinToString("\n") { "  $it" }
            )
        }
    }
}

tasks.register("check") {
    group = "verification"
    description = "Runs every module's checks plus the architecture guard."
    dependsOn(checkCorePurity)
    dependsOn(subprojects.map { "${it.path}:check" })
}
