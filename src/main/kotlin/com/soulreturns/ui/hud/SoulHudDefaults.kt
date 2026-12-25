package com.soulreturns.ui.hud

import com.soulreturns.soulkit.hud.HudAnchor
import com.soulreturns.soulkit.hud.HudLink
import com.soulreturns.soulkit.hud.HudLinkHidden
import com.soulreturns.soulkit.hud.HudPlace
import com.soulreturns.soulkit.hud.HudTargets
import com.soulreturns.soulkit.hud.HudTransform
import com.soulreturns.soulkit.hud.VanillaIds

/** Soul's initial HUD placements, formerly the transform defaults in SoulConfig (the player's placements live in SoulKit). */
internal object SoulHudDefaults {
    private val placements = mapOf(
        "action_bar" to HudTransform(hAnchor = HudAnchor.CENTER, vAnchor = HudAnchor.END),
        "chat" to HudTransform(hAnchor = HudAnchor.START, vAnchor = HudAnchor.END, offsetX = 5f, offsetY = -5f),
        "combo" to HudTransform(hAnchor = HudAnchor.CENTER, vAnchor = HudAnchor.CENTER, offsetY = -81f),
        "contest_hud" to HudTransform(
            offsetX = 9.5f, offsetY = 11f,
            link = HudLink(HudTargets.hud("soul", "nucleus_tracker"), h = HudPlace.START, v = HudPlace.OUT_END, offsetY = 5f, auto = false, whenHidden = HudLinkHidden.TAKE_PLACE),
        ),
        "contest_toasts" to HudTransform(
            hAnchor = HudAnchor.END, offsetX = -8f, offsetY = 8f,
            link = HudLink(HudTargets.hud("soulkit", "toasts"), h = HudPlace.END, v = HudPlace.OUT_END, offsetX = -12f, follow = true, auto = false),
        ),
        "dungeon_map" to HudTransform(hAnchor = HudAnchor.CENTER, vAnchor = HudAnchor.CENTER, offsetX = 74f, offsetY = 74f),
        "fishing_tracker" to HudTransform(offsetX = 9.5f, offsetY = 11f),
        "commissions" to HudTransform(hAnchor = HudAnchor.START, vAnchor = HudAnchor.CENTER, offsetX = 9.5f),
        "metal_detector_tracker" to HudTransform(hAnchor = HudAnchor.END, vAnchor = HudAnchor.START, offsetX = -5f, offsetY = 5f),
        "metal_detector_tools" to HudTransform(
            hAnchor = HudAnchor.END, vAnchor = HudAnchor.START, offsetX = -5f, offsetY = 5f,
            link = HudLink(HudTargets.hud("soul", "metal_detector_tracker"), h = HudPlace.OUT_START, v = HudPlace.START, offsetX = -5f, follow = true, auto = false),
        ),
        "mineshaft_corpses" to HudTransform(hAnchor = HudAnchor.CENTER, vAnchor = HudAnchor.START, offsetY = 21.5f),
        "nucleus_tracker" to HudTransform(offsetX = 9.5f, offsetY = 11f),
        "nucleus_checklist" to HudTransform(hAnchor = HudAnchor.END, vAnchor = HudAnchor.END, offsetX = -9.5f, offsetY = -89.5f),
        "nucleus_bal" to HudTransform(hAnchor = HudAnchor.END, vAnchor = HudAnchor.END, offsetX = -9.5f, offsetY = -41f),
        "worm_cooldown" to HudTransform(vAnchor = HudAnchor.CENTER, offsetX = 24f, offsetY = -69f),
        "mob_health" to HudTransform(hAnchor = HudAnchor.CENTER, vAnchor = HudAnchor.CENTER, offsetY = 50f),
        "notifications" to HudTransform(hAnchor = HudAnchor.CENTER, vAnchor = HudAnchor.START, offsetY = 65f),
        "pet_hud" to HudTransform(
            hAnchor = HudAnchor.CENTER, vAnchor = HudAnchor.END, offsetX = 160f,
            link = HudLink(HudTargets.vanilla(VanillaIds.HOTBAR), h = HudPlace.OUT_END, v = HudPlace.END, offsetX = 6f, follow = true, auto = false),
        ),
        "dragon_profit_tracker" to HudTransform(hAnchor = HudAnchor.END, offsetX = -9.5f, offsetY = 11f),
        "toggle_sprint" to HudTransform(
            hAnchor = HudAnchor.CENTER, vAnchor = HudAnchor.END, offsetX = -138f, offsetY = -22f,
            link = HudLink(HudTargets.vanilla(VanillaIds.HOTBAR), h = HudPlace.OUT_START, v = HudPlace.OUT_START, offsetX = -4f, follow = true, auto = false),
        ),
        "sack_tracker" to HudTransform(hAnchor = HudAnchor.END, vAnchor = HudAnchor.CENTER, offsetX = -9.5f, offsetY = -36.5f),
        "scoreboard" to HudTransform(hAnchor = HudAnchor.END, vAnchor = HudAnchor.CENTER, offsetX = -6f),
    )

    fun transform(id: String): HudTransform = placements.getValue(id)
}
