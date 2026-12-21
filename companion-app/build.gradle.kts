plugins {
    id("org.jetbrains.kotlin.jvm")
    application
}

kotlin {
    jvmToolchain(17)
}

/*
 * The desktop companion: the pet on the whole screen, in its own process. A host like the IDE
 * plugin, so it draws with the same Java2D adapter and runs the same core-host session; the only
 * new parts are its windows, Win32 window edges through JNA, and the tray menu.
 */
dependencies {
    implementation(libs.kotlin.stdlib)
    implementation(project(":core-host"))
    implementation(project(":render-java2d"))
    implementation(libs.jna.platform)

    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.platform.launcher)
}

application {
    mainClass.set("dev.buildbuddy.companion.MainKt")
    applicationName = "buildbuddy-companion"
    // Same flags CompanionCommand uses from the IDE; see decisions.md, Phase 10.
    applicationDefaultJvmArgs = listOf("-XX:TieredStopAtLevel=1", "-Xmx96m", "-Xss512k", "-XX:+UseSerialGC")
}

tasks.test {
    useJUnitPlatform()
    systemProperty("java.awt.headless", "true")
}

// `gradlew :companion-app:run` must never touch the real ~/.buildbuddy unless asked to.
tasks.named<JavaExec>("run") {
    providers.environmentVariable("BUILDBUDDY_HOME").orNull?.let { environment("BUILDBUDDY_HOME", it) }
}

/** Paint benchmark: `-Pargs="run <dir>"` or `-Pargs="compare <dirA> <dirB>"`. Not part of check. */
tasks.register<JavaExec>("paintBench") {
    group = "verification"
    description = "Times the pet's painting off screen and saves frames for pixel comparison."
    mainClass.set("dev.buildbuddy.companion.bench.PaintBenchKt")
    classpath = sourceSets["test"].runtimeClasspath
    jvmArgs("-Djava.awt.headless=true")
    jvmArgs((providers.gradleProperty("jvm").orNull ?: "-XX:TieredStopAtLevel=1").split(" "))
    providers.gradleProperty("jfr").orNull?.let { jvmArgs("-XX:StartFlightRecording=settings=profile,filename=$it") }
    args((providers.gradleProperty("args").orNull ?: "run build/bench").split(" "))
}
