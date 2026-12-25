package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.data.hypixel.riftProgress
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.ProfileSection
import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.features.profileviewer.gui.profileApiOff
import com.soulreturns.features.profileviewer.gui.profileCard
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.emptyState
import com.soulreturns.soulkit.ui.itemGrid
import com.soulreturns.soulkit.ui.skeleton
import net.minecraft.world.item.ItemStack

object RiftSection : ProfileSection {
    override val id = "rift"
    override val title = "Rift"
    override val group = ProfileSection.GROUP_ACTIVITIES
    override val icon = "pv_swirl"

    private const val CATS = 9
    // Observed totals; the profile API only returns the player's progress.
    private const val TIMECHARMS = 8
    private const val EYES = 7
    private const val COLS = 9
    private const val MAIN_SLOTS = 27

    override fun visible(ctx: ProfileContext): Boolean = ctx.member.riftProgress != null

    override fun build(ctx: ProfileContext, ui: KitBuilder) {
        with(ui) {
            val r = ctx.member.riftProgress
            if (r == null) {
                emptyState(KitIcons["moon"], "Never entered the Rift", "${ctx.name} hasn't been through the Rift on ${ctx.profile.cuteName}.")
                return
            }
            profileCard("Rift progress") {
                activityRow("moon", "Timecharms", "${r.timecharms} / $TIMECHARMS", "Secured")
                activityRow("moon", "Enigma Souls", Format.num(r.enigmaSouls), "Found")
                activityRow("moon", "Motes", r.motes?.let { Format.num(it) } ?: "—", r.lifetimeMotes?.let { "${Format.short(it)} earned in total" })
                activityRow("moon", "Montezuma", "${r.catsFound} / $CATS", "Cat parts found")
                activityRow("moon", "Wither Cage", "${r.witherCageEyes} / $EYES", "Eyes killed")
                activityRow("moon", "Rift Prism", if (r.prismUsed) "Used" else "Not yet", "+11 Magical Power",
                    if (r.prismUsed) Tokens.Tint.GREEN else Tokens.Tint.CYAN)
            }
            val items = r.items
            if (!items.any) {
                profileApiOff(ctx, "Inventory API", "the Rift inventory and equipment")
                return
            }
            items.inventory?.let { data -> profileCard("Rift inventory") { blobGrid(ctx, data, hotbar = true) } }
            if (items.armor != null || items.equipment != null) {
                profileCard("Armor and equipment") {
                    items.armor?.let { data ->
                        caption("Armor")
                        blobGrid(ctx, data, reverse = true)
                    }
                    items.equipment?.let { data ->
                        caption("Equipment")
                        blobGrid(ctx, data)
                    }
                }
            }
            items.enderChest?.let { data -> profileCard("Rift Ender Chest") { blobGrid(ctx, data) } }
        }
    }

    private fun KitBuilder.blobGrid(ctx: ProfileContext, data: String, hotbar: Boolean = false, reverse: Boolean = false) {
        val blob = ctx.items.get(data)
        when {
            blob.loading -> repeat(3) { skeleton(h = 24) }
            blob.failed -> text("Soul could not read these items.", color = Tokens.Text.SECONDARY)
            else -> {
                val source = blob.stacks
                // The API lists the hotbar first; the game shows it under the 27 main slots.
                val moveHotbar = hotbar && source.size == MAIN_SLOTS + COLS
                val slots = List(source.size) { i ->
                    val index = when {
                        moveHotbar -> (i + COLS) % source.size
                        reverse -> source.lastIndex - i
                        else -> i
                    }
                    source[index] ?: ItemStack.EMPTY
                }
                itemGrid(slots, COLS)
            }
        }
    }
}
