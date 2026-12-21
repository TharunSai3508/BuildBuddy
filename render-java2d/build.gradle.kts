plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.kotlin.stdlib)
    api(project(":core-pet"))

    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
    // The render tests draw into images, never onto a screen.
    systemProperty("java.awt.headless", "true")
}

/**
 * The pet lab: a Swing window that draws any species, pose and stage through the same canvas the
 * IDE overlay uses, so the port can be compared with the prototype by eye.
 */
tasks.register<JavaExec>("runPetLab") {
    group = "application"
    description = "Opens the pet lab window for side-by-side comparison with the prototype."
    mainClass.set("dev.buildbuddy.petlab.PetLabKt")
    classpath = sourceSets["main"].runtimeClasspath
}

/**
 * Writes one PNG per figure into build/pet-reference, with an index page, so the port can be put
 * side by side with docs/prototype/pets.html.
 */
tasks.register<JavaExec>("renderReferences") {
    group = "verification"
    description = "Renders reference PNGs of every pet, pose and home."
    mainClass.set("dev.buildbuddy.petlab.RenderReferencesKt")
    classpath = sourceSets["main"].runtimeClasspath
    args(layout.buildDirectory.dir("pet-reference").get().asFile.absolutePath)
    systemProperty("java.awt.headless", "true")
}
