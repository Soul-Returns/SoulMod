package com.soulreturns.soulkit.samples

import com.soulreturns.soulkit.hud.HudAnchor
import com.soulreturns.soulkit.hud.HudBackdrop
import com.soulreturns.soulkit.hud.HudElement
import com.soulreturns.soulkit.hud.HudGroup
import com.soulreturns.soulkit.hud.HudGroups
import com.soulreturns.soulkit.hud.HudHandover
import com.soulreturns.soulkit.hud.HudLink
import com.soulreturns.soulkit.hud.HudMenuToggle
import com.soulreturns.soulkit.hud.HudPlace
import com.soulreturns.soulkit.hud.HudPlacements
import com.soulreturns.soulkit.hud.HudTargets
import com.soulreturns.soulkit.hud.HudTransform
import com.soulreturns.soulkit.hud.MovableHud
import com.soulreturns.soulkit.hud.SoulKitHud
import com.soulreturns.soulkit.hud.VanillaIds
import com.soulreturns.soulkit.hud.alert.AlertHud
import com.soulreturns.soulkit.hud.alert.Alerts
import com.soulreturns.soulkit.hud.alert.HudSound
import com.soulreturns.soulkit.hud.editor.HudEditor
import com.soulreturns.soulkit.render.SoulPanel
import com.soulreturns.soulkit.text.MsdfFonts
import com.soulreturns.soulkit.text.SoulText
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.Align
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.KitHud
import com.soulreturns.soulkit.ui.countdown
import com.soulreturns.soulkit.ui.icon
import com.soulreturns.soulkit.ui.pad
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.sounds.SoundEvents

// The samples of huds.md, for a mod with the id "mymod".

// region settings
/** The mod's own settings and data (in a real mod: its config file and its feature code). */
object PingSettings {
    var shown: Boolean = true
    var background: Boolean = true

    /** The last measured latency in ms, or -1 before the first measurement. */
    @Volatile
    var latencyMs: Long = -1
}
// endregion

// region movableHud
object PingHud : MovableHud("mymod", "ping", "Ping", "general") {
    private const val SIZE = 11f
    private const val PAD = 6
    private const val HEIGHT = 22

    // The feature is on: the editor lists the HUD (even with nothing to show right now).
    override fun configuredOn(): Boolean = PingSettings.shown

    // It draws this frame: the feature is on and there is something to show.
    override fun isEnabled(): Boolean = configuredOn() && Minecraft.getInstance().player != null

    // Where a new player sees it, and where the editor's Reset puts it: 8 px from the top right corner.
    override fun defaultTransform(): HudTransform = HudTransform(hAnchor = HudAnchor.END, offsetX = -8f, offsetY = 8f)

    // Its size in SoulKit px at scale 1. In the editor (preview) show sample content even without data.
    override fun contentSize(preview: Boolean): Pair<Int, Int> {
        val choice = fontChoiceIndex()
        return SoulText.width(label(preview), SIZE, font(choice), fontChoice = choice) + 2 * PAD to HEIGHT
    }

    // Draws at (0, 0): the host has already moved and scaled it to its place.
    override fun drawContent(g: GuiGraphicsExtractor, preview: Boolean) {
        val (w, h) = contentSize(preview)
        if (PingSettings.background) SoulPanel.draw(g, 0, 0, w, h, 6f, 0x80101418.toInt())
        val choice = fontChoiceIndex()
        SoulText.draw(g, label(preview), PAD, 5, SIZE, Tokens.Text.STRONG, font(choice), shadow = textShadow(), fontChoice = choice)
    }

    // A switch in the editor's inspector.
    override fun menuToggles(): List<HudMenuToggle> =
        listOf(HudMenuToggle("Background", { PingSettings.background }) { PingSettings.background = !PingSettings.background })

    private fun font(choice: Int) = if (boldFont()) MsdfFonts.semiboldFor(choice) else MsdfFonts.regularFor(choice)

    private fun label(preview: Boolean): String {
        val latency = PingSettings.latencyMs
        return if (latency < 0) (if (preview) "42 ms" else "") else "$latency ms"
    }
}
// endregion

// region register
fun registerHuds() {
    // Editor tabs of this mod, in order. A HUD naming an unregistered group still gets a tab.
    HudGroups.register("mymod", HudGroup("general", "General", 0))
    HudGroups.register("mymod", HudGroup("combat", "Combat", 1))
    // Draws it on the HUD and lists it in the editor. On the client thread, at start.
    SoulKitHud.add(PingHud)
}
// endregion

// region plainElement
// A HUD element the player does not move: you place it yourself, SoulKit only draws it (UI scale applied).
object CrosshairDot : HudElement("mymod", "crosshair-dot") {
    override fun isEnabled(): Boolean = PingSettings.shown

    override fun extract(g: GuiGraphicsExtractor) {
        val f = com.soulreturns.soulkit.scale.SoulUi.factor()
        val cx = (g.guiWidth() / f).toInt() / 2
        val cy = (g.guiHeight() / f).toInt() / 2
        SoulPanel.draw(g, cx - 2, cy - 2, cx + 2, cy + 2, SoulPanel.PILL, Tokens.Tint.GREEN)
    }
}
// endregion

// region backdrop
// What the editor draws behind the "inventory" group's HUDs, and offers as a snap frame. GUI px.
object InventoryFrame : HudBackdrop {
    override fun frame(guiW: Int, guiH: Int): IntArray {
        val left = (guiW - 176) / 2
        val top = (guiH - 166) / 2
        return intArrayOf(left, top, left + 176, top + 166)
    }

    override fun draw(g: GuiGraphicsExtractor, frame: IntArray, mouseX: Int, mouseY: Int) {
        SoulPanel.draw(g, frame[0], frame[1], frame[2], frame[3], 4f, 0xFFC6C6C6.toInt())
    }
}

fun registerInventoryGroup() {
    HudGroups.register("mymod", HudGroup("inventory", "Inventory", 2, InventoryFrame))
}
// endregion

// region link
// A default that sits under the ping HUD, left edges aligned, 4 px apart. The player can detach it in the editor.
fun underPing(): HudTransform = HudTransform(
    hAnchor = HudAnchor.END, offsetX = -8f, offsetY = 34f,
    link = HudLink(HudTargets.hud("mymod", "ping"), h = HudPlace.START, v = HudPlace.OUT_END, offsetY = 4f),
)

// Vanilla targets exist only when a mod provides them (HudLayouts.vanillaTargets); none by default.
fun aboveHotbar(): HudLink = HudLink(HudTargets.vanilla(VanillaIds.HOTBAR), h = HudPlace.CENTER, v = HudPlace.OUT_START, offsetY = -4f)
// endregion

// region options
// Small per-HUD strings in huds.json, next to the placement (a tracker's tab, a sort order).
fun pingMode(): String = HudPlacements.option("mymod", "ping", "mode") ?: "latency"

fun setPingMode(mode: String) = HudPlacements.setOption("mymod", "ping", "mode", mode)
// endregion

// region handover
// Placements your mod stored itself before it used SoulKit: hand them over once. False: keep your copy, try again.
fun handOverPlacements(oldPing: HudTransform?): Boolean {
    if (oldPing == null) return true
    return HudPlacements.adopt(HudHandover(placements = mapOf("mymod" to mapOf("ping" to oldPing))))
}
// endregion

// region alerts
fun registerAlerts() {
    // Once, after your own tick handlers: persistent conditions then read this tick's state.
    Alerts.register()
    // The shared alert spot; add it to the HUD where it belongs in your draw order.
    SoulKitHud.add(AlertHud)
    // Timed alerts: the editor lists the alert while this feature is on.
    Alerts.declare { PingSettings.shown }
    // A persistent alert: up while the condition holds, the sound on every rising edge.
    Alerts.showWhile(
        "mymod:lag", "High ping!", "Over 300 ms", color = Tokens.State.WARN,
        sound = { HudSound.of(SoundEvents.EXPERIENCE_ORB_PICKUP) },
        enabled = { PingSettings.shown },
    ) { PingSettings.latencyMs > 300L }
}

fun onRareDrop(name: String) {
    Alerts.show("mymod:drop", "RARE DROP!", name, color = Tokens.Tint.AMBER, durationMs = 5000L)
}
// endregion

// region hudToast
fun onFriendJoined(name: String) {
    KitHud.toasts.push("Friend online", "$name joined.", icon("users"), Tokens.Tint.GREEN)
}
// endregion

// region hudPart
// A SoulKit tree on the HUD (no input): each part fills the screen, so place its content with a stack's alignment.
fun showBossTimer(endsAtMs: Long) {
    KitHud.add("mymod:boss") {
        stack(alignX = Align.CENTER, alignY = Align.START) {
            column(gap = 2, align = Align.CENTER) {
                text("Boss spawns in", Tokens.Type.DETAIL)
                countdown(endsAtMs, style = Tokens.Type.TITLE)
            }.pad(0, 40, 0, 0)
        }
    }
}

fun hideBossTimer() = KitHud.remove("mymod:boss")
// endregion

// region editor
fun KitBuilder.hudButton(parent: Screen) {
    // Opens the shared editor (every mod's HUDs); Done and Esc return to `parent`.
    button("Move HUDs", icon("move")) { HudEditor.open(parent) }
}
// endregion
