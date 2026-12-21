package dev.buildbuddy.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GradlePropertiesFlagTest {

    private val key = "buildbuddy.whatsNew"

    @Test
    fun `turning on appends one line and keeps everything else as it was`() {
        val before = "# mine\norg.gradle.jvmargs=-Xmx2g\nandroid.useAndroidX=true\n"
        val after = GradlePropertiesFlag.set(before, key, true)
        assertEquals(before + "buildbuddy.whatsNew=true\n", after)
        assertTrue(GradlePropertiesFlag.isOn(after, key))
    }

    @Test
    fun `turning on a file without a final newline does not glue lines together`() {
        assertEquals("a=1\nbuildbuddy.whatsNew=true\n", GradlePropertiesFlag.set("a=1", key, true))
        assertEquals("buildbuddy.whatsNew=true\n", GradlePropertiesFlag.set("", key, true))
    }

    @Test
    fun `turning off removes only our line, whatever its spacing or value`() {
        val text = "a=1\nbuildbuddy.whatsNew = true\nb=2\n"
        assertEquals("a=1\nb=2\n", GradlePropertiesFlag.set(text, key, false))
        assertEquals("a=1\n", GradlePropertiesFlag.set("a=1\nbuildbuddy.whatsNew:false\n", key, false))
    }

    @Test
    fun `an existing false is flipped in place, and on twice is still one line`() {
        val text = "a=1\nbuildbuddy.whatsNew=false\nb=2\n"
        assertEquals("a=1\nbuildbuddy.whatsNew=true\nb=2\n", GradlePropertiesFlag.set(text, key, true))
        val once = GradlePropertiesFlag.set("a=1\n", key, true)
        assertEquals(once, GradlePropertiesFlag.set(once, key, true))
    }

    @Test
    fun `comments, look-alike keys and Windows line endings are respected`() {
        val text = "# buildbuddy.whatsNew=true\r\nbuildbuddy.whatsNewer=true\r\n"
        assertFalse(GradlePropertiesFlag.isOn(text, key))
        assertEquals(text + "buildbuddy.whatsNew=true\r\n", GradlePropertiesFlag.set(text, key, true))
        assertEquals(text, GradlePropertiesFlag.set(text, key, false))
    }

    @Test
    fun `is on follows Gradle's reading of the value`() {
        assertTrue(GradlePropertiesFlag.isOn("buildbuddy.whatsNew=TRUE", key))
        assertFalse(GradlePropertiesFlag.isOn("buildbuddy.whatsNew=yes", key))
        assertFalse(GradlePropertiesFlag.isOn("", key))
    }
}
