package dev.buildbuddy.studio

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.SimpleListCellRenderer
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.FormBuilder
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import dev.buildbuddy.model.BuddyConfig
import dev.buildbuddy.model.PetHost
import dev.buildbuddy.model.PetSpecies
import dev.buildbuddy.studio.pet.PetThumbnail
import java.awt.BorderLayout
import java.awt.FlowLayout
import javax.swing.DefaultComboBoxModel
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.JSpinner
import javax.swing.SpinnerNumberModel

/**
 * Settings | Tools | BuildBuddy.
 *
 * The master switch does real work: turning BuildBuddy off removes the init script from the
 * machine rather than just ignoring what it collects, because an init script the user did not
 * ask for should not sit in their Gradle home.
 */
class BuddyConfigurable : Configurable {

    private val enabled = JBCheckBox("Enable BuildBuddy")
    private val species = ComboBox(DefaultComboBoxModel(PetSpecies.values()))
    private val petName = JBTextField(20)
    private val napAfter = JSpinner(SpinnerNumberModel(300, 30, 7_200, 30))
    private val napDuringSlowBuilds = JBCheckBox("Go home and nap while a slow build runs")
    private val petLives = ComboBox(DefaultComboBoxModel(PetHost.values()))
    private val reducedMotion = JBCheckBox("Reduced motion")
    private val consoleOutput = JBCheckBox("Print the pet's mood after each build")
    private val achievements = JBCheckBox("Show achievement notifications")
    private val wrappedNudge = JBCheckBox("Remind me when a new Wrapped is ready")

    private val statusLabel = JBLabel()
    private var panel: JPanel? = null

    override fun getDisplayName(): String = "BuildBuddy"

    override fun createComponent(): JComponent {
        species.renderer = object : SimpleListCellRenderer<PetSpecies>() {
            override fun customize(
                list: javax.swing.JList<out PetSpecies>,
                value: PetSpecies?,
                index: Int,
                selected: Boolean,
                hasFocus: Boolean,
            ) {
                if (value == null) return
                text = "${value.name.lowercase().replaceFirstChar { it.uppercase() }} " +
                    "(${value.defaultName})"
                icon = PetThumbnail(value)
            }
        }
        species.addActionListener {
            val chosen = species.selectedItem as? PetSpecies ?: return@addActionListener
            if (petName.text.isBlank() || PetSpecies.values().any { it.defaultName == petName.text }) {
                petName.text = chosen.defaultName
            }
        }
        petLives.renderer = object : SimpleListCellRenderer<PetHost>() {
            override fun customize(
                list: javax.swing.JList<out PetHost>,
                value: PetHost?,
                index: Int,
                selected: Boolean,
                hasFocus: Boolean,
            ) {
                text = when (value) {
                    PetHost.IDE -> "Android Studio only"
                    PetHost.DESKTOP -> "The whole screen (desktop companion)"
                    null -> ""
                }
            }
        }

        val napRow = JPanel(FlowLayout(FlowLayout.LEFT, JBUI.scale(6), 0)).apply {
            add(napAfter)
            add(JBLabel("seconds with no builds"))
        }

        statusLabel.foreground = UIUtil.getContextHelpForeground()

        val form = FormBuilder.createFormBuilder()
            .addComponent(enabled)
            .addVerticalGap(JBUI.scale(8))
            .addLabeledComponent("Pet:", species)
            .addLabeledComponent("Name:", petName)
            .addLabeledComponent("Goes home to nap after:", napRow)
            .addComponent(napDuringSlowBuilds)
            .addLabeledComponent("The pet lives in:", petLives)
            .addComponent(reducedMotion)
            .addVerticalGap(JBUI.scale(8))
            .addComponent(consoleOutput)
            .addComponent(achievements)
            .addComponent(wrappedNudge)
            .addVerticalGap(JBUI.scale(12))
            .addComponent(statusLabel)
            .panel

        val root = JPanel(BorderLayout())
        root.add(form, BorderLayout.NORTH)
        root.border = JBUI.Borders.empty(10)
        panel = root
        refreshStatus()
        return root
    }

    private fun current(): BuddyConfig = BuddyConfig(
        enabled = enabled.isSelected,
        species = species.selectedItem as? PetSpecies ?: PetSpecies.DRAGON,
        petName = petName.text.trim(),
        napAfterSeconds = napAfter.value as? Int ?: 300,
        napDuringSlowBuilds = napDuringSlowBuilds.isSelected,
        petLives = petLives.selectedItem as? PetHost ?: PetHost.IDE,
        reducedMotion = reducedMotion.isSelected,
        consoleOutput = consoleOutput.isSelected,
        achievements = achievements.isSelected,
        wrappedNudge = wrappedNudge.isSelected,
    )

    /**
     * What is on disk, as of [reset] or [apply]. The dialog asks [isModified] several times a
     * second on the EDT, so it compares against this instead of reading `config.json` each time.
     */
    private var saved: BuddyConfig = BuddyConfig.DEFAULT

    override fun isModified(): Boolean = current() != saved

    override fun reset() {
        // The watcher has usually read config.json already; only a cold start reads it here,
        // and that is one small file, once per dialog.
        val config = BuddyStateWatcher.getInstance().latest?.config
            ?: BuddyFiles.getInstance().readConfig()
        saved = config
        enabled.isSelected = config.enabled
        species.selectedItem = config.species
        petName.text = config.petName
        napAfter.value = config.napAfterSeconds
        napDuringSlowBuilds.isSelected = config.napDuringSlowBuilds
        petLives.selectedItem = config.petLives
        reducedMotion.isSelected = config.reducedMotion
        consoleOutput.isSelected = config.consoleOutput
        achievements.isSelected = config.achievements
        wrappedNudge.isSelected = config.wrappedNudge
        refreshStatus()
    }

    override fun apply() {
        val config = current()
        saved = config
        // Writing config.json and installing or removing the init script touch disk, so they
        // happen off the UI thread, in that order.
        ApplicationManager.getApplication().executeOnPooledThread {
            BuddyFiles.getInstance().writeConfig(config)
            if (config.enabled) {
                BuddyInstaller.getInstance().ensureInstalled()
            } else {
                BuddyInstaller.getInstance().uninstall()
            }
            BuddySettingsListener.publish(config)
            showStatus()
        }
    }

    /** Checks the init script on a pooled thread and shows the answer when it has one. */
    private fun refreshStatus() {
        ApplicationManager.getApplication().executeOnPooledThread { showStatus() }
    }

    private fun showStatus() {
        val text = try {
            if (BuddyInstaller.getInstance().isInstalled()) {
                "Init script: ${BuddyFiles.getInstance().installer.initScript}"
            } else {
                "No init script installed. Builds are not being recorded."
            }
        } catch (_: Throwable) {
            return
        }
        ApplicationManager.getApplication().invokeLater(
            { statusLabel.text = text },
            ModalityState.any(),
        )
    }
}
