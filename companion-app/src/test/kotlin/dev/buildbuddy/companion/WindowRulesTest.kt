package dev.buildbuddy.companion

import dev.buildbuddy.companion.WindowRules.Candidate
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WindowRulesTest {

    private fun window(
        title: String = "Notes - Notepad",
        className: String = "Notepad",
        exStyle: Int = 0,
        minimized: Boolean = false,
        cloaked: Boolean = false,
        ours: Boolean = false,
        width: Int = 800,
        height: Int = 600,
    ) = Candidate(title, className, exStyle, minimized, cloaked, ours, width, height)

    @Test
    fun `an ordinary app window is a platform`() = assertTrue(WindowRules.counts(window()))

    @Test
    fun `hidden kinds of window are not`() {
        assertFalse(WindowRules.counts(window(minimized = true)), "minimised")
        assertFalse(WindowRules.counts(window(cloaked = true)), "on another virtual desktop, or a suspended UWP app")
        assertFalse(WindowRules.counts(window(ours = true)), "the companion's own windows")
        assertFalse(WindowRules.counts(window(title = "")), "untitled helper windows")
        assertFalse(WindowRules.counts(window(exStyle = WindowRules.WS_EX_TOOLWINDOW)), "tool windows and tooltips")
        assertFalse(WindowRules.counts(window(exStyle = WindowRules.WS_EX_TRANSPARENT or WindowRules.WS_EX_LAYERED)), "click-through overlays")
        assertFalse(WindowRules.counts(window(width = 50, height = 30)), "tiny")
    }

    @Test
    fun `the desktop and the taskbar are not windows to stand on`() {
        for (shell in listOf("Progman", "WorkerW", "Shell_TrayWnd", "Shell_SecondaryTrayWnd")) {
            assertFalse(WindowRules.counts(window(className = shell, title = "x")), shell)
        }
    }
}
