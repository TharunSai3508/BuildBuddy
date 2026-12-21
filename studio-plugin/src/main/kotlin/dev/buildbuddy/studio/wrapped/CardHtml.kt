package dev.buildbuddy.studio.wrapped

import dev.buildbuddy.render.WrappedHtmlRenderer
import java.util.Base64

/** The two small text jobs around a Wrapped card in the IDE. */
object CardHtml {

    /**
     * The card is a fixed 1080 × 1350 page, the right shape for a post. In a tool window it has
     * to shrink to the panel, so the preview gets a script that zooms it to fit and keeps
     * fitting as the panel resizes. The saved image is taken from the untouched card.
     */
    fun fitToPanel(html: String): String {
        val w = WrappedHtmlRenderer.CARD_WIDTH
        val h = WrappedHtmlRenderer.CARD_HEIGHT
        val script = "<script>(function(){function fit(){var z=Math.min(innerWidth/$w,innerHeight/$h,1);" +
            "document.documentElement.style.zoom=z;}addEventListener('resize',fit);" +
            "addEventListener('DOMContentLoaded',fit);fit();})();</script>"
        val head = html.indexOf("</head>", ignoreCase = true)
        return if (head >= 0) html.substring(0, head) + script + html.substring(head) else script + html
    }

    private val DATA = Regex(""""data"\s*:\s*"([A-Za-z0-9+/=]+)"""")

    /** The PNG inside a DevTools `Page.captureScreenshot` reply, or null. */
    fun screenshotBytes(reply: String): ByteArray? {
        val data = DATA.find(reply)?.groupValues?.get(1) ?: return null
        return try {
            Base64.getDecoder().decode(data)
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
