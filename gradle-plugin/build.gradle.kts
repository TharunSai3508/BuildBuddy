import java.util.zip.ZipFile

plugins {
    id("org.jetbrains.kotlin.jvm")
    `java-gradle-plugin`
}

kotlin {
    jvmToolchain(17)
    compilerOptions {
        // The Gradle API we compile against (9.9) carries Kotlin 2.4 metadata, newer than our
        // 2.2 compiler reads. Our own code is still held to the Kotlin 1.8 API (root build), which
        // is what has to run on Gradle 8.1; this flag only lets the compiler read Gradle's jars.
        freeCompilerArgs.add("-Xskip-metadata-version-check")
    }
}

/**
 * Classes that are packed into the plugin jar rather than declared as dependencies.
 *
 * The init script puts exactly one jar on the initscript classpath for every build on this
 * machine, so the core classes have to travel inside it, and nothing third-party may.
 */
val embed: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
}

configurations.compileOnly { extendsFrom(embed) }
configurations.testImplementation { extendsFrom(embed) }

dependencies {
    // Non-transitive on purpose: only our own classes go into the jar. The Kotlin stdlib comes
    // from the Gradle distribution at runtime, so shipping a second copy would be a classpath
    // hazard for every build on the machine.
    embed(project(":core-model")) { isTransitive = false }
    embed(project(":core-engine")) { isTransitive = false }
    embed(project(":core-store")) { isTransitive = false }
    embed(project(":core-render")) { isTransitive = false }

    compileOnly(libs.kotlin.stdlib)
    testImplementation(libs.kotlin.stdlib)

    // Public AGP surface only (androidComponents.onVariants), never the implementation.
    compileOnly(libs.agp.gradle.api)

    testImplementation(testFixtures(project(":core-model")))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

gradlePlugin {
    plugins {
        create("buildbuddySettings") {
            id = "dev.buildbuddy.settings"
            implementationClass = "dev.buildbuddy.gradle.BuildBuddySettingsPlugin"
            displayName = "BuildBuddy"
            description = "Records your builds and keeps a build pet company. Fully local."
        }
    }
}

tasks.jar {
    // The core jars must be built first. `from { ... }` below hides that from Gradle, and once
    // shipped a plugin jar with no engine classes in it: every build then failed to record,
    // silently, because BuildBuddy swallows its own errors.
    dependsOn(embed)
    inputs.files(embed).withNormalizer(ClasspathNormalizer::class.java)
    // Kotlin stdlib is deliberately absent: it comes from the Gradle distribution.
    // No isFile filter: a core jar that is missing must fail this task, not vanish from the jar.
    from({ embed.map { zipTree(it) } }) {
        exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/MANIFEST.MF")
    }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    manifest {
        attributes("Implementation-Title" to "BuildBuddy", "Implementation-Version" to project.version)
    }
    // Belt and braces: every embedded module must actually be in the jar.
    val packages = listOf("gradle", "model", "engine", "store", "render").map { "dev/buildbuddy/$it/" }
    doLast {
        val names = ZipFile(archiveFile.get().asFile).use { zip ->
            zip.entries().asSequence().map { it.name }.toList()
        }
        val missing = packages.filter { p -> names.none { it.startsWith(p) && it.endsWith(".class") } }
        check(missing.isEmpty()) { "The BuildBuddy plugin jar is missing $missing" }
    }
}

// ---- functional tests (Gradle TestKit) ----

val functionalTest: SourceSet by sourceSets.creating

configurations[functionalTest.implementationConfigurationName]
    .extendsFrom(configurations.testImplementation.get())
configurations[functionalTest.runtimeOnlyConfigurationName]
    .extendsFrom(configurations.testRuntimeOnly.get())

dependencies {
    add(functionalTest.implementationConfigurationName, gradleTestKit())
}

gradlePlugin.testSourceSets.add(functionalTest)

/**
 * The init script under test loads exactly one jar, the same way a real install does, so the
 * functional tests exercise the real packaging rather than a synthetic classpath.
 */
val pluginJarPath: String =
    tasks.jar.get().archiveFile.get().asFile.absolutePath

val functionalTestTask = tasks.register<Test>("functionalTest") {
    group = "verification"
    description = "Runs the plugin against real Gradle builds with TestKit."
    testClassesDirs = functionalTest.output.classesDirs
    classpath = functionalTest.runtimeClasspath
    useJUnitPlatform()
    dependsOn(tasks.jar)
    // Resolved eagerly: the archive path is known at configuration time, and a provider here
    // would drag a script reference into the configuration cache.
    systemProperty("buildbuddy.plugin.jar", pluginJarPath)
    // A Gradle home shared by the whole suite: daemons get reused and nothing is left locked.
    systemProperty(
        "buildbuddy.testkit.home",
        layout.buildDirectory.dir("testkit-home").get().asFile.absolutePath,
    )
    shouldRunAfter(tasks.test)
}

tasks.test {
    useJUnitPlatform()
}

tasks.check {
    dependsOn(functionalTestTask)
}
