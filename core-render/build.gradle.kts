plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.kotlin.stdlib)
    api(project(":core-model"))

    // The console renderer prints what the engines decided, so presentation needs the domain
    // results as well as the data models. Dependencies still point inward only.
    api(project(":core-engine"))

    testImplementation(testFixtures(project(":core-model")))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}
