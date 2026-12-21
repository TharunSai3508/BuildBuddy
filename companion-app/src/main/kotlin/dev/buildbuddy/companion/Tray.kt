package dev.buildbuddy.companion

import java.awt.BasicStroke
import java.awt.Color
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.RenderingHints
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.geom.Ellipse2D
import java.awt.image.BufferedImage

/** The tray icon and its menu: Send home, Call out, Pet settings, Quit. */
class Tray(
    private val sendHome: () -> Unit,
    private val callOut: () -> Unit,
    private val settings: () -> Unit,
    private val quit: () -> Unit,
) {
    private var icon: TrayIcon? = null

    fun install() {
        if (!SystemTray.isSupported()) return
        val menu = PopupMenu().apply {
            add(item("Send home", sendHome))
            add(item("Call out", callOut))
            addSeparator()
            add(item("Pet settings…", settings))
            addSeparator()
            add(item("Quit", quit))
        }
        val tray = SystemTray.getSystemTray()
        val size = tray.trayIconSize
        icon = TrayIcon(paw(maxOf(size.width, size.height)), "BuildBuddy", menu).apply {
            isImageAutoSize = true
            addActionListener { callOut() }
        }
        tray.add(icon)
    }

    fun remove() {
        icon?.let { SystemTray.getSystemTray().remove(it) }
        icon = null
    }

    private fun item(label: String, action: () -> Unit) = MenuItem(label).apply { addActionListener { action() } }

    /** The plugin's paw, drawn rather than shipped so it is crisp at any tray size. */
    private fun paw(size: Int): BufferedImage {
        val s = size.coerceAtLeast(16)
        val image = BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB)
        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = Color(0x7C, 0x6B, 0xF2)
        val u = s / 16.0
        g.fill(Ellipse2D.Double(4.5 * u, 7.5 * u, 7.0 * u, 6.5 * u))
        for ((x, y) in listOf(2.0 to 5.0, 5.0 to 2.2, 9.0 to 2.2, 12.0 to 5.0)) {
            g.fill(Ellipse2D.Double((x - 1.6) * u, (y - 1.9) * u, 3.2 * u, 3.8 * u))
        }
        g.stroke = BasicStroke(1f)
        g.dispose()
        return image
    }
}
