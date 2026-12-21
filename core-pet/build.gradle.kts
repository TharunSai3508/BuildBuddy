plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.kotlin.stdlib)
    api(project(":core-model"))

    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
    // Lets `gradlew :core-pet:test -Dbuildbuddy.updateGolden=true` reach the test JVM, which is
    // how the golden records are rewritten after a deliberate change to the pets.
    providers.systemProperty("buildbuddy.updateGolden").orNull?.let {
        systemProperty("buildbuddy.updateGolden", it)
    }
}
