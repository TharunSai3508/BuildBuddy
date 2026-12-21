package dev.buildbuddy.studio.wrapped

import com.intellij.ide.BrowserUtil
import com.intellij.notification.NotificationType
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.fileChooser.FileChooserFactory
import com.intellij.openapi.fileChooser.FileSaverDescriptor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.io.FileUtil
import com.intellij.ui.SimpleListCellRenderer
import com.intellij.ui.components.JBLabel
import com.intellij.util.ui.JBUI
import dev.buildbuddy.engine.WrappedPeriods
import dev.buildbuddy.model.WrappedPeriod
import dev.buildbuddy.studio.BuddyFiles
import dev.buildbuddy.studio.WelcomeNotifier
import java.awt.BorderLayout
import java.awt.FlowLayout
import java.nio.file.Files
import java.time.LocalDate
import javax.swing.DefaultComboBoxModel
import javax.swing.JButton
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.SwingConstants

/**
 * The Wrapped tab: a period picker, the card, and "Save as image".
 *
 * The card is rendered by the same aggregator and renderer as the Gradle task. The log is read on
 * a pooled thread; the browser is touched on the EDT only. Without JCEF the card opens in the
 * default browser instead, and "Save as image" is unavailable.
 */
class WrappedPanel(private val project: Project) : JPanel(BorderLayout()), Disposable {

    private val periods = ComboBox(DefaultComboBoxModel(WrappedPeriods.choices(LocalDate.now()).toTypedArray()))
    private val save = JButton("Save as Image…")
    private val openInBrowser = JButton("Open in Browser")
    private val status = JBLabel("", SwingConstants.LEFT)
    private val view: CardView? = CardView.create()

    @Volatile
    private var current: WrappedCards.Card? = null

    init {
        periods.renderer = object : SimpleListCellRenderer<WrappedPeriod>() {
            override fun customize(
                list: JList<out WrappedPeriod>,
                value: WrappedPeriod?,
                index: Int,
                selected: Boolean,
                hasFocus: Boolean,
            ) {
                text = value?.label.orEmpty()
            }
        }
        periods.selectedItem = WrappedPeriods.lastMonth(LocalDate.now())
        periods.addActionListener { load() }
        save.addActionListener { saveImage() }
        openInBrowser.addActionListener { openExternally() }
        save.isEnabled = view?.canSaveImage == true
        save.toolTipText = when {
            view == null -> "Needs the IDE's built-in browser (JCEF), which is not available"
            !view.canSaveImage -> "Needs a newer IDE; use Open in Browser and take a screenshot"
            else -> null
        }

        val bar = JPanel(FlowLayout(FlowLayout.LEFT, JBUI.scale(8), JBUI.scale(4)))
        bar.add(periods)
        bar.add(save)
        bar.add(openInBrowser)
        bar.add(status)
        add(bar, BorderLayout.NORTH)

        if (view != null) {
            Disposer.register(this, view)
            add(view.component, BorderLayout.CENTER)
        } else {
            add(
                JBLabel("The built-in browser is not available here; use Open in Browser.", SwingConstants.CENTER),
                BorderLayout.CENTER,
            )
        }
        load()
    }

    private fun selected(): WrappedPeriod =
        periods.selectedItem as? WrappedPeriod ?: WrappedPeriods.lastMonth(LocalDate.now())

    fun load() {
        val period = selected()
        status.text = "Reading your builds…"
        ApplicationManager.getApplication().executeOnPooledThread {
            val card = try {
                WrappedCards(BuddyFiles.getInstance().paths).card(period)
            } catch (e: Throwable) {
                LOG.info("BuildBuddy could not build the Wrapped card: ${e.javaClass.simpleName}")
                null
            }
            ApplicationManager.getApplication().invokeLater({
                if (selected() != period) return@invokeLater
                current = card
                status.text = when {
                    card == null -> "Could not read the build log."
                    card.report.enoughData -> "${card.report.totalBuilds} builds"
                    else -> "Not enough builds yet for ${period.label}"
                }
                card?.let { view?.show(it.html) }
            }, project.disposed)
        }
    }

    private fun saveImage() {
        val card = current ?: return
        val view = view ?: return
        val descriptor = FileSaverDescriptor("Save Wrapped Card", "Saves the card as a PNG image", "png")
        val target = FileChooserFactory.getInstance().createSaveFileDialog(descriptor, project)
            .save("buildbuddy-wrapped-${card.report.period.key}.png") ?: return
        status.text = "Rendering…"
        view.saveImage(card.html).whenComplete { bytes, error ->
            ApplicationManager.getApplication().executeOnPooledThread {
                val message = try {
                    if (bytes == null) throw error ?: IllegalStateException("no image")
                    Files.write(target.file.toPath(), bytes)
                    null
                } catch (e: Throwable) {
                    LOG.info("BuildBuddy could not save the Wrapped image: ${e.javaClass.simpleName}")
                    e.javaClass.simpleName
                }
                ApplicationManager.getApplication().invokeLater({
                    status.text = ""
                    if (message == null) {
                        WelcomeNotifier.notify(
                            project, "Wrapped card saved", target.file.absolutePath, NotificationType.INFORMATION,
                        )
                    } else {
                        WelcomeNotifier.notify(
                            project,
                            "Could not save the Wrapped image",
                            "Open in Browser still works, and a screenshot of it is the same card.",
                            NotificationType.WARNING,
                        )
                    }
                }, project.disposed)
            }
        }
    }

    /** The plan's fallback when JCEF is missing; also handy when it is not. */
    private fun openExternally() {
        val card = current ?: return
        ApplicationManager.getApplication().executeOnPooledThread {
            try {
                // A temp file, not ~/.buildbuddy/wrapped: that folder is the Gradle task's.
                val file = FileUtil.createTempFile("buildbuddy-wrapped-${card.report.period.key}-", ".html", true)
                Files.writeString(file.toPath(), card.html)
                BrowserUtil.browse(file)
            } catch (e: Throwable) {
                LOG.info("BuildBuddy could not open the Wrapped card: ${e.javaClass.simpleName}")
            }
        }
    }

    override fun dispose() = Unit

    private companion object {
        val LOG = logger<WrappedPanel>()
    }
}
