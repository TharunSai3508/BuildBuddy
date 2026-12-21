package dev.buildbuddy.studio.achievements

import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.ui.ColoredListCellRenderer
import com.intellij.ui.SimpleTextAttributes
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import dev.buildbuddy.engine.AchievementGallery
import dev.buildbuddy.host.BuddySnapshot
import dev.buildbuddy.studio.BuddyStateListener
import dev.buildbuddy.studio.BuddyStateWatcher
import java.awt.BorderLayout
import java.text.DateFormat
import java.util.Date
import javax.swing.DefaultListModel
import javax.swing.JList
import javax.swing.JPanel

/**
 * The achievements gallery: every badge, unlocked ones with their date, locked ones greyed out,
 * hidden ones as "???" until earned. Refreshed from the state watcher; it never reads a file.
 */
class AchievementsPanel : JPanel(BorderLayout()), Disposable {

    private val model = DefaultListModel<AchievementGallery.Tile>()
    private val list = JBList(model)
    private val summary = JBLabel()

    init {
        list.cellRenderer = object : ColoredListCellRenderer<AchievementGallery.Tile>() {
            override fun customizeCellRenderer(
                list: JList<out AchievementGallery.Tile>,
                tile: AchievementGallery.Tile?,
                index: Int,
                selected: Boolean,
                hasFocus: Boolean,
            ) {
                if (tile == null) return
                val strong = if (tile.unlocked) SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES else SimpleTextAttributes.GRAYED_BOLD_ATTRIBUTES
                val plain = if (tile.unlocked) SimpleTextAttributes.REGULAR_ATTRIBUTES else SimpleTextAttributes.GRAYED_ATTRIBUTES
                append("${tile.icon}  ", plain)
                append(tile.title, strong)
                append("  —  ${tile.description}", plain)
                tile.unlockedAt?.let {
                    append("  ·  ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it))}", SimpleTextAttributes.GRAYED_SMALL_ATTRIBUTES)
                }
                border = JBUI.Borders.empty(4, 8)
            }
        }
        summary.border = JBUI.Borders.empty(6, 10)
        add(summary, BorderLayout.NORTH)
        add(JBScrollPane(list), BorderLayout.CENTER)

        ApplicationManager.getApplication().messageBus.connect(this).subscribe(
            BuddyStateListener.TOPIC,
            BuddyStateListener { snapshot ->
                ApplicationManager.getApplication().invokeLater { show(snapshot) }
            },
        )
        show(BuddyStateWatcher.getInstance().latest)
    }

    private fun show(snapshot: BuddySnapshot?) {
        val tiles = AchievementGallery.tiles(
            snapshot?.state?.unlocked.orEmpty(),
            snapshot?.ui?.unlocked.orEmpty(),
        )
        model.clear()
        tiles.forEach(model::addElement)
        summary.text = AchievementGallery.summary(tiles)
    }

    override fun dispose() = Unit
}
