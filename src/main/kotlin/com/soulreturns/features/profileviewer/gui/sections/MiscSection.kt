package com.soulreturns.features.profileviewer.gui.sections

import com.soulreturns.data.hypixel.activeMemberCount
import com.soulreturns.data.hypixel.auctionStats
import com.soulreturns.data.hypixel.bankBalance
import com.soulreturns.data.hypixel.essenceAmounts
import com.soulreturns.data.hypixel.experimentBests
import com.soulreturns.data.hypixel.fairySouls
import com.soulreturns.data.hypixel.firstJoinMs
import com.soulreturns.data.hypixel.giftStats
import com.soulreturns.data.hypixel.highestCriticalHit
import com.soulreturns.data.hypixel.lifetimeDeaths
import com.soulreturns.data.hypixel.lifetimeKills
import com.soulreturns.data.hypixel.mythologicalKills
import com.soulreturns.data.hypixel.personalBank
import com.soulreturns.data.hypixel.purse
import com.soulreturns.data.hypixel.soulflowAmount
import com.soulreturns.data.items.ItemIcons
import com.soulreturns.data.prices.PriceCache
import com.soulreturns.data.prices.PriceSource
import com.soulreturns.features.profileviewer.gui.ProfileContext
import com.soulreturns.features.profileviewer.gui.ProfileSection
import com.soulreturns.features.profileviewer.gui.kit.Format
import com.soulreturns.features.profileviewer.gui.profileCard
import com.soulreturns.features.profileviewer.gui.profileStat
import com.soulreturns.soulkit.icon.KitIcons
import com.soulreturns.soulkit.theme.Tokens
import com.soulreturns.soulkit.ui.KitBuilder
import com.soulreturns.soulkit.ui.itemIcon
import com.soulreturns.soulkit.ui.listRow
import com.soulreturns.soulkit.ui.tooltip

object MiscSection : ProfileSection {
    override val id = "misc"
    override val title = "Misc"
    override val group = ProfileSection.GROUP_OTHER
    override val icon = "pv_dots"
    override val subtitle = "Coins, essence and everything else"

    private const val DASH = "—"

    private fun num(v: Long?): String = v?.let { Format.num(it) } ?: DASH

    override fun build(ctx: ProfileContext, ui: KitBuilder) {
        with(ui) {
            val m = ctx.member
            val bank = ctx.profile.bankBalance
            profileCard("Profile details") {
                activityRow("grid", "Fairy souls", m.fairySouls?.let { Format.num(it) } ?: DASH)
                activityRow("grid", "Purse", m.purse?.let { Format.num(it) } ?: DASH)
                when {
                    bank == null -> activityRow("grid", "Bank", "Banking API off", color = Tokens.Text.SECONDARY)
                    ctx.profile.activeMemberCount > 1 -> {
                        activityRow("grid", "Co-op bank", Format.num(bank))
                        activityRow("grid", "Personal bank", m.personalBank?.let { Format.num(it) } ?: DASH)
                    }
                    else -> activityRow("grid", "Bank", Format.num(bank))
                }
            }
            profileCard("Essence") {
                val essence = m.essenceAmounts
                if (essence == null) {
                    text("Not reported for this profile.", color = Tokens.Text.SECONDARY)
                } else {
                    var worth = 0L
                    for (e in essence) {
                        val key = "ESSENCE_${e.type}"
                        worth += e.amount * PriceCache.value(key, PriceSource.BAZAAR_INSTANT_SELL)
                        val stack = ItemIcons.icon(key)
                        listRow("${e.name} Essence", icon = if (stack == null) KitIcons["grid"] else null,
                            leading = { if (stack != null) itemIcon(stack, 12) },
                            trailing = { text(Format.short(e.amount), Tokens.Type.TITLE, Tokens.Tint.CYAN) },
                        ).tooltip(Format.num(e.amount))
                    }
                    if (worth > 0) {
                        val value = if (worth >= 10_000) Format.short(worth.toDouble()) else Format.num(worth)
                        profileStat("Total worth", value, color = Tokens.Tint.AMBER)
                    }
                }
            }
            profileCard("Combat") {
                profileStat("Kills", num(m.lifetimeKills))
                profileStat("Deaths", num(m.lifetimeDeaths))
                profileStat("Highest critical hit", m.highestCriticalHit?.let { Format.num(it) } ?: DASH)
                profileStat("Mythological kills", num(m.mythologicalKills))
            }
            profileCard("Auctions") {
                val auctions = m.auctionStats
                profileStat("Won", num(auctions?.won))
                profileStat("Created", num(auctions?.created))
                profileStat("Coins spent", auctions?.let { Format.short(it.coinsSpent) } ?: DASH)
                profileStat("Coins earned", auctions?.let { Format.short(it.coinsEarned) } ?: DASH)
            }
            profileCard("Experimentation Table") {
                val exp = m.experimentBests
                profileStat("Superpairs", exp?.superpairsName ?: DASH)
                profileStat("Chronomatron best", exp?.chronomatronBest?.let { "$it rounds" } ?: DASH)
                profileStat("Ultrasequencer best", exp?.ultrasequencerBest?.let { "$it rounds" } ?: DASH)
            }
            profileCard("Everything else") {
                profileStat("Gifts given / received", m.giftStats?.let { "${Format.num(it.first)} / ${Format.num(it.second)}" } ?: DASH)
                profileStat("Soulflow", num(m.soulflowAmount))
                profileStat("First joined", m.firstJoinMs?.let { Format.date(it) } ?: DASH)
            }
        }
    }
}
