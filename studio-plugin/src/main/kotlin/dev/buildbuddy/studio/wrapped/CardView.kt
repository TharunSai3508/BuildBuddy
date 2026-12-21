package dev.buildbuddy.studio.wrapped

import com.intellij.openapi.Disposable
import com.intellij.openapi.diagnostic.logger
import java.util.concurrent.CompletableFuture
import javax.swing.JComponent

/**
 * Where the Wrapped card is shown. The only implementation is the JCEF one; this interface keeps
 * every JCEF type out of [WrappedPanel], so the panel loads even where JCEF does not.
 */
interface CardView : Disposable {
    val component: JComponent
    val canSaveImage: Boolean
    fun show(html: String)
    fun saveImage(html: String): CompletableFuture<ByteArray>

    companion object {
        private val LOG = logger<CardView>()
        private const val JCEF_VIEW = "dev.buildbuddy.studio.wrapped.jcef.JcefCardView"

        /**
         * The JCEF view when the JCEF plugin is installed and JCEF runs here, else null. Loaded by
         * name so nothing links against JCEF unless it is present.
         */
        fun create(): CardView? = try {
            val type = Class.forName(JCEF_VIEW, true, CardView::class.java.classLoader)
            val supported = type.getMethod("supported").invoke(null) as Boolean
            if (supported) type.getConstructor().newInstance() as CardView else null
        } catch (e: Throwable) {
            LOG.info("BuildBuddy: no built-in browser for Wrapped (${e.javaClass.simpleName})")
            null
        }
    }
}
