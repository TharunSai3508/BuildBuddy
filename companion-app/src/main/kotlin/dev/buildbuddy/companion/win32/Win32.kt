package dev.buildbuddy.companion.win32

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.platform.win32.WinDef.RECT
import com.sun.jna.platform.win32.WinUser
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.W32APIOptions
import dev.buildbuddy.companion.WindowRules
import java.awt.Window

/**
 * The few Win32 calls the companion needs, through JNA. Every call is defensive: a window can
 * close between being listed and being asked about, and that must never crash the pet.
 */
object Win32 {

    private interface Dwm : StdCallLibrary {
        fun DwmGetWindowAttribute(hwnd: HWND, attribute: Int, value: Pointer, size: Int): Int

        companion object {
            val INSTANCE: Dwm = Native.load("dwmapi", Dwm::class.java, W32APIOptions.DEFAULT_OPTIONS)
        }
    }

    private interface User32Extra : StdCallLibrary {
        fun IsIconic(hwnd: HWND): Boolean

        companion object {
            val INSTANCE: User32Extra = Native.load("user32", User32Extra::class.java, W32APIOptions.DEFAULT_OPTIONS)
        }
    }

    private const val DWMWA_EXTENDED_FRAME_BOUNDS = 9
    private const val DWMWA_CLOAKED = 14

    /** A top-level window that counts as a platform, in physical pixels. */
    data class Frame(val handle: Long, val left: Int, val top: Int, val right: Int, val bottom: Int)

    private val ownPid: Long = ProcessHandle.current().pid()

    /** The visible windows that count, front to back (EnumWindows lists them in z-order). */
    fun windowsFrontToBack(): List<Frame> {
        val user32 = User32.INSTANCE
        val result = ArrayList<Frame>()
        user32.EnumWindows({ hwnd, _ ->
            try {
                if (user32.IsWindowVisible(hwnd)) frame(hwnd)?.let(result::add)
            } catch (_: Throwable) {
                // The window went away while we looked at it.
            }
            true
        }, null)
        return result
    }

    private fun frame(hwnd: HWND): Frame? {
        val user32 = User32.INSTANCE
        val rect = bounds(hwnd) ?: return null
        val title = CharArray(256).let { buf -> String(buf, 0, user32.GetWindowText(hwnd, buf, buf.size)) }
        val className = CharArray(128).let { buf -> String(buf, 0, user32.GetClassName(hwnd, buf, buf.size)) }
        val pid = IntByReference().also { user32.GetWindowThreadProcessId(hwnd, it) }.value.toLong()
        val candidate = WindowRules.Candidate(
            title = title,
            className = className,
            exStyle = user32.GetWindowLong(hwnd, WinUser.GWL_EXSTYLE),
            minimized = User32Extra.INSTANCE.IsIconic(hwnd),
            cloaked = cloaked(hwnd),
            ours = pid == ownPid,
            width = rect.right - rect.left,
            height = rect.bottom - rect.top,
        )
        if (!WindowRules.counts(candidate)) return null
        return Frame(Pointer.nativeValue(hwnd.pointer), rect.left, rect.top, rect.right, rect.bottom)
    }

    /** The frame you see, without the invisible resize borders Windows 10+ adds around it. */
    private fun bounds(hwnd: HWND): RECT? {
        val rect = RECT()
        val ok = try {
            Dwm.INSTANCE.DwmGetWindowAttribute(hwnd, DWMWA_EXTENDED_FRAME_BOUNDS, rect.pointer, rect.size()) == 0
        } catch (_: Throwable) {
            false
        }
        if (ok) {
            rect.read()
            return rect
        }
        return if (User32.INSTANCE.GetWindowRect(hwnd, rect)) rect else null
    }

    private fun cloaked(hwnd: HWND): Boolean = try {
        Memory(4).use { mem ->
            Dwm.INSTANCE.DwmGetWindowAttribute(hwnd, DWMWA_CLOAKED, mem, 4) == 0 && mem.getInt(0) != 0
        }
    } catch (_: Throwable) {
        false
    }

    private fun hwnd(window: Window): HWND? = try {
        Native.getWindowPointer(window)?.let(::HWND)
    } catch (_: Throwable) {
        null
    }

    /**
     * Keeps [window] out of the taskbar and Alt+Tab and from ever taking focus. Call once it is
     * showing.
     */
    fun makeOverlay(window: Window) {
        val hwnd = hwnd(window) ?: return
        val user32 = User32.INSTANCE
        val style = user32.GetWindowLong(hwnd, WinUser.GWL_EXSTYLE)
        user32.SetWindowLong(hwnd, WinUser.GWL_EXSTYLE, style or WindowRules.WS_EX_TOOLWINDOW or WindowRules.WS_EX_NOACTIVATE)
    }

    /** Lets every click through [window] (true) or lets it take the mouse (false). */
    fun setClickThrough(window: Window, through: Boolean) {
        val hwnd = hwnd(window) ?: return
        val user32 = User32.INSTANCE
        val style = user32.GetWindowLong(hwnd, WinUser.GWL_EXSTYLE)
        val wanted = if (through) {
            style or WindowRules.WS_EX_TRANSPARENT or WindowRules.WS_EX_LAYERED
        } else {
            style and WindowRules.WS_EX_TRANSPARENT.inv()
        }
        if (wanted != style) user32.SetWindowLong(hwnd, WinUser.GWL_EXSTYLE, wanted)
    }
}
