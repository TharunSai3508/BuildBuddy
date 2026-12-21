import org.jetbrains.changelog.Changelog
import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.changelog")
    id("org.jetbrains.intellij.platform")
}

kotlin {
    jvmToolchain(17)
}

/** The Gradle plugin jar, bundled into the IDE plugin so the installer can copy it out. */
val bundledGradlePlugin: Configuration = configurations.create("bundledGradlePlugin") {
    isCanBeConsumed = false
    isCanBeResolved = true
}

/**
 * The desktop companion and everything it runs on (its own Kotlin stdlib and JNA included): it is
 * a separate process, so none of it shares the IDE's classloader.
 */
val bundledCompanion: Configuration = configurations.create("bundledCompanion") {
    isCanBeConsumed = false
    isCanBeResolved = true
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
    }
}

dependencies {
    bundledCompanion(project(":companion-app"))

    // The Kotlin stdlib is supplied by the IntelliJ Platform at runtime.
    compileOnly(libs.kotlin.stdlib)

    implementation(project(":core-model"))
    implementation(project(":core-engine"))
    implementation(project(":core-store"))
    implementation(project(":core-render"))
    implementation(project(":core-pet"))
    implementation(project(":core-host"))
    implementation(project(":render-java2d"))

    bundledGradlePlugin(project(":gradle-plugin", "archives"))

    testImplementation(libs.junit.jupiter)
    testImplementation(testFixtures(project(":core-model")))
    testRuntimeOnly(libs.junit.platform.launcher)
    testRuntimeOnly(libs.junit4)

    intellijPlatform {
        // Compiled against the OLDEST supported platform, so nothing newer than 2023.1 can slip
        // in. Newer IDEs are checked with verifyPlugin.
        intellijIdeaCommunity("2023.1.7")
        // The Gradle plugin gives us build start/finish events; the terminal gives the overlay
        // a tool window to live over.
        bundledPlugin("com.intellij.gradle")
        bundledPlugin("org.jetbrains.plugins.terminal")
        testFramework(TestFrameworkType.Platform)
    }
}

intellijPlatform {
    // The settings search index can only be built against 2023.3+, and we compile against 2023.1.
    // Without it the settings page is still found by its name, just not by each option's text.
    buildSearchableOptions = false
    // verifyPlugin checks the zip against real IDE builds at both ends of the supported range.
    pluginVerification {
        ides {
            create(org.jetbrains.intellij.platform.gradle.IntelliJPlatformType.IntellijIdeaCommunity, "2023.1.7")
            create(org.jetbrains.intellij.platform.gradle.IntelliJPlatformType.AndroidStudio, "2023.1.1.28")
            create(org.jetbrains.intellij.platform.gradle.IntelliJPlatformType.IntellijIdea, "2026.2.5.1")
        }
    }
    pluginConfiguration {
        name = "BuildBuddy"
        version = project.version.toString()
        ideaVersion {
            sinceBuild = "231"
            untilBuild = provider { null }
        }
        // The release notes come from the root CHANGELOG.md: this version's section if it has
        // one, otherwise [Unreleased].
        changeNotes = provider {
            with(changelog) {
                renderItem(
                    (getOrNull(project.version.toString()) ?: getUnreleased())
                        .withHeader(false)
                        .withEmptySections(false),
                    Changelog.OutputType.HTML,
                )
            }
        }
    }
}

changelog {
    path = rootProject.file("CHANGELOG.md").path
    groups.empty()
}

/**
 * Copies the Gradle plugin jar into the IDE plugin's own resources under a stable name, so
 * BuddyInstaller can find it with a classpath lookup and copy it to ~/.buildbuddy/lib.
 */
val gradlePluginVersion = project.version.toString()

val bundleGradlePlugin = tasks.register<Copy>("bundleGradlePlugin") {
    from(bundledGradlePlugin)
    into(layout.buildDirectory.dir("generated/buddy-resources/buildbuddy"))
    // A local copy: a lambda that reads a script-level val drags the whole script object into
    // the configuration cache, which cannot serialise it.
    val jarName = "buildbuddy-gradle-$gradlePluginVersion.jar"
    rename { jarName }
}

sourceSets.main {
    resources.srcDir(layout.buildDirectory.dir("generated/buddy-resources"))
}

tasks.named("processResources") {
    dependsOn(bundleGradlePlugin)
}

/** The installer needs to know which version it is shipping without parsing a file name. */
val writeVersionResource = tasks.register("writeVersionResource") {
    val outputDir = layout.buildDirectory.dir("generated/buddy-resources/buildbuddy")
    val version = gradlePluginVersion
    outputs.dir(outputDir)
    doLast {
        val file = outputDir.get().asFile.resolve("gradle-plugin-version.txt")
        file.parentFile.mkdirs()
        file.writeText(version)
    }
}

tasks.named("processResources") {
    dependsOn(writeVersionResource)
}

tasks.test {
    useJUnitPlatform()
    // The overlay tests paint into images, never onto a screen.
    systemProperty("java.awt.headless", "true")
}

// The companion goes next to the plugin's lib/ folder, where CompanionLauncher looks for it.
tasks.named<org.jetbrains.intellij.platform.gradle.tasks.PrepareSandboxTask>("prepareSandbox") {
    val folder = intellijPlatform.projectName.map { "$it/companion" }
    from(bundledCompanion) { into(folder) }
}
