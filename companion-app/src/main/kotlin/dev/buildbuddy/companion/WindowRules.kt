package dev.buildbuddy.companion

/** Which of the desktop's top-level windows the pet may stand on. */
object WindowRules {

    const val WS_EX_TRANSPARENT = 0x00000020
    const val WS_EX_TOOLWINDOW = 0x00000080
    const val WS_EX_LAYERED = 0x00080000
    const val WS_EX_NOACTIVATE = 0x08000000

    /** The desktop and the taskbars: the floor is the taskbar, not its top edge. */
    private val SHELL = setOf("Progman", "WorkerW", "Shell_TrayWnd", "Shell_SecondaryTrayWnd")

    private const val MIN_SIZE = 80

    /** What Win32 says about one visible top-level window. */
    data class Candidate(
        val title: String,
        val className: String,
        val exStyle: Int,
        val minimized: Boolean,
        /** On another virtual desktop, or a suspended Store app: visible to Win32, not to you. */
        val cloaked: Boolean,
        /** One of the companion's own windows. */
        val ours: Boolean,
        val width: Int,
        val height: Int,
    )

    fun counts(w: Candidate): Boolean = when {
        w.ours || w.minimized || w.cloaked -> false
        w.title.isBlank() -> false
        w.className in SHELL -> false
        w.exStyle and WS_EX_TOOLWINDOW != 0 -> false
        // Click-through overlays (other desktop pets, screen recorders' frames) are not solid.
        w.exStyle and WS_EX_TRANSPARENT != 0 && w.exStyle and WS_EX_LAYERED != 0 -> false
        w.width < MIN_SIZE || w.height < MIN_SIZE -> false
        else -> true
    }
}
