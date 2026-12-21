plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(17)
}

/*
 * What every host that shows the pet shares: reading `~/.buildbuddy` into a snapshot and turning
 * snapshots into the pet's behaviour. Pure Kotlin, like the other core modules, so the IDE
 * overlay and the desktop companion run the very same code.
 */
dependencies {
    implementation(libs.kotlin.stdlib)
    api(project(":core-model"))
    api(project(":core-store"))
    api(project(":core-engine"))
    api(project(":core-pet"))

    testImplementation(testFixtures(project(":core-model")))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}
