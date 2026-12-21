package dev.buildbuddy.studio.wrapped.jcef

import com.intellij.openapi.util.Disposer
import com.intellij.ui.jcef.JBCefApp
import com.intellij.ui.jcef.JBCefBrowser
import dev.buildbuddy.render.WrappedHtmlRenderer
import dev.buildbuddy.studio.wrapped.CardHtml
import dev.buildbuddy.studio.wrapped.CardView
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.handler.CefLoadHandlerAdapter
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.swing.JComponent

/**
 * The card in the IDE's built-in browser. This is the only class that touches JCEF, and it is
 * only created when the JCEF plugin is present ([CardView.create]), so BuildBuddy still loads in
 * an IDE without it.
 */
class JcefCardView : CardView {

    private val browser = JBCefBrowser()

    override val component: JComponent get() = browser.component

    /** The DevTools client arrived in a later JCEF than 2023.1 ships; without it, no image. */
    override val canSaveImage: Boolean get() = DEVTOOLS != null

    override fun show(html: String) {
        browser.loadHTML(CardHtml.fitToPanel(html))
    }

    /**
     * Renders the untouched 1080 × 1350 card with Chromium itself: a hidden off-screen browser
     * loads it and DevTools' `Page.captureScreenshot` returns the PNG. On a HiDPI screen the image
     * comes out at the screen's scale, which only makes it sharper. Call on the EDT.
     */
    override fun saveImage(html: String): CompletableFuture<ByteArray> {
        val result = CompletableFuture<ByteArray>()
        val offscreen = JBCefBrowser.createBuilder().setOffScreenRendering(true).build()
        val w = WrappedHtmlRenderer.CARD_WIDTH
        val h = WrappedHtmlRenderer.CARD_HEIGHT
        offscreen.jbCefClient.addLoadHandler(
            object : CefLoadHandlerAdapter() {
                override fun onLoadEnd(cef: CefBrowser, frame: CefFrame, httpStatusCode: Int) {
                    if (!frame.isMain || result.isDone) return
                    val params = """{"format":"png","captureBeyondViewport":true,""" +
                        """"clip":{"x":0,"y":0,"width":$w,"height":$h,"scale":1}}"""
                    capture(cef, params)
                        .whenComplete { reply: String?, error: Throwable? ->
                            val bytes = reply?.let { CardHtml.screenshotBytes(it) }
                            if (bytes != null) {
                                result.complete(bytes)
                            } else {
                                result.completeExceptionally(error ?: IllegalStateException("no image in reply"))
                            }
                        }
                }
            },
            offscreen.cefBrowser,
        )
        offscreen.cefBrowser.createImmediately()
        offscreen.loadHTML(html)
        result.orTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        result.whenComplete { _, _ -> Disposer.dispose(offscreen) }
        return result
    }

    /**
     * `CefBrowser.getDevToolsClient().executeDevToolsMethod(...)`, called by reflection because
     * BuildBuddy compiles against 2023.1, whose JCEF does not have it yet.
     */
    @Suppress("UNCHECKED_CAST")
    private fun capture(cef: CefBrowser, params: String): CompletableFuture<String> = try {
        val client = DEVTOOLS!!.invoke(cef)
        client.javaClass.getMethod("executeDevToolsMethod", String::class.java, String::class.java)
            .invoke(client, "Page.captureScreenshot", params) as CompletableFuture<String>
    } catch (e: Throwable) {
        CompletableFuture.failedFuture(e)
    }

    override fun dispose() {
        Disposer.dispose(browser)
    }

    companion object {
        private const val TIMEOUT_SECONDS = 20L

        private val DEVTOOLS: java.lang.reflect.Method? =
            runCatching { CefBrowser::class.java.getMethod("getDevToolsClient") }.getOrNull()

        /** Called by name from [CardView.create]. */
        @JvmStatic
        fun supported(): Boolean = JBCefApp.isSupported()
    }
}
