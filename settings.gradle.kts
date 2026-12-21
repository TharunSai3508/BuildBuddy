import org.jetbrains.intellij.platform.gradle.extensions.intellijPlatform

rootProject.name = "BuildBuddy"

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
    plugins {
        id("org.jetbrains.kotlin.jvm") version "2.2.21"
        id("org.jetbrains.changelog") version "2.5.0"
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    id("org.jetbrains.intellij.platform.settings") version "2.20.1"
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()

        // IntelliJ Platform Gradle Plugin Repositories Extension
        intellijPlatform {
            defaultRepositories()
        }
    }
}

// Domain and presentation: pure Kotlin, no Gradle or IDE types anywhere.
include("core-model")
include("core-engine")
include("core-store")
include("core-render")
include("core-pet")
include("core-host")

// Hosts.
include("render-java2d")
include("gradle-plugin")
include("studio-plugin")
include("companion-app")
