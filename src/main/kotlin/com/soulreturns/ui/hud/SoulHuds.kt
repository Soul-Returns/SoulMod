package com.soulreturns.ui.hud

import com.soulreturns.config.cfg
import com.soulreturns.features.dungeons.boss.CrosshairHud
import com.soulreturns.features.inventory.InventoryPreview
import com.soulreturns.soulkit.hud.HudBackdrop
import com.soulreturns.soulkit.hud.HudGroup
import com.soulreturns.soulkit.hud.HudGroups
import com.soulreturns.soulkit.hud.HudLayouts
import com.soulreturns.soulkit.hud.HudTextDefaults
import com.soulreturns.soulkit.hud.SoulKitHud
import com.soulreturns.soulkit.hud.alert.Alerts
import com.soulreturns.soulkit.hud.tracker.TrackerHudHost
import com.soulreturns.ui.hud.movable.VanillaHudLayout
import net.minecraft.client.gui.GuiGraphicsExtractor

/** Soul's settings and game-specific previews plugged into the mod-independent HUD framework. */
internal object SoulHuds {
    fun register() {
        SoulKitHud.textDefaults = object : HudTextDefaults {
            override fun bold(): Boolean = cfg.general.hudBoldFont

            override fun shadow(): Boolean = cfg.general.hudTextShadow
        }
        HudLayouts.vanillaTargets = VanillaHudLayout
        Alerts.avoid = { CrosshairHud.extent()?.let { floatArrayOf(it.first, it.second) } }
        TrackerHudHost.controlsOnHover = { cfg.general.trackerControlsOnHover }
        HudGroups.register("soul", HudGroup("general", "General", 0))
        HudGroups.register("soul", HudGroup("dungeons", "Dungeons", 1))
        HudGroups.register("soul", HudGroup("mining", "Mining", 2))
        HudGroups.register("soul", HudGroup("fishing", "Fishing", 3))
        HudGroups.register("soul", HudGroup("combat", "Combat", 4))
        HudGroups.register("soul", HudGroup("inventory", "Inventory", 5, InventoryBackdrop))
    }

    private object InventoryBackdrop : HudBackdrop {
        override fun frame(guiW: Int, guiH: Int): IntArray {
            val left = (guiW - InventoryPreview.WIDTH) / 2
            val top = (guiH - InventoryPreview.HEIGHT) / 2
            return intArrayOf(left, top, left + InventoryPreview.WIDTH, top + InventoryPreview.HEIGHT)
        }

        override fun draw(g: GuiGraphicsExtractor, frame: IntArray, mouseX: Int, mouseY: Int) {
            g.pose().pushMatrix()
            g.pose().translate(frame[0].toFloat(), frame[1].toFloat())
            InventoryPreview.drawFrame(g)
            g.pose().popMatrix()
            InventoryPreview.drawPlayer(g, frame[0], frame[1], mouseX, mouseY)
        }
    }
}
