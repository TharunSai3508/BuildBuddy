package dev.buildbuddy.gradle

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** Recording on a real Android app, where AGP is in the build. Skipped without an Android SDK. */
class AndroidCollectorFunctionalTest {

    @TempDir
    lateinit var root: File

    @Test
    fun `an Android build keeps its configuration cache and records the AGP version`() {
        val sdk = WhatsNewFunctionalTest.androidSdk()
        assumeTrue(sdk != null, "no Android SDK with platforms/android-35")
        val project = BuddyTestProject(root).androidApp("9.3.1", sdk!!, callsWhatsNew = false)

        // The first build creates state.json and live.json. Nothing may have looked at them while
        // configuring, or the second build would throw the cached configuration away.
        project.run(":app:compileDebugJavaWithJavac", "--configuration-cache")
        val second = project.run(":app:compileDebugJavaWithJavac", "--configuration-cache")
        assertTrue(second.output.contains("Configuration cache entry reused"), second.output)
        val third = project.run(":app:compileDebugJavaWithJavac", "--configuration-cache")
        assertTrue(third.output.contains("Configuration cache entry reused"), third.output)

        val records = project.records()
        assertEquals(3, records.size)
        assertTrue(records.all { it.agpVersion == "9.3.1" }, records.map { it.agpVersion }.toString())
    }
}
