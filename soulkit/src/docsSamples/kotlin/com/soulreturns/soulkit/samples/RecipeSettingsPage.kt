package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.hud.editor.HudEditor
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitScreen
import com.soulreturns.soulkit.ui.KitState
import com.soulreturns.soulkit.ui.collapsible
import com.soulreturns.soulkit.ui.dropdown
import com.soulreturns.soulkit.ui.fixedWidth
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.sectionHeader
import com.soulreturns.soulkit.ui.sized
import com.soulreturns.soulkit.ui.slider
import com.soulreturns.soulkit.ui.state
import com.soulreturns.soulkit.ui.window
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import java.nio.file.Files
import java.util.Properties

// region options
/** The mod's fishing options: KitStates the screen binds to, loaded from and saved to the mod's own file. */
object FishingOptions {
    val alerts = state(true)
    val volume = state(70.0)
    val sound = state("Bell")
    val debug = state(false)
    val logLevel = state("Info")

    private val file = FabricLoader.getInstance().configDir.resolve("mymod-fishing.properties")

    fun load() {
        if (!Files.isRegularFile(file)) return
        val p = Properties().apply { Files.newBufferedReader(file).use { load(it) } }
        p.getProperty("alerts")?.let { alerts.value = it.toBoolean() }
        p.getProperty("volume")?.toDoubleOrNull()?.let { volume.value = it }
        p.getProperty("sound")?.let { sound.value = it }
        p.getProperty("debug")?.let { debug.value = it.toBoolean() }
        p.getProperty("logLevel")?.let { logLevel.value = it }
    }

    fun save() {
        val p = Properties()
        p.setProperty("alerts", alerts.peek().toString())
        p.setProperty("volume", volume.peek().toString())
        p.setProperty("sound", sound.peek())
        p.setProperty("debug", debug.peek().toString())
        p.setProperty("logLevel", logLevel.peek())
        Files.newBufferedWriter(file).use { p.store(it, null) }
    }
}
// endregion

// region screen
class FishingSettingsScreen(private val parent: Screen?) : KitScreen(Component.literal("Fishing settings")) {
    override fun KitBuilder.build() {
        center {
            window(title = "Fishing", icon = icon("fish"), onClose = { onClose() }) {
                sectionHeader("Alerts")
                setting("Sea creature alerts", "A title and a sound when one spawns") {
                    // Bound controls: a change redraws the control, nothing else rebuilds.
                    toggle(FishingOptions.alerts, "Sea creature alerts")
                }
                setting("Volume", null) {
                    slider(FishingOptions.volume, 0.0, 100.0, step = 5.0, label = "Volume").fixedWidth(180)
                }
                setting("Sound", null) { choice(FishingOptions.sound, SOUNDS, "Sound") }

                sectionHeader("HUD")
                setting("Fishing HUD", "Drag, scale and attach it") {
                    button("Move HUDs", icon("move")) { HudEditor.open(this@FishingSettingsScreen) }
                }

                // Deep settings stay folded, out of a newcomer's way.
                collapsible("Advanced", initiallyOpen = false) {
                    setting("Debug messages", "Extra lines in the log") { toggle(FishingOptions.debug, "Debug messages") }
                    setting("Log level", null) { choice(FishingOptions.logLevel, LEVELS, "Log level") }
                }
            }.sized(560, 420)
        }
    }

    /** One setting: a list row with the title, an optional explanation and the control at the right. */
    private fun KitBuilder.setting(title: String, sub: String?, control: KitBuilder.() -> Unit) {
        listRow(title, sub, trailing = control)
    }

    /** A dropdown for a string state: it has no bound form, so a scope reads the value. */
    private fun KitBuilder.choice(value: KitState<String>, options: List<String>, label: String) {
        scope { dropdown(value.value, options, label) { value.value = it } }
    }

    override fun removed() {
        FishingOptions.save()
        super.removed()
    }

    override fun onClose() {
        if (parent != null) Minecraft.getInstance().setScreenAndShow(parent) else super.onClose()
    }

    private companion object {
        val SOUNDS = listOf("Bell", "Chime", "Pling", "Bass")
        val LEVELS = listOf("Error", "Warn", "Info", "Debug")
    }
}
// endregion

// region open
fun openFishingSettings() {
    val mc = Minecraft.getInstance()
    // From a command or key: run it on the client thread, with the current screen as the way back.
    mc.execute { mc.setScreenAndShow(FishingSettingsScreen(mc.gui.screen())) }
}
// endregion
