package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.data.hypixel.accessoryRarities
import com.soulreturns.data.hypixel.filterAccessorySlots
import com.soulreturns.data.hypixel.ItemBlobs
import com.soulreturns.data.hypixel.MagicalPower
import com.soulreturns.data.hypixel.accessoryBagBlob
import com.soulreturns.data.hypixel.abiphoneContacts
import com.soulreturns.data.hypixel.activeTuning
import com.soulreturns.data.hypixel.bagUpgradesPurchased
import com.soulreturns.data.hypixel.magicalPower
import com.soulreturns.data.hypixel.powerDisplayName
import com.soulreturns.data.hypixel.riftPrismConsumed
import com.soulreturns.data.hypixel.selectedPower
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.ProfileSection
import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.features.profileviewer.gui.profileApiOff
import com.soulreturns.features.profileviewer.gui.profileCard
import com.soulreturns.features.profileviewer.gui.profileStat
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.*
import net.minecraft.world.item.ItemStack

/** Magical Power and the accessory bag (mock `accessoriesSec`). */
object AccessoriesSection : ProfileSection {
    override val id = "accessories"
    override val title = "Accessories"
    override val group = ProfileSection.GROUP_ITEMS
    override val icon = "pv_ring"
    override val subtitle = "Magical Power and the accessory bag"

    override fun locked(ctx: ProfileContext): String? = if (ctx.member.apiAccessDisabled) "Inventory API off" else null

    override fun badge(ctx: ProfileContext): String? = ctx.member.magicalPower?.let { Format.num(it) }

    /** Mock `RAR`: the chat color code of each rarity. */
    private val RARITY_CODE = mapOf(
        "COMMON" to 'f', "UNCOMMON" to 'a', "RARE" to '9', "EPIC" to '5', "LEGENDARY" to '6',
        "MYTHIC" to 'd', "SPECIAL" to 'c', "VERY SPECIAL" to 'c', "DIVINE" to 'b',
    )

    override fun build(ctx: ProfileContext, ui: KitBuilder) {
        with(ui) {
            val m = ctx.member
            val blob = m.accessoryBagBlob
            if (blob == null) {
                profileApiOff(ctx, "Inventory API", "the accessory bag and Magical Power")
                return
            }
            val parsed = ItemBlobs.parse(blob)
            if (parsed == null) {
                emptyState(KitIcons["gem"], "The accessory bag could not be read", "Hypixel's data for it is damaged or in a format Soul does not know.")
                return
            }
            val decoded = ctx.items.get(blob)
            val items = parsed.filterNotNull()
            val breakdown = MagicalPower.breakdown(items, m.riftPrismConsumed, m.abiphoneContacts ?: 0)
            val reported = m.magicalPower
            val upgrades = m.bagUpgradesPurchased
            val tuning = m.activeTuning

            grid(Track.repeat(if (ctx.width >= 610) 2 else 1), gap = 10) {
                profileCard("Accessory bag") {
                    profileStat("Selected power", m.selectedPower?.takeIf { it.isNotBlank() }?.let(::powerDisplayName) ?: "—", "gem")
                    if (reported != null) {
                        column { profileStat("Highest Magical Power", Format.num(reported), "gem") }
                            .tooltip("The highest Magical Power reached, as reported by Hypixel.")
                    } else {
                        profileStat("Magical Power from bag", Format.num(breakdown.total), "gem")
                    }
                    profileStat("Accessories", Format.num(items.size))
                    profileStat("Recombobulated", Format.num(items.count { it.recombobulated }))
                    if (breakdown.duplicates > 0) profileStat("Repeated", Format.num(breakdown.duplicates))
                    profileStat("Bag slots", Format.num(parsed.size))
                    profileStat("Upgrades bought", upgrades?.toString() ?: "Not reported")
                    separator("Tuning")
                    if (tuning.isEmpty()) text("—")
                    else flow { for (t in tuning) chip("+${t.points} ${t.stat}", Tokens.Tint.CYAN) }
                }
                profileCard("Magical Power") {
                    val peak = (breakdown.rows.maxOfOrNull { it.power } ?: 1).coerceAtLeast(1)
                    for (entry in breakdown.rows) {
                        val code = entry.rarity?.let(RARITY_CODE::get)
                        row(6) {
                            mcText(if (code == null) entry.label else "§$code${entry.label}", Tokens.Type.DETAIL, wrap = false).fixedWidth(102)
                            val count = if (entry.each != null) "${entry.count} × ${entry.each}" else if (entry.count > 1) "${entry.count}" else ""
                            text(count, Tokens.Type.SMALL, Tokens.Text.SECONDARY).fixedWidth(46)
                            progressBar(entry.power.toFloat() / peak, thickness = 5).grow()
                            text("${entry.power}", Tokens.Type.DETAIL).fixedWidth(30)
                        }
                    }
                    separator()
                    profileStat("Total", Format.num(breakdown.total))
                    mismatchNote(reported, breakdown.total)?.let { text(it, Tokens.Type.DETAIL, Tokens.Text.SECONDARY, wrap = true) }
                }
            }

            val rarities = accessoryRarities(parsed)
            val filter = ctx.state.get("$id.rarity")?.takeIf { it in rarities } ?: "ALL"
            val query = ctx.state.text("$id.query")
            val shown = filterAccessorySlots(parsed, filter, query.trim().lowercase())
            profileCard("Accessories") {
                row(8) {
                    textField(query, "Filter", KitIcons["search"]) {
                        ctx.state.set("$id.query", it)
                        ctx.refresh()
                    }.grow().key("$id.query")
                    text("${shown.size} shown", Tokens.Type.DETAIL)
                }
                flow {
                    for (rarity in listOf("ALL") + rarities) {
                        choiceChip(if (rarity == "ALL") "All" else powerDisplayName(rarity), filter == rarity) {
                            ctx.state.set("$id.rarity", rarity)
                            ctx.refresh()
                        }
                    }
                }
                when {
                    decoded.failed -> text("The accessory items could not be drawn.", Tokens.Type.DETAIL, wrap = true)
                    !decoded.ready -> repeat(3) { skeleton(h = 24) }
                    shown.isEmpty() -> emptyState(KitIcons["search"], "No accessory matches", "Try another rarity or word.")
                    else -> {
                        val stacks = shown.map { decoded.stacks.getOrNull(it) ?: ItemStack.EMPTY }
                        itemGrid(stacks, ((ctx.width - 22) / 31).coerceAtLeast(1), slotSize = 29) { i ->
                            GearSection.inspect(ctx, stacks[i], "Accessory bag")
                        }
                    }
                }
            }
        }
    }

    /**
     * Why the breakdown differs from Hypixel's number, or null when they agree. Hypixel's is the highest the
     * player ever reached, so a smaller bag only says so; a larger one is upgrade families counted twice.
     */
    internal fun mismatchNote(reported: Int?, total: Int): String? {
        if (reported == null || reported == total) return null
        return if (total > reported) {
            "Hypixel reports ${Format.num(reported)}: it counts only the best accessory of an upgrade family."
        } else {
            "Hypixel reports the highest Magical Power reached (${Format.num(reported)}); the bag shown adds up to ${Format.num(total)}."
        }
    }

}
